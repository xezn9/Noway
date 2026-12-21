package com.xezn.imageresizer

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.conflate
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.catalog.components.LiquidSlider
import io.github.neoruaa.glasmio.icons.SfIcon
import android.graphics.Color as AC

private data class Fx(val v: List<Float> = List(8) { 0f }, val filter: Int = 0, val from: Int? = null, val to: Int? = null)
// التشبع، التباين، السطوع، أحمر، أزرق
private val FILTERS = listOf(
    "أصلي" to floatArrayOf(0f,0f,0f,0f,0f), "أبيض وأسود" to floatArrayOf(-1f,0f,0f,0f,0f),
    "دافئ" to floatArrayOf(.1f,0f,0f,22f,-22f), "بارد" to floatArrayOf(0f,0f,0f,-18f,24f),
    "زاهي" to floatArrayOf(.45f,.15f,0f,0f,0f), "باهت" to floatArrayOf(-.25f,-.2f,18f,0f,0f),
    "سيبيا" to floatArrayOf(-1f,0f,0f,38f,-30f), "نوار" to floatArrayOf(-1f,.45f,-10f,0f,0f),
)
private val SLIDERS = listOf("التعرض", "إضاءة ساطعة", "الظل", "السطوع", "التباين", "التشبع", "الحيوية", "الحدة")
private val TOOLS = listOf("الخلفية", "الفلاتر") + SLIDERS + "استبدال اللون"

private fun process(src: Bitmap, fx: Fx): Bitmap {
    val w = src.width; val h = src.height
    val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
    val (ex, hi, sh, br, co) = fx.v
    val f = FILTERS[fx.filter].second
    val gain = Math.pow(2.0, ex.toDouble()).toFloat()
    for (i in px.indices) {
        val p = px[i]
        var r = AC.red(p).toFloat(); var g = AC.green(p).toFloat(); var b = AC.blue(p).toFloat()
        val a = fx.from; val t = fx.to
        if (a != null && t != null) {
            val dr = r - AC.red(a); val dg = g - AC.green(a); val db = b - AC.blue(a)
            val k = ((110f - kotlin.math.sqrt(dr * dr + dg * dg + db * db)) / 50f).coerceIn(0f, 1f)
            if (k > 0f) {
                val d = .299f * dr + .587f * dg + .114f * db
                r += (AC.red(t) + d - r) * k; g += (AC.green(t) + d - g) * k; b += (AC.blue(t) + d - b) * k
            }
        }
        val l0 = ((.299f * r + .587f * g + .114f * b) / 255f).coerceIn(0f, 1f)
        val add = hi * 80f * l0 * l0 + sh * 80f * (1 - l0) * (1 - l0) + br * 80f + f[2]
        val c = 1f + co + f[1]
        r = (r * gain + add - 128f) * c + 128f + f[3]
        g = (g * gain + add - 128f) * c + 128f
        b = (b * gain + add - 128f) * c + 128f + f[4]
        val l = .299f * r + .587f * g + .114f * b
        val chroma = ((maxOf(r, g, b) - minOf(r, g, b)) / 255f).coerceIn(0f, 1f)
        val s = (1f + fx.v[5]) * (1f + fx.v[6] * (1f - chroma)) * (1f + f[0])
        px[i] = AC.argb(AC.alpha(p), (l + (r - l) * s).toInt().coerceIn(0, 255),
            (l + (g - l) * s).toInt().coerceIn(0, 255), (l + (b - l) * s).toInt().coerceIn(0, 255))
    }
    val amount = fx.v[7]
    val out = if (amount > 0f) px.copyOf() else px
    if (amount > 0f) for (y in 1 until h - 1) for (x in 1 until w - 1) {
        val i = y * w + x
        fun ch(s: Int): Int {
            fun at(j: Int) = (px[j] shr s) and 255
            return (at(i) + amount * (4 * at(i) - at(i - 1) - at(i + 1) - at(i - w) - at(i + w))).toInt().coerceIn(0, 255)
        }
        out[i] = AC.argb(AC.alpha(px[i]), ch(16), ch(8), ch(0))
    }
    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
}

/** mode: 0 شفاف، 1 الأصلية، 2 لون، 3 صورة */
private fun compose(cut: Bitmap, mode: Int, color: Int, bg: Bitmap?, w: Int, h: Int): Bitmap {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val cv = android.graphics.Canvas(out); val paint = Paint(Paint.FILTER_BITMAP_FLAG); val dst = RectF(0f, 0f, w.toFloat(), h.toFloat())
    if (mode == 2) cv.drawColor(color)
    if ((mode == 1 || mode == 3) && bg != null) {
        val s = maxOf(w / bg.width.toFloat(), h / bg.height.toFloat())
        val bw = bg.width * s; val bh = bg.height * s
        cv.drawBitmap(bg, null, RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), paint)
    }
    cv.drawBitmap(cut, null, dst, paint)
    return out
}

@Composable
private fun Chip(ui: UiCtx, text: String, on: Boolean, onClick: () -> Unit) = BasicText(
    text, Modifier.clip(RoundedCornerShape(50)).background(if (on) ui.accent else ui.text.copy(alpha = .09f))
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    style = TextStyle(if (on) Color.White else ui.text, 14.sp, FontWeight.SemiBold)
)

private val ICONS = listOf("photo", "camera.filters", "plusminus.circle", "sun.max", "moon", "sun.min",
    "circle.lefthalf.filled", "drop", "paintpalette", "triangle", "eyedropper")

@Composable
private fun Spectrum(onPick: (Int) -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    fun pick(p: Offset, w: Int, h: Int) {
        val x = (p.x / w).coerceIn(0f, 1f); val y = (p.y / h).coerceIn(0f, 1f)
        // آخر شريط على اليمين للرمادي من الأبيض للأسود
        onPick(if (x > .92f) AC.HSVToColor(floatArrayOf(0f, 0f, 1 - y))
        else AC.HSVToColor(floatArrayOf(x / .92f * 360f, (y * 2).coerceAtMost(1f), (2 - y * 2).coerceAtMost(1f))))
    }
    Canvas(Modifier.fillMaxWidth().height(110.dp)
        .pointerInput(Unit) { detectTapGestures { pick(it, size.width, size.height) } }
        .pointerInput(Unit) { detectDragGestures { c, _ -> pick(c.position, size.width, size.height) } }) {
        val hues = size.width * .92f
        drawRect(Brush.horizontalGradient(List(7) { Color(AC.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }, endX = hues), size = size.copy(width = hues))
        drawRect(Brush.verticalGradient(listOf(Color.White, Color.Transparent, Color.Black)), size = size.copy(width = hues))
        drawRect(Brush.verticalGradient(listOf(Color.White, Color.Black)), Offset(hues, 0f), size.copy(width = size.width - hues))
    }
}

@Composable
fun CutoutEditor(ui: UiCtx, uri: Uri, cut: Bitmap, onClose: () -> Unit, onSave: (ByteArray) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val small = remember(cut) {
        val s = minOf(1f, 1080f / maxOf(cut.width, cut.height))
        Bitmap.createScaledBitmap(cut, (cut.width * s).toInt().coerceAtLeast(1), (cut.height * s).toInt().coerceAtLeast(1), true)
    }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var picked by remember { mutableStateOf<Bitmap?>(null) }
    var mode by remember { mutableIntStateOf(0) }
    var color by remember { mutableIntStateOf(AC.WHITE) }
    var fx by remember { mutableStateOf(Fx()) }
    var tool by remember { mutableIntStateOf(0) }
    var pointer by remember { mutableStateOf<Offset?>(null) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var busy by remember { mutableStateOf(false) }
    val replace = tool == TOOLS.lastIndex

    suspend fun load(u: Uri) = withContext(Dispatchers.IO) { runCatching { ImageUtils.decodeFull(ctx, u) }.getOrNull() }
    LaunchedEffect(uri) { original = load(uri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch { load(u)?.let { picked = it; mode = 3 } }
    }
    val bg = if (mode == 1) original else picked
    val base = remember(mode, color, bg) { compose(small, mode, color, bg, small.width, small.height) }
    var shown by remember { mutableStateOf(base) }
    val latest by rememberUpdatedState(base)
    LaunchedEffect(Unit) {
        snapshotFlow { latest to fx }.conflate().collect { shown = withContext(Dispatchers.Default) { process(it.first, it.second) } }
    }
    val thumbs by produceState(emptyList<ImageBitmap>(), base) {
        value = withContext(Dispatchers.Default) {
            val t = Bitmap.createScaledBitmap(base, 150, (150f * base.height / base.width).toInt().coerceAtLeast(1), true)
            FILTERS.indices.map { process(t, Fx(filter = it)).asImageBitmap() }
        }
    }
    val panel = if (ui.dark) Color(0xFF1C1C1E) else Color.White
    val glass = rememberCanvasBackdrop { drawRect(panel) }

    // تحويل لمسة الشاشة إلى بكسل داخل الصورة
    fun touch(p: Offset) {
        val s = minOf(box.width / small.width.toFloat(), box.height / small.height.toFloat())
        val x = ((p.x - (box.width - small.width * s) / 2) / s).toInt()
        val y = ((p.y - (box.height - small.height * s) / 2) / s).toInt()
        if (x !in 0 until small.width || y !in 0 until small.height) return
        if (replace) { pointer = p; fx = fx.copy(from = base.getPixel(x, y)) }
        else if (AC.alpha(small.getPixel(x, y)) < 128) tool = 0
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(if (ui.dark) Color.Black else Color(0xFFF2F2F7)).systemBarsPadding().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(panel).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    SfIcon("xmark", contentDescription = "إغلاق", tint = ui.text, size = 18.dp)
                }
                BasicText("المحرر", Modifier.weight(1f), style = TextStyle(ui.text, 20.sp, FontWeight.Bold, textAlign = TextAlign.Center))
                Chip(ui, if (busy) "جارٍ الحفظ…" else "حفظ", true) {
                    if (!busy) scope.launch {
                        busy = true
                        val bytes = withContext(Dispatchers.Default) {
                            runCatching {
                                val full = process(compose(cut, mode, color, bg, cut.width, cut.height), fx)
                                ByteArrayOutputStream().also { full.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                            }.getOrNull()
                        }
                        busy = false
                        if (bytes != null) onSave(bytes)
                        else android.widget.Toast.makeText(ctx, "تعذر الحفظ", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(26.dp)).background(ui.cardBg).onSizeChanged { box = it }
                    .pointerInput(base, replace) { detectTapGestures { touch(it) } }
                    .pointerInput(base, replace) { if (replace) detectDragGestures { c, _ -> touch(c.position) } }) {
                    Image(shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    val p = pointer
                    if (replace && p != null) Canvas(Modifier.fillMaxSize()) {
                        drawCircle(Color(fx.from ?: AC.WHITE), 18.dp.toPx(), p - Offset(0f, 46.dp.toPx()))
                        drawCircle(Color.White, 18.dp.toPx(), p - Offset(0f, 46.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                        drawLine(Color.White, p - Offset(0f, 28.dp.toPx()), p, 3.dp.toPx())
                        drawCircle(Color.White, 4.dp.toPx(), p)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(panel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    tool == 0 -> {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(ui, "شفاف", mode == 0) { mode = 0 }
                            Chip(ui, "الأصلية", mode == 1) { mode = 1 }
                            Chip(ui, "لون", mode == 2) { mode = 2 }
                            Chip(ui, "صورة", mode == 3) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        }
                        if (mode == 2) Spectrum { color = it }
                    }
                    tool == 1 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FILTERS.forEachIndexed { i, f ->
                            val on = fx.filter == i
                            Column(Modifier.clickable { fx = fx.copy(filter = i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(72.dp, 88.dp).clip(RoundedCornerShape(16.dp)).background(ui.text.copy(alpha = .08f))
                                    .border(2.5.dp, if (on) ui.accent else Color.Transparent, RoundedCornerShape(16.dp))) {
                                    thumbs.getOrNull(i)?.let { Image(it, f.first, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                }
                                BasicText(f.first, Modifier.padding(top = 6.dp), style = TextStyle(if (on) ui.accent else ui.subText, 12.sp))
                            }
                        }
                    }
                    replace -> {
                        BasicText(if (fx.from == null) "١. اسحب السهم على اللون داخل الصورة" else "٢. اختر اللون البديل", style = TextStyle(ui.text, 13.sp))
                        Spectrum { fx = fx.copy(to = it) }
                        Chip(ui, "إلغاء الاستبدال", false) { fx = fx.copy(from = null, to = null); pointer = null }
                    }
                    else -> key(tool) {
                        val i = tool - 2
                        fun set(n: Float) { fx = fx.copy(v = fx.v.toMutableList().also { it[i] = n }) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("${SLIDERS[i]}  ${(fx.v[i] * 100).toInt()}", Modifier.weight(1f), style = TextStyle(ui.text, 15.sp, FontWeight.SemiBold))
                            Chip(ui, "تصفير", false) { set(0f) }
                        }
                        LiquidSlider(
                            value = { fx.v[i] * 100f }, onValueChange = { set(it / 100f) },
                            valueRange = (if (i == 7) 0f else -100f)..100f, visibilityThreshold = .01f,
                            backdrop = glass, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), dark = ui.dark
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(panel).horizontalScroll(rememberScrollState()).padding(8.dp)) {
                TOOLS.forEachIndexed { i, t ->
                    val on = tool == i
                    Column(Modifier.width(72.dp).clickable { tool = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(if (on) ui.accent else ui.text.copy(alpha = .09f)), contentAlignment = Alignment.Center) {
                            SfIcon(ICONS[i], contentDescription = null, tint = if (on) Color.White else ui.text, size = 22.dp)
                        }
                        BasicText(t, Modifier.padding(top = 5.dp), maxLines = 1, style = TextStyle(if (on) ui.accent else ui.subText, 11.sp))
                    }
                }
            }
        }
    }
}
