package com.music.noidea.crash

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Writes a plain-text report for every error to the public Downloads folder.
 *
 * Each report contains: device, time, file, line, method and the cause of the error.
 *
 *  - [logFatal]  : called by [CrashHandler] when the app is about to crash.
 *  - [logError]  : called for handled errors where the app keeps running
 *                  (e.g. a song stops playing because ExoPlayer reported an error).
 *
 * This class must never throw: a failure while logging must not hide the original error.
 */
object CrashLogger {

    private const val APP_PACKAGE_PREFIX = "com.music.noidea"
    private const val FILE_PREFIX = "Noidea_crash_"
    private const val FALLBACK_DIR = "crash_logs"

    /** The same error repeated within this window is written only once. */
    private const val DEDUPE_WINDOW_MS = 5_000L

    /** Safety cap so a failure loop can't fill the Downloads folder. */
    private const val MAX_HANDLED_REPORTS_PER_RUN = 30

    private const val MAX_CAUSE_DEPTH = 20

    @Volatile
    private var appContext: Context? = null

    private val lock = Any()
    private val recentErrors = HashMap<String, Long>()
    private var handledReportCount = 0

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "CrashLogger").apply { isDaemon = true }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * App is crashing. Runs synchronously (the process is about to die) and returns the
     * report text so the caller can show it.
     */
    fun logFatal(thread: Thread, throwable: Throwable): String {
        val report = try {
            buildReport(
                kind = "FATAL CRASH - the app crashed",
                threadName = thread.name,
                context = null,
                throwable = throwable
            )
        } catch (t: Throwable) {
            "FATAL CRASH\n" + throwable.stackTraceToString()
        }
        try {
            appContext?.let { saveReport(it, report) }
        } catch (_: Throwable) {
            // never throw from the crash path
        }
        return report
    }

    /**
     * Handled error: the app is still running, but something went wrong
     * (e.g. playback stopped). Written on a background thread.
     */
    fun logError(tag: String, message: String, throwable: Throwable) {
        try {
            val ctx = appContext ?: return
            if (!shouldWrite(throwable)) return
            val threadName = Thread.currentThread().name
            executor.execute {
                try {
                    val report = buildReport(
                        kind = "HANDLED ERROR - the app kept running",
                        threadName = threadName,
                        context = "[$tag] $message",
                        throwable = throwable
                    )
                    saveReport(ctx, report)
                } catch (_: Throwable) {
                    // ignore
                }
            }
        } catch (_: Throwable) {
            // ignore
        }
    }

    /**
     * Saves already-built text to Downloads (used by the "save" button on the crash screen).
     * Returns a human readable location, or null if it could not be saved anywhere.
     */
    fun saveText(context: Context, text: String): String? =
        try {
            saveReport(context.applicationContext, text)
        } catch (_: Throwable) {
            null
        }

    // ---------------------------------------------------------------------------------
    // Throttling
    // ---------------------------------------------------------------------------------

    private fun shouldWrite(throwable: Throwable): Boolean = synchronized(lock) {
        if (handledReportCount >= MAX_HANDLED_REPORTS_PER_RUN) return false

        val location = findLocation(throwable)
        val key = "${rootCause(throwable).javaClass.name}|${rootCause(throwable).message}|" +
            "${location?.className}.${location?.methodName}:${location?.lineNumber}"
        val now = System.currentTimeMillis()
        val last = recentErrors[key]
        if (last != null && now - last < DEDUPE_WINDOW_MS) return false

        recentErrors[key] = now
        if (recentErrors.size > 100) {
            recentErrors.entries.removeAll { now - it.value > DEDUPE_WINDOW_MS }
        }
        handledReportCount++
        true
    }

    // ---------------------------------------------------------------------------------
    // Report text
    // ---------------------------------------------------------------------------------

    private fun buildReport(
        kind: String,
        threadName: String,
        context: String?,
        throwable: Throwable
    ): String {
        val root = rootCause(throwable)
        val location = findLocation(throwable)
        val now = Date()
        val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS (zzz, Z)", Locale.US)

        val sb = StringBuilder()
        sb.appendLine("================ Noidea Error Log ================")
        sb.appendLine("Type    : $kind")
        sb.appendLine("Time    : ${timeFormat.format(now)}")
        sb.appendLine("Thread  : $threadName")
        sb.appendLine()

        sb.appendLine("---------------- Device ----------------")
        sb.appendLine("Device  : ${Build.MANUFACTURER} ${Build.MODEL} (brand=${Build.BRAND}, device=${Build.DEVICE}, product=${Build.PRODUCT})")
        sb.appendLine("Android : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("ABI     : ${Build.SUPPORTED_ABIS.joinToString()}")
        val rt = Runtime.getRuntime()
        val mb = 1024L * 1024L
        sb.appendLine(
            "Memory  : used ${(rt.totalMemory() - rt.freeMemory()) / mb} MB / max ${rt.maxMemory() / mb} MB"
        )
        appVersion()?.let { sb.appendLine("App     : ${appContext?.packageName} $it") }
        sb.appendLine()

        sb.appendLine("---------------- Where ----------------")
        if (location != null) {
            sb.appendLine("File    : ${location.fileName ?: "unknown"}")
            sb.appendLine("Line    : ${if (location.lineNumber >= 0) location.lineNumber else "unknown"}")
            sb.appendLine("Method  : ${location.className}.${location.methodName}")
        } else {
            sb.appendLine("File    : unknown (no stack trace)")
            sb.appendLine("Line    : unknown")
        }
        sb.appendLine()

        sb.appendLine("---------------- Cause ----------------")
        if (context != null) sb.appendLine("Context : $context")
        sb.appendLine("Error   : ${throwable.javaClass.name}: ${throwable.message}")
        if (root !== throwable) {
            sb.appendLine("Root    : ${root.javaClass.name}: ${root.message}")
        }
        sb.appendLine()

        sb.appendLine("---------------- Full stack trace ----------------")
        sb.appendLine(throwable.stackTraceToString())
        sb.appendLine("================ End of log ================")
        return sb.toString()
    }

    private fun appVersion(): String? = try {
        val ctx = appContext ?: return null
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        "v${info.versionName} (code $code)"
    } catch (_: Throwable) {
        null
    }

    /** The deepest cause in the chain (guarded against cyclic chains). */
    private fun rootCause(throwable: Throwable): Throwable {
        var current = throwable
        val seen = IdentityHashMap<Throwable, Boolean>()
        seen[current] = true
        var depth = 0
        while (depth++ < MAX_CAUSE_DEPTH) {
            val next = current.cause ?: break
            if (seen.put(next, true) != null) break
            current = next
        }
        return current
    }

    /**
     * Where in OUR code the error happened: the first frame of the root cause that belongs to
     * this app. If our code isn't involved, falls back to the first frame of the root cause.
     */
    private fun findLocation(throwable: Throwable): StackTraceElement? {
        val chain = ArrayList<Throwable>()
        val seen = IdentityHashMap<Throwable, Boolean>()
        var current: Throwable? = throwable
        while (current != null && chain.size < MAX_CAUSE_DEPTH && seen.put(current, true) == null) {
            chain.add(current)
            current = current.cause
        }
        // Deepest cause first, because that is where the problem really started.
        for (t in chain.asReversed()) {
            t.stackTrace.firstOrNull { it.className.startsWith(APP_PACKAGE_PREFIX) }?.let { return it }
        }
        return chain.lastOrNull()?.stackTrace?.firstOrNull()
    }

    // ---------------------------------------------------------------------------------
    // Saving
    // ---------------------------------------------------------------------------------

    private fun saveReport(context: Context, report: String): String? {
        val fileName = FILE_PREFIX +
            SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".txt"
        val bytes = report.toByteArray(Charsets.UTF_8)

        saveToDownloads(context, fileName, bytes)?.let { return it }

        // Downloads not writable (e.g. Android 7-9 without storage permission):
        // keep the report in app storage so it is never lost.
        return saveToAppStorage(context, fileName, bytes)
    }

    private fun saveToDownloads(context: Context, fileName: String, bytes: ByteArray): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Android 10+: no permission needed when writing through MediaStore.
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                val out = resolver.openOutputStream(uri)
                if (out == null) {
                    resolver.delete(uri, null, null)
                    return null
                }
                out.use { it.write(bytes) }
                "${Environment.DIRECTORY_DOWNLOADS}/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists() && !dir.mkdirs()) return null
                val file = File(dir, fileName)
                file.writeBytes(bytes)
                file.absolutePath
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun saveToAppStorage(context: Context, fileName: String, bytes: ByteArray): String? {
        val bases = listOfNotNull(context.getExternalFilesDir(null), context.filesDir)
        for (base in bases) {
            try {
                val dir = File(base, FALLBACK_DIR)
                if (!dir.exists() && !dir.mkdirs()) continue
                val file = File(dir, fileName)
                file.writeBytes(bytes)
                return file.absolutePath
            } catch (_: Throwable) {
                // try next location
            }
        }
        return null
    }
}
