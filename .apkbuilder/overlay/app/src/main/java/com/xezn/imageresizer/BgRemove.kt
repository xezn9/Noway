@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.xezn.imageresizer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween as rawTween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xezn.imageresizer.anim.Cascade
import com.xezn.imageresizer.anim.POWER4_OUT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import java.nio.FloatBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions

/* ------------------------------------------------------------------ */
/*  تبويب "خلفية": إزالة الخلفية عبر السيرفر (FastAPI + rembg/BiRefNet) */
/*  تصميمه مقصود يكون مختلف عن باقي الواجهات: منصّة كبيرة بشكل ورقة     */
/*  (زوايا غير متماثلة) وشبكة الشفافية، ومنزلق قبل/بعد، وماسح ضوئي.     */
/* ------------------------------------------------------------------ */

private val BgSwatches: List<Color?> = listOf(
    null, Color.White, Color.Black,
    Color(0xFFFF453A), Color(0xFFFFD60A), Color(0xFF30D158), Color(0xFF0A84FF), Color(0xFFBF5AF2)
)
private val BgRed = Color(0xFFFF453A)
private val BgGreen = Color(0xFF30D158)
private val BgGray = Color(0xFF636366)

/** شكل المنصّة: زوايا كبيرة بقطرين متقابلين وصغيرة بالباقي (غير متماثلة) */
private val StageShape = RoundedCornerShape(topStart = 56.dp, topEnd = 14.dp, bottomEnd = 56.dp, bottomStart = 14.dp)

/** حالة الواجهة تبقى حية حتى لو تنقّل المستخدم بين التبويبات (ما تضيع النتيجة) */
private class BgState {
    var image by mutableStateOf<LoadedImage?>(null)
    var result by mutableStateOf<Bitmap?>(null)
    var resultBytes by mutableStateOf<ByteArray?>(null)
    var loading by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var swatch by mutableIntStateOf(0)          // 0 = شفاف
    var wipe by mutableFloatStateOf(0.5f)       // نسبة الجزء الظاهر من الصورة الأصلية (من اليسار)
    var tookMs by mutableLongStateOf(0L)
    var error by mutableStateOf<String?>(null)
    var savedMsg by mutableStateOf<String?>(null)
    var urlOpen by mutableStateOf(false)
    var mode by mutableIntStateOf(PersonCutout.MODE_OBJECTS)   // 0 شخص فقط، 1 + أغراضه، 2 + الجدار
    var included by mutableStateOf<List<String>>(emptyList())  // الأغراض اللي انضمت للشخص بآخر نتيجة
    var personFound by mutableStateOf(true)
}

private val bgSession = BgState()

private class BgResult(val bytes: ByteArray, val bitmap: Bitmap, val ms: Long, val included: List<String>, val personFound: Boolean)

/**
 * إزالة الخلفية على الجهاز بـ ML Kit، وبعدها محرّك PersonCutout (ملف مستقل) يقرر:
 *  - مين الشخص (وجه + خريطة شخص + أكبر كائن)، ويحسّن الشعر والملابس والحواف،
 *  - أي أغراض تلمسه تنضم معه (سيارة، كرسي، وردة بيده...) وبالوضع الثالث الجدار اللي يتكئ عليه.
 * مكتوبة بشكل عادي (blocking) وتشتغل على خيط الخلفية.
 */
private object BgSegmenter {
    private class SegOut(val fg: FloatArray, val subjects: List<SubMask>)

    /** أول مرة النموذج ينحمّل من خدمات Google: ننتظر ونعيد المحاولة */
    private fun <T> withModel(maxAttempts: Int, block: () -> T): T {
        var lastMsg = ""
        for (attempt in 0 until maxAttempts) {
            try {
                return block()
            } catch (e: Exception) {
                val cause: Throwable = (e as? java.util.concurrent.ExecutionException)?.cause ?: e
                lastMsg = cause.message ?: ""
                val m = lastMsg.lowercase()
                if (m.contains("module") || m.contains("download")) Thread.sleep(3000) else throw cause
            }
        }
        throw IOException(lastMsg.ifBlank { "timeout" })
    }

    private fun segment(bmp: Bitmap, w: Int, h: Int): SegOut {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .enableMultipleSubjects(
                SubjectSegmenterOptions.SubjectResultOptions.Builder().enableConfidenceMask().build()
            )
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        try {
            val result = withModel(15) { Tasks.await(segmenter.process(InputImage.fromBitmap(bmp, 0))) }
            val fgBuf = result.foregroundConfidenceMask
                ?: throw IOException(tr("ما لقيت شي بالصورة", "No subject found"))
            fgBuf.rewind()
            if (fgBuf.remaining() < w * h) throw IOException(tr("قناع غير صالح", "Invalid mask"))
            val fg = FloatArray(w * h)
            fgBuf.get(fg, 0, w * h)
            val subs = ArrayList<SubMask>()
            for (sj in result.subjects) {
                val cm = sj.confidenceMask ?: continue
                val sw = sj.width
                val sh = sj.height
                if (sw <= 0 || sh <= 0) continue
                cm.rewind()
                val v = FloatArray(sw * sh)
                cm.get(v, 0, min(v.size, cm.remaining()))
                subs.add(SubMask(sj.startX, sj.startY, sw, sh, v))
            }
            return SegOut(fg, subs)
        } finally {
            segmenter.close()
        }
    }

    /** خريطة "احتمال شخص" (تساعد بالشعر وتحديد الشخص). اختيارية: لو فشلت نكمل بدونها */
    private fun selfie(bmp: Bitmap, w: Int, h: Int): FloatArray? {
        return try {
            val opts = SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
            val seg = Segmentation.getClient(opts)
            try {
                val m = Tasks.await(seg.process(InputImage.fromBitmap(bmp, 0)))
                val bb = m.buffer
                bb.rewind()
                val fb = bb.asFloatBuffer()
                val mw = m.width
                val mh = m.height
                val out = FloatArray(w * h)
                if (mw == w && mh == h && fb.remaining() >= w * h) {
                    fb.get(out, 0, w * h)
                    out
                } else if (mw > 0 && mh > 0 && fb.remaining() >= mw * mh) {
                    val tmp = FloatArray(mw * mh)
                    fb.get(tmp, 0, mw * mh)
                    for (y in 0 until h) {
                        val sy = min(mh - 1, y * mh / h)
                        for (x in 0 until w) out[y * w + x] = tmp[sy * mw + min(mw - 1, x * mw / w)]
                    }
                    out
                } else null
            } finally {
                seg.close()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** مستطيلات الوجوه [l,t,r,b] (اختيارية) */
    private fun faces(bmp: Bitmap): List<IntArray> {
        return try {
            val opts = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setMinFaceSize(0.05f)
                .build()
            val det = FaceDetection.getClient(opts)
            try {
                val fs = withModel(4) { Tasks.await(det.process(InputImage.fromBitmap(bmp, 0))) }
                fs.map { f ->
                    val b = f.boundingBox
                    intArrayOf(b.left, b.top, b.right, b.bottom)
                }
            } finally {
                det.close()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** يسمّي المنطقة المرشّحة (كرسي، سيارة، سماء...) عشان نرفض الخلفية ونعرض اسم الغرض */
    private class Namer(val px: IntArray, val w: Int, val h: Int) : RegionNamer, AutoCloseable {
        private val client = ImageLabeling.getClient(
            ImageLabelerOptions.Builder().setConfidenceThreshold(0.3f).build()
        )

        override fun labels(region: RegionCrop): List<Pair<String, Float>> {
            val bw = region.right - region.left
            val bh = region.bottom - region.top
            if (bw < 8 || bh < 8) return emptyList()
            val sc = min(1f, 224f / max(bw, bh))
            val cw = max(8, (bw * sc).toInt())
            val ch = max(8, (bh * sc).toInt())
            val arr = IntArray(cw * ch)
            for (y in 0 until ch) {
                val sy = (region.top + y / sc).toInt().coerceIn(0, h - 1)
                for (x in 0 until cw) {
                    val sx = (region.left + x / sc).toInt().coerceIn(0, w - 1)
                    arr[y * cw + x] = if (region.inside(sx, sy)) px[sy * w + sx] else 0xFF808080.toInt()
                }
            }
            val bmp = Bitmap.createBitmap(arr, cw, ch, Bitmap.Config.ARGB_8888)
            return try {
                Tasks.await(client.process(InputImage.fromBitmap(bmp, 0))).map { it.text to it.confidence }
            } catch (e: Exception) {
                emptyList()
            } finally {
                bmp.recycle()
            }
        }

        override fun close() {
            client.close()
        }
    }

    fun run(ctx: Context, uri: Uri, mode: Int): BgResult {
        val start = System.currentTimeMillis()
        val src = ImageUtils.decodeFull(ctx, uri, 4_000_000L)
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val first = segment(src, w, h)
        val selfieMask = selfie(src, w, h)
        val faceList = faces(src)
        val info = PersonCutout.findPerson(w, h, first.fg, first.subjects, selfieMask, faceList)

        var second: List<SubMask> = emptyList()
        var namer: Namer? = null
        try {
            if (mode >= PersonCutout.MODE_OBJECTS && info.found) {
                namer = Namer(px, w, h)
                // تمريرة ثانية بعد "محو" الشخص: يطلع الغرض اللي وراه أو تحته كغرض مستقل
                val erased = PersonCutout.eraseForSecondPass(px, w, h, info.layer)
                val bmp2 = Bitmap.createBitmap(erased, w, h, Bitmap.Config.ARGB_8888)
                try {
                    second = segment(bmp2, w, h).subjects
                } catch (e: Exception) {
                    second = emptyList()
                } finally {
                    bmp2.recycle()
                }
            }
            val res = PersonCutout.compose(w, h, px, first.fg, first.subjects, info, second, mode, namer)
            val out = Bitmap.createBitmap(res.argb, w, h, Bitmap.Config.ARGB_8888)
            val bos = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.PNG, 100, bos)
            return BgResult(bos.toByteArray(), out, System.currentTimeMillis() - start, res.included, res.personFound)
        } finally {
            namer?.close()
        }
    }
}

private fun bgFriendlyError(t: Throwable): String = when (t) {
    is OutOfMemoryError ->
        tr("الذاكرة ما تكفي لهذي الصورة، جرّب صورة أصغر", "Not enough memory for this photo, try a smaller one")
    else -> {
        val m = t.message ?: ""
        if (m.contains("module", true) || m.contains("download", true) || m.contains("Google Play", true))
            tr(
                "النموذج ما نزل بعد. تأكد من الإنترنت وإن خدمات Google Play شغالة، وجرّب مرة ثانية",
                "The model isn't downloaded yet. Check your internet and Google Play services, then retry"
            )
        else tr("فشلت المعالجة: $m", "Processing failed: $m")
    }
}

private fun bgToast(ctx: Context, msg: String) {
    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
}

private fun composeOnColor(src: Bitmap, color: Int): Bitmap {
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.drawColor(color)
    canvas.drawBitmap(src, 0f, 0f, null)
    return out
}

@Composable
private fun Modifier.bgClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier =
    this.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = enabled,
        onClick = onClick
    )

/** ظهور العناصر بالتتابع (نفس إيقاع باقي التطبيق) */
@Composable
private fun Modifier.bgRise(c: Cascade, dy: Dp = 26.dp): Modifier {
    val delayMs = remember { c.take() }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(760, easing = POWER4_OUT))
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * dy.toPx()
    }
}

/* ------------------------------ الشاشة ------------------------------ */

@Composable
fun BackgroundScreen(ui: UiCtx, settings: SettingsStore, revealBase: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = bgSession
    val gallery = LocalGallery.current
    val c = remember { Cascade(revealBase) }
    val scroll = rememberScrollState()

    // عدّاد الثواني أثناء المعالجة
    var busySec by remember { mutableIntStateOf(0) }
    LaunchedEffect(st.busy) {
        if (st.busy) {
            val t0 = System.currentTimeMillis()
            while (true) {
                busySec = ((System.currentTimeMillis() - t0) / 1000).toInt()
                kotlinx.coroutines.delay(500)
            }
        } else {
            busySec = 0
        }
    }

    // أول ما تطلع النتيجة: المنزلق يمسح من الأصلية للنتيجة
    LaunchedEffect(st.result) {
        if (st.result != null) {
            animate(initialValue = 1f, targetValue = 0.2f, animationSpec = rawTween(1200, easing = POWER4_OUT)) { v, _ ->
                st.wipe = v
            }
        }
    }

    fun onPicked(uri: Uri) {
        scope.launch {
            st.loading = true
            val loaded = withContext(Dispatchers.IO) {
                runCatching { ImageUtils.loadImage(ctx, uri) }.getOrNull()
            }
            st.loading = false
            if (loaded != null) {
                st.image = loaded
                st.result = null
                st.resultBytes = null
                st.included = emptyList()
                st.personFound = true
                st.error = null
                st.savedMsg = null
                st.wipe = 0.5f
                st.swatch = 0
            } else {
                bgToast(ctx, tr("تعذر فتح الصورة", "Couldn't open the photo"))
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    val openPicker: () -> Unit = {
        if (gallery != null) gallery.open { onPicked(it) }
        else picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun runRemove() {
        val img = st.image ?: return
        if (st.busy) return
        scope.launch {
            st.busy = true
            st.error = null
            st.savedMsg = null
            val r = withContext(Dispatchers.IO) { runCatching { BgSegmenter.run(ctx, img.uri, st.mode) } }
            st.busy = false
            r.onSuccess {
                st.resultBytes = it.bytes
                st.tookMs = it.ms
                st.included = it.included
                st.personFound = it.personFound
                st.result = it.bitmap
            }.onFailure {
                st.error = bgFriendlyError(it)
            }
        }
    }

    fun save() {
        val bytes0 = st.resultBytes ?: return
        val bmp = st.result ?: return
        if (st.saving) return
        scope.launch {
            st.saving = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val sw = BgSwatches[st.swatch]
                    val bytes = if (sw == null) bytes0 else ByteArrayOutputStream().also {
                        composeOnColor(bmp, sw.toArgb()).compress(Bitmap.CompressFormat.PNG, 100, it)
                    }.toByteArray()
                    val base = (st.image?.name ?: "image").substringBeforeLast('.', "image") + "-nobg"
                    ImageUtils.saveStream(ctx, base, settings.exportPrefs(), bytes.size.toLong(), "PNG") { it.write(bytes) }
                }.getOrElse { SaveResult(false, tr("فشل الحفظ: ${it.message}", "Save failed: ${it.message}")) }
            }
            st.saving = false
            st.savedMsg = res.message
            bgToast(ctx, res.message)
        }
    }

    val img = st.image
    val result = st.result

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(scroll)
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.fillMaxWidth().bgRise(c)) { BgTopStrip(ui, settings, st) }

        Box(Modifier.fillMaxWidth().bgRise(c, 40.dp)) {
            BgStage(ui, st, busySec) { openPicker() }
        }

        // وضع القص: شخص فقط / + أغراضه / + الجدار. تغييره بعد النتيجة يعيد القص مباشرة
        if (img != null) {
            Column(Modifier.fillMaxWidth().bgRise(c), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BgModeRow(ui, st.mode, enabled = !st.busy && !st.loading) { i ->
                    if (i != st.mode) {
                        st.mode = i
                        if (st.result != null) runRemove()
                    }
                }
                Text(
                    when (st.mode) {
                        PersonCutout.MODE_PERSON -> tr("الشخص فقط، وأي غرض ثاني ينحذف", "Person only, everything else is removed")
                        PersonCutout.MODE_OBJECTS -> tr(
                            "الشخص مع الأغراض اللي يلمسها: سيارة، كرسي، وردة بيده...",
                            "Person plus whatever touches them: car, chair, a flower in hand..."
                        )
                        else -> tr(
                            "كمان الجدار أو السطح المسطّح اللي يتكئ عليه (تجريبي)",
                            "Also the wall or flat surface they lean on (experimental)"
                        )
                    },
                    color = ui.subText, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // ألوان الخلفية (للمعاينة والحفظ)
        if (result != null) {
            Column(Modifier.fillMaxWidth().bgRise(c), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    tr("لون الخلفية للمعاينة والحفظ", "Backdrop colour for preview and save"),
                    color = ui.subText, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)
                )
                BgSwatchRow(ui, st.swatch) { st.swatch = it }
            }
        }

        // معلومات + أخطاء
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (img != null) {
                Text(
                    tr("الأصلية: ${img.origW} × ${img.origH}", "Original: ${img.origW} × ${img.origH}"),
                    color = ui.subText, fontSize = 13.sp
                )
            }
            if (result != null) {
                val bytes = st.resultBytes?.size?.toLong() ?: 0L
                val secs = String.format(java.util.Locale.US, "%.1f", st.tookMs / 1000.0)
                Text(
                    tr(
                        "النتيجة: PNG شفاف • \u2066${formatBytes(bytes)}\u2069 • \u2066$secs\u2069 ث",
                        "Result: transparent PNG • ${formatBytes(bytes)} • ${secs}s"
                    ),
                    color = ui.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
            }
            if (result != null) {
                if (!st.personFound) {
                    Text(
                        tr("ما تعرفت على شخص بالصورة، فقصيت العنصر الأبرز", "No person found, so I cut out the main subject"),
                        color = ui.subText, fontSize = 13.sp
                    )
                } else if (st.mode >= PersonCutout.MODE_OBJECTS) {
                    val arabic = Lang.current == AppLang.Ar
                    if (st.included.isEmpty()) {
                        Text(tr("ما لقيت أغراض تلمس الشخص", "No objects touching the person"), color = ui.subText, fontSize = 13.sp)
                    } else {
                        Text(
                            tr("انضم للشخص: ", "Kept with the person: ") +
                                st.included.joinToString(tr("، ", ", ")) { PersonCutout.displayName(it, arabic) },
                            color = ui.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            st.error?.let { Text(it, color = BgRed, fontSize = 13.sp) }
            st.savedMsg?.let { Text(it, color = BgGreen, fontSize = 13.sp) }
        }

        // الأزرار
        Box(Modifier.fillMaxWidth().bgRise(c)) {
            when {
                img == null -> GlassButton(
                    text = if (st.loading) tr("جارٍ التحميل...", "Loading...") else tr("اختيار صورة", "Choose photo"),
                    ui = ui,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !st.loading
                ) { openPicker() }

                result == null -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(
                        text = if (st.busy) tr("جارٍ المعالجة...", "Processing...") else tr("إزالة الخلفية", "Remove background"),
                        ui = ui,
                        modifier = Modifier.weight(2f),
                        enabled = !st.busy && !st.loading
                    ) { runRemove() }
                    GlassButton(
                        text = tr("تغيير", "Change"),
                        ui = ui,
                        modifier = Modifier.weight(1f),
                        tint = BgGray,
                        enabled = !st.busy && !st.loading
                    ) { openPicker() }
                }

                else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(
                        text = if (st.saving) tr("جارٍ الحفظ...", "Saving...") else tr("حفظ PNG", "Save PNG"),
                        ui = ui,
                        modifier = Modifier.weight(2f),
                        tint = BgGreen,
                        enabled = !st.saving
                    ) { save() }
                    GlassButton(
                        text = tr("صورة أخرى", "Another"),
                        ui = ui,
                        modifier = Modifier.weight(1f),
                        tint = BgGray,
                        enabled = !st.saving
                    ) { openPicker() }
                }
            }
        }
    }
}

/* ---------------------------- الشريط العلوي ---------------------------- */

@Composable
private fun BgTopStrip(ui: UiCtx, settings: SettingsStore, st: BgState) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(ui.accent))
            Text(tr("خلفية", "Background"), color = ui.text, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
        Row(
            Modifier
                .clip(CircleShape)
                .background(ui.fieldBg)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(BgGreen))
            Text(tr("على الجهاز", "On-device"), color = ui.subText, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/* ------------------------------ المنصّة ------------------------------ */

@Composable
private fun BgStage(ui: UiCtx, st: BgState, busySec: Int, onPick: () -> Unit) {
    val img = st.image
    val result = st.result
    val ratioTarget = if (img != null) {
        (img.preview.width.toFloat() / img.preview.height).coerceIn(0.62f, 1.45f)
    } else 0.9f
    val ratio by animateFloatAsState(
        targetValue = ratioTarget,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 200f),
        label = "bgRatio"
    )
    val glow by animateFloatAsState(
        targetValue = if (st.busy) 1f else 0f,
        animationSpec = tween(500),
        label = "bgGlow"
    )
    val borderBrush = Brush.linearGradient(
        listOf(
            ui.accent.copy(alpha = 0.35f + 0.6f * glow),
            ui.accent.copy(alpha = 0.05f),
            ui.accent.copy(alpha = 0.30f + 0.5f * glow)
        )
    )

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(StageShape)
            .background(if (ui.dark) Color(0xFF0E0E11) else Color(0xFFEDEDF2))
            .border(1.5.dp, borderBrush, StageShape)
            .bgClickable(enabled = img == null && !st.loading) { onPick() }
    ) {
        // داخل المنصّة الاتجاه ثابت يسار/يمين (الأصلية يسار والنتيجة يمين)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(Modifier.fillMaxSize()) {
                if (img == null) {
                    BgChecker(ui.dark, null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f })
                    Column(
                        Modifier.align(Alignment.Center).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier
                                .size(88.dp)
                                .clip(CircleShape)
                                .background(Brush.radialGradient(listOf(ui.accent.copy(alpha = 0.35f), Color.Transparent))),
                            contentAlignment = Alignment.Center
                        ) {
                            AppIcon(R.drawable.ic_row_photo, 34.dp, tint = ui.accent)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            if (st.loading) tr("جارٍ التحميل...", "Loading...") else tr("اضغط لاختيار صورة", "Tap to pick a photo"),
                            color = ui.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("نشيل الخلفية ونطلّع الشخص أو الغرض بدونها", "We cut the subject out of its background"),
                            color = ui.subText, fontSize = 13.sp, textAlign = TextAlign.Center
                        )
                    }
                } else {
                    val original = remember(img) { img.preview.asImageBitmap() }
                    val resultImg = remember(result) { result?.asImageBitmap() }

                    BgChecker(ui.dark, if (resultImg != null) BgSwatches[st.swatch] else null, Modifier.fillMaxSize())
                    if (resultImg != null) {
                        Image(
                            bitmap = resultImg,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Image(
                        bitmap = original,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (resultImg != null) Modifier.drawWithContent {
                                    val w = size.width * st.wipe
                                    clipRect(left = 0f, top = 0f, right = w, bottom = size.height) {
                                        this@drawWithContent.drawContent()
                                    }
                                } else Modifier
                            ),
                        contentScale = ContentScale.Fit
                    )

                    if (resultImg != null) {
                        // خط القبل/بعد + المقبض (اسحب)
                        Canvas(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { o -> st.wipe = (o.x / size.width).coerceIn(0f, 1f) },
                                        onHorizontalDrag = { change, _ ->
                                            change.consume()
                                            st.wipe = (change.position.x / size.width).coerceIn(0f, 1f)
                                        }
                                    )
                                }
                        ) {
                            val x = size.width * st.wipe
                            val cy = size.height / 2f
                            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                            drawCircle(Color.Black.copy(alpha = 0.25f), radius = 27.dp.toPx(), center = Offset(x, cy))
                            drawCircle(Color.White, radius = 22.dp.toPx(), center = Offset(x, cy))
                            val a = 5.dp.toPx()
                            val b = 7.dp.toPx()
                            val gap = 5.dp.toPx()
                            val sw = 2.6.dp.toPx()
                            val ink = Color(0xFF111111)
                            drawLine(ink, Offset(x - gap, cy - b), Offset(x - gap - a, cy), sw, StrokeCap.Round)
                            drawLine(ink, Offset(x - gap - a, cy), Offset(x - gap, cy + b), sw, StrokeCap.Round)
                            drawLine(ink, Offset(x + gap, cy - b), Offset(x + gap + a, cy), sw, StrokeCap.Round)
                            drawLine(ink, Offset(x + gap + a, cy), Offset(x + gap, cy + b), sw, StrokeCap.Round)
                        }
                        BgChip(
                            tr("قبل", "Before"), Color.Black.copy(alpha = 0.5f),
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 18.dp, top = 18.dp)
                                .graphicsLayer { alpha = (st.wipe * 4f).coerceIn(0f, 1f) }
                        )
                        BgChip(
                            tr("بعد", "After"), ui.accent.copy(alpha = 0.9f),
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 18.dp, top = 18.dp)
                                .graphicsLayer { alpha = ((1f - st.wipe) * 4f).coerceIn(0f, 1f) }
                        )
                    }

                    if (st.busy) {
                        BgScanOverlay(ui.accent)
                        BgChip(
                            tr("جارٍ إزالة الخلفية... $busySec ث", "Removing background... ${busySec}s"),
                            Color.Black.copy(alpha = 0.6f),
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BgChip(text: String, bg: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

/** ماسح ضوئي: شريط متوهج يطلع وينزل + أقواس زوايا مثل عدسة الكاميرا */
@Composable
private fun BgScanOverlay(accent: Color) {
    val t = rememberInfiniteTransition(label = "bgScan")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(rawTween(1600, easing = LinearEasing), RepeatMode.Reverse),
        label = "bgScanY"
    )
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.Black.copy(alpha = 0.28f))
        val band = 120.dp.toPx()
        val y = size.height * p
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, accent.copy(alpha = 0.45f), Color.Transparent),
                startY = y - band / 2f,
                endY = y + band / 2f
            ),
            topLeft = Offset(0f, y - band / 2f),
            size = Size(size.width, band)
        )
        drawLine(accent, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())

        val len = 26.dp.toPx()
        val m = 18.dp.toPx()
        val sw = 3.dp.toPx()
        fun corner(cx: Float, cy: Float, dx: Float, dy: Float) {
            drawLine(accent, Offset(cx, cy), Offset(cx + dx * len, cy), sw, StrokeCap.Round)
            drawLine(accent, Offset(cx, cy), Offset(cx, cy + dy * len), sw, StrokeCap.Round)
        }
        corner(m, m, 1f, 1f)
        corner(size.width - m, m, -1f, 1f)
        corner(m, size.height - m, 1f, -1f)
        corner(size.width - m, size.height - m, -1f, -1f)
    }
}

/** شبكة الشفافية (مربعات)، أو لون سادة لو المستخدم اختار لون خلفية */
@Composable
private fun BgChecker(dark: Boolean, solid: Color?, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (solid != null) {
            drawRect(solid)
            return@Canvas
        }
        val a = if (dark) Color(0xFF1B1B1F) else Color(0xFFE9E9EE)
        val b = if (dark) Color(0xFF2A2A30) else Color(0xFFF7F7FA)
        drawRect(a)
        val s = 14.dp.toPx()
        val cols = ceil(size.width / s).toInt()
        val rows = ceil(size.height / s).toInt()
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                if ((row + col) % 2 == 1) {
                    drawRect(b, Offset(col * s, row * s), Size(s, s))
                }
            }
        }
    }
}

/* ------------------------------ وضع القص ------------------------------ */

@Composable
private fun BgModeRow(ui: UiCtx, selected: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    val labels = listOf(
        tr("شخص فقط", "Person only"),
        tr("شخص + أغراضه", "Person + items"),
        tr("+ الجدار", "+ Wall")
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (sel) ui.accent.copy(alpha = 0.22f) else ui.fieldBg)
                    .border(1.2.dp, if (sel) ui.accent else Color.Transparent, CircleShape)
                    .bgClickable(enabled = enabled) { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (sel) ui.accent else ui.subText,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/* ------------------------------ الألوان ------------------------------ */

@Composable
private fun BgSwatchRow(ui: UiCtx, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BgSwatches.forEachIndexed { i, col ->
            val sel = i == selected
            val ring by animateFloatAsState(
                targetValue = if (sel) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.6f, stiffness = 380f),
                label = "bgSwatchRing"
            )
            Box(
                Modifier.size(38.dp).bgClickable { onSelect(i) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .graphicsLayer { alpha = ring }
                        .border(2.dp, ui.accent, CircleShape)
                )
                Box(
                    Modifier
                        .size(28.dp)
                        .scale(1f - 0.1f * ring)
                        .clip(CircleShape)
                        .border(1.dp, ui.subText.copy(alpha = 0.35f), CircleShape)
                ) {
                    BgChecker(ui.dark, col, Modifier.fillMaxSize())
                }
            }
        }
    }
}
