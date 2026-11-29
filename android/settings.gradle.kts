pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // piper-phonemize (fonemas de espeak-ng para las voces Piper) solo se publica en JitPack.
        maven {
            url = uri("https://jitpack.io")
            content { includeGroupByRegex("com\\.github\\.csukuangfj.*") }
        }
    }
}
rootProject.name = "LectorVoz"
include(":app")
