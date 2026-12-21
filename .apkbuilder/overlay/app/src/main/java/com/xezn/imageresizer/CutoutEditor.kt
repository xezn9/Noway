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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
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

internal data class Fx(val v: List<Float> = List(8) { 0f }, val filter: Int = 0, val from: Int? = null, val to: Int? = null)
/** حالة المحرر (الخلفية والفلاتر والمنزلقات) حتى ترجع نفسها لما يفتح المستخدم المحرر مرة ثانية. */
class EditorState internal constructor(
    internal val mode: Int,
    internal val color: Int,
    internal val fx: Fx,
    internal val picked: Bitmap?
)

// التشبع، التباين، السطوع، أحمر، أزرق
private val FILTERS = listOf(
    "أصلي" to floatArrayOf(0f,0f,0f,0f,0f), "أبيض وأسود" to floatArrayOf(-1f,0f,0f,0f,0f),
    "دافئ" to floatArrayOf(.1f,0f,0f,22f,-22f), "بارد" to floatArrayOf(0f,0f,0f,-18f,24f),
    "زاهي" to floatArrayOf(.45f,.15f,0f,0f,0f), "باهت" to floatArrayOf(-.25f,-.2f,18f,0f,0f),
    "سيبيا" to floatArrayOf(-1f,0f,0f,38f,-30f), "نوار" to floatArrayOf(-1f,.45f,-10f,0f,0f),
)
private val SLIDERS = listOf("التعرض", "إضاءة ساطعة", "الظل", "السطوع", "التباين", "التشبع", "الحيوية", "الحدة")
private val SLIDERS_EN = listOf("Exposure", "Highlights", "Shadows", "Brightness", "Contrast", "Saturation", "Vibrance", "Sharpness")
private val FILTERS_EN = listOf("Original", "B&W", "Warm", "Cool", "Vivid", "Faded", "Sepia", "Noir")
private val TOOLS = listOf("الخلفية", "الفلاتر") + SLIDERS + "استبدال اللون"
private val TOOLS_EN = listOf("Background", "Filters") + SLIDERS_EN + "Replace color"

// القوائم تُترجم وقت العرض (مو وقت التحميل) حتى تتبع لغة التطبيق الحالية
private fun filterName(i: Int) = tr(FILTERS[i].first, FILTERS_EN[i])
private fun sliderName(i: Int) = tr(SLIDERS[i], SLIDERS_EN[i])
private fun toolName(i: Int) = tr(TOOLS[i], TOOLS_EN[i])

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
private fun Chip(ui: UiCtx, text: String, on: Boolean, fill: Color? = null, onClick: () -> Unit) = BasicText(
    text, Modifier.clip(CircleShape).background(fill ?: if (on) ui.text else ui.text.copy(alpha = .08f))
        .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
    style = TextStyle(if (fill != null) Color.White else if (!on) ui.text else if (ui.dark) Color.Black else Color.White, 14.sp, FontWeight.SemiBold)
)

private val ICONS = listOf("photo", "camera.filters", "plusminus.circle", "sun.max", "moon", "sun.min",
    "circle.lefthalf.filled", "drop", "paintpalette", "triangle", "eyedropper")

@Composable
private fun Spectrum(ui: UiCtx, selected: Int?, onPick: (Int) -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    var at by remember { mutableStateOf(Offset.Zero) }
    var mine by remember { mutableStateOf<Int?>(null) }
    val density = LocalDensity.current
    val strip = with(density) { 30.dp.toPx() }
    val gap = with(density) { 10.dp.toPx() }
    fun pick(p: Offset, w: Int, h: Int) {
        val hues = w - strip - gap
        val grey = p.x > hues + gap / 2
        val x = if (grey) p.x.coerceIn(hues + gap, w.toFloat()) else p.x.coerceIn(0f, hues)
        val y = p.y.coerceIn(0f, h.toFloat())
        val fy = y / h
        val c = if (grey) AC.HSVToColor(floatArrayOf(0f, 0f, 1 - fy))
        else AC.HSVToColor(floatArrayOf((x / hues * 360f).coerceAtMost(359.9f), (fy * 2).coerceAtMost(1f), (2 - fy * 2).coerceAtMost(1f)))
        at = Offset(x, y); mine = c; onPick(c)
    }
    Canvas(Modifier.fillMaxWidth().height(100.dp)
        .pointerInput(Unit) { detectTapGestures { pick(it, size.width, size.height) } }
        .pointerInput(Unit) { detectDragGestures { c, _ -> pick(c.position, size.width, size.height) } }) {
        val hues = size.width - strip - gap
        val area = Size(hues, size.height)
        val r = CornerRadius(16.dp.toPx())
        val sr = CornerRadius(strip / 2)
        drawRoundRect(Brush.horizontalGradient(List(7) { Color(AC.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }, endX = hues), size = area, cornerRadius = r)
        drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color.Transparent, Color.Black)), size = area, cornerRadius = r)
        drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color.Black)), Offset(hues + gap, 0f), Size(strip, size.height), sr)
        val line = Stroke(1.dp.toPx())
        drawRoundRect(ui.text.copy(alpha = .15f), size = area, cornerRadius = r, style = line)
        drawRoundRect(ui.text.copy(alpha = .15f), Offset(hues + gap, 0f), Size(strip, size.height), sr, style = line)
        val m = mine
        if (m != null && m == selected) {
            val rad = 11.dp.toPx()
            val c = Offset(at.x.coerceIn(rad, size.width - rad), at.y.coerceIn(rad, size.height - rad))
            drawCircle(Color.Black.copy(alpha = .35f), rad + 2.dp.toPx(), c)
            drawCircle(Color.White, rad, c)
            drawCircle(Color(m), rad - 3.dp.toPx(), c)
        }
    }
}

private val NEW_COLORS = listOf(0xFFFFFF, 0x000000, 0x8E8E93, 0xFF3B30, 0xFF9500, 0xFFCC00, 0x34C759,
    0x00C7BE, 0x007AFF, 0x5856D6, 0xAF52DE, 0xFF2D55, 0x8B5E3C).map { it or (0xFF shl 24) }

/** أبرز ألوان الصورة (بدون الشفاف وبدون الألوان المتشابهة). */
private fun imageColors(b: Bitmap): List<Int> {
    val t = Bitmap.createScaledBitmap(b, 64, 64, true)
    val px = IntArray(64 * 64)
    t.getPixels(px, 0, 64, 0, 0, 64, 64)
    val out = mutableListOf<Int>()
    px.filter { AC.alpha(it) > 200 }.groupBy { it and 0xF0F0F0 }.values.sortedByDescending { it.size }.forEach { g ->
        val c = AC.rgb(g.sumOf { AC.red(it) } / g.size, g.sumOf { AC.green(it) } / g.size, g.sumOf { AC.blue(it) } / g.size)
        fun far(o: Int): Boolean {
            val dr = AC.red(o) - AC.red(c); val dg = AC.green(o) - AC.green(c); val db = AC.blue(o) - AC.blue(c)
            return dr * dr + dg * dg + db * db > 60 * 60
        }
        if (out.size < 12 && out.all { far(it) }) out.add(c)
    }
    return out
}

@Composable
private fun Swatches(ui: UiCtx, colors: List<Int>, selected: Int?, onPick: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEach { c ->
            val on = c == selected
            Box(Modifier.size(38.dp).clip(CircleShape)
                .border(if (on) 2.5.dp else 1.dp, if (on) ui.text else ui.text.copy(alpha = .2f), CircleShape)
                .clickable { onPick(c) }.padding(if (on) 5.dp else 1.dp).clip(CircleShape).background(Color(c)))
        }
    }

@Composable
fun CutoutEditor(
    ui: UiCtx, uri: Uri, cut: Bitmap, initial: EditorState? = null, onClose: () -> Unit,
    /** يُستدعى بعد "حفظ": الصورة المعدّلة (PNG + Bitmap) وحالة المحرر. ما يتخزن شي بالجهاز، التطبيق يتسلّم التعديلات. */
    onSave: (ByteArray, Bitmap, EditorState) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val small = remember(cut) {
        val s = minOf(1f, 1080f / maxOf(cut.width, cut.height))
        Bitmap.createScaledBitmap(cut, (cut.width * s).toInt().coerceAtLeast(1), (cut.height * s).toInt().coerceAtLeast(1), true)
    }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var picked by remember { mutableStateOf(initial?.picked) }
    var mode by remember { mutableIntStateOf(initial?.mode ?: 0) }
    var color by remember { mutableIntStateOf(initial?.color ?: AC.WHITE) }
    var fx by remember { mutableStateOf(initial?.fx ?: Fx()) }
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
    val panel = if (ui.dark) Color(0xFF151517) else Color.White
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
                Box(Modifier.size(42.dp).studioGlass(ui, CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    SfIcon("xmark", contentDescription = tr("إغلاق", "Close"), tint = ui.text, size = 18.dp)
                }
                BasicText(tr("المحرر", "Editor"), Modifier.weight(1f), style = TextStyle(ui.text, 20.sp, FontWeight.Bold, textAlign = TextAlign.Center))
                Chip(ui, if (busy) tr("جارٍ الحفظ…", "Saving…") else tr("حفظ", "Save"), true, ui.accent) {
                    if (!busy) scope.launch {
                        busy = true
                        val out = withContext(Dispatchers.Default) {
                            runCatching {
                                val full = process(compose(cut, mode, color, bg, cut.width, cut.height), fx)
                                ByteArrayOutputStream().also { full.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() to full
                            }.getOrNull()
                        }
                        busy = false
                        if (out != null) onSave(out.first, out.second, EditorState(mode, color, fx, picked))
                        else android.widget.Toast.makeText(ctx, tr("تعذر الحفظ", "Couldn't save"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(28.dp)).onSizeChanged { box = it }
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
            Column(Modifier.fillMaxWidth().studioGlass(ui, RoundedCornerShape(30.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    tool == 0 -> {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(ui, tr("شفاف", "Transparent"), mode == 0) { mode = 0 }
                            Chip(ui, tr("الأصلية", "Original"), mode == 1) { mode = 1 }
                            Chip(ui, tr("لون", "Color"), mode == 2) { mode = 2 }
                            Chip(ui, tr("صورة", "Photo"), mode == 3) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        }
                        if (mode == 2) Spectrum(ui, color) { color = it }
                    }
                    tool == 1 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FILTERS.forEachIndexed { i, f ->
                            val on = fx.filter == i
                            Column(Modifier.clickable { fx = fx.copy(filter = i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(72.dp, 88.dp).clip(RoundedCornerShape(16.dp)).background(ui.text.copy(alpha = .08f))
                                    .border(2.5.dp, if (on) ui.text else Color.Transparent, RoundedCornerShape(16.dp))) {
                                    thumbs.getOrNull(i)?.let { Image(it, filterName(i), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                }
                                BasicText(filterName(i), Modifier.padding(top = 6.dp), style = TextStyle(if (on) ui.text else ui.subText, 12.sp))
                            }
                        }
                    }
                    replace -> {
                        val found = remember(base) { imageColors(base) }
                        val from = fx.from
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(tr("اللون القديم", "Old color"), Modifier.weight(1f), style = TextStyle(ui.text, 14.sp, FontWeight.SemiBold))
                            BasicText(tr("إلغاء الاستبدال", "Cancel replace"), Modifier.clip(RoundedCornerShape(50))
                                .clickable { fx = fx.copy(from = null, to = null); pointer = null }.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = TextStyle(ui.accent, 13.sp))
                        }
                        Swatches(ui, if (from == null || from in found) found else listOf(from) + found, from) {
                            pointer = null; fx = fx.copy(from = it)
                        }
                        BasicText(tr("اللون الجديد", "New color"), style = TextStyle(ui.text, 14.sp, FontWeight.SemiBold))
                        Swatches(ui, NEW_COLORS, fx.to) { fx = fx.copy(to = it) }
                        Spectrum(ui, fx.to) { fx = fx.copy(to = it) }
                    }
                    else -> key(tool) {
                        val i = tool - 2
                        fun set(n: Float) { fx = fx.copy(v = fx.v.toMutableList().also { it[i] = n }) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("${sliderName(i)}  ${(fx.v[i] * 100).toInt()}", Modifier.weight(1f), style = TextStyle(ui.text, 15.sp, FontWeight.SemiBold))
                            Chip(ui, tr("تصفير", "Reset"), false) { set(0f) }
                        }
                        LiquidSlider(
                            value = { fx.v[i] * 100f }, onValueChange = { set(it / 100f) },
                            valueRange = (if (i == 7) 0f else -100f)..100f, visibilityThreshold = .01f,
                            backdrop = glass, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), dark = ui.dark
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().studioGlass(ui, CircleShape).padding(6.dp).clip(CircleShape).horizontalScroll(rememberScrollState())) {
                TOOLS.forEachIndexed { i, t ->
                    val on = tool == i
                    Column(Modifier.width(74.dp).clip(CircleShape).background(if (on) ui.text.copy(alpha = .13f) else Color.Transparent)
                        .clickable { tool = i }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        SfIcon(ICONS[i], contentDescription = null, tint = if (on) ui.text else ui.subText, size = 22.dp)
                        BasicText(toolName(i), Modifier.padding(top = 4.dp), maxLines = 1, style = TextStyle(if (on) ui.text else ui.subText, 10.sp, FontWeight.SemiBold))
                    }
                }
            }
        }
    }
}
