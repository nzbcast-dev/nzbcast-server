plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

// nzbcast:api, so a frontend can take it from a checkout of this one in a composite build.
group = "nzbcast"

// What a frontend compiles against: the models (common code) and NzbCore, what the server does for a frontend.
kotlin {
    jvmToolchain(17)
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(libs.serialization.json)
        }
        jvmMain.dependencies {
            api(libs.ktor.server.core)
        }
    }
}
