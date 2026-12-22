package nzbcast.server

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds
import nzbcast.server.logs.LogBuffer
import nzbcast.server.playback.reportBlockUsage
import nzbcast.server.logs.captureOutput
import nzbcast.server.logs.logRoutes
import nzbcast.server.logs.reportFailures
import nzbcast.api.NzbCore
import nzbcast.server.settings.NntpProbe
import nzbcast.server.settings.SocketNntpProbe
import nzbcast.server.settings.ROUTE_HEALTH
import nzbcast.server.settings.ROUTE_SETTINGS
import nzbcast.server.settings.passwordSetupRoutes
import nzbcast.server.settings.restartSoon
import nzbcast.server.settings.settingsRoutes
import nzbcast.server.settings.settingsTestRoutes
import nzbcast.server.settings.signInRoutes
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.response.*
import io.ktor.server.websocket.WebSockets
import io.ktor.server.routing.*
import io.ktor.server.routing.get
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin
import nzbcast.server.catalog.CatalogService
import nzbcast.server.catalog.OmdbClient
import nzbcast.server.catalog.TmdbClient
import nzbcast.server.catalog.TrendingTitles
import nzbcast.server.library.FailedReleaseStore
import nzbcast.server.library.UnavailableStore
import nzbcast.server.library.LibraryDatabase
import nzbcast.server.library.MyListStore
import nzbcast.server.library.PlayabilityStore
import nzbcast.server.library.ProgressStore
import nzbcast.server.library.SeriesReleaseGroupStore
import nzbcast.server.playback.MediaProbe
import nzbcast.server.playback.PlayabilityCheck
import nzbcast.server.playback.PlaybackService
import nzbcast.server.sources.NewznabClient
import nzbcast.server.sources.SourceService
import io.github.carterhudson.usenet.UsenetClient
import io.github.carterhudson.usenet.ktor.StreamRegistry
import io.github.carterhudson.usenet.ktor.streamRoutes
import org.koin.ktor.ext.getKoin
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json

private const val SLF4J_VERBOSITY_PROP = "slf4j.internal.verbosity"
private const val SLF4J_ERROR_LEVEL = "ERROR"
private const val SHUTDOWN_THREAD_NAME = "nzbcast-shutdown"
private const val HEALTH_OK = "ok"
private const val HEALTH_UNCONFIGURED = "unconfigured"
private const val ROUTE_ROOT = "/"

/** The server's own probes reach its streams on loopback, so the port is fixed here rather than by the frontend. */
const val SERVER_PORT = 8700

/** Wait briefly after responding to a settings save so the browser receives the page before reload. */
private val RELOAD_DELAY = 1.seconds

/**
 * Runs the server with a frontend, such as Jellyfin's API, and blocks until it stops. The frontend's routes sit
 * beside the server's own (/stream, /settings, /logs, /health) and reach the server through [NzbCore]. Saving
 * settings reloads the server in place, so no external supervisor is required.
 */
fun runNzbcast(frontend: Route.(NzbCore) -> Unit) {
    // Ktor and Exposed write to SLF4J, which has no backend here; failed requests reach the log through
    // StatusPages instead. This hides SLF4J's warning that it drops everything.
    System.setProperty(SLF4J_VERBOSITY_PROP, SLF4J_ERROR_LEVEL)
    val firstSettings = Settings.fromEnvironment()
    val logs = LogBuffer(firstSettings.libraryFile.resolveSibling(LOG_FILE_NAME))
    captureOutput(logs)
    val stopping = AtomicBoolean(false)
    val stopped = CountDownLatch(1)
    val activeReload = AtomicReference<CompletableDeferred<Unit>?>(null)
    val shutdownHook = Thread(
        {
            stopping.set(true)
            activeReload.get()?.complete(Unit)
            stopped.await(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)
        },
        SHUTDOWN_THREAD_NAME,
    )
    Runtime.getRuntime().addShutdownHook(shutdownHook)
    try {
        runServerLoop(
            initialSettings = firstSettings,
            logs = logs,
            stopping = stopping,
            activeReload = activeReload,
            port = SERVER_PORT,
            frontend = frontend,
        )
    } finally {
        stopped.countDown()
        runCatching { Runtime.getRuntime().removeShutdownHook(shutdownHook) }
    }
}

/** Upper bound for the shutdown hook to wait on `server.stop(...)` and cleanup before letting the JVM exit. */
private const val SHUTDOWN_WAIT_SECONDS = 8L

internal fun runServerLoop(
    initialSettings: Settings,
    logs: LogBuffer,
    stopping: AtomicBoolean,
    activeReload: AtomicReference<CompletableDeferred<Unit>?>,
    port: Int,
    reloadSettings: () -> Settings = Settings::fromEnvironment,
    reloadDelay: kotlin.time.Duration = RELOAD_DELAY,
    frontend: Route.(NzbCore) -> Unit,
) {
    var settings = initialSettings
    while (!stopping.get()) {
        val reload = CompletableDeferred<Unit>()
        activeReload.set(reload)
        val access = Access(
            password = settings.password,
            secret = readOrCreateSecret(settings.libraryFile.resolveSibling(SECRET_FILE_NAME)),
        )
        val closeables = CopyOnWriteArrayList<Closeable>()
        val server = embeddedServer(
            factory = CIO,
            port = port,
        ) {
            module(
                dependencies = module {
                    includes(
                        appModule(
                            settings = settings,
                            access = access,
                            onCreateCloseable = { closeables += it },
                        ),
                    )
                    single { logs }
                },
                settings = settings,
                access = access,
                restart = {
                    CoroutineScope(Dispatchers.Default).launch {
                        delay(reloadDelay)
                        reload.complete(Unit)
                    }
                },
                frontend = frontend,
            )
        }.start(wait = false)
        runBlocking { reload.await() }
        server.stop(
            gracePeriodMillis = 1_000,
            timeoutMillis = 5_000,
        )
        closeables.forEach { closeable -> runCatching { closeable.close() } }
        if (!stopping.get()) {
            println("Reloading settings")
            settings = reloadSettings()
        }
    }
}

fun appModule(
    settings: Settings,
    access: Access,
    onCreateCloseable: (Closeable) -> Unit = {},
) = module {
    single { TmdbClient(TmdbClient.httpClient(settings.tmdbReadToken)).also(onCreateCloseable) }
    single { LibraryDatabase.open(settings.libraryFile) }
    single { ProgressStore(get()) }
    single { MyListStore(get()) }
    single { SeriesReleaseGroupStore(get()) }
    single {
        // Saving settings rewrites server.env and restarts the server; failures from before then get another try.
        FailedReleaseStore(
            database = get(),
            forgetBefore = settings.environmentFile.toFile().lastModified(),
        )
    }
    single {
        UnavailableStore(
            database = get(),
            forgetBefore = settings.environmentFile.toFile().lastModified(),
        )
    }
    single {
        PlayabilityStore(
            database = get(),
            forgetBefore = settings.environmentFile.toFile().lastModified(),
        )
    }
    single {
        TrendingTitles(
            tmdb = get(),
            region = settings.region,
            sources = settings.trendingSources,
            hidden = get<PlayabilityStore>()::hidden,
        )
    }
    single {
        PlayabilityCheck(
            trending = get(),
            tmdb = get(),
            store = get(),
            check = get<PlaybackService>()::check,
        )
    }
    single {
        CatalogService(
            tmdb = get(),
            omdb = settings.omdbApiKey?.let { apiKey ->
                OmdbClient(
                    apiKey = apiKey,
                    http = get(),
                )
            },
            progress = get(),
            myList = get(),
            unavailable = get(),
            trendingTitles = get(),
        )
    }
    single {
        HttpClient(io.ktor.client.engine.cio.CIO) {
            expectSuccess = true
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) {
                json(
                    json = Json { ignoreUnknownKeys = true },
                    contentType = ContentType.Any,
                )
            }
        }.also(onCreateCloseable)
    }
    single<NntpProbe> { SocketNntpProbe() }
    single {
        SourceService(
            tmdb = get(),
            indexers = settings.indexers.map { indexer ->
                NewznabClient(
                    http = get(),
                    baseUrl = indexer.url,
                    apiKey = indexer.apiKey,
                    timeout = indexer.timeoutSeconds.seconds,
                )
            },
            language = settings.languages.audio,
            failedReleases = get(),
            seriesReleaseGroups = get(),
            maxQuality = settings.maxQuality,
        )
    }
    single {
        UsenetClient(
            server = settings.usenet,
            fallbacks = settings.usenetBlocks,
        ).also(onCreateCloseable)
    }
    single { StreamRegistry() }
    single {
        PlaybackService(
            sources = get(),
            languages = settings.languages,
            usenet = get(),
            streams = get(),
            streamBaseUrl = "http://127.0.0.1:$SERVER_PORT",
            usenetServers = 1 + settings.usenetBlocks.size,
            unavailable = get(),
        )
    }
    single {
        MediaProbe(
            streams = get(),
            streamBaseUrl = "http://127.0.0.1:$SERVER_PORT",
        ).also(onCreateCloseable)
    }
    single<NzbCore> {
        val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        onCreateCloseable(Closeable { backgroundScope.cancel() })
        ServerCore(
            catalog = get(),
            progress = get(),
            myList = get(),
            playback = get(),
            sources = get(),
            seriesReleaseGroups = get(),
            streams = get(),
            mediaProbe = get(),
            access = access,
            prewarmNextEpisode = settings.prewarmNextEpisode,
            backgroundScope = backgroundScope,
        )
    }
}

fun Application.module(
    dependencies: Module,
    settings: Settings,
    access: Access,
    restart: () -> Unit = ::restartSoon,
    frontend: Route.(NzbCore) -> Unit = {},
) {
    install(Koin) { modules(dependencies) }
    install(ContentNegotiation) { json() }
    install(WebSockets)
    knownHostsOnly(settings.hostNames)
    reportFailures()
    routing {
        // "unconfigured" while a required setting is missing, for a frontend to point the viewer at the settings page.
        get(ROUTE_HEALTH) { call.respondText(if (settings.missing.isEmpty()) HEALTH_OK else HEALTH_UNCONFIGURED) }
        // First run: until a password is set, the settings page asks only for one and the logs wait for it.
        if (!access.isPasswordSet) {
            passwordSetupRoutes(
                environmentFile = settings.environmentFile,
                restart = restart,
            )
        }
        if (access.isPasswordSet) signInRoutes(access)
        passwordRequired(access) {
            if (access.isPasswordSet) {
                settingsRoutes(
                    settings = settings,
                    restart = restart,
                )
                settingsTestRoutes(settings = settings)
            }
            getKoin().getOrNull<LogBuffer>()?.let { logRoutes(it) }
        }
        getKoin()
            .getOrNull<UsenetClient>()
            ?.let { client ->
                streamRoutes(registry = getKoin().get(), client = client)
                if (settings.usenetBlocks.isNotEmpty()) {
                    launch {
                        reportBlockUsage(
                            client = client,
                            blocks = settings.usenetBlocks,
                        )
                    }
                }
            }
        if (settings.missing.isEmpty()) {
            getKoin().getOrNull<PlayabilityCheck>()?.let { check -> launch { check.run() } }
        }
        // None without the server's services, as in tests.
        getKoin().getOrNull<NzbCore>()?.let { core -> frontend(core) }
        // The settings page is the server's only page of its own, so the bare address opens it.
        get(ROUTE_ROOT) { call.respondRedirect(ROUTE_SETTINGS) }
    }
}
