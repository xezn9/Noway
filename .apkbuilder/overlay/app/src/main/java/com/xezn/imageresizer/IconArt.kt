package com.xezn.imageresizer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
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
import java.util.zip.ZipFile

/*
 * صور الأيقونات الثمان (WebP) تنزل مرة وحدة من GitHub أول ما يفتح التطبيق وتنحفظ داخله:
 *  - التنزيل ملف zip واحد (~490 كيلو) على ملف مؤقت، وإذا انقطع الاتصال يكمل من نفس البايت (Range)
 *  - الملف فيه 1.webp .. 8.webp. بعد اكتماله تنفك الصور باسم icon_0.webp .. icon_7.webp داخل noBackupFilesDir/icons2
 *    وتنكتب علامة "ok" بالآخر. ترتيب الأيقونات: 8.webp (الاسفنجة) هي رقم 0 (الأساسية)، وبعدها 1..7 بنفس ترقيمها بالـ zip
 *  - المرة الجاية ما يحتاج تنزيل: علامة "ok" موجودة
 *  - لين تجهز الصور، صف الأيقونات في الإعدادات يعرض النسخ الصغيرة المدمجة في التطبيق
 *
 * ملاحظة: أيقونة الشاشة الرئيسية نفسها لازم تكون داخل الـ APK (النظام يقرأها من الموارد)،
 * فالمدمج منها نسخ صغيرة فقط.
 */
object IconArt {
    const val ZIP_URL = "https://github.com/xezn9/PhotoWebp/raw/main/Icon.zip"

    /** عدد الأيقونات داخل الـ zip */
    const val COUNT = 8

    /** رقم الأيقونة في التطبيق من رقم ملفها بالـ zip: 8 (الاسفنجة) → 0 الأساسية، والباقي نفس رقمه */
    private fun indexForEntry(n: Int): Int = when (n) {
        8 -> 0
        in 1..7 -> n
        else -> -1
    }

    var ready by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val lock = Any()

    private fun dir(ctx: Context) = File(ctx.noBackupFilesDir, "icons2")

    fun file(ctx: Context, i: Int) = File(dir(ctx), "icon_$i.webp")

    /** يقرأ الصورة المنزّلة بحجم مصغّر يكفي معاينة الصف (يُنادى من خيط خلفي) */
    fun load(ctx: Context, i: Int): Bitmap? {
        val f = file(ctx, i)
        if (!f.exists()) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
        return BitmapFactory.decodeFile(f.absolutePath, opts)
    }

    /** يبدأ التنزيل إذا ما كانت الصور موجودة (آمن تناديه أكثر من مرة) */
    fun start(ctx: Context) {
        if (ready) return
        val app = ctx.applicationContext
        // مجموعة الأيقونات الخمس القديمة (PNG) ما عاد نحتاجها
        File(app.noBackupFilesDir, "icons").takeIf { it.exists() }?.deleteRecursively()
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

    private suspend fun runDownload(ctx: Context) {
        val tmpDir = File(ctx.noBackupFilesDir, "icons_dl").apply { mkdirs() }
        val part = File(tmpDir, "icons.zip.part")
        var fails = 0
        while (true) {
            try {
                download(part)
                try {
                    extract(ctx, part)
                } catch (t: Throwable) {
                    part.delete()      // ملف تالف: نبدأ التنزيل من الصفر
                    throw t
                }
                part.delete()
                ready = true
                return
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                fails++
                // ينتظر شوية ثم يكمل من وين وصل
                withTimeoutOrNull(minOf(1500L * fails, 8000L)) { wake.receive() }
            }
        }
    }

    /** ينزل الملف كله، ويكمل من حجم الملف المؤقت إذا كان فيه جزء منزّل من قبل */
    private fun download(part: File) {
        var have = if (part.exists()) part.length() else 0L

        // نتبع التحويلات (github -> release-assets) بنفسنا حتى يوصل هيدر Range سليم
        var url = ZIP_URL
        var code: Int
        var conn: HttpURLConnection?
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
            val total: Long
            when (code) {
                416 -> return      // عندنا الملف كامل من قبل: الفك يتأكد منه
                206 -> {
                    val range = c.getHeaderField("Content-Range")
                    total = range?.substringAfterLast('/')?.trim()?.toLongOrNull()
                        ?: (have + c.contentLengthLong)
                }
                200 -> {
                    have = 0L          // السيرفر تجاهل Range: نبدأ من الصفر
                    total = c.contentLengthLong.coerceAtLeast(0L)
                }
                else -> throw IOException("HTTP $code")
            }
            FileOutputStream(part, code == 206).use { out ->
                c.inputStream.use { inp ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            if (total > 0L && part.length() < total) throw IOException("incomplete")
        } finally {
            c.disconnect()
        }
    }

    /** يفك الصور في مجلد مؤقت باسم icon_N.webp، وبعدها يبدّله بالمجلد النهائي ويكتب علامة ok */
    private fun extract(ctx: Context, zip: File) {
        val out = dir(ctx)
        val tmp = File(ctx.noBackupFilesDir, "icons_tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        var n = 0
        ZipFile(zip).use { zf ->
            val en = zf.entries()
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                if (e.isDirectory) continue
                val name = e.name.substringAfterLast('/')
                if (name.startsWith(".") || !name.endsWith(".webp", ignoreCase = true)) continue
                val idx = indexForEntry(name.substringBeforeLast('.').toIntOrNull() ?: continue)
                if (idx < 0) continue
                zf.getInputStream(e).use { inp ->
                    FileOutputStream(File(tmp, "icon_$idx.webp")).use { o -> inp.copyTo(o, 64 * 1024) }
                }
                n++
            }
        }
        if (n < COUNT) throw IOException("icons=$n")
        out.deleteRecursively()
        if (!tmp.renameTo(out)) throw IOException("rename")
        File(out, "ok").writeText(n.toString())
    }
}
