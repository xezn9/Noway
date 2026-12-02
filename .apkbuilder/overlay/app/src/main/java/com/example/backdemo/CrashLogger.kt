package com.example.backdemo

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * يلتقط أي كراش غير ممسوك، ويكتب ملف txt فيه السبب وتفاصيل الجهاز والـ stack trace،
 * ويحفظه بمجلد التنزيلات (Download). إذا فشل الحفظ (مثلاً ما انمنح إذن التخزين على أندرويد 9 وأقل)
 * تنحفظ نسخة داخلية وتنعاد المحاولة عند فتح التطبيق مرة ثانية.
 */
object CrashLogger {
    private const val PENDING_PREFIX = "pending_crash_"

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
                val report = buildReport(app, thread, error)
                // نسخة داخلية مضمونة أول شي
                val pending = File(app.filesDir, "$PENDING_PREFIX$stamp.txt")
                runCatching { pending.writeText(report) }
                if (saveToDownloads(app, "crash_$stamp.txt", report)) pending.delete()
            } catch (_: Throwable) {
                // لا نخلي المسجّل نفسه يسبب كراش
            }
            previous?.uncaughtException(thread, error)
        }
        retryPending(app)
    }

    private fun retryPending(ctx: Context) {
        ctx.filesDir.listFiles { f -> f.name.startsWith(PENDING_PREFIX) }?.forEach { f ->
            val name = "crash_" + f.name.removePrefix(PENDING_PREFIX)
            if (saveToDownloads(ctx, name, f.readText())) f.delete()
        }
    }

    private fun saveToDownloads(ctx: Context, name: String, text: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                val out = ctx.contentResolver.openOutputStream(uri) ?: return false
                out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                true
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                File(dir, name).writeText(text, Charsets.UTF_8)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun buildReport(ctx: Context, thread: Thread, error: Throwable): String {
        val chain = generateSequence(error) { it.cause }.toList()
        val root = chain.last()
        val appFrame = chain.asReversed()
            .flatMap { it.stackTrace.asList() }
            .firstOrNull { it.className.startsWith("com.example") }
        val versionName = runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        }.getOrNull()

        val sb = StringBuilder()
        sb.appendLine("===== تقرير كراش =====")
        sb.appendLine("الوقت: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        sb.appendLine("التطبيق: ${ctx.packageName} (v$versionName)")
        sb.appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} | أندرويد ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("الـ Thread: ${thread.name}")
        sb.appendLine()
        sb.appendLine("----- السبب المحتمل -----")
        sb.appendLine("نوع الخطأ الأصلي: ${root.javaClass.name}")
        sb.appendLine("الرسالة: ${root.message ?: "(بدون رسالة)"}")
        sb.appendLine("التفسير: " + explain(root))
        sb.appendLine(
            "أول سطر من كودك: " +
                (appFrame?.let { "${it.className}.${it.methodName} (${it.fileName}:${it.lineNumber})" }
                    ?: "ما لقيت سطر من com.example؛ الكراش داخل مكتبات النظام/Compose، شوف أول 5 أسطر تحت"),
        )
        sb.appendLine("أعلى 5 أسطر من الـ stack للخطأ الأصلي:")
        root.stackTrace.take(5).forEach { sb.appendLine("    at $it") }
        sb.appendLine()
        sb.appendLine("----- الـ Stack Trace الكامل -----")
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        sb.append(sw.toString())
        return sb.toString()
    }

    private fun explain(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            t is OutOfMemoryError -> "نفدت الذاكرة. غالباً صور/blur كبيرة أو تسريب ذاكرة."
            t is NullPointerException -> "استخدام قيمة null. شوف السطر المذكور فوق."
            t is ArithmeticException -> "عملية حسابية غير صالحة (مثل القسمة على صفر)."
            t is IllegalArgumentException && (msg.contains("NaN", true) || msg.contains("Infinity", true)) ->
                "قيمة NaN أو لانهائية دخلت للرسم/القياس (غالباً من معادلة animation)."
            t is IllegalArgumentException -> "قيمة غير مقبولة مررت لدالة (مثل Constraints أو حجم سالب)."
            t is IllegalStateException && msg.contains("Compose", true) -> "حالة Compose غير صحيحة (تعديل state بوقت غير مسموح أو composable بمكان غلط)."
            t is IllegalStateException -> "حالة غير صحيحة وقت التنفيذ."
            t is ClassCastException -> "تحويل نوع غير صحيح."
            t is IndexOutOfBoundsException -> "الوصول لعنصر برا حدود القائمة/المصفوفة."
            t is SecurityException -> "ناقص إذن (permission) بالـ Manifest أو ما انمنح."
            t is NoSuchMethodError || t is NoClassDefFoundError || t is ClassNotFoundException ->
                "عدم توافق إصدارات المكتبات (Compose BOM / Kotlin / AGP). نظّف المشروع وتأكد من الإصدارات."
            t is UnsatisfiedLinkError -> "مكتبة native ناقصة أو ما تدعم هذا المعالج."
            t is StackOverflowError -> "استدعاء متكرر لا نهائي (recursion)."
            else -> "نوع خطأ غير مصنّف. اقرأ الرسالة وأول سطر من كودك."
        }
    }
}
