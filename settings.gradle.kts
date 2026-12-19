rootProject.name = "nzbcast"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

include(":api", ":server")

// The streaming library comes from Maven Central at its version in libs.versions.toml. A checkout beside this repo
// (../usenet-kotlin) replaces the published version, so library changes can be tried here before release. The
// release workflow clones it beside this repo, at its version's tag.
listOf("usenet-kotlin")
    .map { file("../$it") }
    .filter { it.resolve("settings.gradle.kts").exists() }
    .forEach { includeBuild(it) }
