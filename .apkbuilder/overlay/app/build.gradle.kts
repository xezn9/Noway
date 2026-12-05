plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.xezn.imageresizer"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.xezn.imageresizer"
        minSdk = 29
        targetSdk = 36
        // كل بناء ياخذ versionCode أعلى من اللي قبله (دقائق منذ 1970)، فالتحديث ينزل فوق القديم دايماً
        versionCode = (System.currentTimeMillis() / 60000L).toInt()
        versionName = "1.0.${System.getenv("GITHUB_RUN_NUMBER") ?: "dev"}"
    }

    // توقيع ثابت: نفس الملف imageresizer-release.jks لكل بناء (debug و release)،
    // فكل APK جديد ينزل "تحديث" فوق النسخة المثبتة بدون ما تحذف التطبيق.
    signingConfigs {
        create("fixed") {
            storeFile = file("imageresizer-release.jks")
            storePassword = "xezn-imageresizer-2026"
            keyAlias = "imageresizer"
            keyPassword = "xezn-imageresizer-2026"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.documentfile:documentfile:1.1.0")

    // Liquid Glass الحقيقية (نفس نسخة الـ catalog)
    implementation("io.github.kyant0:backdrop:2.0.1")
    implementation("io.github.kyant0:shapes:1.2.1")
}
