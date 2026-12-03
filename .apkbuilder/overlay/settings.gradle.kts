pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // NewPipeExtractor (used to resolve YouTube stream URLs) is published on JitPack
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "Revive"
include(":app")
include(":innertube")
