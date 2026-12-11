import com.android.build.api.dsl.LibraryExtension

plugins {
    // AGP 9 فيه Kotlin مدمج، فما نحتاج org.jetbrains.kotlin.android
    id("com.android.application") version "9.4.1" apply false
    id("com.android.library") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

// إعدادات مشتركة لوحدات مكتبة Glasmio
subprojects {
    plugins.withId("com.android.library") {
        configure<LibraryExtension> {
            compileSdk { version = release(37) { minorApiLevel = 1 } }
            defaultConfig { minSdk = 31 }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_21
                targetCompatibility = JavaVersion.VERSION_21
            }
            buildFeatures { compose = true }
            lint { abortOnError = false; checkReleaseBuilds = false }
        }
    }
}
