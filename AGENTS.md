# NzbCast

A self-hosted living-room streamer. This repo is the server, as a library: it finds and streams Usenet releases.
It knows nothing of any frontend. A frontend is its own app that depends on the server (`nzbcast:server`) and runs it
with `runNzbcast`, adding its own routes, which reach the server through `NzbCore`. Jellyfin's API, for
Jellyfin apps, is the first, in the nzbcast-jellyfin repo, which is also what gets installed. It is checked out beside
this one and takes the server from this checkout.

## Modules

| Module | What it is | Entry point |
|---|---|---|
| `api` | The contract for frontends: models (`nzbcast.shared`) and `NzbCore` (`nzbcast.api`) | none |
| `server` | Ktor CIO server on port 8700, Koin DI, Exposed + SQLite, as a library | `runNzbcast(frontend)` |

Streaming lives in `usenet-kotlin`, its own repo, from Maven Central. A checkout of it beside this repo replaces the
published version (`settings.gradle.kts` includes it as a composite build when present).

Kotlin 2.5, JVM toolchain 17. Versions live in `gradle/libs.versions.toml`.

### server (`server/src/main/kotlin/nzbcast/server`)

- `Main.kt`: `runNzbcast(frontend)`, which a frontend's `main` calls, plus the Koin module and routing. `/health`
  returns `unconfigured` when required settings are missing. `/` opens the settings page. The frontend's routes get
  a `ServerCore`, which implements `NzbCore` over the services below.
- `Settings.kt`: all configuration, read once at startup from `~/.config/nzbcast/server.env` and environment
  variables, which win. The server reads the file itself, not systemd, so values are taken as written. Missing
  values do not stop the server; `settings/` serves a web form that writes that file.
- `Access.kt`, `PasswordRequired.kt`, `KnownHosts.kt`: who gets in. A password is required: until one is set, the
  settings page asks only for it and everything else refuses. Browsers then sign in on `/signin` and keep the token
  in a cookie; curl can use HTTP Basic. App tokens are signed with `secret.key` in the data dir, wrong guesses wait
  a second each, and requests naming an unknown host (`NZBCAST_HOSTNAMES` adds more) are refused.
- `catalog/`: TMDB (metadata, recommendations, genres, discover) and optional OMDb (Rotten Tomatoes) lookups.
  `TrendingTitles` is TMDB's worldwide trending list cut to what the chosen `TrendingSource`s (major streaming
  services, and movies to rent or buy) offer in the `Region` setting. Anime is a list of its own (`TrendingList`), apart from other shows, from four fixed
  services. `PlayabilityCheck` (in `playback/`) opens a release
  of each once a day (weekly for those that play), and those that do not play are left out.
- `sources/`: Newznab search across every configured indexer, merged into one list, release parsing and ranking,
  per-series release group clamping, max video quality, and language preferences.
- `playback/`: `PlaybackService` picks a release and streams it straight from Usenet. It races several releases at
  once and lets a better-ranked one catch up. A release packed so it cannot stream counts as dead. `MediaProbe` reads
  a stream's tracks with ffprobe.
- Streaming lives in the `usenet-kotlin` library (`io.github.carterhudson.usenet`). `usenet-core`: NZB parsing,
  yEnc, the NNTP connection pool and RAR volume reading behind `UsenetClient.open(nzb)` and `bytes(file, range)`.
  `usenet-ktor`: `StreamRegistry` and `streamRoutes`, which serve `/stream/{id}` with HTTP ranges. Change and test it
  in that repo.
- `library/`: SQLite stores for watch progress, My List, per-series release groups, and expiring failed/unavailable
  marks (`~/.local/share/nzbcast/library.db`).
- `logs/`, `settings/`: the server's own pages, `/logs` (live HTML viewer for browsers, JSON for API) and `/settings`.

### api (`api/src`)

- `commonMain`: the models (`nzbcast.shared`) and `Outcome`.
- `jvmMain`: `NzbCore` (what the server does for a frontend: trending, search, details, episodes, progress,
  My List, play, probe, stream paths) and `ProbedMedia`. The server installs JSON content negotiation and WebSockets
  for the whole app, so a frontend must not install them again.

## Commands

```bash
./gradlew :server:test                  # server tests (sources, catalog, library)
```

## Gotchas

- Secrets (`TMDB_READ_TOKEN`, indexer and Usenet credentials) live only in `server.env` where the server runs.
  Never commit them.

## Conventions

- Commit messages are one plain sentence describing the user-visible effect ("Skip releases tagged FR when another
  language is wanted"). One topic per commit.
- One top-level type per file.
- No magic strings: encode fixed protocol values, route paths, field/attribute names, CSS classes, DOM IDs, and
  configuration keys as constants or enums.
- Never allude to piracy in code, comments, docs, or tests, and avoid proper titles of copyrighted works or real
  release group names (use generic placeholders like `Sample Show`, `Sample Movie`, `GroupA`).
