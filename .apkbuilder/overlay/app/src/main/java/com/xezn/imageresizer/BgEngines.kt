package com.xezn.imageresizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.nio.FloatBuffer
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * محركات القص على الجهاز. كل محرك معزول بـ try/catch: لو فشل واحد، الباقي يكمّل (ما ينهار التطبيق).
 *  - ML Kit Subject Segmentation: محرك دلالي سريع (مرساة).
 *  - ML Kit Selfie Segmentation: رأي ثاني للأشخاص (مرساة).
 *  - ML Kit Face Detection: نحدد الرأس عشان نتحقق من الشعر.
 *  - ISNet (ONNX Runtime): محرك تفصيلي عالي الدقة للشعر والحواف. النموذج ينزل مرة وحدة ويتحقق منه SHA-256.
 */
internal object BgEngines {

    const val MODEL_URL = "https://github.com/danielgatis/rembg/releases/download/v0.0.0/isnet-general-use.onnx"
    const val MODEL_BYTES = 178_648_008L
    const val MODEL_SHA256 = "60920e99c45464f2ba57bee2ad08c919a52bbf852739e96947fbb4358c0d964a"
    private const val MODEL_SIZE = 1024
    private const val MODEL_FILE = "isnet-general-use.onnx"

    private fun modelDir(ctx: Context) = File(ctx.filesDir, "bgmodels")

    fun modelFile(ctx: Context): File = File(modelDir(ctx), MODEL_FILE)

    fun modelReady(ctx: Context): Boolean {
        val f = modelFile(ctx)
        return f.exists() && f.length() == MODEL_BYTES
    }

    fun deleteModel(ctx: Context) {
        runCatching { modelFile(ctx).delete() }
        runCatching { File(modelDir(ctx), "$MODEL_FILE.part").delete() }
    }

    /** تنزيل النموذج (blocking، شغّله على خيط IO). يتحقق من الحجم والـ SHA-256 قبل ما يعتمده. */
    fun downloadModel(ctx: Context, shouldStop: () -> Boolean, onProgress: (Float) -> Unit) {
        val dir = modelDir(ctx)
        dir.mkdirs()
        val dest = modelFile(ctx)
        if (modelReady(ctx)) return
        val part = File(dir, "$MODEL_FILE.part")
        var conn: HttpURLConnection? = null
        try {
            conn = (java.net.URI(MODEL_URL).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ImageResizer")
            }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val digest = MessageDigest.getInstance("SHA-256")
            var got = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (shouldStop()) throw IOException("cancelled")
                        val r = input.read(buf)
                        if (r < 0) break
                        out.write(buf, 0, r)
                        digest.update(buf, 0, r)
                        got += r
                        val pct = (got * 100L / MODEL_BYTES).toInt()
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress((got.toFloat() / MODEL_BYTES).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (got != MODEL_BYTES) throw IOException("size mismatch: $got")
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (!hex.equals(MODEL_SHA256, ignoreCase = true)) throw IOException("checksum mismatch")
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) throw IOException("rename failed")
        } catch (t: Throwable) {
            runCatching { part.delete() }
            throw t
        } finally {
            conn?.disconnect()
        }
    }

    /* ------------------------------------------------------------------ */

    class Gathered(
        val cands: List<BgMatting.Candidate>,
        val faces: List<BgMatting.FaceBox>,
        val labels: List<String>,
        val firstError: Throwable?
    )

    /** نشغّل المحركات واحد ورا الثاني ونجمع أقنعتها. ultra=false: ML Kit + كشف الوجه فقط (أسرع). */
    fun gather(ctx: Context, src: Bitmap, ultra: Boolean, onStage: (String) -> Unit): Gathered {
        val cands = ArrayList<BgMatting.Candidate>()
        val labels = ArrayList<String>()
        var err: Throwable? = null

        onStage(tr("المحرك 1: كشف الغرض (ML Kit)", "Engine 1: subject detection (ML Kit)"))
        try {
            cands.add(BgMatting.Candidate("ML Kit", subjectMask(src), 0.45f, anchor = true))
            labels.add("ML Kit")
        } catch (t: Throwable) {
            err = t
        }

        if (ultra) {
            if (modelReady(ctx)) {
                onStage(tr("المحرك 2: ISNet عالي الدقة (الشعر والحواف)", "Engine 2: ISNet high-detail (hair & edges)"))
                try {
                    cands.add(BgMatting.Candidate("ISNet", isnetMask(ctx, src), 1.0f, anchor = false))
                    labels.add("ISNet")
                } catch (t: Throwable) {
                    if (err == null) err = t
                }
            }
            onStage(tr("المحرك 3: رأي ثاني للأشخاص (Selfie)", "Engine 3: person second opinion (Selfie)"))
            try {
                cands.add(BgMatting.Candidate("Selfie", selfieMask(src), 0.2f, anchor = true))
                labels.add("Selfie")
            } catch (t: Throwable) {
                // اختياري: لو فشل ما يهم
            }
        }

        var faces: List<BgMatting.FaceBox> = emptyList()
        onStage(tr("التحقق: كشف الوجه والشعر", "Verifying: face & hair check"))
        try {
            faces = faceBoxes(src)
            if (faces.isNotEmpty()) labels.add(tr("وجه", "Face"))
        } catch (t: Throwable) {
            // اختياري
        }
        return Gathered(cands, faces, labels, err)
    }

    /* ------------------------------ ML Kit ------------------------------ */

    private fun floatsOf(buf: FloatBuffer, n: Int): FloatArray {
        buf.rewind()
        if (buf.remaining() < n) throw IOException(tr("قناع غير صالح", "Invalid mask"))
        val out = FloatArray(n)
        buf.get(out, 0, n)
        return out
    }

    private fun subjectMask(src: Bitmap): FloatArray {
        val options = SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
        val segmenter = SubjectSegmentation.getClient(options)
        var lastMsg = ""
        try {
            for (attempt in 0..15) {
                try {
                    val result = Tasks.await(segmenter.process(InputImage.fromBitmap(src, 0)))
                    val mask = result.foregroundConfidenceMask
                        ?: throw IOException(tr("ما لقيت شي بالصورة", "No subject found"))
                    return floatsOf(mask, src.width * src.height)
                } catch (e: Exception) {
                    val cause: Throwable = (e as? java.util.concurrent.ExecutionException)?.cause ?: e
                    lastMsg = cause.message ?: ""
                    val m = lastMsg.lowercase()
                    // أول مرة: النموذج ينحمّل من خدمات Google، ننتظر ونعيد المحاولة
                    if (m.contains("module") || m.contains("download")) {
                        Thread.sleep(3000)
                    } else {
                        throw cause
                    }
                }
            }
        } finally {
            segmenter.close()
        }
        throw IOException(lastMsg.ifBlank { "timeout" })
    }

    private fun selfieMask(src: Bitmap): FloatArray {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        try {
            val m = Tasks.await(segmenter.process(InputImage.fromBitmap(src, 0)))
            val mw = m.width
            val mh = m.height
            val buf = m.buffer
            buf.rewind()
            val arr = FloatArray(mw * mh)
            for (i in arr.indices) arr[i] = buf.float
            return BgMatting.resizeBilinear(arr, mw, mh, src.width, src.height)
        } finally {
            segmenter.close()
        }
    }

    private fun faceBoxes(src: Bitmap): List<BgMatting.FaceBox> {
        val f = min(1f, 1280f / max(src.width, src.height))
        val small = if (f < 1f) {
            Bitmap.createScaledBitmap(
                src,
                max(1, (src.width * f).roundToInt()),
                max(1, (src.height * f).roundToInt()),
                true
            )
        } else src
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .build()
        )
        try {
            val faces = Tasks.await(detector.process(InputImage.fromBitmap(small, 0)))
            val out = ArrayList<BgMatting.FaceBox>()
            for (face in faces) {
                val r = face.boundingBox
                out.add(
                    BgMatting.FaceBox(
                        (r.left / f).toInt().coerceIn(0, src.width - 1),
                        (r.top / f).toInt().coerceIn(0, src.height - 1),
                        (r.right / f).toInt().coerceIn(0, src.width - 1),
                        (r.bottom / f).toInt().coerceIn(0, src.height - 1)
                    )
                )
            }
            return out
        } finally {
            detector.close()
            if (small !== src) small.recycle()
        }
    }

    /* ------------------------------- ISNet ------------------------------- */

    private fun isnetMask(ctx: Context, src: Bitmap): FloatArray {
        val s = MODEL_SIZE
        val plane = s * s
        val scaled = Bitmap.createScaledBitmap(src, s, s, true)
        val px = IntArray(plane)
        scaled.getPixels(px, 0, s, 0, 0, s, s)
        if (scaled !== src) scaled.recycle()

        // نفس تطبيع rembg: القسمة على أكبر قيمة بالصورة ثم طرح 0.5
        var mx = 1
        for (c in px) {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val m = max(r, max(g, b))
            if (m > mx) mx = m
        }
        val inv = 1f / mx
        val data = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val c = px[i]
            data[i] = ((c shr 16) and 0xFF) * inv - 0.5f
            data[plane + i] = ((c shr 8) and 0xFF) * inv - 0.5f
            data[2 * plane + i] = (c and 0xFF) * inv - 0.5f
        }

        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions()
        opts.setIntraOpNumThreads(min(4, max(2, Runtime.getRuntime().availableProcessors())))
        val session = env.createSession(modelFile(ctx).absolutePath, opts)
        try {
            val inName = session.inputNames.iterator().next()
            // النموذج يطلع 12 مخرج (خرائط داخلية ضخمة): نطلب أول مخرج فقط وهو القناع
            val outName = session.outputNames.iterator().next()
            val tensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(data),
                longArrayOf(1, 3, s.toLong(), s.toLong())
            )
            try {
                session.run(mapOf(inName to tensor), setOf(outName)).use { res ->
                    val t = res.get(0) as OnnxTensor
                    val fb = t.floatBuffer
                    fb.rewind()
                    val arr = FloatArray(plane)
                    fb.get(arr, 0, plane)
                    var lo = Float.MAX_VALUE
                    var hi = -Float.MAX_VALUE
                    for (v in arr) {
                        if (v < lo) lo = v
                        if (v > hi) hi = v
                    }
                    val range = max(1e-6f, hi - lo)
                    for (i in arr.indices) arr[i] = (arr[i] - lo) / range
                    return BgMatting.resizeBilinear(arr, s, s, src.width, src.height)
                }
            } finally {
                tensor.close()
            }
        } finally {
            session.close()
            opts.close()
        }
    }
}
