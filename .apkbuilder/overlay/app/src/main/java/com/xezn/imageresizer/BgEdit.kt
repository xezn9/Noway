package com.xezn.imageresizer

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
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

    @Composable
    fun Btn(text: String, color: Color, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
        Box(
            modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
                .background(color.copy(alpha = if (enabled) 1f else 0.4f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Text(text, color = Color.White, fontWeight = FontWeight.Bold) }
    }

    val gray = Color(0xFF3A3A3C)
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(tr("إلغاء", "Cancel"), gray, Modifier.weight(1f)) { onCancel() }
                Btn(tr("تراجع", "Undo"), gray, Modifier.weight(1f), undo.isNotEmpty() && !busy) {
                    val d = data ?: return@Btn
                    val (idx, old) = undo.removeAt(undo.lastIndex)
                    for (i in idx.indices) d.px[idx[i]] = old[i]
                    d.out.setPixels(d.px, 0, d.w, 0, 0, d.w, d.h)
                    version++
                }
                Btn(tr("تم", "Done"), accent, Modifier.weight(1f), data != null && !busy) {
                    val d = data ?: return@Btn
                    busy = true
                    scope.launch {
                        val bytes = withContext(Dispatchers.Default) {
                            java.io.ByteArrayOutputStream().also { d.out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                        }
                        onDone(d.out, bytes)
                    }
                }
            }
            Canvas(
                Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(data) {
                    val d = data ?: return@pointerInput
                    val scale = minOf(size.width / d.w.toFloat(), size.height / d.h.toFloat())
                    val origin = Offset((size.width - d.w * scale) / 2f, (size.height - d.h * scale) / 2f)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (busy) return@awaitEachGesture
                        stroke.clear()
                        stroke.add((down.position - origin) / scale)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            stroke.add((change.position - origin) / scale)
                            change.consume()
                        }
                        apply(d, stroke.toList(), brush.dp.toPx() / scale, restore)
                    }
                }
            ) {
                val d = data ?: return@Canvas
                version // يعيد الرسم بعد كل تعديل
                val scale = minOf(size.width / d.w, size.height / d.h)
                val dst = IntSize((d.w * scale).toInt(), (d.h * scale).toInt())
                val at = IntOffset(((size.width - d.w * scale) / 2f).toInt(), ((size.height - d.h * scale) / 2f).toInt())
                drawImage(d.ghost.asImageBitmap(), dstOffset = at, dstSize = dst, alpha = 0.18f)
                drawImage(d.out.asImageBitmap(), dstOffset = at, dstSize = dst)
                flash?.let { drawImage(it, dstOffset = at, dstSize = dst) }
                if (stroke.isNotEmpty()) {
                    val p = Path()
                    stroke.forEachIndexed { i, o ->
                        val x = at.x + o.x * scale; val y = at.y + o.y * scale
                        if (i == 0) { p.moveTo(x, y); p.lineTo(x + 0.1f, y) } else p.lineTo(x, y)
                    }
                    drawPath(
                        p, (if (restore) Color(0xFF34C759) else Color(0xFFFF453A)).copy(alpha = 0.4f),
                        style = Stroke(brush.dp.toPx() * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
            if (info.isNotEmpty()) Text(info, color = Color.White, fontSize = 14.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(tr("ذكي (شي كامل)", "Smart (object)"), if (smart) accent else gray, Modifier.weight(1f), !busy) { smart = true }
                Btn(tr("يدوي (جزء)", "Manual (part)"), if (!smart) accent else gray, Modifier.weight(1f), !busy) { smart = false; info = "" }
            }
            Text(tr("حجم الفرشة", "Brush size"), color = Color.Gray, fontSize = 12.sp)
            Slider(value = brush, onValueChange = { brush = it }, valueRange = 6f..48f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(tr("استعادة", "Restore"), if (restore) Color(0xFF249C43) else gray, Modifier.weight(1f)) { restore = true }
                Btn(tr("اقتصاص", "Erase"), if (!restore) Color(0xFFD93A31) else gray, Modifier.weight(1f)) { restore = false }
            }
        }
    }
}
