package com.xezn.imageresizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * نماذج إزالة الخلفية (ONNX): تنزل مرة وحدة عند أول استخدام وتنحفظ داخل التطبيق.
 *  - PP-Matting (حوالي 98 ميجا): أدق بالشعر والحواف، ملفه يصنعه workflow اسمه bg-models
 *  - MODNet (حوالي 26 ميجا): أخف، يحدد مكان الشخص وهو البديل إذا PP-Matting ما اشتغل
 */
object MatteModels {
    private const val RELEASE = "https://github.com/xezn9/Noway/releases/download/bg-models/"

    class Spec(val label: String, val file: String, val urls: List<String>, val sha256: String?)

    val MODNET = Spec(
        "MODNet", "modnet.onnx",
        listOf(
            RELEASE + "modnet.onnx",
            "https://github.com/Zeyi-Lin/HivisionIDPhotos/releases/download/pretrained-model/modnet_photographic_portrait_matting.onnx"
        ),
        "07c308cf0fc7e6e8b2065a12ed7fc07e1de8febb7dc7839d7b7f15dd66584df9"
    )

    // sha256 = null: تنقرأ من الملف المرافق ppmatting.onnx.sha256
    val PPMATTING = Spec("PP-Matting", "ppmatting.onnx", listOf(RELEASE + "ppmatting.onnx"), null)

    /** نص حالة التنزيل للواجهة (null = ماكو تنزيل) */
    var status by mutableStateOf<String?>(null)

    /** يرجع ملف النموذج الجاهز، أو null إذا ما قدر ينزله (بدون إنترنت مثلاً) */
    @Synchronized
    fun ensure(ctx: Context, spec: Spec): File? {
        val dir = File(ctx.noBackupFilesDir, "bg_models").apply { mkdirs() }
        val dest = File(dir, spec.file)
        if (dest.exists()) return dest
        if (dir.usableSpace < 200L * 1024 * 1024) return null
        val part = File(dir, spec.file + ".part")
        try {
            for (url in spec.urls) {
                try {
                    val want = spec.sha256
                        ?: open(url + ".sha256", 0L).let { c ->
                            try {
                                if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                                c.inputStream.bufferedReader().readText().trim().substringBefore(' ')
                            } finally {
                                c.disconnect()
                            }
                        }
                    download(url, part, spec.label)
                    if (!sha256(part).equals(want, ignoreCase = true)) {
                        part.delete()
                        throw IOException("checksum")
                    }
                    if (!part.renameTo(dest)) throw IOException("rename")
                    return dest
                } catch (e: Exception) {
                    // نجرب الرابط التالي، والملف الجزئي يبقى حتى يكمل التنزيل المرة الجاية
                }
            }
            return null
        } finally {
            status = null
        }
    }

    /** نحذف النموذج التالف حتى ينزل من جديد */
    fun discard(file: File) {
        file.delete()
    }

    private fun open(start: String, from: Long): HttpURLConnection {
        var url = start
        for (hop in 0..6) {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept-Encoding", "identity")
                if (from > 0L) setRequestProperty("Range", "bytes=$from-")
            }
            val code = c.responseCode
            if (code !in listOf(301, 302, 303, 307, 308)) return c
            val location = c.getHeaderField("Location")
            c.disconnect()
            url = URL(URL(url), location ?: throw IOException("redirect")).toString()
        }
        throw IOException("too many redirects")
    }

    private fun download(url: String, part: File, label: String) {
        var have = if (part.exists()) part.length() else 0L
        val c = open(url, have)
        try {
            val code = c.responseCode
            if (code == 416) part.delete()
            if (code != 200 && code != 206) throw IOException("HTTP $code")
            if (code == 200) have = 0L
            val total = have + c.contentLengthLong
            var done = have
            var shown = -1L
            c.inputStream.use { input ->
                FileOutputStream(part, code == 206).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val mb = done / (1024 * 1024)
                        if (mb != shown) {
                            shown = mb
                            status = tr(
                                "تنزيل $label (مرة وحدة): $mb / ${total / (1024 * 1024)} MB",
                                "Downloading $label (once): $mb / ${total / (1024 * 1024)} MB"
                            )
                        }
                    }
                }
            }
            if (done < total) throw IOException("incomplete")
        } finally {
            c.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/** القناع الناتج بنفس أبعاد الصورة (0 = خلفية، 1 = شخص) */
/** trusted = صورة معتمة والنموذجين متفقين، فما نخلي ML Kit يلغي النتيجة */
class Matte(val alpha: FloatBuffer, val engine: String, val trusted: Boolean)

object MatteEngine {
    private const val SIZE = 512
    private const val PP_MIN_FREE = 900L * 1024 * 1024

    /**
     * PP-Matting يرسم الحواف، و MODNet يمسح أي بقع بعيدة عن الشخص.
     * إذا واحد منهم فشل نعتمد الثاني، وإذا الاثنين فشلوا نرجع null (ويشتغل ML Kit).
     */
    fun run(ctx: Context, src: Bitmap): Matte? {
        val scale = SIZE.toFloat() / max(src.width, src.height)
        val w = (src.width * scale).roundToInt().coerceIn(1, SIZE)
        val h = (src.height * scale).roundToInt().coerceIn(1, SIZE)
        val (input, dark) = toInput(src, w, h)

        val mod = infer(ctx, MatteModels.MODNET, input)?.takeIf { usable(it, w, h) }
        val pp = if (enoughMemory(ctx)) {
            infer(ctx, MatteModels.PPMATTING, input)?.takeIf { usable(it, w, h) }
        } else null

        val mask: FloatArray
        val engine: String
        var trusted = false
        val both = if (pp != null && mod != null) agreement(FloatBuffer.wrap(pp), FloatBuffer.wrap(mod)) else 0f
        when {
            // بالعتمة: إذا اختلفوا كثير نعتمد MODNet (هو اللي انقاس على الإضاءة الضعيفة)
            dark && pp != null && mod != null && both < 0.75f -> { mask = mod; engine = "MODNet" }
            pp != null && mod != null -> {
                trusted = dark
                keepNear(pp, mod, w, h)
                mask = pp
                engine = "PP-Matting + MODNet"
            }
            pp != null -> { mask = pp; engine = "PP-Matting" }
            mod != null -> { mask = mod; engine = "MODNet" }
            else -> return null
        }
        return Matte(resizeMask(FloatBuffer.wrap(mask), w, h, SIZE, src.width, src.height), engine, trusted)
    }

    /** الصورة داخل مربع 512 بدون تشويه النسب، والقيم من -1 إلى 1 (الفراغ = 0) */
    private fun toInput(src: Bitmap, w: Int, h: Int): Pair<FloatBuffer, Boolean> {
        val px = pixelsAt(src, w, h)
        val dark = LowLight.isDark(px)
        if (dark) LowLight.enhance(px, w, h)

        val plane = SIZE * SIZE
        val buf = ByteBuffer.allocateDirect(3 * plane * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = px[y * w + x]
                val i = y * SIZE + x
                buf.put(i, (((c shr 16) and 0xFF) - 127.5f) / 127.5f)
                buf.put(plane + i, (((c shr 8) and 0xFF) - 127.5f) / 127.5f)
                buf.put(2 * plane + i, ((c and 0xFF) - 127.5f) / 127.5f)
            }
        }
        return buf to dark
    }

    /** نسخة مضوّية (أقصى ضلع 1024) لـ ML Kit، أو null إذا الصورة مو معتمة */
    fun brighten(src: Bitmap): Bitmap? {
        val scale = min(1f, 1024f / max(src.width, src.height))
        val w = max(1, (src.width * scale).roundToInt())
        val h = max(1, (src.height * scale).roundToInt())
        val px = pixelsAt(src, w, h)
        if (!LowLight.isDark(px)) return null
        LowLight.enhance(px, w, h)
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pixelsAt(src: Bitmap, w: Int, h: Int): IntArray {
        var bmp = src
        // تصغير على مراحل حتى ما تتكسر الحواف
        while (bmp.width >= w * 2 && bmp.height >= h * 2) {
            val half = Bitmap.createScaledBitmap(bmp, bmp.width / 2, bmp.height / 2, true)
            if (bmp !== src) bmp.recycle()
            bmp = half
        }
        val small = Bitmap.createScaledBitmap(bmp, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bmp && small !== src) small.recycle()
        if (bmp !== src) bmp.recycle()

        return px
    }

    private fun infer(ctx: Context, spec: MatteModels.Spec, input: FloatBuffer): FloatArray? {
        val file = MatteModels.ensure(ctx, spec) ?: return null
        return try {
            val env = OrtEnvironment.getEnvironment()
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(4)
                options.setCPUArenaAllocator(false)
                env.createSession(file.absolutePath, options).use { session ->
                    input.rewind()
                    val shape = longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())
                    OnnxTensor.createTensor(env, input, shape).use { tensor ->
                        session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                            val out = (result.get(0) as OnnxTensor).floatBuffer
                            FloatArray(SIZE * SIZE).also { out.get(it) }
                        }
                    }
                }
            }
        } catch (e: OutOfMemoryError) {
            null
        } catch (e: Throwable) {
            val m = e.message.orEmpty()
            if (m.contains("protobuf", true) || m.contains("Load model", true)) MatteModels.discard(file)
            null
        }
    }

    private fun enoughMemory(ctx: Context): Boolean {
        val info = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return !info.lowMemory && info.availMem > PP_MIN_FREE
    }

    /** قناع فارغ تماماً أو ممتلئ تماماً يعني النموذج ما لقى شخص */
    private fun usable(mask: FloatArray, w: Int, h: Int): Boolean {
        var fg = 0
        for (y in 0 until h) for (x in 0 until w) if (mask[y * SIZE + x] > 0.5f) fg++
        val ratio = fg.toFloat() / (w * h)
        return ratio > 0.005f && ratio < 0.995f
    }

    /** يصفّر أي شي في pp بعيد أكثر من 12 بكسل عن الشخص اللي لقاه MODNet */
    private fun keepNear(pp: FloatArray, mod: FloatArray, w: Int, h: Int) {
        val r = 12
        val row = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            if (mod[y * SIZE + x] > 0.1f) {
                for (k in max(0, x - r)..min(w - 1, x + r)) row[y * w + k] = true
            }
        }
        val near = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            if (row[y * w + x]) {
                for (k in max(0, y - r)..min(h - 1, y + r)) near[k * w + x] = true
            }
        }
        for (y in 0 until h) for (x in 0 until w) {
            if (!near[y * w + x]) pp[y * SIZE + x] = 0f
        }
    }

    /** تغيير أبعاد القناع (bilinear). w×h هو الجزء المستخدم، و stride عرض الصف بالمصفوفة */
    fun resizeMask(mask: FloatBuffer, w: Int, h: Int, stride: Int, outW: Int, outH: Int): FloatBuffer {
        val out = FloatArray(outW * outH)
        val sx = w.toFloat() / outW
        val sy = h.toFloat() / outH
        for (y in 0 until outH) {
            val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, h - 1f)
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, h - 1)
            val dy = fy - y0
            for (x in 0 until outW) {
                val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, w - 1f)
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, w - 1)
                val dx = fx - x0
                val top = mask.get(y0 * stride + x0) * (1 - dx) + mask.get(y0 * stride + x1) * dx
                val bottom = mask.get(y1 * stride + x0) * (1 - dx) + mask.get(y1 * stride + x1) * dx
                out[y * outW + x] = (top * (1 - dy) + bottom * dy).coerceIn(0f, 1f)
            }
        }
        return FloatBuffer.wrap(out)
    }

    /** نسبة التطابق بين قناعين (IoU)، نستخدمها لمقارنة النماذج مع ML Kit */
    fun agreement(a: FloatBuffer, b: FloatBuffer): Float {
        var both = 0
        var any = 0
        val n = min(a.limit(), b.limit())
        var i = 0
        while (i < n) {
            val x = a.get(i) > 0.5f
            val y = b.get(i) > 0.5f
            if (x && y) both++
            if (x || y) any++
            i += 7
        }
        return if (any == 0) 0f else both.toFloat() / any
    }
}
