import java.net.URL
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
        // رقم الإصدار اللي يقارنه التحديث التلقائي مع حقل version بمستند Firestore (updates/imageresizer).
        // أرفعه بكل تحديث جديد، وبعد ما تنشر الـ APK تكتب نفس الرقم بحقل version
        versionName = "1.1.1"

        // مكتبة ONNX Runtime كبيرة، فنبني لمعمارية هواتف 64-bit فقط
        ndk { abiFilters += "arm64-v8a" }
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
            // لو البناء ينضغط بـ R8 (التطبيق عندك كان مضغوط) تنطبق قواعد الحماية حتى بنسخة debug
            proguardFiles("proguard-rules.pro")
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

    // تشغيل نموذجي PP-Matting و MODNet (ملفات ONNX تنزل عند أول استخدام)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")

    // التعرف على الأشياء بشاشة التحرير
    implementation("com.google.mediapipe:tasks-vision:1.3.0")
    implementation("com.google.mlkit:image-labeling:17.0.9")

    implementation("io.github.kyant0:backdrop:2.0.1")
    implementation("io.github.kyant0:shapes:1.2.1")

    // Glasmio: الشريط السفلي ومكتبة الأيقونات (SF Symbols). المصدر في مجلد glasmio/ ويتبني معه
    implementation("io.github.neoruaa.glasmio:glasmio-ui:0.1.6")
}

// ينزّل موديل التعرف إلى assets قبل البناء (مرة وحدة)
tasks.register("fetchMagicTouch") {
    val dest = layout.projectDirectory.file("src/main/assets/interactive_segmentation.task").asFile
    val link = "https://storage.googleapis.com/mediapipe-models/interactive_segmenter_v2/magic_touch/int8/latest/interactive_segmentation.task"
    doLast {
        if (dest.exists()) return@doLast
        dest.parentFile.mkdirs()
        val part = File(dest.path + ".part")
        URL(link).openStream().use { i -> part.outputStream().use { i.copyTo(it) } }
        check(part.renameTo(dest)) { "rename failed" }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn("fetchMagicTouch") }
