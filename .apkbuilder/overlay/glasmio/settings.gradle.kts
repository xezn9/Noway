pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Glasmio"
include(":glasmio-core", ":glasmio-glass", ":glasmio-icons", ":glasmio-ui", ":glasmio-scaffold", ":glasmio-preference")
// include(":app")  // أضف تطبيقك هنا
