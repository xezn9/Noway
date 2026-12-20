plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.xezn.imageresizer"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.xezn.imageresizer"
        minSdk = 31
        targetSdk = 36
        // كل بناء ياخذ versionCode أعلى من اللي قبله (دقائق منذ 1970)، فالتحديث ينزل فوق القديم دايماً
        versionCode = (System.currentTimeMillis() / 60000L).toInt()
        versionName = "1.0.${System.getenv("GITHUB_RUN_NUMBER") ?: "dev"}"

        // مكتبة ONNX Runtime ثقيلة لكل معمارية: نحذف x86 (32-بت) اللي ما يشتغل عليها تطبيق بـ minSdk 31 فعلياً
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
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
            proguardFiles("proguard-rules.pro")
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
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
    // إزالة الخلفية على الجهاز (ML Kit Subject Segmentation)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    // أنظمة التحقق: رأي ثاني للأشخاص (Selfie) + كشف الوجه للتحقق من الشعر
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    implementation("com.google.android.gms:play-services-mlkit-face-detection:17.1.0")
    // محرك ISNet عالي الدقة (النموذج ينزّل من داخل التطبيق عند الطلب)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")

    implementation("io.github.kyant0:backdrop:2.0.1")
    implementation("io.github.kyant0:shapes:1.2.1")

    // Glasmio: الشريط السفلي ومكتبة الأيقونات (SF Symbols). المصدر في مجلد glasmio/ ويتبني معه
    implementation("io.github.neoruaa.glasmio:glasmio-ui:0.1.6")
}
