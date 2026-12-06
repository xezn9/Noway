package com.xezn.imageresizer

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.ZipFile

/*
 * إطارات حركة العربة (238 صورة webp) ما عادت داخل التطبيق، تنزل مرة وحدة من GitHub أول ما يفتح التطبيق:
 *  - التنزيل ملف zip واحد (~4 ميجا) يُكتب على ملف مؤقت، وإذا انقطع الاتصال يكمل من نفس البايت (Range)
 *  - بعد اكتمال التنزيل تنفك الصور داخل مجلد خاص بالتطبيق (noBackupFilesDir/kv) وتنكتب علامة "ok" بالآخر
 *  - المرة الجاية ما يحتاج تنزيل: علامة "ok" موجودة فيصير ready فوراً
 *  - الواجهة (KvContact) تعرض "جاري تحميل الصفحة" طول ما ready = false
 */
object KvFrames {
    const val ZIP_URL = "https://github.com/xezn9/Noway/releases/download/Photo/ThisPhotoNoIdeaImageSizer.zip"
    const val COUNT = 238

    /** الصور جاهزة ومفكوكة */
    var ready by mutableStateOf(false)
        private set

    /** التنزيل خلص وجاري فك الصور */
    var extracting by mutableStateOf(false)
        private set

    /** انقطع الاتصال أو صار خطأ، وينتظر ثواني ويرجع يكمل لحاله */
    var offline by mutableStateOf(false)
        private set

    var downloaded by mutableLongStateOf(0L)
        private set
    var total by mutableLongStateOf(0L)
        private set

    val progress: Float
        get() = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val lock = Any()
    private val NAME = Regex("""f\d{3}\.webp""")

    private fun dir(ctx: Context) = File(ctx.noBackupFilesDir, "kv")

    fun frameFile(ctx: Context, n: Int): File = File(dir(ctx), String.format(Locale.US, "f%03d.webp", n))

    /** يبدأ التنزيل إذا ما كانت الصور موجودة (آمن تناديه أكثر من مرة) */
    fun start(ctx: Context) {
        if (ready) return
        val app = ctx.applicationContext
        synchronized(lock) {
            if (ready) return
            if (File(dir(app), "ok").exists()) {
                ready = true
                return
            }
            if (job?.isActive == true) return
            job = scope.launch { runDownload(app) }
        }
    }

    /** زر إعادة المحاولة: يوقظ الانتظار فوراً (أو يبدأ التنزيل إذا كان واقف) */
    fun retry(ctx: Context) {
        start(ctx)
        wake.trySend(Unit)
    }

    private suspend fun runDownload(ctx: Context) {
        val tmpDir = File(ctx.noBackupFilesDir, "kv_dl").apply { mkdirs() }
        val part = File(tmpDir, "frames.zip.part")
        var fails = 0
        while (true) {
            try {
                download(part)
                extracting = true
                try {
                    extract(ctx, part)
                } catch (t: Throwable) {
                    part.delete()      // ملف تالف: نبدأ التنزيل من الصفر
                    throw t
                }
                part.delete()
                extracting = false
                offline = false
                ready = true
                return
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                extracting = false
                offline = true
                fails++
                // ينتظر شوية (أو لين تضغط إعادة المحاولة) وبعدها يكمل من وين وصل
                withTimeoutOrNull(minOf(1500L * fails, 8000L)) { wake.receive() }
            }
        }
    }

    /** ينزل الملف كله، ويكمل من حجم الملف المؤقت إذا كان فيه جزء منزّل من قبل */
    private fun download(part: File) {
        var have = if (part.exists()) part.length() else 0L
        downloaded = have

        // نتبع التحويلات (github -> release-assets) بنفسنا حتى يوصل هيدر Range سليم
        var url = ZIP_URL
        var code = 0
        var conn: HttpURLConnection? = null
        var hops = 0
        while (true) {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept-Encoding", "identity")
                if (have > 0L) setRequestProperty("Range", "bytes=$have-")
            }
            code = c.responseCode
            if (code in 301..308 && code != 304) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc == null || ++hops > 6) throw IOException("redirect")
                url = URL(URL(url), loc).toString()
                continue
            }
            conn = c
            break
        }

        val c = conn!!
        try {
            when (code) {
                // عندنا الملف كامل من قبل: نخلي الفك يتأكد منه
                416 -> {
                    total = have
                    downloaded = have
                    return
                }
                206 -> {
                    val range = c.getHeaderField("Content-Range")
                    val tot = range?.substringAfterLast('/')?.trim()?.toLongOrNull()
                    total = tot ?: (have + c.contentLengthLong)
                }
                200 -> {
                    have = 0L          // السيرفر تجاهل Range: نبدأ من الصفر
                    total = c.contentLengthLong.coerceAtLeast(0L)
                }
                else -> throw IOException("HTTP $code")
            }
            offline = false
            FileOutputStream(part, code == 206).use { out ->
                c.inputStream.use { inp ->
                    val buf = ByteArray(128 * 1024)
                    var got = have
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        got += n
                        downloaded = got
                    }
                }
            }
            if (total > 0L && part.length() < total) throw IOException("incomplete")
        } finally {
            c.disconnect()
        }
    }

    /** يفك الصور في مجلد مؤقت، وبعدها يبدّله بالمجلد النهائي ويكتب علامة ok */
    private fun extract(ctx: Context, zip: File) {
        val out = dir(ctx)
        val tmp = File(ctx.noBackupFilesDir, "kv_tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        var n = 0
        ZipFile(zip).use { zf ->
            val en = zf.entries()
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                if (e.isDirectory) continue
                val name = e.name.substringAfterLast('/')
                if (!NAME.matches(name)) continue
                zf.getInputStream(e).use { inp ->
                    FileOutputStream(File(tmp, name)).use { o -> inp.copyTo(o, 64 * 1024) }
                }
                n++
            }
        }
        if (n < COUNT) throw IOException("frames=$n")
        out.deleteRecursively()
        if (!tmp.renameTo(out)) throw IOException("rename")
        File(out, "ok").writeText(n.toString())
    }
}
