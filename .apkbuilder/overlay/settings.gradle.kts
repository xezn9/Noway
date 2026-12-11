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

// مكتبة Glasmio (الشريط السفلي + الأيقونات) كبناء مدمج، تتبدل تلقائياً بالـ dependency اللي في app
includeBuild("glasmio")
