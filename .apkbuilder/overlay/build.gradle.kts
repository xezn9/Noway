plugins {
    // AGP 9 فيه Kotlin مدمج، فما نحتاج org.jetbrains.kotlin.android
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
