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
    }
}
rootProject.name = "ImageResizer"
include(":app")

listOf("glasmio-core", "glasmio-glass", "glasmio-icons", "glasmio-ui").forEach {
    include(":$it")
    project(":$it").projectDir = file("glasmio/$it")
}
