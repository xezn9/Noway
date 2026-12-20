package com.xezn.imageresizer

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * محرّك القص: يشتغل على مصفوفات فقط (بدون أي اعتماد على Android) عشان ينختبر بسهولة.
 * ML Kit يعطينا الأقنعة، وهذا الملف يقرر:
 *   1) مين هو الشخص (وجه + احتمال الشخص + أكبر قناع)،
 *   2) أي أغراض ملامسة له تنضم معه (سيارة، كرسي، وردة بيده...) وأي أسطح (جدار) يتكئ عليها،
 *   3) صقل الحواف: الشعر، الملابس، ثقوب صغيرة، بقع زائدة، وهالة لون الخلفية.
 */

/** قناع كائن داخل مستطيله فقط (يوفر الذاكرة): v بحجم w*h، ونقطة البداية x0,y0 في الصورة */
class SubMask(val x0: Int, val y0: Int, val w: Int, val h: Int, val v: FloatArray) {
    fun at(x: Int, y: Int): Float {
        val lx = x - x0
        val ly = y - y0
        return if (lx < 0 || ly < 0 || lx >= w || ly >= h) 0f else v[ly * w + lx]
    }
}

/** منطقة مرشّحة نطلب تسميتها (مستطيل + دالة تقول هل النقطة داخل المنطقة) */
class RegionCrop(val left: Int, val top: Int, val right: Int, val bottom: Int, val inside: (Int, Int) -> Boolean)

/** يرجّع تسميات (نص، ثقة) لمنطقة؛ في التطبيق يشتغل بـ ML Kit Image Labeling */
fun interface RegionNamer {
    fun labels(region: RegionCrop): List<Pair<String, Float>>
}

class PersonInfo(
    val found: Boolean,
    val layer: FloatArray,
    val heads: List<IntArray>
)

class CutResult(val argb: IntArray, val included: List<String>, val personFound: Boolean)

object PersonCutout {
    const val MODE_PERSON = 0
    const val MODE_OBJECTS = 1
    const val MODE_SURFACES = 2

    /* ------------------------------ تسميات ------------------------------ */

    private val DENY = setOf(
        "sky", "cloud", "grass", "lawn", "road", "street", "asphalt", "pavement", "sidewalk", "water",
        "sea", "ocean", "lake", "river", "mountain", "hill", "sand", "beach", "snow", "horizon", "field",
        "soil", "dirt", "ground", "floor", "atmosphere", "sunset", "sunrise", "dusk", "dawn", "meadow",
        "wave", "shore", "coast", "pool", "carpet", "rug", "tile", "tiles", "flooring"
    )

    private val KEYS: List<Pair<String, Set<String>>> = listOf(
        "car" to setOf("car", "vehicle", "truck", "van", "suv", "jeep", "automobile", "taxi", "sedan", "bus", "limousine", "pickup"),
        "bike" to setOf("bicycle", "bike", "motorcycle", "scooter", "moped", "skateboard"),
        "chair" to setOf("chair", "stool", "seat", "armchair"),
        "sofa" to setOf("couch", "sofa", "loveseat"),
        "bench" to setOf("bench"),
        "table" to setOf("table", "desk"),
        "furniture" to setOf("furniture"),
        "flower" to setOf("flower", "bouquet", "rose", "petal", "tulip", "daisy", "sunflower", "lily", "blossom", "floristry"),
        "plant" to setOf("plant", "houseplant", "leaf", "bush", "shrub"),
        "tree" to setOf("tree", "trunk"),
        "bag" to setOf("bag", "handbag", "backpack", "luggage", "suitcase", "purse", "basket"),
        "umbrella" to setOf("umbrella", "parasol"),
        "pet" to setOf("dog", "cat", "pet", "horse", "bird", "puppy", "kitten", "animal"),
        "guitar" to setOf("guitar", "piano", "drum", "violin", "instrument"),
        "balloon" to setOf("balloon", "toy", "ball", "gift", "present", "book", "cup", "bottle", "phone"),
        "wall" to setOf("wall", "brick", "bricks", "building", "door", "window", "fence", "railing", "house", "facade", "stairs", "gate")
    )

    private val NAMES_AR = mapOf(
        "car" to "سيارة", "bike" to "دراجة", "chair" to "كرسي", "sofa" to "كنبة", "bench" to "مقعد",
        "table" to "طاولة", "furniture" to "أثاث", "flower" to "وردة", "plant" to "نبتة", "tree" to "شجرة",
        "bag" to "حقيبة", "umbrella" to "مظلة", "pet" to "حيوان", "guitar" to "آلة موسيقية",
        "balloon" to "غرض بيده", "wall" to "جدار", "surface" to "سطح", "object" to "غرض"
    )
    private val NAMES_EN = mapOf(
        "car" to "car", "bike" to "bike", "chair" to "chair", "sofa" to "sofa", "bench" to "bench",
        "table" to "table", "furniture" to "furniture", "flower" to "flower", "plant" to "plant", "tree" to "tree",
        "bag" to "bag", "umbrella" to "umbrella", "pet" to "animal", "guitar" to "instrument",
        "balloon" to "item", "wall" to "wall", "surface" to "surface", "object" to "object"
    )

    fun displayName(key: String, arabic: Boolean): String =
        (if (arabic) NAMES_AR[key] else NAMES_EN[key]) ?: key

    private fun tokens(label: String): List<String> =
        label.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }.map {
            if (it.length > 3 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it
        }

    private fun canonKey(label: String): String? {
        val t = tokens(label)
        for ((key, words) in KEYS) {
            for (x in t) if (x in words) return key
        }
        return null
    }

    private fun isDeny(label: String): Boolean = tokens(label).any { it in DENY }

    /** حكم على منطقة: null = ارفضها، وإلا ترجع مفتاح الاسم */
    private fun verdict(namer: RegionNamer?, crop: RegionCrop, surface: Boolean): String? {
        val labels = if (namer == null) emptyList() else runCatching { namer.labels(crop) }.getOrDefault(emptyList())
        var allowBest = 0f
        var allowKey: String? = null
        var denyBest = 0f
        for ((t, c) in labels) {
            val k = canonKey(t)
            if (k != null && c > allowBest) { allowBest = c; allowKey = k }
            if (isDeny(t) && c > denyBest) denyBest = c
        }
        if (denyBest >= 0.55f && denyBest >= allowBest) return null
        return allowKey ?: if (surface) "surface" else "object"
    }

    /* ------------------------------ أدوات صغيرة ------------------------------ */

    private fun scaleFor(w: Int, h: Int): Int = max(1, ceil(max(w, h) / 512.0).toInt())

    private fun lowOfSub(m: SubMask, w: Int, h: Int, s: Int, lw: Int, lh: Int): BooleanArray {
        val o = BooleanArray(lw * lh)
        for (ly in 0 until lh) for (lx in 0 until lw) {
            var hit = false
            for (sy in 0..1) for (sx in 0..1) {
                val x = min(w - 1, lx * s + (s * (1 + 2 * sx)) / 4)
                val y = min(h - 1, ly * s + (s * (1 + 2 * sy)) / 4)
                if (m.at(x, y) >= 0.5f) hit = true
            }
            o[ly * lw + lx] = hit
        }
        return o
    }

    private fun downAvg(src: FloatArray, w: Int, h: Int, s: Int, lw: Int, lh: Int): FloatArray {
        val out = FloatArray(lw * lh)
        for (ly in 0 until lh) {
            val y0 = ly * s
            val y1 = min(h, y0 + s)
            for (lx in 0 until lw) {
                val x0 = lx * s
                val x1 = min(w, x0 + s)
                var sum = 0f
                var c = 0
                for (y in y0 until y1) {
                    val r = y * w
                    for (x in x0 until x1) { sum += src[r + x]; c++ }
                }
                out[ly * lw + lx] = if (c > 0) sum / c else 0f
            }
        }
        return out
    }

    private fun dilate(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        if (r <= 0) return src.copyOf()
        val tmp = BooleanArray(w * h)
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var cnt = 0
            for (x in 0 until min(w, r + 1)) if (src[row + x]) cnt++
            for (x in 0 until w) {
                tmp[row + x] = cnt > 0
                val add = x + r + 1
                if (add < w && src[row + add]) cnt++
                val rem = x - r
                if (rem >= 0 && src[row + rem]) cnt--
            }
        }
        for (x in 0 until w) {
            var cnt = 0
            for (y in 0 until min(h, r + 1)) if (tmp[y * w + x]) cnt++
            for (y in 0 until h) {
                out[y * w + x] = cnt > 0
                val add = y + r + 1
                if (add < h && tmp[add * w + x]) cnt++
                val rem = y - r
                if (rem >= 0 && tmp[rem * w + x]) cnt--
            }
        }
        return out
    }

    private fun erode(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val inv = BooleanArray(src.size) { !src[it] }
        val d = dilate(inv, w, h, r)
        return BooleanArray(src.size) { !d[it] }
    }

    /** مكوّنات متصلة (4 جهات). يرجّع التسميات (0 = لا شي) وعدد المكوّنات */
    private fun components(mask: BooleanArray, w: Int, h: Int): Pair<IntArray, Int> {
        val lab = IntArray(w * h)
        val queue = IntArray(w * h)
        var count = 0
        for (start in mask.indices) {
            if (!mask[start] || lab[start] != 0) continue
            count++
            var qh = 0
            var qt = 0
            queue[qt++] = start
            lab[start] = count
            while (qh < qt) {
                val i = queue[qh++]
                val x = i % w
                val y = i / w
                if (x > 0 && mask[i - 1] && lab[i - 1] == 0) { lab[i - 1] = count; queue[qt++] = i - 1 }
                if (x < w - 1 && mask[i + 1] && lab[i + 1] == 0) { lab[i + 1] = count; queue[qt++] = i + 1 }
                if (y > 0 && mask[i - w] && lab[i - w] == 0) { lab[i - w] = count; queue[qt++] = i - w }
                if (y < h - 1 && mask[i + w] && lab[i + w] == 0) { lab[i + w] = count; queue[qt++] = i + w }
            }
        }
        return Pair(lab, count)
    }

    /* ------------------------------ 1) تحديد الشخص ------------------------------ */

    /**
     * subjects: أقنعة الأغراض من ML Kit، selfie: احتمال "شخص" من Selfie Segmentation (اختياري)،
     * faces: مستطيلات الوجوه [l,t,r,b]. الشخص = الكائن اللي فيه وجه، أو اللي احتمال الشخص فيه عالي.
     */
    fun findPerson(
        w: Int, h: Int, fg: FloatArray, subjects: List<SubMask>, selfie: FloatArray?, faces: List<IntArray>
    ): PersonInfo {
        val n = w * h
        val subs = if (subjects.isEmpty()) listOf(SubMask(0, 0, w, h, fg)) else subjects
        val minArea = max(200, (n * 0.002).toInt())
        val k = subs.size
        val areas = IntArray(k)
        val isPerson = BooleanArray(k)
        for (si in 0 until k) {
            val m = subs[si]
            var a = 0
            var sSum = 0.0
            for (ly in 0 until m.h) {
                val y = m.y0 + ly
                if (y < 0 || y >= h) continue
                for (lx in 0 until m.w) {
                    val x = m.x0 + lx
                    if (x < 0 || x >= w) continue
                    if (m.v[ly * m.w + lx] >= 0.5f) {
                        a++
                        if (selfie != null) sSum += selfie[y * w + x]
                    }
                }
            }
            areas[si] = a
            if (a < minArea) continue
            var faceHit = false
            for (f in faces) {
                var inN = 0
                var tot = 0
                for (gy in 0 until 5) for (gx in 0 until 5) {
                    val x = (f[0] + (f[2] - f[0]) * (gx + 0.5f) / 5f).toInt().coerceIn(0, w - 1)
                    val y = (f[1] + (f[3] - f[1]) * (gy + 0.5f) / 5f).toInt().coerceIn(0, h - 1)
                    tot++
                    if (m.at(x, y) >= 0.5f) inN++
                }
                if (inN * 10 >= tot * 4) { faceHit = true; break }
            }
            val sMean = if (selfie != null && a > 0) (sSum / a).toFloat() else 0f
            isPerson[si] = faceHit || sMean >= 0.45f
        }
        var main = -1
        for (si in 0 until k) if (isPerson[si] && (main < 0 || areas[si] > areas[main])) main = si
        if (main < 0) return PersonInfo(false, FloatArray(0), emptyList())

        val s = scaleFor(w, h)
        val lw = (w + s - 1) / s
        val lh = (h + s - 1) / s
        val diagLow = sqrt((lw * lw + lh * lh).toDouble())
        val rc = max(2, (0.012 * diagLow).roundToInt())
        val attached = BooleanArray(k)
        attached[main] = true
        val mainZone = dilate(lowOfSub(subs[main], w, h, s, lw, lh), lw, lh, rc)
        for (si in 0 until k) {
            if (si == main || !isPerson[si]) continue
            val lo = lowOfSub(subs[si], w, h, s, lw, lh)
            var touch = 0
            for (c in lo.indices) if (lo[c] && mainZone[c]) touch++
            if (touch >= 3) attached[si] = true
        }
        val layer = FloatArray(n)
        for (si in 0 until k) {
            if (!attached[si]) continue
            val m = subs[si]
            for (ly in 0 until m.h) {
                val y = m.y0 + ly
                if (y < 0 || y >= h) continue
                for (lx in 0 until m.w) {
                    val x = m.x0 + lx
                    if (x < 0 || x >= w) continue
                    val v = m.v[ly * m.w + lx]
                    val i = y * w + x
                    if (v > layer[i]) layer[i] = v
                }
            }
        }

        // مناطق الرأس (للشعر): من الوجوه اللي تخص الشخص، وإلا تقدير من أعلى الجسم
        val heads = ArrayList<IntArray>()
        for (f in faces) {
            val cx = ((f[0] + f[2]) / 2).coerceIn(0, w - 1)
            val cy = ((f[1] + f[3]) / 2).coerceIn(0, h - 1)
            if (layer[cy * w + cx] < 0.4f) continue
            val fw = f[2] - f[0]
            val fh = f[3] - f[1]
            val hl = (f[0] - (0.5f * fw).toInt()).coerceIn(0, w)
            val ht = (f[1] - (0.8f * fh).toInt()).coerceIn(0, h)
            val hr = (f[2] + (0.5f * fw).toInt()).coerceIn(0, w)
            val hb = (f[3] + (0.6f * fh).toInt()).coerceIn(0, h)
            if (hr > hl && hb > ht) heads.add(intArrayOf(hl, ht, hr, hb))
        }
        if (heads.isEmpty()) {
            var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
            for (y in 0 until h) for (x in 0 until w) if (layer[y * w + x] >= 0.5f) {
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
            }
            if (x1 > x0 && (y1 - y0) >= 1.3f * (x1 - x0)) {
                val bw = x1 - x0
                heads.add(intArrayOf(x0 + (0.2f * bw).toInt(), y0, x1 - (0.2f * bw).toInt(), y0 + (0.2f * (y1 - y0)).toInt()))
            }
        }
        // استرجاع خصل الشعر من خريطة الشخص (داخل منطقة الرأس فقط، عشان ما ندخّل هالة)
        if (selfie != null) {
            for (r in heads) {
                for (y in r[1] until r[3]) for (x in r[0] until r[2]) {
                    val i = y * w + x
                    val sv = selfie[i]
                    if (sv >= 0.7f) {
                        val c = min(0.9f, sv)
                        if (c > layer[i]) layer[i] = c
                    }
                }
            }
        }
        return PersonInfo(true, layer, heads)
    }

    /* ------------------------------ 2) تمريرة ثانية: شيل الشخص ------------------------------ */

    /**
     * ننسخ الصورة ونمحي الشخص منها (نعبّي مكانه بتدرّج أفقي من اللي حواليه)،
     * فالنموذج، بعد ما ما عاد الشخص يسرق الانتباه، يقدر يلقى السيارة/الكرسي/الوردة كأغراض مستقلة.
     */
    fun eraseForSecondPass(px: IntArray, w: Int, h: Int, person: FloatArray): IntArray {
        val out = px.copyOf()
        val hole = BooleanArray(w * h) { person[it] >= 0.2f }
        val big = dilate(hole, w, h, 2)
        for (y in 0 until h) {
            val row = y * w
            var x = 0
            while (x < w) {
                if (!big[row + x]) { x++; continue }
                var e = x
                while (e < w && big[row + e]) e++
                val hasL = x > 0
                val hasR = e < w
                val cl = if (hasL) px[row + x - 1] else 0
                val cr = if (hasR) px[row + e] else 0
                for (xx in x until e) {
                    out[row + xx] = when {
                        hasL && hasR -> {
                            val t = (xx - x + 1).toFloat() / (e - x + 1)
                            val r = (((cl shr 16) and 255) * (1 - t) + ((cr shr 16) and 255) * t).toInt()
                            val g = (((cl shr 8) and 255) * (1 - t) + ((cr shr 8) and 255) * t).toInt()
                            val b = ((cl and 255) * (1 - t) + (cr and 255) * t).toInt()
                            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                        hasL -> cl
                        hasR -> cr
                        else -> if (y > 0) out[row - w + xx] else 0xFF808080.toInt()
                    }
                }
                x = e
            }
        }
        return out
    }

    /* ------------------------------ 3) التركيب ------------------------------ */

    fun compose(
        w: Int, h: Int, px: IntArray, fg: FloatArray, subjects: List<SubMask>, info: PersonInfo,
        subjects2: List<SubMask>, mode: Int, namer: RegionNamer?
    ): CutResult {
        val n = w * h
        val conf = FloatArray(n)
        val included = ArrayList<String>()
        if (!info.found) {
            System.arraycopy(fg, 0, conf, 0, n)
        } else {
            System.arraycopy(info.layer, 0, conf, 0, n)
            if (mode >= MODE_OBJECTS) {
                val s = scaleFor(w, h)
                val lw = (w + s - 1) / s
                val lh = (h + s - 1) / s
                val accepted = BooleanArray(lw * lh)
                addObjects(w, h, s, lw, lh, conf, info, subjects, subjects2, fg, namer, included, accepted)
                if (mode >= MODE_SURFACES) addSurfaces(w, h, s, lw, lh, px, conf, info, namer, included, accepted)
            }
        }
        val head = BooleanArray(n)
        for (r in info.heads) for (y in r[1] until r[3]) for (x in r[0] until r[2]) head[y * w + x] = true
        val argb = refine(w, h, px, conf, if (info.found) info.layer else null, head)
        return CutResult(argb, included.distinct(), info.found)
    }

    /* ------------------------------ الأغراض الملامسة ------------------------------ */

    private fun addObjects(
        w: Int, h: Int, s: Int, lw: Int, lh: Int, conf: FloatArray, info: PersonInfo,
        subjects: List<SubMask>, subjects2: List<SubMask>, fg: FloatArray, namer: RegionNamer?,
        included: MutableList<String>, accepted: BooleanArray
    ) {
        val ln = lw * lh
        val pAvg = downAvg(info.layer, w, h, s, lw, lh)
        val pLow = BooleanArray(ln) { pAvg[it] >= 0.4f }
        var pArea = 0
        for (c in 0 until ln) if (pLow[c]) pArea++
        val diagLow = sqrt((lw * lw + lh * lh).toDouble())
        val rc = max(2, (0.012 * diagLow).roundToInt())
        val zone = dilate(pLow, lw, lh, rc)
        val minCells = max(10, (ln * 0.0008).toInt())

        // مرشّح واحد: low = خلاياه (بدون الشخص)، paste = كيف ننسخه لخريطة الثقة
        fun consider(low: BooleanArray, inside: (Int, Int) -> Boolean, paste: () -> Unit) {
            var area = 0
            var contact = 0
            var overlap = 0
            var bx0 = lw; var by0 = lh; var bx1 = -1; var by1 = -1
            for (c in 0 until ln) {
                if (!low[c]) continue
                area++
                if (zone[c]) contact++
                if (accepted[c]) overlap++
                val x = c % lw
                val y = c / lw
                if (x < bx0) bx0 = x; if (x > bx1) bx1 = x; if (y < by0) by0 = y; if (y > by1) by1 = y
            }
            if (area < minCells) return
            if (overlap * 10 >= area * 6) return
            if (area > 8 * max(1, pArea) || area > 0.7f * ln) return
            val contactLen = contact.toFloat() / rc
            if (contactLen < max(3f, 0.10f * sqrt(area.toFloat()))) return
            val crop = RegionCrop(
                bx0 * s, by0 * s, min(w, (bx1 + 1) * s), min(h, (by1 + 1) * s), inside
            )
            val key = verdict(namer, crop, false) ?: return
            paste()
            for (c in 0 until ln) if (low[c]) accepted[c] = true
            included.add(key)
        }

        fun subLow(m: SubMask): BooleanArray {
            val lo = lowOfSub(m, w, h, s, lw, lh)
            for (c in 0 until ln) if (pLow[c]) lo[c] = false
            return lo
        }

        fun pasteSub(m: SubMask) {
            for (ly in 0 until m.h) {
                val y = m.y0 + ly
                if (y < 0 || y >= h) continue
                for (lx in 0 until m.w) {
                    val x = m.x0 + lx
                    if (x < 0 || x >= w) continue
                    val v = m.v[ly * m.w + lx]
                    val i = y * w + x
                    if (v > conf[i]) conf[i] = v
                }
            }
        }

        // أ) الأغراض اللي فصلها النموذج من أول تمريرة (اللي مو الشخص نفسه)
        for (m in subjects) {
            val lo = subLow(m)
            // لو القناع كله هو الشخص تقريباً نتجاوزه
            var inPerson = 0
            var tot = 0
            for (c in 0 until ln) {
                val raw = lowOfSubCell(m, w, h, s, lw, c)
                if (raw) { tot++; if (pLow[c]) inPerson++ }
            }
            if (tot == 0 || inPerson * 10 >= tot * 8) continue
            consider(lo, { x, y -> m.at(x, y) >= 0.5f }) { pasteSub(m) }
        }

        // ب) أي شي بارز في الخريطة العامة ما انفصل كغرض: نفصله لمكوّنات ونقيّم كل واحد
        val fgAvg = downAvg(fg, w, h, s, lw, lh)
        val rest = BooleanArray(ln) { fgAvg[it] >= 0.4f && !pLow[it] && !accepted[it] }
        val (lab, cnt) = components(rest, lw, lh)
        for (id in 1..cnt) {
            val lo = BooleanArray(ln) { lab[it] == id }
            val gate = dilate(lo, lw, lh, 1)
            consider(lo, { x, y -> fg[y * w + x] >= 0.5f && gate[(y / s) * lw + x / s] }) {
                for (y in 0 until h) {
                    val row = y * w
                    val lrow = (y / s) * lw
                    for (x in 0 until w) {
                        if (gate[lrow + x / s]) {
                            val v = fg[row + x]
                            if (v > conf[row + x]) conf[row + x] = v
                        }
                    }
                }
            }
        }

        // ج) التمريرة الثانية (بعد شيل الشخص): السيارة/الكرسي اللي كانت مخفية بظل الشخص
        for (m in subjects2) {
            val lo = subLow(m)
            consider(lo, { x, y -> m.at(x, y) >= 0.5f }) { pasteSub(m) }
        }
    }

    private fun lowOfSubCell(m: SubMask, w: Int, h: Int, s: Int, lw: Int, c: Int): Boolean {
        val lx = c % lw
        val ly = c / lw
        for (sy in 0..1) for (sx in 0..1) {
            val x = min(w - 1, lx * s + (s * (1 + 2 * sx)) / 4)
            val y = min(h - 1, ly * s + (s * (1 + 2 * sy)) / 4)
            if (m.at(x, y) >= 0.5f) return true
        }
        return false
    }

    /* ------------------------------ الأسطح (جدار...) ------------------------------ */

    private fun addSurfaces(
        w: Int, h: Int, s: Int, lw: Int, lh: Int, px: IntArray, conf: FloatArray, info: PersonInfo,
        namer: RegionNamer?, included: MutableList<String>, accepted: BooleanArray
    ) {
        val ln = lw * lh
        val pAvg = downAvg(info.layer, w, h, s, lw, lh)
        val pLow = BooleanArray(ln) { pAvg[it] >= 0.4f }
        var py0 = lh; var py1 = -1
        for (c in 0 until ln) if (pLow[c]) { val y = c / lw; if (y < py0) py0 = y; if (y > py1) py1 = y }
        if (py1 < py0) return
        val pHeight = max(1, py1 - py0 + 1)

        // لون كل خلية + حواف
        val cr = FloatArray(ln); val cg = FloatArray(ln); val cb = FloatArray(ln)
        for (ly in 0 until lh) for (lx in 0 until lw) {
            var sr = 0; var sg = 0; var sb = 0; var cnt = 0
            val y1 = min(h, (ly + 1) * s)
            val x1 = min(w, (lx + 1) * s)
            for (y in ly * s until y1) for (x in lx * s until x1) {
                val p = px[y * w + x]
                sr += (p shr 16) and 255; sg += (p shr 8) and 255; sb += p and 255; cnt++
            }
            val c = ly * lw + lx
            if (cnt > 0) { cr[c] = sr.toFloat() / cnt; cg[c] = sg.toFloat() / cnt; cb[c] = sb.toFloat() / cnt }
        }
        val luma = FloatArray(ln) { 0.299f * cr[it] + 0.587f * cg[it] + 0.114f * cb[it] }
        val edge = BooleanArray(ln)
        for (ly in 1 until lh - 1) for (lx in 1 until lw - 1) {
            val c = ly * lw + lx
            val g = abs(luma[c + 1] - luma[c - 1]) + abs(luma[c + lw] - luma[c - lw])
            edge[c] = g > 26f
        }
        val blocked = BooleanArray(ln) { pLow[it] || accepted[it] }
        val zone = dilate(pLow, lw, lh, 2)
        val visited = BooleanArray(ln)
        val tol = 22f
        val maxCells = (0.55f * ln).toInt()
        val minCells = max(20, (ln * 0.01).toInt())
        val queue = IntArray(ln)

        // نجمع كل الأسطح المقبولة ونأخذ الأفضل فقط (أطول ملامسة للشخص)، عشان ما ناخذ الخلفية كلها
        class Surf(val contactLen: Float, val members: List<Int>, val reg: BooleanArray, val mr: Float, val mg: Float, val mb: Float, val key: String)
        var best: Surf? = null

        for (seed in 0 until ln) {
            if (visited[seed] || blocked[seed] || !zone[seed] || edge[seed]) continue
            var qh = 0
            var qt = 0
            val members = ArrayList<Int>()
            var sr = 0f; var sg = 0f; var sb = 0f
            queue[qt++] = seed
            visited[seed] = true
            var tooBig = false
            while (qh < qt) {
                val c = queue[qh++]
                members.add(c)
                sr += cr[c]; sg += cg[c]; sb += cb[c]
                if (members.size > maxCells) { tooBig = true; break }
                val mr = sr / members.size; val mg = sg / members.size; val mb = sb / members.size
                val x = c % lw
                val y = c / lw
                for (d in 0 until 4) {
                    val nc = when (d) {
                        0 -> if (x > 0) c - 1 else -1
                        1 -> if (x < lw - 1) c + 1 else -1
                        2 -> if (y > 0) c - lw else -1
                        else -> if (y < lh - 1) c + lw else -1
                    }
                    if (nc < 0 || visited[nc] || blocked[nc] || edge[nc]) continue
                    val dr = cr[nc] - mr; val dg = cg[nc] - mg; val db = cb[nc] - mb
                    if (sqrt(dr * dr + dg * dg + db * db) > tol) continue
                    visited[nc] = true
                    queue[qt++] = nc
                }
            }
            if (tooBig) continue
            val area = members.size
            if (area < minCells) continue
            val reg = BooleanArray(ln)
            var contact = 0
            var footContact = 0
            var topTouch = 0
            var lumaSum = 0f; var lumaSq = 0f
            for (c in members) {
                reg[c] = true
                lumaSum += luma[c]; lumaSq += luma[c] * luma[c]
                val y = c / lw
                if (y == 0) topTouch++
                if (zone[c]) {
                    contact++
                    if (y >= py1 - 0.15f * pHeight) footContact++
                }
            }
            val contactLen = contact / 2f
            if (contactLen < max(5f, 0.10f * sqrt(area.toFloat()))) continue
            if (footContact >= 0.6f * contact) continue                    // أرضية تحت القدمين
            val mean = lumaSum / area
            val variance = lumaSq / area - mean * mean
            if (variance > 28f * 28f) continue                             // مو سطح أملس
            val mr = sr / members.size.coerceAtLeast(1)
            val mg = sg / members.size.coerceAtLeast(1)
            val mb = sb / members.size.coerceAtLeast(1)
            var bx0 = lw; var by0 = lh; var bx1 = -1; var by1 = -1
            for (c in members) {
                val x = c % lw; val y = c / lw
                if (x < bx0) bx0 = x; if (x > bx1) bx1 = x; if (y < by0) by0 = y; if (y > by1) by1 = y
            }
            val crop = RegionCrop(bx0 * s, by0 * s, min(w, (bx1 + 1) * s), min(h, (by1 + 1) * s)) { x, y ->
                reg[(y / s) * lw + x / s]
            }
            val key = verdict(namer, crop, true) ?: continue
            if (topTouch >= 0.25f * lw && key != "wall" && mb > mr + 12f && mb > mg) continue   // سماء غالباً
            if (best == null || contactLen > best!!.contactLen) best = Surf(contactLen, members, reg, mr, mg, mb, key)
        }

        val b = best ?: return
        // لصق: الداخل كله، والحدود بفحص اللون على مستوى البكسل
        val inner = erode(b.reg, lw, lh, 1)
        val outer = dilate(b.reg, lw, lh, 1)
        val tolFull = tol * 1.5f
        for (y in 0 until h) {
            val lrow = (y / s) * lw
            for (x in 0 until w) {
                val c = lrow + x / s
                val i = y * w + x
                if (!outer[c] || info.layer[i] >= 0.5f) continue
                if (inner[c]) { conf[i] = 1f; continue }
                val p = px[i]
                val dr = ((p shr 16) and 255) - b.mr
                val dg = ((p shr 8) and 255) - b.mg
                val db = (p and 255) - b.mb
                if (sqrt(dr * dr + dg * dg + db * db) <= tolFull) conf[i] = 1f
            }
        }
        for (c in b.members) accepted[c] = true
        included.add(b.key)
    }

    /* ------------------------------ 4) صقل القص ------------------------------ */

    private fun minPass(src: ByteArray, dst: ByteArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        for (y in 0 until h) for (x in 0 until w) {
            var m = 255
            if (horizontal) {
                for (k in max(0, x - r)..min(w - 1, x + r)) { val v = src[y * w + k].toInt() and 0xFF; if (v < m) m = v }
            } else {
                for (k in max(0, y - r)..min(h - 1, y + r)) { val v = src[k * w + x].toInt() and 0xFF; if (v < m) m = v }
            }
            dst[y * w + x] = m.toByte()
        }
    }

    private fun maxPass(src: ByteArray, dst: ByteArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0
            if (horizontal) {
                for (k in max(0, x - r)..min(w - 1, x + r)) { val v = src[y * w + k].toInt() and 0xFF; if (v > m) m = v }
            } else {
                for (k in max(0, y - r)..min(h - 1, y + r)) { val v = src[k * w + x].toInt() and 0xFF; if (v > m) m = v }
            }
            dst[y * w + x] = m.toByte()
        }
    }

    private fun boxPass(src: ByteArray, dst: ByteArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            var cnt = 0
            if (horizontal) {
                for (k in max(0, x - r)..min(w - 1, x + r)) { sum += src[y * w + k].toInt() and 0xFF; cnt++ }
            } else {
                for (k in max(0, y - r)..min(h - 1, y + r)) { sum += src[k * w + x].toInt() and 0xFF; cnt++ }
            }
            dst[y * w + x] = (sum / cnt).toByte()
        }
    }

    private fun boxBlurF(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (x in 0..min(w - 1, r)) sum += src[row + x]
            for (x in 0 until w) {
                tmp[row + x] = sum
                val add = x + r + 1
                if (add < w) sum += src[row + add]
                val rem = x - r
                if (rem >= 0) sum -= src[row + rem]
            }
        }
        for (x in 0 until w) {
            var sum = 0f
            for (y in 0..min(h - 1, r)) sum += tmp[y * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum
                val add = y + r + 1
                if (add < h) sum += tmp[add * w + x]
                val rem = y - r
                if (rem >= 0) sum -= tmp[rem * w + x]
            }
        }
        return out
    }

    private fun refine(w: Int, h: Int, px: IntArray, conf: FloatArray, personLayer: FloatArray?, head: BooleanArray): IntArray {
        val n = w * h

        // 1) شدّ القناع: الرأس (الشعر) نخلي حدّه أوسع عشان ما نقص الخصلات
        val a = ByteArray(n)
        for (i in 0 until n) {
            val lo = if (head[i]) 0.20f else 0.35f
            val hi = if (head[i]) 0.65f else 0.85f
            val t = ((conf[i] - lo) / (hi - lo)).coerceIn(0f, 1f)
            val sm = t * t * (3f - 2f * t)
            a[i] = (sm * 255f + 0.5f).toInt().toByte()
        }
        val soft = a.copyOf()
        val r = if (max(w, h) > 2000) 2 else 1
        val tmp = ByteArray(n)
        minPass(a, tmp, w, h, r, true)
        minPass(tmp, a, w, h, r, false)
        // الرأس والأغراض (سيقان الورد الرفيعة...) ما ننحّفها
        for (i in 0 until n) {
            val isObject = personLayer != null && personLayer[i] < 0.5f && conf[i] >= 0.35f
            if (head[i] || isObject) a[i] = soft[i]
        }
        boxPass(a, tmp, w, h, 1, true)
        boxPass(tmp, a, w, h, 1, false)

        // 2) تحسين الحافة بلون الشخص مقابل لون الخلفية القريبين (شعر، أطراف ملابس)
        mattingRefine(w, h, px, a, head)

        // 3) ثقوب صغيرة داخل الشخص وبقع زائدة
        cleanup(w, h, a, conf)

        // 4) تنظيف لون الحواف (إزالة هالة لون الخلفية)
        val out = px.copyOf()
        decontaminate(w, h, out, a)
        for (i in 0 until n) {
            val al = a[i].toInt() and 0xFF
            out[i] = if (al == 0) 0 else (al shl 24) or (out[i] and 0xFFFFFF)
        }
        return out
    }

    private fun mattingRefine(w: Int, h: Int, px: IntArray, a: ByteArray, head: BooleanArray) {
        val n = w * h
        val rb = (max(w, h) * 0.004).roundToInt().coerceIn(2, 6)
        val bin = BooleanArray(n) { (a[it].toInt() and 0xFF) >= 128 }
        val dil = dilate(bin, w, h, rb)
        val ero = erode(bin, w, h, rb)
        // حول الرأس نوسّع شريط الحافة أكثر عشان نلقط خصل الشعر الشاردة
        val rbh = min(18, rb * 3)
        val dilHead = dilate(bin, w, h, rbh)
        // لون الشخص نأخذه من الطبقة القريبة من الحافة فقط (لون الشعر/الكم عند الحافة مو متوسط الوجه والقميص)
        val eroDeep = erode(bin, w, h, rb * 3)

        val sc = max(1, ceil(max(w, h) / 640.0).toInt())
        val lw = (w + sc - 1) / sc
        val lh = (h + sc - 1) / sc
        val ln = lw * lh
        val fw = FloatArray(ln); val fr = FloatArray(ln); val fgc = FloatArray(ln); val fb = FloatArray(ln)
        val bw = FloatArray(ln); val br = FloatArray(ln); val bgc = FloatArray(ln); val bb = FloatArray(ln)
        for (y in 0 until h) {
            val lrow = (y / sc) * lw
            for (x in 0 until w) {
                val i = y * w + x
                val p = px[i]
                val c = lrow + x / sc
                if (ero[i]) {
                    if (eroDeep[i]) continue
                    fw[c] += 1f; fr[c] += ((p shr 16) and 255).toFloat(); fgc[c] += ((p shr 8) and 255).toFloat(); fb[c] += (p and 255).toFloat()
                } else if (!dil[i]) {
                    bw[c] += 1f; br[c] += ((p shr 16) and 255).toFloat(); bgc[c] += ((p shr 8) and 255).toFloat(); bb[c] += (p and 255).toFloat()
                }
            }
        }
        val rl = ceil((3 * rb + 8) / sc.toDouble()).toInt().coerceAtLeast(2)
        val fW = boxBlurF(fw, lw, lh, rl); val fR = boxBlurF(fr, lw, lh, rl); val fG = boxBlurF(fgc, lw, lh, rl); val fB = boxBlurF(fb, lw, lh, rl)
        val bW = boxBlurF(bw, lw, lh, rl); val bR = boxBlurF(br, lw, lh, rl); val bG = boxBlurF(bgc, lw, lh, rl); val bB = boxBlurF(bb, lw, lh, rl)
        val minW = 2f * sc * sc

        for (y in 0 until h) {
            val lrow = (y / sc) * lw
            for (x in 0 until w) {
                val i = y * w + x
                if (ero[i]) continue
                if (!dil[i] && !(head[i] && dilHead[i])) continue   // خارج شريط الحافة
                val c = lrow + x / sc
                if (fW[c] < minW || bW[c] < minW) continue
                val f0 = fR[c] / fW[c]; val f1 = fG[c] / fW[c]; val f2 = fB[c] / fW[c]
                val b0 = bR[c] / bW[c]; val b1 = bG[c] / bW[c]; val b2 = bB[c] / bW[c]
                val d0 = f0 - b0; val d1 = f1 - b1; val d2 = f2 - b2
                val sep2 = d0 * d0 + d1 * d1 + d2 * d2
                if (sep2 < 50f * 50f) continue
                val p = px[i]
                val c0 = ((p shr 16) and 255) - b0
                val c1 = ((p shr 8) and 255) - b1
                val c2 = (p and 255) - b2
                val t = (c0 * d0 + c1 * d1 + c2 * d2) / sep2
                val e0 = c0 - t * d0; val e1 = c1 - t * d1; val e2 = c2 - t * d2
                val sep = sqrt(sep2)
                val lim = 0.25f * sep + 14f
                if (e0 * e0 + e1 * e1 + e2 * e2 > lim * lim) continue
                val ac = t.coerceIn(0f, 1f)
                var wg = ((sep - 50f) / 80f).coerceIn(0f, 1f) * (if (head[i]) 0.85f else 0.45f)
                val al = (a[i].toInt() and 0xFF) / 255f
                // نرفع الشفافية (نلقط خصلة/طرف) فقط لو اللون يقول بقوة إنه من الشخص؛ ونخفضها (ننظف هالة) بلا شرط
                if (ac > al) {
                    if (ac < 0.5f) continue
                    wg *= (ac - 0.5f) * 2f
                }
                a[i] = (((al * (1f - wg)) + ac * wg) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
    }

    private fun cleanup(w: Int, h: Int, a: ByteArray, conf: FloatArray) {
        val n = w * h
        val s = scaleFor(w, h)
        val lw = (w + s - 1) / s
        val lh = (h + s - 1) / s
        val queue = IntArray(n)
        val lab = IntArray(n)

        // بقع زائدة: مكوّنات صغيرة معزولة عن الجسم الرئيسي
        var count = 0
        val sizes = ArrayList<Int>()
        sizes.add(0)
        val firstPix = ArrayList<Int>()
        firstPix.add(0)
        for (start in 0 until n) {
            if ((a[start].toInt() and 0xFF) < 128 || lab[start] != 0) continue
            count++
            var qh = 0
            var qt = 0
            queue[qt++] = start
            lab[start] = count
            while (qh < qt) {
                val i = queue[qh++]
                val x = i % w
                val y = i / w
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (lab[j] == 0 && (a[j].toInt() and 0xFF) >= 128) { lab[j] = count; queue[qt++] = j }
                }
            }
            sizes.add(qt)
            firstPix.add(start)
        }
        if (count > 1) {
            var main = 1
            for (id in 2..count) if (sizes[id] > sizes[main]) main = id
            val mainLow = BooleanArray(lw * lh)
            for (i in 0 until n) if (lab[i] == main) mainLow[(i / w / s) * lw + (i % w) / s] = true
            val near = dilate(mainLow, lw, lh, max(2, (0.015 * sqrt((lw * lw + lh * lh).toDouble())).roundToInt()))
            val specMin = max(40, (n * 0.0003).toInt())
            val kill = BooleanArray(count + 1)
            for (id in 1..count) {
                if (id == main || sizes[id] >= specMin) continue
                val p = firstPix[id]
                if (!near[(p / w / s) * lw + (p % w) / s]) kill[id] = true
            }
            for (i in 0 until n) if (lab[i] > 0 && kill[lab[i]]) a[i] = 0
        }

        // ثقوب: خلفية محاطة بالكامل بالشخص (ما توصل للحدود) وصغيرة
        java.util.Arrays.fill(lab, 0)
        var qh = 0
        var qt = 0
        fun seedOutside(i: Int) {
            if ((a[i].toInt() and 0xFF) < 128 && lab[i] == 0) { lab[i] = -1; queue[qt++] = i }
        }
        for (x in 0 until w) { seedOutside(x); seedOutside((h - 1) * w + x) }
        for (y in 0 until h) { seedOutside(y * w); seedOutside(y * w + w - 1) }
        while (qh < qt) {
            val i = queue[qh++]
            val x = i % w
            val y = i / w
            if (x > 0) seedOutside(i - 1)
            if (x < w - 1) seedOutside(i + 1)
            if (y > 0) seedOutside(i - w)
            if (y < h - 1) seedOutside(i + w)
        }
        for (start in 0 until n) {
            if ((a[start].toInt() and 0xFF) >= 128 || lab[start] != 0) continue
            qh = 0
            qt = 0
            queue[qt++] = start
            lab[start] = 1
            var sumConf = 0.0
            while (qh < qt) {
                val i = queue[qh++]
                sumConf += conf[i]
                val x = i % w
                val y = i / w
                if (x > 0 && lab[i - 1] == 0 && (a[i - 1].toInt() and 0xFF) < 128) { lab[i - 1] = 1; queue[qt++] = i - 1 }
                if (x < w - 1 && lab[i + 1] == 0 && (a[i + 1].toInt() and 0xFF) < 128) { lab[i + 1] = 1; queue[qt++] = i + 1 }
                if (y > 0 && lab[i - w] == 0 && (a[i - w].toInt() and 0xFF) < 128) { lab[i - w] = 1; queue[qt++] = i - w }
                if (y < h - 1 && lab[i + w] == 0 && (a[i + w].toInt() and 0xFF) < 128) { lab[i + w] = 1; queue[qt++] = i + w }
            }
            val size = qt
            val meanConf = sumConf / size
            if (size <= n * 0.001 || (size <= n * 0.004 && meanConf >= 0.3)) {
                for (q in 0 until qt) a[queue[q]] = 255.toByte()
            }
        }
    }

    /** نبدّل لون بكسلات الحافة بلون الشخص من الداخل فتختفي الحواف البيضاء/الملوّنة */
    private fun decontaminate(w: Int, h: Int, px: IntArray, a: ByteArray) {
        val n = w * h
        val state = ByteArray(n)
        for (i in 0 until n) if ((a[i].toInt() and 0xFF) >= 245) state[i] = 1
        for (pass in 0 until 5) {
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val i = row + x
                    if (state[i].toInt() != 0 || a[i].toInt() == 0) continue
                    var rs = 0; var gs = 0; var bs = 0; var cnt = 0
                    val y0 = if (y > 0) y - 1 else y
                    val y1 = if (y < h - 1) y + 1 else y
                    val x0 = if (x > 0) x - 1 else x
                    val x1 = if (x < w - 1) x + 1 else x
                    for (yy in y0..y1) for (xx in x0..x1) {
                        val j = yy * w + xx
                        if (state[j].toInt() == 1) {
                            val c = px[j]
                            rs += (c shr 16) and 0xFF; gs += (c shr 8) and 0xFF; bs += c and 0xFF; cnt++
                        }
                    }
                    if (cnt > 0) {
                        px[i] = (0xFF shl 24) or ((rs / cnt) shl 16) or ((gs / cnt) shl 8) or (bs / cnt)
                        state[i] = 2
                    }
                }
            }
            for (i in 0 until n) if (state[i].toInt() == 2) state[i] = 1
        }
    }
}
