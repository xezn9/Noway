package com.xezn.imageresizer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/*
 * مستعرض الملفات المدمج: نفس شكل مستعرض الصور (ورقة سفلية 80% بزوايا مدورة وشريط أبيض للسحب وشبكة من 3 أعمدة)،
 * بس يعرض مجلدات وملفات الجهاز الحقيقية. يُستخدم لاختيار مجلد الحفظ بدل مستعرض النظام.
 *
 * الاستعمال: val browser = LocalFileBrowser.current;  browser?.open(startPath) { path -> ... }
 *
 * يحتاج إذن "الوصول لكل الملفات" (MANAGE_EXTERNAL_STORAGE) من أندرويد 11، وأندرويد 10 إذن التخزين العادي.
 * لو المستخدم ما يبي يعطي الإذن، يطلع له زر احتياطي لمستعرض النظام (onSystemPicker).
 */

class FileBrowserState {
    var visible by mutableStateOf(false)
        private set
    internal var startPath: String = ""
        private set
    internal var onSystemPicker: (() -> Unit)? = null
        private set
    private var onPick: ((String) -> Unit)? = null

    fun open(startPath: String?, onSystemPicker: (() -> Unit)? = null, onPick: (String) -> Unit) {
        this.startPath = startPath ?: ""
        this.onSystemPicker = onSystemPicker
        this.onPick = onPick
        visible = true
    }

    fun close() {
        visible = false
    }

    internal fun pick(path: String) {
        val cb = onPick
        visible = false
        cb?.invoke(path)
    }
}

val LocalFileBrowser = staticCompositionLocalOf<FileBrowserState?> { null }

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

private class BrowserEntry(val file: File, val isDir: Boolean) {
    val name: String get() = file.name
    val isImage: Boolean = !isDir && file.extension.lowercase() in IMAGE_EXT
}

private val fileThumbCache = LruCache<String, ImageBitmap>(300)

private fun storageRoot(): File = Environment.getExternalStorageDirectory()

@Suppress("DEPRECATION")
private fun downloadsDir(): File =
    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

/** يبدأ من المجلد المحفوظ لو لسا موجود، وإلا من التنزيلات، وإلا من جذر التخزين */
private fun resolveStart(path: String?): File {
    val root = storageRoot()
    val saved = path?.takeIf { it.isNotBlank() }?.let { File(it) }
    if (saved != null && saved.isDirectory && saved.path.startsWith(root.path)) return saved
    val dl = downloadsDir()
    return if (dl.isDirectory) dl else root
}

/** اسم يظهر للمستخدم: مسار نسبي من جذر التخزين الداخلي (مثل Download/Resized) */
internal fun storageRelativeLabel(dir: File): String {
    val rel = dir.path.removePrefix(storageRoot().path).trim('/')
    return if (rel.isEmpty()) "التخزين الداخلي" else rel
}

private fun listDir(dir: File): List<BrowserEntry> {
    val files = dir.listFiles() ?: return emptyList()
    return files.asSequence()
        .filter { !it.name.startsWith(".") }
        .map { BrowserEntry(it, it.isDirectory) }
        .sortedWith(compareByDescending<BrowserEntry> { it.isDir }.thenBy { it.name.lowercase() })
        .toList()
}

private fun granted(ctx: Context, p: String) =
    ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

/** أندرويد 11+: "الوصول لكل الملفات". أندرويد 10: إذن التخزين العادي */
internal fun hasStorageAccess(ctx: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) &&
            granted(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

@Composable
fun FileBrowserOverlay(state: FileBrowserState, ui: UiCtx) {
    // الورقة تبقى مركّبة لين تخلص حركة النزول، بعدها نشيلها
    var mounted by remember { mutableStateOf(state.visible) }
    LaunchedEffect(state.visible) { if (state.visible) mounted = true }
    if (mounted) {
        FileBrowserContent(state, ui, onDismissed = { if (!state.visible) mounted = false })
    }
}

@Composable
private fun FileBrowserContent(state: FileBrowserState, ui: UiCtx, onDismissed: () -> Unit) {
    val ctx = LocalContext.current
    val root = remember { storageRoot() }

    var access by remember { mutableStateOf(hasStorageAccess(ctx)) }
    var current by remember { mutableStateOf(resolveStart(state.startPath)) }
    var entries by remember { mutableStateOf<List<BrowserEntry>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val gridState = rememberLazyGridState()
    val focus = remember { FocusRequester() }

    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        access = hasStorageAccess(ctx)
        reload++
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = hasStorageAccess(ctx)
        reload++
    }

    fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            val perApp = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${ctx.packageName}")
            )
            try {
                settingsLauncher.launch(perApp)
            } catch (_: Exception) {
                runCatching {
                    settingsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        } else {
            permLauncher.launch(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            )
        }
    }

    val canGoUp = current.path != root.path && current.path.startsWith(root.path) && current.parentFile != null

    fun goUp() {
        current.parentFile?.let { current = it }
    }

    fun createFolder() {
        val clean = newName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        if (clean.isBlank() || clean == "." || clean == "..") return
        val dir = File(current, clean)
        if (dir.isDirectory || dir.mkdirs()) {
            newName = ""
            creating = false
            current = dir   // ندخل المجلد الجديد على طول
            reload++
        } else {
            Toast.makeText(ctx, "تعذر إنشاء المجلد", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(access, current, reload) {
        if (access) {
            entries = withContext(Dispatchers.IO) {
                runCatching { listDir(current) }.getOrDefault(emptyList())
            }
        }
    }
    // كل ما ندخل مجلد: ارجع لأول الشبكة وسكّر خانة المجلد الجديد
    LaunchedEffect(current) {
        gridState.scrollToItem(0)
        creating = false
    }
    LaunchedEffect(creating) {
        if (creating) runCatching { focus.requestFocus() }
    }

    val bg = if (ui.dark) Color.Black else Color(0xFFF2F2F7)
    val list = entries
    val writable = remember(current, reload, access) { current.canWrite() }

    PullSheet(
        visible = state.visible,
        onClose = { state.close() },
        onDismissed = onDismissed,
        background = bg,
        // الشريط الأبيض ما يبان على الخلفية الفاتحة، فنغمّقه بالوضع الفاتح
        handleColor = if (ui.dark) Color.White.copy(alpha = 0.92f) else Color(0xFFC7C7CC),
        onBack = {
            if (creating) {
                creating = false
            } else if (access && canGoUp) {
                goUp()
            } else {
                state.close()
            }
        }
    ) {
        if (!access) {
            CenterMessage(
                ui = ui,
                text = "نحتاج إذن الوصول لكل الملفات حتى نعرض المجلدات هنا",
                primary = "السماح بالوصول" to { requestAccess() },
                secondary = state.onSystemPicker?.let { fallback ->
                    "استخدام مستعرض النظام" to {
                        state.close()
                        fallback()
                    }
                }
            )
        } else {
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

            Column(Modifier.fillMaxSize()) {
                // الترويسة: اسم المجلد الحالي ومساره، وأزرار (فوق) و(مجلد جديد)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 34.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (current.path == root.path) "التخزين الداخلي" else current.name,
                            color = ui.text,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            storageRelativeLabel(current),
                            color = ui.subText,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (canGoUp) {
                        RoundIconButton(ui, onClick = { goUp() }) { GlyphUp(ui.text) }
                        Spacer(Modifier.width(8.dp))
                    }
                    RoundIconButton(ui, onClick = { creating = !creating }) { GlyphPlus(ui.text) }
                }

                if (creating) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(ui.fieldBg)
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                        ) {
                            if (newName.isEmpty()) {
                                Text("اسم المجلد الجديد", color = ui.subText, fontSize = 16.sp)
                            }
                            BasicTextField(
                                value = newName,
                                onValueChange = { newName = it },
                                singleLine = true,
                                textStyle = TextStyle(color = ui.text, fontSize = 16.sp),
                                cursorBrush = SolidColor(ui.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { createFolder() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focus)
                            )
                        }
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(ui.accent)
                                .clickable { createFolder() }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("إنشاء", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Box(Modifier.weight(1f)) {
                    when {
                        list == null -> CenterMessage(ui = ui, text = "جارٍ التحميل...")
                        list.isEmpty() -> CenterMessage(ui = ui, text = "المجلد فارغ")
                        else -> LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = navBottom + 100.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(list, key = { it.file.path }) { e ->
                                EntryTile(e, ui, onOpen = { current = e.file })
                            }
                        }
                    }
                }
            }

            // تدرج خفيف تحت الزر عشان ما يختلط مع المربعات
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navBottom + 110.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, bg)))
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = navBottom + 16.dp)
                    .clip(CircleShape)
                    .background(if (writable) ui.accent else ui.fieldBg)
                    .then(if (writable) Modifier.clickable { state.pick(current.path) } else Modifier)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (writable) "اختيار هذا المجلد" else "لا يمكن الحفظ في هذا المجلد",
                    color = if (writable) Color.White else ui.subText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun EntryTile(e: BrowserEntry, ui: UiCtx, onOpen: () -> Unit) {
    val base = Modifier
        .aspectRatio(1f)
        .clip(RoundedCornerShape(6.dp))

    when {
        // مجلد: أيقونة بلون التطبيق واسمه، ويفتح باللمس
        e.isDir -> Column(
            base
                .background(ui.fieldBg)
                .clickable(onClick = onOpen)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.ic_row_folder),
                contentDescription = null,
                colorFilter = ColorFilter.tint(ui.accent),
                modifier = Modifier.size(46.dp)
            )
            Text(
                e.name,
                color = ui.text,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        // صورة: مصغّرة، خافتة شوي لأنها للعرض فقط
        e.isImage -> ImageFileTile(e, ui, base.alpha(0.6f))

        // أي ملف ثاني: أيقونة واسم، للعرض فقط
        else -> Column(
            base
                .alpha(0.6f)
                .background(ui.fieldBg)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.ic_row_note),
                contentDescription = null,
                colorFilter = ColorFilter.tint(ui.subText),
                modifier = Modifier.size(34.dp)
            )
            Text(
                e.name,
                color = ui.subText,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ImageFileTile(e: BrowserEntry, ui: UiCtx, modifier: Modifier) {
    val key = e.file.path
    val bmp by produceState<ImageBitmap?>(fileThumbCache.get(key), key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    ThumbnailUtils.createImageThumbnail(e.file, Size(320, 320), null).asImageBitmap()
                }.getOrNull()
            }?.also { fileThumbCache.put(key, it) }
        }
    }
    Box(modifier.background(ui.fieldBg)) {
        bmp?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Text(
            e.name,
            color = Color.White,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun RoundIconButton(ui: UiCtx, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(ui.fieldBg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun GlyphUp(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val sw = 2.2.dp.toPx()
        drawLine(color, Offset(w / 2f, h * 0.9f), Offset(w / 2f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.44f), Offset(w / 2f, h * 0.1f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.84f, h * 0.44f), Offset(w / 2f, h * 0.1f), sw, StrokeCap.Round)
    }
}

@Composable
private fun GlyphPlus(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val sw = 2.2.dp.toPx()
        drawLine(color, Offset(w / 2f, h * 0.1f), Offset(w / 2f, h * 0.9f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.1f, h / 2f), Offset(w * 0.9f, h / 2f), sw, StrokeCap.Round)
    }
}
