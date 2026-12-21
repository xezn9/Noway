package com.xezn.imageresizer

import com.xezn.imageresizer.anim.Cascade
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*

private class EditData(val w: Int, val h: Int, val src: IntArray, val px: IntArray, val out: Bitmap, val ghost: Bitmap)

/** يتعرف على الجزء المقصود: يبدأ من قلب الفرشة وينتشر على الألوان المشابهة ويوقف عند الحواف */
private fun smartSelect(d: EditData, pts: List<Offset>, r: Float): IntArray {
    val l = (pts.minOf { it.x } - r).toInt().coerceIn(0, d.w - 1)
    val t = (pts.minOf { it.y } - r).toInt().coerceIn(0, d.h - 1)
    val bw = (pts.maxOf { it.x } + r).toInt().coerceIn(0, d.w - 1) - l + 1
    val bh = (pts.maxOf { it.y } + r).toInt().coerceIn(0, d.h - 1) - t + 1
    val mask = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(mask)
    val path = android.graphics.Path().apply {
        moveTo(pts[0].x - l, pts[0].y - t)
        lineTo(pts[0].x - l + 0.1f, pts[0].y - t)
        pts.forEach { lineTo(it.x - l, it.y - t) }
    }
    val paint = android.graphics.Paint().apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    paint.color = android.graphics.Color.RED; paint.strokeWidth = r * 2f; canvas.drawPath(path, paint)
    paint.color = android.graphics.Color.WHITE; paint.strokeWidth = r * 0.8f; canvas.drawPath(path, paint)
    val m = IntArray(bw * bh).also { mask.getPixels(it, 0, bw, 0, 0, bw, bh) }
    mask.recycle()

    fun color(i: Int) = d.src[(t + i / bw) * d.w + l + i % bw]
    val bins = BooleanArray(4096)
    val seen = BooleanArray(m.size)
    val queue = IntArray(m.size)
    var tail = 0
    for (i in m.indices) if (m[i] == android.graphics.Color.WHITE) {
        seen[i] = true; queue[tail++] = i
        val c = color(i)
        val cr = (c shr 20) and 15; val cg = (c shr 12) and 15; val cb = (c shr 4) and 15
        for (x in maxOf(0, cr - 1)..minOf(15, cr + 1))
            for (y in maxOf(0, cg - 1)..minOf(15, cg + 1))
                for (z in maxOf(0, cb - 1)..minOf(15, cb + 1)) bins[(x shl 8) or (y shl 4) or z] = true
    }
    var head = 0
    while (head < tail) {
        val i = queue[head++]
        val a = color(i)
        val x = i % bw
        for (n in intArrayOf(if (x > 0) i - 1 else -1, if (x < bw - 1) i + 1 else -1, i - bw, i + bw)) {
            if (n < 0 || n >= m.size || seen[n] || m[n] == 0) continue
            val b = color(n)
            val edge = maxOf(
                kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)),
                kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)),
                kotlin.math.abs((a and 255) - (b and 255))
            )
            val bin = ((b shr 20 and 15) shl 8) or ((b shr 12 and 15) shl 4) or (b shr 4 and 15)
            if (edge < 28 && bins[bin]) { seen[n] = true; queue[tail++] = n }
        }
    }
    return IntArray(tail) { (t + queue[it] / bw) * d.w + l + queue[it] % bw }
}

/** ينظف حواف التحديد: الاقتصاص يتوسع شوية حتى ما يبقى خط، والاستعادة تنكمش من جهة الخلفية */
private fun clean(d: EditData, sel: IntArray, add: Boolean): Pair<IntArray, IntArray> {
    if (sel.isEmpty()) return sel to sel
    val e = maxOf(3, maxOf(d.w, d.h) / 320)
    var l = d.w; var t = d.h; var r = 0; var b = 0
    for (i in sel) {
        val x = i % d.w; val y = i / d.w
        l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y)
    }
    l = maxOf(0, l - e - 2); t = maxOf(0, t - e - 2)
    r = minOf(d.w - 1, r + e + 2); b = minOf(d.h - 1, b + e + 2)
    val bw = r - l + 1; val bh = b - t + 1
    fun global(i: Int) = (t + i / bw) * d.w + l + i % bw
    val picked = BooleanArray(bw * bh)
    for (i in sel) picked[(i / d.w - t) * bw + i % d.w - l] = true
    var m = BooleanArray(bw * bh) { picked[it] || (add && (d.px[global(it)] ushr 24) > 200) }

    val rad = if (add) e / 2 else e
    for (horizontal in listOf(true, false)) {
        val from = m
        m = BooleanArray(bw * bh) { i ->
            val x = i % bw; val y = i / bw
            var hit = add
            for (k in -rad..rad) {
                val xx = if (horizontal) x + k else x
                val yy = if (horizontal) y else y + k
                if (xx in 0 until bw && yy in 0 until bh && from[yy * bw + xx] == !add) { hit = !add; break }
            }
            hit
        }
    }
    if (add) for (i in m.indices) m[i] = m[i] && picked[i]

    val idx = IntArray(bw * bh)
    val values = IntArray(bw * bh)
    var n = 0
    for (i in m.indices) {
        val x = i % bw; val y = i / bw
        var c = 0
        for (yy in y - 1..y + 1) for (xx in x - 1..x + 1)
            if (xx in 0 until bw && yy in 0 until bh && m[yy * bw + xx]) c++
        val cov = c * 255 / 9
        if (cov == 0) continue
        val g = global(i)
        val now = d.px[g] ushr 24
        val alpha = if (add) maxOf(now, cov) else minOf(now, 255 - cov)
        if (alpha == now) continue
        idx[n] = g
        values[n] = ((if (add) d.src[g] else d.px[g]) and 0xFFFFFF) or (alpha shl 24)
        n++
    }
    return idx.copyOf(n) to values.copyOf(n)
}

@Composable
fun BgEditDialog(uri: Uri, cutout: Bitmap, accent: Color, onCancel: () -> Unit, onDone: (Bitmap, ByteArray) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<EditData?>(null) }
    var restore by remember { mutableStateOf(true) }
    var brush by remember { mutableFloatStateOf(22f) }
    var version by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var smart by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf("") }
    var flash by remember { mutableStateOf<ImageBitmap?>(null) }
    val stroke = remember { mutableStateListOf<Offset>() }
    val undo = remember { mutableStateListOf<Pair<IntArray, IntArray>>() }

    LaunchedEffect(uri) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val full = ImageUtils.decodeFull(ctx, uri, 4_000_000L)
                val w = cutout.width; val h = cutout.height
                val s = Bitmap.createScaledBitmap(full, w, h, true)
                val src = IntArray(w * h).also { s.getPixels(it, 0, w, 0, 0, w, h) }
                val px = IntArray(w * h).also { cutout.getPixels(it, 0, w, 0, 0, w, h) }
                EditData(w, h, src, px, cutout.copy(Bitmap.Config.ARGB_8888, true), s)
            }.getOrNull()
        }
        if (loaded == null) onCancel() else data = loaded
    }

    fun apply(d: EditData, pts: List<Offset>, r: Float, add: Boolean) {
        busy = true
        scope.launch {
            info = if (smart) tr("جارٍ التعرف...", "Recognizing...") else ""
            var error = ""
            val obj = if (!smart) null else withContext(Dispatchers.IO) {
                runCatching {
                    val mask = SmartObject.select(ctx, d.src, d.w, d.h, pts)
                    var idx = IntArray(d.w * d.h)
                    var n = 0
                    for (i in 0 until d.w * d.h) if (mask.get(i) > 0.5f) idx[n++] = i
                    idx = idx.copyOf(n)
                    idx to (if (n > 0) SmartObject.name(d.src, d.w, idx) else null)
                }.onFailure { e -> error = generateSequence(e) { it.cause }.last().toString().take(220) }.getOrNull()
            }
            val (sel, values) = withContext(Dispatchers.Default) {
                clean(d, obj?.first ?: smartSelect(d, pts, r), add)
            }
            info = when {
                !smart -> ""
                obj == null -> tr("الموديل ما اشتغل، استعملت اليدوي\n$error", "Model failed, used manual\n$error")
                sel.isEmpty() -> tr("ماكو شي يتغير هنا", "Nothing to change here")
                else -> obj.second?.let { tr("تعرفت على: $it", "Recognized: $it") } ?: tr("تحدد الشي", "Object selected")
            }
            // نعرض الجزء الي تعرف عليه التطبيق قبل تطبيقه
            val tint = if (add) 0x8834C759.toInt() else 0x88FF453A.toInt()
            val overlay = withContext(Dispatchers.Default) {
                val o = IntArray(d.w * d.h)
                sel.forEach { o[it] = tint }
                Bitmap.createBitmap(o, d.w, d.h, Bitmap.Config.ARGB_8888).asImageBitmap()
            }
            flash = overlay
            stroke.clear()
            delay(800)
            undo.add(sel to IntArray(sel.size) { d.px[sel[it]] })
            if (undo.size > 10) undo.removeAt(0)
            for (i in sel.indices) d.px[sel[i]] = values[i]
            d.out.setPixels(d.px, 0, d.w, 0, 0, d.w, d.h)
            flash = null
            version++
            busy = false
        }
    }

    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    val backdrop = rememberLayerBackdrop()
    val rise = remember { Cascade(80) }
    val card = Color(0xFF1C1C1E)

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(Color.Black))
            Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().bgRise(rise), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    CapsuleButton(StudioIcons.Close, tr("إلغاء", "Cancel"), card, Color.White, onClick = onCancel)
                    CapsuleButton(StudioIcons.Undo, tr("تراجع", "Undo"), card, Color.White, undo.isNotEmpty() && !busy) {
                        val d = data ?: return@CapsuleButton
                        val (idx, old) = undo.removeAt(undo.lastIndex)
                        for (i in idx.indices) d.px[idx[i]] = old[i]
                        d.out.setPixels(d.px, 0, d.w, 0, 0, d.w, d.h)
                        version++
                    }
                    CapsuleButton(StudioIcons.Check, tr("تم", "Done"), accent, Color.White, data != null && !busy) {
                        val d = data ?: return@CapsuleButton
                        busy = true
                        scope.launch {
                            val bytes = withContext(Dispatchers.Default) {
                                java.io.ByteArrayOutputStream().also { d.out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                            }
                            onDone(d.out, bytes)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f).bgRise(rise, 40.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF07080D))) {
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(data) {
                            val d = data ?: return@pointerInput
                            val fit = minOf(size.width / d.w.toFloat(), size.height / d.h.toFloat())
                            val origin = Offset((size.width - d.w * fit) / 2f, (size.height - d.h * fit) / 2f)
                            fun toImage(p: Offset) = ((p - pan) / zoom - origin) / fit
                            fun inside(p: Offset) = p.x >= 0 && p.y >= 0 && p.x <= d.w && p.y <= d.h
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                var pinching = false
                                stroke.clear()
                                val first = toImage(down.position)
                                if (!busy && inside(first)) { stroke.add(first); finger = down.position }
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val down2 = event.changes.count { it.pressed }
                                    if (down2 == 0) break
                                    if (down2 >= 2) {
                                        pinching = true
                                        stroke.clear(); finger = null
                                        val c = event.calculateCentroid()
                                        if (c.isSpecified) {
                                            val z = (zoom * event.calculateZoom()).coerceIn(1f, 6f)
                                            val p = c - (c - pan) * (z / zoom) + event.calculatePan()
                                            zoom = z
                                            pan = Offset(p.x.coerceIn(size.width * (1 - z), 0f), p.y.coerceIn(size.height * (1 - z), 0f))
                                        }
                                    } else if (!pinching && !busy) {
                                        val pos = event.changes.first { it.pressed }.position
                                        val q = toImage(pos)
                                        if (stroke.isNotEmpty() || inside(q)) {
                                            stroke.add(Offset(q.x.coerceIn(0f, d.w.toFloat()), q.y.coerceIn(0f, d.h.toFloat())))
                                            finger = pos
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                                finger = null
                                if (!pinching && !busy && stroke.isNotEmpty()) apply(d, stroke.toList(), brush.dp.toPx() / (fit * zoom), restore)
                            }
                        }
                    ) {
                        val d = data ?: return@Canvas
                        version // يعيد الرسم بعد كل تعديل
                        val fit = minOf(size.width / d.w, size.height / d.h)
                        val origin = Offset((size.width - d.w * fit) / 2f, (size.height - d.h * fit) / 2f)
                        val radius = brush.dp.toPx()
                        val color = if (restore) Mint else Coral
                        fun DrawScope.scene() = withTransform({
                            translate(pan.x, pan.y); scale(zoom, zoom, Offset.Zero)
                            translate(origin.x, origin.y); scale(fit, fit, Offset.Zero)
                        }) {
                            // الفرشة ما تطلع خارج الصورة
                            clipRect(0f, 0f, d.w.toFloat(), d.h.toFloat()) {
                                drawImage(d.ghost.asImageBitmap(), alpha = 0.2f)
                                drawImage(d.out.asImageBitmap())
                                flash?.let { drawImage(it) }
                                if (stroke.isNotEmpty()) {
                                    val path = Path()
                                    path.moveTo(stroke[0].x, stroke[0].y); path.lineTo(stroke[0].x + 0.1f, stroke[0].y)
                                    stroke.forEach { path.lineTo(it.x, it.y) }
                                    drawPath(path, color.copy(alpha = 0.4f), style = Stroke(radius * 2f / (fit * zoom), cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                        }
                        scene()
                        finger?.let { f ->
                            // العدسة المكبرة: تنتقل للجهة الثانية حتى ما يغطيها الإصبع
                            val lr = 64.dp.toPx()
                            val center = Offset(if (f.x < size.width / 2) size.width - lr - 10.dp.toPx() else lr + 10.dp.toPx(), lr + 10.dp.toPx())
                            val mag = (lr * 0.6f / radius).coerceIn(1.4f, 2.5f)
                            val circle = Path().apply { addOval(Rect(center, lr)) }
                            clipPath(circle) {
                                drawRect(Ink)
                                withTransform({
                                    translate(center.x - f.x * mag, center.y - f.y * mag); scale(mag, mag, Offset.Zero)
                                }) { scene() }
                            }
                            drawCircle(Color.White, lr, center, style = Stroke(3.dp.toPx()))
                            drawCircle(color, minOf(radius * mag, lr), center, style = Stroke(1.5.dp.toPx()))
                            drawCircle(color, 2.dp.toPx(), center)
                        }
                    }
                    Text(
                        info.ifEmpty { if (restore) tr("مرّر إصبعك على الجزء الي تريد ترجّعه", "Paint what to restore") else tr("مرّر إصبعك على الجزء الي تريد تقصه", "Paint what to erase") }, color = Color.White, fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
                            .clip(RoundedCornerShape(20.dp)).background(Color(0xCC1B2033)).padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Column(
                    Modifier.fillMaxWidth().bgRise(rise).clip(RoundedCornerShape(32.dp)).background(card).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(tr("حجم الفرشاة", "Brush size") + "  ${brush.toInt()}", color = Color(0xFF98989F), fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(8.dp).background(Color.White, CircleShape))
                        LiquidSlider(
                            value = { brush }, onValueChange = { brush = it }, valueRange = 6f..48f,
                            visibilityThreshold = 0.01f, backdrop = backdrop, modifier = Modifier.weight(1f), dark = true
                        )
                        Box(Modifier.size(22.dp).background(Color.White, CircleShape))
                    }
                    Box(Modifier.bgRise(rise)) {
                        SlidingChoice(
                            tr("الأداة", "Tool"),
                            listOf(StudioIcons.Restore to tr("استعادة", "Restore"), StudioIcons.Cut to tr("قص", "Erase")),
                            if (restore) 0 else 1, if (restore) Mint else Coral, Ink
                        ) { restore = it == 0 }
                    }
                    Box(Modifier.bgRise(rise)) {
                        SlidingChoice(
                            tr("طريقة التحديد", "Selection"),
                            listOf(StudioIcons.Wand to tr("ذكي", "Smart"), StudioIcons.Brush to tr("يدوي", "Manual")),
                            if (smart) 0 else 1, accent, Color.White, !busy
                        ) { smart = it == 0; if (!smart) info = "" }
                    }
                }
            }
        }
    }
}
