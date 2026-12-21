package com.xezn.imageresizer

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import com.google.android.gms.tasks.Tasks
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenterOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.Stroke
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** التعرف على الشي المحدد (MagicTouch) وتسميته (ML Kit) */
object SmartObject {
    private const val URL_MODEL = "https://storage.googleapis.com/mediapipe-models/interactive_segmenter_v2/magic_touch/int8/latest/interactive_segmentation.task"
    private var segmenter: InteractiveSegmenter? = null
    private var current: IntArray? = null

    private fun model(ctx: Context): File {
        val dest = File(ctx.noBackupFilesDir, "magic_touch.task")
        if (dest.exists()) return dest
        val part = File(dest.path + ".part")
        val c = URL(URL_MODEL).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            c.inputStream.use { i -> part.outputStream().use { i.copyTo(it) } }
            check(c.contentLengthLong <= 0 || part.length() == c.contentLengthLong) { "incomplete" }
            check(part.renameTo(dest)) { "rename" }
        } finally {
            c.disconnect()
        }
        return dest
    }

    /** يرجع قناع الثقة (0..1) للشي الي مرت عليه الفرشة، بنفس قياس الصورة */
    @Synchronized
    fun select(ctx: Context, src: IntArray, w: Int, h: Int, pts: List<Offset>): FloatBuffer {
        val s = segmenter ?: run {
            // الموديل المدمج بالتطبيق أولاً، وإذا ماكو ينزل من النت
            val bytes = runCatching { ctx.assets.open("interactive_segmentation.task").use { it.readBytes() } }
                .getOrElse { model(ctx).readBytes() }
            val buf = ByteBuffer.allocateDirect(bytes.size).put(bytes)
            buf.rewind()
            InteractiveSegmenter.createFromOptions(
                ctx.applicationContext,
                InteractiveSegmenterOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetBuffer(buf).build())
                    .build()
            ).also { segmenter = it }
        }
        if (current !== src) {
            s.setImage(BitmapImageBuilder(Bitmap.createBitmap(src, w, h, Bitmap.Config.ARGB_8888)).build())
            current = src
        }
        val step = maxOf(1, pts.size / 40)
        val points = pts.filterIndexed { i, _ -> i % step == 0 }.map {
            NormalizedKeypoint.create((it.x / w).coerceIn(0f, 1f), (it.y / h).coerceIn(0f, 1f))
        }
        val stroke = Stroke.builder().setBrushMode(Stroke.BrushMode.POSITIVE)
            .setPoints(points).setCompleted(true).build()
        val mask = s.segment(listOf(stroke))
        val out = ByteBufferExtractor.extract(mask).order(ByteOrder.nativeOrder()).asFloatBuffer()
        return if (mask.width == w && mask.height == h) out
        else MatteEngine.resizeMask(out, mask.width, mask.height, mask.width, w, h)
    }

    private val names = mapOf(
        "Cat" to "قطة", "Dog" to "كلب", "Car" to "سيارة", "Vehicle" to "مركبة", "Bird" to "طير",
        "Horse" to "حصان", "Flower" to "وردة", "Plant" to "نبات", "Food" to "أكل", "Bicycle" to "دراجة",
        "Motorcycle" to "ماطور", "Chair" to "كرسي", "Shoe" to "حذاء", "Mobile phone" to "موبايل",
        "Jacket" to "جاكيت", "Hair" to "شعر", "Hand" to "إيد", "Building" to "بناية", "Tree" to "شجرة"
    )

    /** اسم الشي المقصوص، أو null إذا ما انعرف */
    fun name(src: IntArray, w: Int, idx: IntArray): String? = runCatching {
        var l = w; var t = Int.MAX_VALUE; var r = 0; var b = 0
        for (i in idx) {
            val x = i % w; val y = i / w
            l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y)
        }
        val cw = r - l + 1
        val ch = b - t + 1
        if (cw < 32 || ch < 32) return null
        val crop = IntArray(cw * ch) { 0xFF808080.toInt() }
        for (i in idx) crop[(i / w - t) * cw + i % w - l] = src[i]
        val bmp = Bitmap.createBitmap(crop, cw, ch, Bitmap.Config.ARGB_8888)
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        try {
            val found = Tasks.await(labeler.process(InputImage.fromBitmap(bmp, 0)))
            val best = found.firstOrNull { it.text in names } ?: found.firstOrNull()
            best?.let { tr(names[it.text] ?: it.text, it.text) }
        } finally {
            labeler.close()
        }
    }.getOrNull()
}
