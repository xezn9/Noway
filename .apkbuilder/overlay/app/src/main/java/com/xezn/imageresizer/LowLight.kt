package com.xezn.imageresizer

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * تحسين الإضاءة الضعيفة، يُطبّق فقط على النسخة اللي تشوفها النماذج.
 * الصورة الناتجة للمستخدم تبقى بألوانها الأصلية.
 */
object LowLight {
    /** متوسط سطوع أقل من هذا = صورة معتمة */
    private const val DARK = 0.28f

    private fun luma(c: Int): Float =
        0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)

    fun isDark(px: IntArray): Boolean {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i < px.size) {
            sum += luma(px[i])
            count++
            i += 7
        }
        return count > 0 && sum / count / 255.0 < DARK
    }

    /** يعدّل البكسلات بمكانها: تنقية التشويش، ثم رفع السطوع، ثم إضاءة الظلال */
    fun enhance(px: IntArray, w: Int, h: Int) {
        val n = w * h
        val ch = Array(3) { k ->
            val shift = 16 - 8 * k
            boxBlur(FloatArray(n) { ((px[it] shr shift) and 0xFF).toFloat() }, w, h, 1)
        }

        // 1) رفع السطوع حسب أفتح 1% من الصورة، ثم gamma
        val hist = IntArray(256)
        for (i in 0 until n) {
            val y = 0.299f * ch[0][i] + 0.587f * ch[1][i] + 0.114f * ch[2][i]
            hist[y.toInt().coerceIn(0, 255)]++
        }
        var top = 255
        var above = 0
        while (top > 16) {
            above += hist[top]
            if (above > n / 100) break
            top--
        }
        val gain = 255f / top
        var mean = 0.0
        for (i in 0 until n) {
            for (k in 0..2) ch[k][i] = min(255f, ch[k][i] * gain)
            mean += 0.299f * ch[0][i] + 0.587f * ch[1][i] + 0.114f * ch[2][i]
        }
        val m = (mean / n / 255.0).toFloat().coerceIn(0.02f, 0.98f)
        val gamma = (ln(0.55f) / ln(m)).coerceIn(0.45f, 1f)
        val lut = FloatArray(256) { (it / 255f).pow(gamma) }
        for (k in 0..2) for (i in 0 until n) ch[k][i] = lut[ch[k][i].toInt().coerceIn(0, 255)]

        // 2) إضاءة المناطق المظللة أكثر من المناطق المضيئة
        val lum = FloatArray(n) { 0.299f * ch[0][it] + 0.587f * ch[1][it] + 0.114f * ch[2][it] }
        val base = boxBlur(lum, w, h, max(w, h) / 32)
        val half = ln(0.5f)
        for (i in 0 until n) {
            val g = (half / ln(base[i].coerceIn(0.02f, 0.9f))).coerceIn(0.35f, 1f)
            var out = 0xFF shl 24
            for (k in 0..2) {
                val v = (ch[k][i].pow(g) * 255f).toInt().coerceIn(0, 255)
                out = out or (v shl (16 - 8 * k))
            }
            px[i] = out
        }
    }

    /** متوسط مربّع بنصف قطر r (على مرحلتين، سرعته ثابتة مهما كان r) */
    private fun boxBlur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        if (r < 1) return src
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        val size = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (k in -r..r) sum += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / size
                sum += src[row + min(w - 1, x + r + 1)] - src[row + max(0, x - r)]
            }
        }
        for (x in 0 until w) {
            var sum = 0f
            for (k in -r..r) sum += tmp[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum / size
                sum += tmp[min(h - 1, y + r + 1) * w + x] - tmp[max(0, y - r) * w + x]
            }
        }
        return out
    }
}
