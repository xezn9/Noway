package com.xezn.imageresizer

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * خوارزميات القص النقية (بدون أي اعتماد على أندرويد) عشان تنختبر لحالها:
 *  1) دمج عدة محركات (ML Kit Subject + Selfie + ISNet) بالتصويت وقياس التطابق (IoU).
 *  2) مرشّح موجَّه (Guided Filter) يلصق الحافة بحدود الصورة الحقيقية، فيرجع الشعر الرفيع.
 *  3) تحقق الوجه: نكتشف الوجه ونفحص هل الشعر فوقه انقص، ونسترجعه بلون الشعر الفعلي.
 *  4) تنظيف: حذف الجزر الصغيرة، وسد الثقوب الصغيرة.
 *  5) تقييم ذاتي (نسبة ثقة) واختيار أفضل استراتيجية تلقائياً.
 */
internal object BgMatting {

    /**
     * anchor = محرك "دلالي" يعرف وش الغرض الرئيسي (ML Kit). المحرك التفصيلي (ISNet) ما يقدر يضيف شي
     * إلا قرب حدود الغرض اللي اتفقت عليه المحركات المرساة (يمنع النباتات والكراسي من الدخول).
     */
    class Candidate(val name: String, val mask: FloatArray, val weight: Float, val anchor: Boolean = true)

    class FaceBox(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** الصورة + تدرّج الرمادي + قوة الحواف (تتحسب مرة وحدة وتنشارك بين الاستراتيجيات) */
    class Frame(val px: IntArray, val w: Int, val h: Int) {
        val n: Int = w * h
        val gray = FloatArray(n)
        val grad = FloatArray(n)
        var gradMean = 0f

        init {
            for (i in 0 until n) {
                val c = px[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                gray[i] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            }
            var sum = 0.0
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val i = row + x
                    val gx = gray[i + 1] - gray[i - 1]
                    val gy = gray[i + w] - gray[i - w]
                    val m = abs(gx) + abs(gy)
                    grad[i] = m
                    sum += m
                }
            }
            gradMean = (sum / max(1, n)).toFloat()
        }
    }

    class Built(
        val alpha: FloatArray,
        val confidence: Int,
        val strategy: Int,
        val used: List<String>,
        val notes: List<String>
    )

    private class Fused(val a: FloatArray, val agreement: Float, val used: List<String>)

    /* ------------------------------------------------------------------ */
    /*  نقطة الدخول: نجرّب استراتيجيات حتى نوصل ثقة كافية، ونرجّع الأفضل    */
    /* ------------------------------------------------------------------ */

    fun solve(
        fr: Frame,
        cands: List<Candidate>,
        faces: List<FaceBox>,
        onStage: (String) -> Unit = {}
    ): Built {
        require(cands.isNotEmpty())
        val order = if (cands.size > 1) intArrayOf(0, 1, 2) else intArrayOf(0)
        var best: Built? = null
        for (s in order) {
            onStage(
                when (s) {
                    0 -> tr("دمج المحركات والتحقق", "Fusing engines & verifying")
                    1 -> tr("محاولة ثانية (توسيع الشعر)", "Second pass (hair-friendly)")
                    else -> tr("محاولة ثالثة (أدق محرك)", "Third pass (best engine)")
                }
            )
            val b = build(fr, cands, faces, s)
            if (best == null || b.confidence > best.confidence) best = b
            if (b.confidence >= 82) break
        }
        return best!!
    }

    /* ------------------------------------------------------------------ */
    /*  بناء قناع نهائي باستراتيجية معيّنة                                  */
    /* ------------------------------------------------------------------ */

    private fun build(fr: Frame, cands: List<Candidate>, faces: List<FaceBox>, strategy: Int): Built {
        val n = fr.n
        val w = fr.w
        val h = fr.h
        val notes = ArrayList<String>()
        val fused = fuse(fr, cands, strategy, notes)
        val maxDim = max(w, h)

        // 1) لصق الحافة بحدود الصورة (يرجّع الشعر الرفيع بدل ما نسوّي تآكل)
        val r = (maxDim / 260).coerceIn(3, 14)
        val sub = if (maxDim > 2200) 4 else if (maxDim > 1100) 2 else 1
        var cur = guidedFilter(fr.gray, fused.a, w, h, r, 2.5e-4f, sub)

        // 2) تحقق الوجه: هل الشعر فوق الوجه ناقص؟
        var hairState = 0 // 0 = ما في وجه، 1 = سليم، 2 = استرجعنا شعر، 3 = رفضنا (يشبه الخلفية)
        if (faces.isNotEmpty()) {
            val res = recoverHair(fr, cur, faces, notes)
            hairState = if (res == 1) 2 else if (res == -1) 3 else 1
            if (res == 1) {
                cur = guidedFilter(fr.gray, cur, w, h, max(2, r / 2), 1.0e-4f, sub)
            }
        }

        // 3) منحنى خفيف يشيل الضباب بدون ما يقضم الشعر
        for (i in 0 until n) cur[i] = smooth(cur[i], 0.04f, 0.96f)

        // 4) تنظيف الجزر والثقوب
        val removedFrac = cleanup(cur, w, h)

        // 5) تقييم ذاتي
        val conf = score(fr, cur, fused.agreement, removedFrac, hairState)
        return Built(cur, conf, strategy, fused.used, notes)
    }

    /* ------------------------------------------------------------------ */
    /*  الدمج بالتصويت                                                     */
    /* ------------------------------------------------------------------ */

    private fun fuse(fr: Frame, cands: List<Candidate>, strategy: Int, notes: MutableList<String>): Fused {
        val n = fr.n
        val sorted = cands.sortedByDescending { it.weight }
        val ref = sorted[0]
        val kept = ArrayList<Candidate>()
        kept.add(ref)
        var iouSum = 0f
        var iouCnt = 0
        for (k in 1 until sorted.size) {
            val c = sorted[k]
            val v = iou(ref.mask, c.mask)
            if (v >= 0.55f) {
                kept.add(c)
                iouSum += v
                iouCnt++
            } else {
                notes.add("dropped:" + c.name)
            }
        }
        val agreement = when {
            cands.size == 1 -> 0.8f
            iouCnt == 0 -> 0.5f
            else -> iouSum / iouCnt
        }
        val out = FloatArray(n)
        when (strategy) {
            1 -> { // اتحاد: يفضّل الاسترجاع (الشعر)
                for (c in kept) {
                    val m = c.mask
                    for (i in 0 until n) if (m[i] > out[i]) out[i] = m[i]
                }
            }
            2 -> { // أدق محرك لحاله
                System.arraycopy(ref.mask, 0, out, 0, n)
            }
            else -> { // متوسط موزون
                var ws = 0f
                for (c in kept) ws += c.weight
                for (c in kept) {
                    val k = c.weight / ws
                    val m = c.mask
                    for (i in 0 until n) out[i] += m[i] * k
                }
            }
        }

        // حاجز المرساة: المحرك التفصيلي يضيف فقط قرب حدود الغرض اللي اتفقت عليه المحركات الدلالية
        val anchors = kept.filter { it.anchor }
        if (anchors.isNotEmpty() && anchors.size < kept.size) {
            val union = FloatArray(n)
            for (c in anchors) {
                val m = c.mask
                for (i in 0 until n) if (m[i] > 0.5f) union[i] = 1f
            }
            val band = max(6, (max(fr.w, fr.h) * 0.025f).toInt())
            val near = box(union, fr.w, fr.h, band)
            var cut = 0
            for (i in 0 until n) {
                if (near[i] <= 0.001f && out[i] > 0f) { out[i] = 0f; cut++ }
            }
            if (cut > 0) notes.add("anchorCut")
        }
        return Fused(out, agreement, kept.map { it.name })
    }

    fun iou(a: FloatArray, b: FloatArray): Float {
        var inter = 0
        var uni = 0
        for (i in a.indices) {
            val x = a[i] > 0.5f
            val y = b[i] > 0.5f
            if (x || y) uni++
            if (x && y) inter++
        }
        return if (uni == 0) 0f else inter.toFloat() / uni
    }

    /* ------------------------------------------------------------------ */
    /*  استرجاع الشعر بمساعدة الوجه                                         */
    /*  يرجّع: 1 = استرجعنا، 0 = ما احتجنا، -1 = رفضنا (خوف من الخلفية)     */
    /* ------------------------------------------------------------------ */

    private fun recoverHair(fr: Frame, a: FloatArray, faces: List<FaceBox>, notes: MutableList<String>): Int {
        val w = fr.w
        val h = fr.h
        val px = fr.px
        var anyAdded = false
        var anyRejected = false
        for (f in faces) {
            val bw = f.right - f.left
            val bh = f.bottom - f.top
            if (bw < 24 || bh < 24) continue

            // عيّنة لون الشعر: شريط فوق الوجه مباشرة (داخل القناع الحالي)
            val sx0 = max(0, f.left + (bw * 0.2f).toInt())
            val sx1 = min(w - 1, f.right - (bw * 0.2f).toInt())
            val sy0 = max(0, f.top - (bh * 0.30f).toInt())
            val sy1 = min(h - 1, f.top + (bh * 0.02f).toInt())
            var cnt = 0
            var sr = 0.0
            var sg = 0.0
            var sb = 0.0
            var qr = 0.0
            var qg = 0.0
            var qb = 0.0
            for (y in sy0..sy1) {
                for (x in sx0..sx1) {
                    val i = y * w + x
                    if (a[i] < 0.9f) continue
                    val c = px[i]
                    val r = ((c shr 16) and 0xFF).toDouble()
                    val g = ((c shr 8) and 0xFF).toDouble()
                    val b = (c and 0xFF).toDouble()
                    sr += r; sg += g; sb += b
                    qr += r * r; qg += g * g; qb += b * b
                    cnt++
                }
            }
            if (cnt < 120) continue
            val mr = sr / cnt
            val mg = sg / cnt
            val mb = sb / cnt
            val dr = max(14.0, sqrt(max(0.0, qr / cnt - mr * mr)))
            val dg = max(14.0, sqrt(max(0.0, qg / cnt - mg * mg)))
            val db = max(14.0, sqrt(max(0.0, qb / cnt - mb * mb)))

            // منطقة الرأس
            val rx0 = max(0, f.left - (bw * 0.35f).toInt())
            val rx1 = min(w - 1, f.right + (bw * 0.35f).toInt())
            val ry0 = max(0, f.top - bh)
            val ry1 = min(h - 1, f.top + (bh * 0.5f).toInt())
            val rw = rx1 - rx0 + 1
            val rh = ry1 - ry0 + 1
            if (rw <= 0 || rh <= 0) continue

            // نمو تدريجي من حدّ القناع (حتى 5 جولات): الشعر لازم يكون متصل بالجسم
            val rg = max(3, (bw * 0.08f).toInt())
            val cand = FloatArray(rw * rh)
            val loc = FloatArray(rw * rh)
            var added = 0.0
            for (iter in 0 until 5) {
                for (y in ry0..ry1) {
                    for (x in rx0..rx1) {
                        val li = (y - ry0) * rw + (x - rx0)
                        loc[li] = if (max(a[y * w + x], cand[li]) > 0.5f) 1f else 0f
                    }
                }
                val prox = box(loc, rw, rh, rg)
                var addedIter = 0.0
                for (y in ry0..ry1) {
                    for (x in rx0..rx1) {
                        val li = (y - ry0) * rw + (x - rx0)
                        val cur = max(a[y * w + x], cand[li])
                        if (cur >= 0.9f || prox[li] < 0.01f) continue
                        val c = px[y * w + x]
                        val zr = abs(((c shr 16) and 0xFF) - mr) / dr
                        val zg = abs(((c shr 8) and 0xFF) - mg) / dg
                        val zb = abs((c and 0xFF) - mb) / db
                        val z = max(zr, max(zg, zb)).toFloat()
                        val v = (1f - smooth(z, 1.8f, 3.0f)) * 0.92f
                        if (v > cur) {
                            cand[li] = v
                            addedIter += (v - cur).toDouble()
                        }
                    }
                }
                added += addedIter
                if (addedIter < 0.0005 * bw * bh) break
                if (added > 0.45 * bw * bh) break // مشبوه، نوقف بدري
            }
            val ratio = added / (bw.toDouble() * bh.toDouble())
            if (ratio > 0.40) {
                // مشبوه: لون الخلفية يشبه الشعر → نرفض بدل ما نخرّب
                anyRejected = true
                notes.add("hair:rejected")
                continue
            }
            if (ratio > 0.004) {
                for (y in ry0..ry1) {
                    for (x in rx0..rx1) {
                        val v = cand[(y - ry0) * rw + (x - rx0)]
                        if (v > 0f) {
                            val i = y * w + x
                            if (v > a[i]) a[i] = v
                        }
                    }
                }
                anyAdded = true
                notes.add("hair:recovered")
            }
        }
        return if (anyAdded) 1 else if (anyRejected) -1 else 0
    }

    /* ------------------------------------------------------------------ */
    /*  التنظيف: جزر صغيرة + ثقوب صغيرة                                     */
    /* ------------------------------------------------------------------ */

    private class Comps(val label: IntArray, val sizes: IntArray, val border: BooleanArray, val count: Int)

    private fun components(mask: BooleanArray, value: Boolean, w: Int, h: Int): Comps {
        val n = w * h
        val label = IntArray(n)
        val queue = IntArray(n)
        var sizes = IntArray(64)
        var border = BooleanArray(64)
        var count = 0
        for (s in 0 until n) {
            if (mask[s] != value || label[s] != 0) continue
            count++
            if (count >= sizes.size) {
                sizes = sizes.copyOf(sizes.size * 2)
                border = border.copyOf(border.size * 2)
            }
            var head = 0
            var tail = 0
            queue[tail++] = s
            label[s] = count
            var touches = false
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) touches = true
                if (x > 0) {
                    val q = p - 1
                    if (mask[q] == value && label[q] == 0) { label[q] = count; queue[tail++] = q }
                }
                if (x < w - 1) {
                    val q = p + 1
                    if (mask[q] == value && label[q] == 0) { label[q] = count; queue[tail++] = q }
                }
                if (y > 0) {
                    val q = p - w
                    if (mask[q] == value && label[q] == 0) { label[q] = count; queue[tail++] = q }
                }
                if (y < h - 1) {
                    val q = p + w
                    if (mask[q] == value && label[q] == 0) { label[q] = count; queue[tail++] = q }
                }
            }
            sizes[count] = tail
            border[count] = touches
        }
        return Comps(label, sizes, border, count)
    }

    /** يرجّع نسبة المساحة المحذوفة كجزر (للتقييم) */
    private fun cleanup(a: FloatArray, w: Int, h: Int): Float {
        val n = w * h
        val hard = BooleanArray(n)
        for (i in 0 until n) hard[i] = a[i] > 0.5f
        val fg = components(hard, true, w, h)
        if (fg.count == 0) return 0f
        var largest = 0
        var total = 0L
        for (k in 1..fg.count) {
            total += fg.sizes[k]
            if (fg.sizes[k] > largest) largest = fg.sizes[k]
        }
        val minKeep = max(60, (largest * 0.05f).toInt())
        var removed = 0L
        for (k in 1..fg.count) if (fg.sizes[k] < minKeep) removed += fg.sizes[k]

        if (removed > 0) {
            val kill = FloatArray(n)
            for (i in 0 until n) {
                val l = fg.label[i]
                if (l != 0 && fg.sizes[l] < minKeep) kill[i] = 1f
            }
            val grown = box(kill, w, h, 2)
            for (i in 0 until n) {
                val l = fg.label[i]
                if (l != 0 && fg.sizes[l] < minKeep) a[i] = 0f
                else if (grown[i] > 0.001f && !hard[i]) a[i] = 0f
            }
        }

        // سد الثقوب الصغيرة (مو اللي تلمس الحدود، ومو الفراغات الحقيقية الكبيرة)
        val bg = components(hard, false, w, h)
        val maxHole = min((n * 0.0006f).toInt(), 2500)
        if (bg.count > 0 && maxHole > 0) {
            val fill = BooleanArray(bg.count + 1)
            var any = false
            for (k in 1..bg.count) {
                if (!bg.border[k] && bg.sizes[k] <= maxHole) { fill[k] = true; any = true }
            }
            if (any) {
                for (i in 0 until n) {
                    val l = bg.label[i]
                    if (l != 0 && fill[l]) a[i] = 1f
                }
            }
        }
        return if (total == 0L) 0f else removed.toFloat() / total
    }

    /* ------------------------------------------------------------------ */
    /*  التقييم الذاتي (نسبة الثقة)                                         */
    /* ------------------------------------------------------------------ */

    private fun score(fr: Frame, a: FloatArray, agreement: Float, removedFrac: Float, hairState: Int): Int {
        val n = fr.n
        val w = fr.w
        val h = fr.h
        var fg = 0
        for (i in 0 until n) if (a[i] > 0.5f) fg++
        val f = fg.toFloat() / n

        val areaScore = when {
            f < 0.01f || f > 0.985f -> 0.15f
            f < 0.03f || f > 0.95f -> 0.6f
            else -> 1f
        }

        // هل حدّ القناع ماشي مع حواف الصورة الحقيقية؟
        var gB = 0.0
        var nB = 0
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val v = a[i] > 0.5f
                if (v != (a[i + 1] > 0.5f) || v != (a[i + w] > 0.5f)) {
                    gB += fr.grad[i]
                    nB++
                }
            }
        }
        val edgeScore = if (nB < 20 || fr.gradMean < 1e-5f) 0.5f else {
            val ratio = (gB / nB).toFloat() / fr.gradMean
            ((ratio - 0.6f) / 1.4f).coerceIn(0f, 1f)
        }

        val fragScore = 1f - min(1f, removedFrac * 4f)
        var c = 0.35f * agreement + 0.30f * edgeScore + 0.20f * areaScore + 0.15f * fragScore
        if (hairState == 3) c *= 0.92f
        var out = (c * 100f).toInt().coerceIn(30, 99)
        if (areaScore <= 0.15f) out = min(out, 35)
        return out
    }

    /* ------------------------------------------------------------------ */
    /*  تلوين القص النهائي: نبدّل لون الحواف بلون الشخص من الداخل            */
    /*  (يشيل الهالة البيضاء من الشعر والأطراف)                            */
    /* ------------------------------------------------------------------ */

    fun composeCutout(fr: Frame, a: FloatArray): IntArray {
        val w = fr.w
        val h = fr.h
        val n = fr.n
        val px = fr.px.copyOf()
        val state = ByteArray(n) // 1 = لون موثوق، 0 = غير معروف، 2 = انملى بهذي الجولة
        for (i in 0 until n) if (a[i] >= 0.96f) state[i] = 1
        val passes = (max(w, h) / 220).coerceIn(5, 12)
        for (pass in 0 until passes) {
            var changed = false
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val i = row + x
                    if (state[i].toInt() != 0 || a[i] <= 0.004f) continue
                    var rs = 0
                    var gs = 0
                    var bs = 0
                    var cnt = 0
                    val y0 = if (y > 0) y - 1 else y
                    val y1 = if (y < h - 1) y + 1 else y
                    val x0 = if (x > 0) x - 1 else x
                    val x1 = if (x < w - 1) x + 1 else x
                    for (yy in y0..y1) {
                        for (xx in x0..x1) {
                            val j = yy * w + xx
                            if (state[j].toInt() == 1) {
                                val c = px[j]
                                rs += (c shr 16) and 0xFF
                                gs += (c shr 8) and 0xFF
                                bs += c and 0xFF
                                cnt++
                            }
                        }
                    }
                    if (cnt > 0) {
                        px[i] = (0xFF shl 24) or ((rs / cnt) shl 16) or ((gs / cnt) shl 8) or (bs / cnt)
                        state[i] = 2
                        changed = true
                    }
                }
            }
            for (i in 0 until n) if (state[i].toInt() == 2) state[i] = 1
            if (!changed) break
        }
        for (i in 0 until n) {
            val al = (a[i] * 255f + 0.5f).toInt().coerceIn(0, 255)
            px[i] = if (al == 0) 0 else (al shl 24) or (px[i] and 0xFFFFFF)
        }
        return px
    }

    /* ------------------------------------------------------------------ */
    /*  أدوات رياضية                                                       */
    /* ------------------------------------------------------------------ */

    fun smooth(x: Float, lo: Float, hi: Float): Float {
        val t = ((x - lo) / (hi - lo)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** متوسط صندوقي O(n) مستقل عن نصف القطر. src و dst ممكن يكونوا نفس المصفوفة */
    fun boxFilter(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int, tmp: FloatArray) {
        // أفقي
        for (y in 0 until h) {
            val row = y * w
            var sum = 0.0
            val hi0 = min(r, w - 1)
            for (k in 0..hi0) sum += src[row + k]
            for (x in 0 until w) {
                if (x > 0) {
                    val add = x + r
                    if (add < w) sum += src[row + add]
                    val sub = x - r - 1
                    if (sub >= 0) sum -= src[row + sub]
                }
                val x0 = if (x - r < 0) 0 else x - r
                val x1 = if (x + r > w - 1) w - 1 else x + r
                tmp[row + x] = (sum / (x1 - x0 + 1)).toFloat()
            }
        }
        // عمودي (صف بصف عشان الكاش)
        val col = DoubleArray(w)
        val hi0 = min(r, h - 1)
        for (yy in 0..hi0) {
            val o = yy * w
            for (x in 0 until w) col[x] += tmp[o + x]
        }
        for (y in 0 until h) {
            if (y > 0) {
                val add = y + r
                if (add < h) {
                    val o = add * w
                    for (x in 0 until w) col[x] += tmp[o + x]
                }
                val sub = y - r - 1
                if (sub >= 0) {
                    val o = sub * w
                    for (x in 0 until w) col[x] -= tmp[o + x]
                }
            }
            val y0 = if (y - r < 0) 0 else y - r
            val y1 = if (y + r > h - 1) h - 1 else y + r
            val inv = 1.0 / (y1 - y0 + 1)
            val o = y * w
            for (x in 0 until w) dst[o + x] = (col[x] * inv).toFloat()
        }
    }

    fun box(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val out = FloatArray(w * h)
        boxFilter(src, out, w, h, r, FloatArray(w * h))
        return out
    }

    fun resizeBilinear(src: FloatArray, sw: Int, sh: Int, dw: Int, dh: Int): FloatArray {
        if (sw == dw && sh == dh) return src
        val out = FloatArray(dw * dh)
        val xs = sw.toFloat() / dw
        val ys = sh.toFloat() / dh
        val x0s = IntArray(dw)
        val x1s = IntArray(dw)
        val wxs = FloatArray(dw)
        for (x in 0 until dw) {
            val fx = ((x + 0.5f) * xs - 0.5f).coerceIn(0f, (sw - 1).toFloat())
            val x0 = fx.toInt()
            x0s[x] = x0
            x1s[x] = min(x0 + 1, sw - 1)
            wxs[x] = fx - x0
        }
        for (y in 0 until dh) {
            val fy = ((y + 0.5f) * ys - 0.5f).coerceIn(0f, (sh - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, sh - 1)
            val wy = fy - y0
            val r0 = y0 * sw
            val r1 = y1 * sw
            val o = y * dw
            for (x in 0 until dw) {
                val wx = wxs[x]
                val a = src[r0 + x0s[x]]
                val b = src[r0 + x1s[x]]
                val c = src[r1 + x0s[x]]
                val d = src[r1 + x1s[x]]
                out[o + x] = (a * (1f - wx) + b * wx) * (1f - wy) + (c * (1f - wx) + d * wx) * wy
            }
        }
        return out
    }

    private fun downAvg(src: FloatArray, w: Int, h: Int, s: Int, sw: Int, sh: Int): FloatArray {
        val out = FloatArray(sw * sh)
        for (y in 0 until sh) {
            val ya = y * s
            val yb = min(h, ya + s)
            for (x in 0 until sw) {
                val xa = x * s
                val xb = min(w, xa + s)
                var sum = 0f
                for (yy in ya until yb) {
                    val row = yy * w
                    for (xx in xa until xb) sum += src[row + xx]
                }
                out[y * sw + x] = sum / ((yb - ya) * (xb - xa))
            }
        }
        return out
    }

    /**
     * Guided Filter سريع (He et al.) بدليل رمادي، مع تصغير s للحساب ثم رفع المعاملات a,b للدقة الكاملة.
     * القناع p يلتصق بحواف الصورة guide: ممتاز للشعر والحواف الناعمة.
     */
    fun guidedFilter(guide: FloatArray, p: FloatArray, w: Int, h: Int, r: Int, eps: Float, s: Int): FloatArray {
        val sw = (w + s - 1) / s
        val sh = (h + s - 1) / s
        val n = sw * sh
        val rs = max(1, r / s)
        val gi = if (s == 1) guide else downAvg(guide, w, h, s, sw, sh)
        val pi = if (s == 1) p else downAvg(p, w, h, s, sw, sh)
        val tmp = FloatArray(n)

        val meanI = FloatArray(n)
        val meanP = FloatArray(n)
        boxFilter(gi, meanI, sw, sh, rs, tmp)
        boxFilter(pi, meanP, sw, sh, rs, tmp)

        val ip = FloatArray(n)
        val ii = FloatArray(n)
        for (k in 0 until n) {
            ip[k] = gi[k] * pi[k]
            ii[k] = gi[k] * gi[k]
        }
        val corrIP = FloatArray(n)
        val corrII = FloatArray(n)
        boxFilter(ip, corrIP, sw, sh, rs, tmp)
        boxFilter(ii, corrII, sw, sh, rs, tmp)

        val aa = FloatArray(n)
        val bb = FloatArray(n)
        for (k in 0 until n) {
            val varI = corrII[k] - meanI[k] * meanI[k]
            val covIP = corrIP[k] - meanI[k] * meanP[k]
            val coef = covIP / (varI + eps)
            aa[k] = coef
            bb[k] = meanP[k] - coef * meanI[k]
        }
        val meanA = FloatArray(n)
        val meanB = FloatArray(n)
        boxFilter(aa, meanA, sw, sh, rs, tmp)
        boxFilter(bb, meanB, sw, sh, rs, tmp)

        val fa = if (s == 1) meanA else resizeBilinear(meanA, sw, sh, w, h)
        val fb = if (s == 1) meanB else resizeBilinear(meanB, sw, sh, w, h)
        val out = FloatArray(w * h)
        for (i in 0 until w * h) {
            out[i] = (fa[i] * guide[i] + fb[i]).coerceIn(0f, 1f)
        }
        return out
    }
}
