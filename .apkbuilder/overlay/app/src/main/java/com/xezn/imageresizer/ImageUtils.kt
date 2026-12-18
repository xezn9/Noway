package com.xezn.imageresizer

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.ImageDecoder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class LoadedImage(
    val uri: Uri,
    val name: String,
    val preview: Bitmap,
    val origW: Int,
    val origH: Int,
    val sizeBytes: Long,
    val sizeConventionSwapped: Boolean
)

data class SaveResult(val ok: Boolean, val message: String)

/** نتيجة تحويل الصيغة (تبويب الصيغة): حجم الملف الناتج وأبعاده عشان نعرض المقارنة */
data class ConvertResult(val ok: Boolean, val message: String, val outBytes: Long, val outW: Int, val outH: Int)

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "—"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}

object ImageUtils {

    private fun queryMeta(ctx: Context, uri: Uri): Pair<String, Long> {
        var name = "image"
        var size = -1L
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    if (!c.isNull(0)) name = c.getString(0) ?: "image"
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        } catch (_: Exception) {
        }
        if (size < 0) {
            try {
                ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { size = it.length }
            } catch (_: Exception) {
            }
        }
        return Pair(name.substringBeforeLast('.', name), size)
    }

    fun loadImage(ctx: Context, uri: Uri, maxPreview: Int = 1600): LoadedImage {
        val (name, size) = queryMeta(ctx, uri)
        var srcW = 0
        var srcH = 0
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
            srcW = info.size.width
            srcH = info.size.height
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val m = max(srcW, srcH)
            if (m > maxPreview) {
                val s = maxPreview.toFloat() / m
                decoder.setTargetSize(
                    max(1, (srcW * s).roundToInt()),
                    max(1, (srcH * s).roundToInt())
                )
            }
        }
        val swapped = (bmp.width >= bmp.height) != (srcW >= srcH)
        val origW = if (swapped) srcH else srcW
        val origH = if (swapped) srcW else srcH
        return LoadedImage(uri, name, bmp, origW, origH, size, swapped)
    }

    /** يقص من الصورة (center crop) بدل التمديد: يكبّرها/يصغّرها لتغطي w×h ثم يقص الزايد من الأطراف */
    fun decodeAt(ctx: Context, img: LoadedImage, w: Int, h: Int): Bitmap {
        val s = max(w.toDouble() / img.origW, h.toDouble() / img.origH)
        val sw = max(w, ceil(img.origW * s).toInt())
        val sh = max(h, ceil(img.origH * s).toInt())
        val tw = if (img.sizeConventionSwapped) sh else sw
        val th = if (img.sizeConventionSwapped) sw else sh
        var bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, img.uri)) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(tw, th)
        }
        if (bmp.width != sw || bmp.height != sh) bmp = Bitmap.createScaledBitmap(bmp, sw, sh, true)
        val x = ((sw - w) / 2).coerceAtLeast(0)
        val y = ((sh - h) / 2).coerceAtLeast(0)
        return if (sw == w && sh == h) bmp else Bitmap.createBitmap(bmp, x, y, w, h)
    }

    fun decodeFull(ctx: Context, uri: Uri, maxPixels: Long = 36_000_000L): Bitmap {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val px = info.size.width.toLong() * info.size.height.toLong()
            if (px > maxPixels) {
                val s = sqrt(maxPixels.toDouble() / px.toDouble())
                decoder.setTargetSize(
                    max(1, (info.size.width * s).toInt()),
                    max(1, (info.size.height * s).toInt())
                )
            }
        }
    }

    private fun flatten(src: Bitmap): Bitmap {
        if (!src.hasAlpha()) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.drawBitmap(src, 0f, 0f, null)
        return out
    }

    private fun encode(bmp: Bitmap, format: String, quality: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        val cf = if (format == "PNG") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        bmp.compress(cf, quality, bos)
        return bos.toByteArray()
    }

    fun exportResized(ctx: Context, img: LoadedImage, w: Int, h: Int, p: ExportPrefs): SaveResult {
        val decoded = decodeAt(ctx, img, w, h)
        val src = if (p.format == "PNG") decoded else flatten(decoded)
        val bytes = encode(src, p.format, 95)
        return save(ctx, bytes, img.name, p)
    }

    /* ---------------- تبويب الصيغة: PNG / JPG / WebP ---------------- */

    /** PNG: تكبير الأبعاد بهذا المعامل (بدون فقد جودة)، مع حد أقصى للبكسلات عشان الذاكرة */
    const val PNG_UPSCALE = 2.0
    private const val PNG_MAX_PIXELS = 36_000_000L
    private const val PNG_MAX_SIDE = 12_000
    private const val JPG_QUALITY = 85
    private const val WEBP_QUALITY = 80

    /** الأبعاد الجديدة لصيغة PNG (تكبير 2× بحد أقصى 36 مليون بكسل و12000 بكسل للضلع). لو ما ينفع التكبير ترجّع الأصلية */
    fun pngUpscaleSize(w: Int, h: Int): Pair<Int, Int> {
        if (w < 1 || h < 1) return Pair(w, h)
        var s = PNG_UPSCALE
        s = min(s, sqrt(PNG_MAX_PIXELS.toDouble() / (w.toLong() * h.toLong()).toDouble()))
        s = min(s, PNG_MAX_SIDE.toDouble() / max(w, h))
        if (s < 1.1) return Pair(w, h)
        return Pair(max(w + 1, (w * s).roundToInt()), max(h + 1, (h * s).roundToInt()))
    }

    /** تكبير ناعم على خطوات (كل خطوة أقصاها 1.5×) بفلتر عالي الجودة بدل قفزة وحدة */
    private fun upscaleSmooth(src: Bitmap, tw: Int, th: Int): Bitmap {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        var cur = src
        while (cur.width != tw || cur.height != th) {
            val nw = if (cur.width >= tw) tw else min(tw, max(cur.width + 1, (cur.width * 1.5).roundToInt()))
            val nh = if (cur.height >= th) th else min(th, max(cur.height + 1, (cur.height * 1.5).roundToInt()))
            val out = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(cur, null, Rect(0, 0, nw, nh), paint)
            if (cur !== src) cur.recycle()
            cur = out
        }
        return cur
    }

    /**
     * يحوّل الصورة للصيغة المطلوبة ويحفظها (حسب إعدادات الاسم والمجلد):
     *  - PNG : تكبير الأبعاد 2× وضغط بدون فقد (الدقة أعلى، والحجم أكبر)
     *  - JPG : نفس الأبعاد بجودة 85 (جودة جيدة وحجم جيد)، والشفافية تتحول لخلفية بيضاء
     *  - WEBP: نفس الأبعاد بجودة 80 (حجم أصغر ودقة عالية)، والشفافية محفوظة
     * الترميز يتم على ملف مؤقت (مو بالذاكرة) عشان الصور الكبيرة.
     */
    fun exportConverted(ctx: Context, img: LoadedImage, format: String, p: ExportPrefs): ConvertResult {
        val tmp = File(ctx.cacheDir, "convert_${System.nanoTime()}.tmp")
        try {
            var bmp = decodeFull(ctx, img.uri)
            when (format) {
                "PNG" -> {
                    val (tw, th) = pngUpscaleSize(bmp.width, bmp.height)
                    if (tw != bmp.width || th != bmp.height) {
                        val up = upscaleSmooth(bmp, tw, th)
                        bmp.recycle()
                        bmp = up
                    }
                }
                "JPG" -> {
                    val flat = flatten(bmp)
                    if (flat !== bmp) {
                        bmp.recycle()
                        bmp = flat
                    }
                }
            }
            val outW = bmp.width
            val outH = bmp.height
            val cf = when (format) {
                "PNG" -> Bitmap.CompressFormat.PNG
                "WEBP" -> Bitmap.CompressFormat.WEBP_LOSSY
                else -> Bitmap.CompressFormat.JPEG
            }
            val quality = when (format) {
                "PNG" -> 100
                "WEBP" -> WEBP_QUALITY
                else -> JPG_QUALITY
            }
            val encoded = BufferedOutputStream(FileOutputStream(tmp), 256 * 1024).use { bmp.compress(cf, quality, it) }
            if (!encoded) return ConvertResult(false, tr("فشل ترميز الصورة", "Failed to encode the image"), 0L, 0, 0)
            val total = tmp.length()
            val r = saveStream(ctx, img.name, p, total, format) { os ->
                FileInputStream(tmp).use { it.copyTo(os, 256 * 1024) }
            }
            return ConvertResult(r.ok, r.message, if (r.ok) total else 0L, outW, outH)
        } finally {
            runCatching { tmp.delete() }
        }
    }

    fun exportToSize(ctx: Context, img: LoadedImage, targetBytes: Long, p: ExportPrefs): SaveResult {
        var current = decodeFull(ctx, img.uri)
        if (p.format != "PNG") current = flatten(current)

        var best: ByteArray? = null
        var attempts = 0
        while (best == null && attempts < 14) {
            attempts++
            if (p.format == "PNG") {
                val bytes = encode(current, "PNG", 100)
                if (bytes.size.toLong() <= targetBytes) {
                    best = bytes
                } else {
                    current = shrink(current, targetBytes.toDouble() / bytes.size.toDouble()) ?: break
                }
            } else {
                var lo = 5
                var hi = 100
                var found: ByteArray? = null
                var lastSize = 0
                while (lo <= hi) {
                    val mid = (lo + hi) / 2
                    val bytes = encode(current, "JPG", mid)
                    lastSize = bytes.size
                    if (bytes.size.toLong() <= targetBytes) {
                        found = bytes
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }
                if (found != null) {
                    best = found
                } else {
                    current = shrink(current, targetBytes.toDouble() / max(1, lastSize).toDouble()) ?: break
                }
            }
        }
        val result = best ?: return SaveResult(false, tr("تعذر الوصول لهذا الحجم، جرّب حجماً أكبر", "Couldn't reach this size, try a larger one"))
        // الصورة الآن أقل من أو تساوي الحجم المطلوب بأعلى جودة ممكنة، والباقي نملأه بحشو غير مرئي
        // حتى يصير الملف بالضبط بالحجم المطلوب (بايت ببايت)، حتى لو أكبر من الأصل بكثير.
        val pad = targetBytes - result.size.toLong()
        return saveStream(ctx, img.name, p, targetBytes) { os ->
            if (p.format == "PNG") writePngPadded(result, pad, os) else writeJpegPadded(result, pad, os)
        }
    }

    private val ZERO_BLOCK = ByteArray(64 * 1024)

    private fun writeZeros(os: OutputStream, count: Long, crc: CRC32? = null) {
        var left = count
        while (left > 0L) {
            val n = minOf(left, ZERO_BLOCK.size.toLong()).toInt()
            os.write(ZERO_BLOCK, 0, n)
            crc?.update(ZERO_BLOCK, 0, n)
            left -= n
        }
    }

    private fun writeInt32(os: OutputStream, v: Long) {
        os.write(((v shr 24) and 0xFF).toInt())
        os.write(((v shr 16) and 0xFF).toInt())
        os.write(((v shr 8) and 0xFF).toInt())
        os.write((v and 0xFF).toInt())
    }

    /**
     * JPEG: نحط الحشو كمقاطع تعليق (COM, FF FE) مباشرة بعد بداية الملف (SOI)، وهي جزء رسمي من الصيغة
     * وكل البرامج تتجاهلها. كل مقطع حده 65535 بايت. لو الباقي أقل من 4 بايت (ما يكفي لمقطع) نحطه بعد نهاية الصورة.
     */
    private fun writeJpegPadded(base: ByteArray, pad: Long, os: OutputStream) {
        val startsOk = base.size > 4 && base[0] == 0xFF.toByte() && base[1] == 0xD8.toByte()
        if (pad <= 0L) {
            os.write(base)
            return
        }
        if (pad < 4L || !startsOk) {
            os.write(base)
            writeZeros(os, pad)
            return
        }
        os.write(base, 0, 2)
        var left = pad
        while (left > 0L) {
            var seg = minOf(left, 65535L)
            if (left - seg in 1L..3L) seg = left - 4L   // ما نخلي باقي 1-3 بايت لأن المقطع أقله 4
            os.write(0xFF)
            os.write(0xFE)
            val len = (seg - 2L).toInt()
            os.write(len shr 8)
            os.write(len and 0xFF)
            writeZeros(os, seg - 4L)
            left -= seg
        }
        os.write(base, 2, base.size - 2)
    }

    /**
     * PNG: نحط الحشو كمقطع (chunk) ثانوي خاص باسم xpAd قبل IEND، مع CRC صحيح، فالصورة تبقى سليمة.
     * أقل مقطع 12 بايت؛ لو الباقي أقل من هذا نحطه بعد نهاية الملف.
     */
    private fun writePngPadded(base: ByteArray, pad: Long, os: OutputStream) {
        val n = base.size
        val endsWithIend = n > 12 &&
            base[n - 8] == 'I'.code.toByte() && base[n - 7] == 'E'.code.toByte() &&
            base[n - 6] == 'N'.code.toByte() && base[n - 5] == 'D'.code.toByte()
        if (pad <= 0L) {
            os.write(base)
            return
        }
        if (pad < 12L || !endsWithIend) {
            os.write(base)
            writeZeros(os, pad)
            return
        }
        os.write(base, 0, n - 12)
        val dataLen = pad - 12L
        val type = byteArrayOf('x'.code.toByte(), 'p'.code.toByte(), 'A'.code.toByte(), 'd'.code.toByte())
        writeInt32(os, dataLen)
        os.write(type)
        val crc = CRC32()
        crc.update(type)
        writeZeros(os, dataLen, crc)
        writeInt32(os, crc.value)
        os.write(base, n - 12, 12)
    }

    private fun shrink(bmp: Bitmap, sizeRatio: Double): Bitmap? {
        val factor = (sqrt(sizeRatio) * 0.95).coerceIn(0.3, 0.9)
        val nw = (bmp.width * factor).roundToInt()
        val nh = (bmp.height * factor).roundToInt()
        if (nw < 16 || nh < 16) return null
        return Bitmap.createScaledBitmap(bmp, nw, nh, true)
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()

    fun save(ctx: Context, bytes: ByteArray, originalName: String, p: ExportPrefs): SaveResult =
        saveStream(ctx, originalName, p, bytes.size.toLong()) { it.write(bytes) }

    private fun sizeLabel(total: Long) = tr("${formatBytes(total)} = $total بايت", "${formatBytes(total)} = $total bytes")

    private fun uniqueFile(dir: File, base: String, ext: String): File {
        var f = File(dir, "$base.$ext")
        var i = 1
        while (f.exists()) {
            f = File(dir, "$base ($i).$ext")
            i++
        }
        return f
    }

    /** يحفظ مباشرة بمسار حقيقي (يحتاج إذن الوصول لكل الملفات). يرجّع null لو فشل عشان نرجع للتنزيلات */
    private fun saveToFolderPath(
        ctx: Context,
        path: String,
        base: String,
        ext: String,
        mime: String,
        totalBytes: Long,
        write: (OutputStream) -> Unit
    ): SaveResult? {
        val dir = File(path)
        if (!dir.isDirectory || !dir.canWrite()) return null
        val file = uniqueFile(dir, base, ext)
        return try {
            BufferedOutputStream(FileOutputStream(file), 256 * 1024).use { write(it) }
            // يظهر الملف بالمعرض مباشرة
            MediaScannerConnection.scanFile(ctx, arrayOf(file.absolutePath), arrayOf(mime), null)
            SaveResult(true, tr("تم الحفظ في المجلد المخصص (${sizeLabel(totalBytes)})", "Saved to the custom folder (${sizeLabel(totalBytes)})"))
        } catch (_: Exception) {
            runCatching { file.delete() }   // ملف ناقص: نحذفه
            null
        }
    }

    /** يحفظ الملف بالكتابة المباشرة (stream) عشان الأحجام الكبيرة (مئات الميجابايت) ما تملّي الذاكرة */
    fun saveStream(
        ctx: Context,
        originalName: String,
        p: ExportPrefs,
        totalBytes: Long,
        formatOverride: String? = null,
        write: (OutputStream) -> Unit
    ): SaveResult {
        val fmt = (formatOverride ?: p.format).uppercase(Locale.US)
        val ext = when (fmt) { "PNG" -> "png"; "WEBP" -> "webp"; else -> "jpg" }
        val mime = when (fmt) { "PNG" -> "image/png"; "WEBP" -> "image/webp"; else -> "image/jpeg" }
        val rawName = if (p.useCustomName && p.customName.isNotBlank()) p.customName else originalName
        val base = sanitize(rawName).ifBlank { "image" }

        var folderFailed = false
        if (p.useCustomFolder) {
            // المجلد المختار من المستعرض المدمج (مسار حقيقي) له الأولوية
            if (p.folderPath.isNotBlank()) {
                val r = saveToFolderPath(ctx, p.folderPath, base, ext, mime, totalBytes, write)
                if (r != null) return r
            } else if (p.folderUri.isNotBlank()) {
                var created: DocumentFile? = null
                try {
                    val tree = DocumentFile.fromTreeUri(ctx, Uri.parse(p.folderUri))
                    if (tree != null && tree.canWrite()) {
                        val file = tree.createFile(mime, base)
                        created = file
                        if (file != null) {
                            val os = ctx.contentResolver.openOutputStream(file.uri)
                            if (os != null) {
                                BufferedOutputStream(os, 256 * 1024).use { write(it) }
                                return SaveResult(true, tr("تم الحفظ في المجلد المخصص (${sizeLabel(totalBytes)})", "Saved to the custom folder (${sizeLabel(totalBytes)})"))
                            }
                        }
                    }
                } catch (_: Exception) {
                    runCatching { created?.delete() }   // ملف ناقص: نحذفه
                }
            }
            folderFailed = true
        }

        val resolver = ctx.contentResolver
        var uri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$base.$ext")
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val newUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return SaveResult(false, tr("تعذر إنشاء الملف", "Couldn't create the file"))
            uri = newUri
            val os = resolver.openOutputStream(newUri) ?: return SaveResult(false, tr("تعذر الكتابة في الملف", "Couldn't write to the file"))
            BufferedOutputStream(os, 256 * 1024).use { write(it) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(newUri, values, null, null)
            val prefix = if (folderFailed) tr("تعذر استخدام المجلد المخصص، ", "Couldn't use the custom folder. ") else ""
            SaveResult(true, tr("${prefix}تم الحفظ في التنزيلات (${sizeLabel(totalBytes)})", "${prefix}Saved to Downloads (${sizeLabel(totalBytes)})"))
        } catch (e: Exception) {
            uri?.let { u -> runCatching { resolver.delete(u, null, null) } }   // ما نخلي ملف ناقص
            SaveResult(false, tr("فشل الحفظ: ${e.message}", "Save failed: ${e.message}"))
        }
    }
}
