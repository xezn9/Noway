package com.xezn.imageresizer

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

/*
 * مسجّل الكراش: أي كراش أو خطأ غير متوقع ينكتب بملف txt داخل مجلد Download بالجهاز:
 *   ImageResizer-crash-<التاريخ>-<الوقت>.txt   (كراش أوقف التطبيق)
 *   ImageResizer-error-<التاريخ>-<الوقت>.txt   (خطأ انمسك وما كرّش التطبيق)
 *
 * الملف فيه: سبب الكراش (نوع الخطأ والرسالة)، واسم الملف والسطر والدالة اللي صار فيها الخطأ،
 * ومسار الاستدعاء داخل كود التطبيق، والـ stack trace الكامل. ومعلومات الإصدار والجهاز.
 *
 * يتركّب من ImageResizerApp.attachBaseContext، يعني قبل ما يشتغل أي ContentProvider أو مكتبة،
 * فيمسك حتى الكراش اللي يصير ببداية تشغيل التطبيق.
 */
object CrashLogger {
    private const val PREFS = "crash_logger"
    private const val KEY_LAST = "last_report"
    private const val APP_PACKAGE = "com.xezn.imageresizer"

    @Volatile
    private var handling = false

    fun install(context: Context) {
        val ctx = context.applicationContext ?: context
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            if (!handling) {
                handling = true
                try {
                    write(ctx, thread, error, fatal = true, where = null)
                } catch (_: Throwable) {
                }
            }
            // نخلي النظام يكمل (يسكّر التطبيق ويطلع رسالة "توقف التطبيق") مثل العادة
            previous?.uncaughtException(thread, error)
        }
    }

    /** خطأ انمسك بكود التطبيق (ما كرّش) لكن نبي نعرف سببه ومكانه */
    fun log(context: Context, where: String, error: Throwable) {
        try {
            write(context.applicationContext ?: context, Thread.currentThread(), error, fatal = false, where = where)
        } catch (_: Throwable) {
        }
    }

    /** اسم آخر تقرير انكتب (مرة وحدة): يستخدمه التطبيق ليعلم المستخدم عند فتحه بعد كراش */
    fun takePendingNotice(context: Context): String? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = p.getString(KEY_LAST, null) ?: return null
        p.edit().remove(KEY_LAST).apply()
        return name
    }

    /* ------------------------------------------------------------------ */

    private fun write(ctx: Context, thread: Thread?, error: Throwable, fatal: Boolean, where: String?) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val name = "ImageResizer-${if (fatal) "crash" else "error"}-$stamp.txt"
        val text = buildReport(ctx, thread, error, fatal, where)
        save(ctx, name, text)
        // commit (مو apply) لأن العملية ممكن تنتهي بعد ثواني
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST, name).commit()
    }

    private fun buildReport(ctx: Context, thread: Thread?, error: Throwable, fatal: Boolean, where: String?): String {
        val sb = StringBuilder()
        val pi = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()

        sb.appendLine("===== ${if (fatal) "تقرير كراش" else "تقرير خطأ"} - Image Resizer =====")
        sb.appendLine("الوقت: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        sb.appendLine("إصدار التطبيق: ${pi?.versionName ?: "?"} (versionCode ${pi?.longVersionCode ?: "?"})")
        sb.appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("أندرويد: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        if (thread != null) sb.appendLine("الثريد: ${thread.name}")
        if (where != null) sb.appendLine("السياق: $where")

        // سلسلة الأسباب: الخطأ الظاهر ثم اللي سببه... والأخير هو السبب الجذري
        val chain = generateSequence(error) { it.cause }.take(12).toList()
        val root = chain.last()

        sb.appendLine()
        sb.appendLine("----- سبب الكراش -----")
        sb.appendLine("النوع: ${error.javaClass.name}")
        sb.appendLine("الرسالة: ${error.message ?: "(بدون رسالة)"}")
        if (root !== error) {
            sb.appendLine("السبب الجذري: ${root.javaClass.name}")
            sb.appendLine("رسالة السبب الجذري: ${root.message ?: "(بدون رسالة)"}")
        }

        sb.appendLine()
        sb.appendLine("----- مكان الكراش -----")
        val top = root.stackTrace.firstOrNull()
        sb.appendLine("أول مكان رمى الخطأ: " + (top?.let { frame(it) } ?: "غير معروف"))

        // أول مكان من كود التطبيق نفسه (مو من المكتبات)، نبحث بالسبب الجذري أول ثم بباقي السلسلة
        val appFrame = (listOf(root) + chain.reversed())
            .firstNotNullOfOrNull { t -> t.stackTrace.firstOrNull { it.className.startsWith(APP_PACKAGE) } }
        if (appFrame != null) {
            sb.appendLine("الملف: ${appFrame.fileName ?: "?"}")
            sb.appendLine("السطر: ${if (appFrame.lineNumber >= 0) appFrame.lineNumber else "?"}")
            sb.appendLine("الدالة: ${appFrame.className}.${appFrame.methodName}")
        } else {
            sb.appendLine("ما لقيت سطر من كود التطبيق بالـ stack (الخطأ كله داخل مكتبات أو النظام)")
        }

        val appFrames = root.stackTrace.filter { it.className.startsWith(APP_PACKAGE) }.take(15)
        if (appFrames.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("----- مسار الاستدعاء داخل كود التطبيق -----")
            appFrames.forEach { sb.appendLine("  " + frame(it)) }
        }

        sb.appendLine()
        sb.appendLine("----- Stack trace الكامل -----")
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        sb.append(sw.toString())
        return sb.toString()
    }

    private fun frame(e: StackTraceElement): String =
        "${e.fileName ?: "?"}:${if (e.lineNumber >= 0) e.lineNumber else "?"}  ->  ${e.className}.${e.methodName}"

    /** يحفظ التقرير بمجلد Download (MediaStore ما يحتاج إذن)، وإذا فشل نجرب طرق ثانية */
    private fun save(ctx: Context, name: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)

        // 1) MediaStore: يكتب بمجلد Download الحقيقي بدون أي إذن
        val ok = runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("insert returned null")
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("no stream")
        }.isSuccess
        if (ok) return

        // 2) كتابة مباشرة بمجلد Download (تنفع إذا التطبيق عنده إذن إدارة الملفات)
        val direct = runCatching {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            dir.mkdirs()
            File(dir, name).writeBytes(bytes)
        }.isSuccess
        if (direct) return

        // 3) آخر حل: مجلد التطبيق (Android/data/<الحزمة>/files/crash)
        runCatching {
            val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "crash")
            dir.mkdirs()
            File(dir, name).writeBytes(bytes)
        }
    }
}
