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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive

/* ------------------------------------------------------------------ */
/*  تبويب "خلفية": إزالة الخلفية على الجهاز بعدة محركات + تحقق متعدد    */
/*  (ML Kit + Selfie + كشف الوجه + ISNet اختياري) انظر BgEngines/BgMatting */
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

    // نظام التحقق المتعدد
    var ultra by mutableStateOf(true)             // وضع "فائق الدقة"
    var stage by mutableStateOf("")               // المرحلة الحالية أثناء المعالجة
    var confidence by mutableIntStateOf(0)        // نسبة الثقة بالنتيجة
    var engines by mutableStateOf("")             // المحركات اللي شاركت
    var modelReady by mutableStateOf(false)       // نموذج ISNet منزّل؟
    var dlProgress by mutableFloatStateOf(-1f)    // -1 = ما في تنزيل
    var dlError by mutableStateOf<String?>(null)
    var dlJob: kotlinx.coroutines.Job? = null
}

/** التنزيل على سكوب مستقل عشان ما ينقطع لو المستخدم تنقّل بين التبويبات */
private val bgDlScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private val bgSession = BgState()

private class BgResult(val bytes: ByteArray, val bitmap: Bitmap, val ms: Long, val confidence: Int, val engines: String)

/**
 * إزالة الخلفية على الجهاز بعدة محركات وتحقق متعدد (انظر BgEngines و BgMatting):
 *  1) المحركات: ML Kit Subject + Selfie (+ ISNet لو منزّل) + كشف الوجه.
 *  2) دمج بالتصويت وقياس التطابق، وحاجز يمنع النباتات والأغراض البعيدة.
 *  3) Guided Filter يلصق الحافة بالصورة (يرجّع الشعر الرفيع).
 *  4) فحص الوجه: لو الشعر فوق الوجه ناقص نسترجعه بلونه الفعلي (ونرفض لو الخلفية تشبهه).
 *  5) تنظيف الجزر/الثقوب، وتقييم ذاتي بنسبة ثقة، واختيار أفضل استراتيجية تلقائياً.
 * مكتوبة بشكل عادي (blocking) وتشتغل على خيط الخلفية.
 */
private object BgSegmenter {
    fun run(ctx: Context, uri: Uri, ultra: Boolean, onStage: (String) -> Unit): BgResult {
        val start = System.currentTimeMillis()
        onStage(tr("تحميل الصورة", "Loading photo"))
        val decoded = ImageUtils.decodeFull(ctx, uri, if (ultra) 3_000_000L else 2_000_000L)
        val src: Bitmap = if (decoded.config == Bitmap.Config.ARGB_8888) decoded
        else decoded.copy(Bitmap.Config.ARGB_8888, false)
            ?: throw IOException(tr("ما قدرت أجهز الصورة", "Couldn't prepare the photo"))

        val g = BgEngines.gather(ctx, src, ultra, onStage)
        if (g.cands.isEmpty()) {
            throw g.firstError ?: IOException(tr("ما لقيت شي بالصورة", "No subject found"))
        }

        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val frame = BgMatting.Frame(px, w, h)
        val built = BgMatting.solve(frame, g.cands, g.faces, onStage)

        var fg = 0
        for (v in built.alpha) if (v > 0.5f) fg++
        if (fg < (w.toLong() * h * 0.003).toInt()) {
            throw IOException(tr("ما لقيت شي واضح بالصورة", "No clear subject found"))
        }

        onStage(tr("تنظيف الحواف والألوان", "Cleaning edges & colours"))
        val outPx = BgMatting.composeCutout(frame, built.alpha)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        val bos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.PNG, 100, bos)
        return BgResult(
            bos.toByteArray(), out, System.currentTimeMillis() - start,
            built.confidence, g.labels.joinToString(" + ")
        )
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

    // أول فتح: نقرأ الوضع المحفوظ وهل نموذج ISNet منزّل
    LaunchedEffect(Unit) {
        val prefs = ctx.getSharedPreferences("bg_prefs", Context.MODE_PRIVATE)
        st.ultra = prefs.getBoolean("ultra", true)
        st.modelReady = BgEngines.modelReady(ctx)
    }

    fun setUltra(v: Boolean) {
        st.ultra = v
        ctx.getSharedPreferences("bg_prefs", Context.MODE_PRIVATE).edit().putBoolean("ultra", v).apply()
    }

    fun startDownload() {
        if (st.dlProgress >= 0f) return
        val app = ctx.applicationContext
        st.dlError = null
        st.dlProgress = 0f
        st.dlJob = bgDlScope.launch {
            val r = runCatching { BgEngines.downloadModel(app, { !isActive }, { st.dlProgress = it }) }
            st.dlProgress = -1f
            st.modelReady = BgEngines.modelReady(app)
            r.onFailure {
                if (it.message != "cancelled") {
                    st.dlError = tr(
                        "فشل تنزيل النموذج، تأكد من الإنترنت وجرّب مرة ثانية",
                        "Model download failed. Check your connection and retry"
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        st.dlJob?.cancel()
    }

    fun deleteModel() {
        BgEngines.deleteModel(ctx)
        st.modelReady = BgEngines.modelReady(ctx)
    }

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
            st.stage = ""
            val ultra = st.ultra
            val r = withContext(Dispatchers.IO) {
                runCatching { BgSegmenter.run(ctx, img.uri, ultra) { stage -> st.stage = stage } }
            }
            st.busy = false
            st.stage = ""
            r.onSuccess {
                st.resultBytes = it.bytes
                st.tookMs = it.ms
                st.confidence = it.confidence
                st.engines = it.engines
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
            if (result != null && st.confidence > 0) {
                val good = st.confidence >= 75
                Text(
                    tr(
                        "التحقق: \u2066${st.confidence}%\u2069 • \u2066${st.engines}\u2069",
                        "Verified: ${st.confidence}% • ${st.engines}"
                    ),
                    color = if (good) BgGreen else Color(0xFFFFD60A), fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
            }
            st.error?.let { Text(it, color = BgRed, fontSize = 13.sp) }
            st.savedMsg?.let { Text(it, color = BgGreen, fontSize = 13.sp) }
        }

        // دقة المعالجة + نموذج ISNet
        Box(Modifier.fillMaxWidth().bgRise(c)) {
            BgQualityPanel(
                ui = ui, st = st,
                onMode = { setUltra(it) },
                onDownload = { startDownload() },
                onCancel = { cancelDownload() },
                onDelete = { deleteModel() }
            )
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

/* ------------------------- دقة المعالجة والنموذج ------------------------- */

@Composable
private fun BgSegment(ui: UiCtx, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ui.fieldBg)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        labels.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (sel) ui.accent else Color.Transparent)
                    .bgClickable { onSelect(i) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (sel) Color.White else ui.subText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun BgQualityPanel(
    ui: UiCtx,
    st: BgState,
    onMode: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val downloading = st.dlProgress >= 0f
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, ui.subText.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            tr("دقة المعالجة", "Processing quality"),
            color = ui.text, fontSize = 14.sp, fontWeight = FontWeight.Bold
        )
        BgSegment(
            ui,
            listOf(tr("عادي (أسرع)", "Normal (faster)"), tr("فائق الدقة", "Ultra precision")),
            if (st.ultra) 1 else 0
        ) { onMode(it == 1) }

        if (!st.ultra) {
            Text(
                tr(
                    "ML Kit + فحص الوجه والشعر + صقل الحواف",
                    "ML Kit + face/hair check + edge refinement"
                ),
                color = ui.subText, fontSize = 12.sp
            )
        } else if (downloading) {
            val pct = (st.dlProgress * 100f).toInt()
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(ui.subText.copy(alpha = 0.25f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(st.dlProgress.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(ui.accent)
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tr("جارٍ تنزيل نموذج ISNet \u2066$pct%\u2069", "Downloading ISNet model $pct%"),
                    color = ui.subText, fontSize = 12.sp
                )
                Text(
                    tr("إلغاء", "Cancel"),
                    color = BgRed, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.bgClickable { onCancel() }.padding(4.dp)
                )
            }
        } else if (st.modelReady) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tr("ISNet جاهز • أعلى دقة للشعر والحواف", "ISNet ready • top hair & edge detail"),
                    color = BgGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    tr("حذف النموذج", "Remove model"),
                    color = ui.subText, fontSize = 12.sp,
                    modifier = Modifier.bgClickable { onDelete() }.padding(4.dp)
                )
            }
        } else {
            Text(
                tr(
                    "لأقصى دقة للشعر حمّل نموذج ISNet مرة وحدة (حوالي 170 ميغا). بدونه نستخدم ML Kit + Selfie + فحص الوجه.",
                    "For top hair detail, download the ISNet model once (~170 MB). Without it we use ML Kit + Selfie + face check."
                ),
                color = ui.subText, fontSize = 12.sp
            )
            GlassButton(
                text = tr("تحميل نموذج ISNet", "Download ISNet model"),
                ui = ui,
                modifier = Modifier.fillMaxWidth(),
                tint = BgGreen
            ) { onDownload() }
        }
        st.dlError?.let { Text(it, color = BgRed, fontSize = 12.sp) }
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
                            if (st.stage.isNotBlank()) {
                                tr("${st.stage} • \u2066$busySec\u2069 ث", "${st.stage} • ${busySec}s")
                            } else {
                                tr("جارٍ إزالة الخلفية... $busySec ث", "Removing background... ${busySec}s")
                            },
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
