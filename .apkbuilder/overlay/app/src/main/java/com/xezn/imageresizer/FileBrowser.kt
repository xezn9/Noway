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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import com.xezn.imageresizer.anim.POWER4_OUT
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/* ------------------------------------------------------------------ */
/*  الانيميشنات                                                         */
/* ------------------------------------------------------------------ */

/** ضغطة بنطّة: يصغر وقت اللمس ويرجع بنطّ زنبركي لما تفلت. (استعمله قبل clip وbackground) */
@Composable
private fun Modifier.bounceClick(
    pressedScale: Float = 0.92f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 600f),
        label = "press"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

/** ظهور المربعات: تكبر من 82% مع فيد وبنطة خفيفة، بتأخير متدرّج (cascade) */
@Composable
private fun Modifier.popIn(enabled: Boolean, index: Int): Modifier {
    val p = remember { Animatable(if (enabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (enabled) {
            delay(index * 22L)
            p.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f))
        }
    }
    return this.graphicsLayer {
        val v = p.value
        alpha = v.coerceIn(0f, 1f)
        val sc = 0.82f + 0.18f * v
        scaleX = sc
        scaleY = sc
    }
}

/**
 * الدخول لمجلد: الصفحة الجديدة تنزلق من اليسار (اتجاه التنقل بالعربي) والقديمة تتراجع شوي،
 * والرجوع بالعكس. big=false نسخة أخف للعنوان.
 */
private fun AnimatedContentTransitionScope<File>.dirTransition(big: Boolean): ContentTransform {
    val forward = targetState.path.startsWith(initialState.path + "/")
    val dur = if (big) 440 else 380
    val inDiv = if (big) 1 else 3
    return if (forward) {
        ContentTransform(
            targetContentEnter = slideInHorizontally(tween(dur, easing = POWER4_OUT)) { -it / inDiv } +
                fadeIn(tween(260)),
            initialContentExit = slideOutHorizontally(tween(dur, easing = POWER4_OUT)) { it / (if (big) 4 else 3) } +
                fadeOut(tween(200)),
            targetContentZIndex = 1f
        )
    } else {
        ContentTransform(
            targetContentEnter = slideInHorizontally(tween(dur, easing = POWER4_OUT)) { it / (if (big) 4 else 3) } +
                fadeIn(tween(260)),
            initialContentExit = slideOutHorizontally(tween(dur, easing = POWER4_OUT)) { -it / inDiv } +
                fadeOut(tween(200)),
            targetContentZIndex = -1f
        )
    }
}

@Composable
private fun FileBrowserContent(state: FileBrowserState, ui: UiCtx, onDismissed: () -> Unit) {
    val ctx = LocalContext.current
    val root = remember { storageRoot() }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var access by remember { mutableStateOf(hasStorageAccess(ctx)) }
    var current by remember { mutableStateOf(resolveStart(state.startPath)) }
    var reload by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val nudge = remember { Animatable(0f) }
    // كل مجلد يحتفظ بمكان تمريره، فلما ترجع له يلقاه زي ما تركته
    val scrollStates = remember { HashMap<String, LazyGridState>() }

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
            current = dir   // ندخل المجلد الجديد على طول (بانيميشن الدخول)
            reload++
        } else {
            Toast.makeText(ctx, "تعذر إنشاء المجلد", Toast.LENGTH_SHORT).show()
        }
    }

    // كل ما ندخل مجلد: سكّر خانة المجلد الجديد
    LaunchedEffect(current) { creating = false }
    LaunchedEffect(creating) {
        if (creating) {
            delay(80)
            runCatching { focus.requestFocus() }
        } else {
            focusManager.clearFocus()
        }
    }

    val bg = if (ui.dark) Color.Black else Color(0xFFF2F2F7)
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
                // الترويسة: اسم المجلد الحالي ومساره (ينزلقون مع التنقل)، وأزرار (فوق) و(مجلد جديد)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 34.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedContent(
                        targetState = current,
                        transitionSpec = { dirTransition(big = false) },
                        modifier = Modifier.weight(1f),
                        label = "title"
                    ) { dir ->
                        Column {
                            Text(
                                if (dir.path == root.path) "التخزين الداخلي" else dir.name,
                                color = ui.text,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                dir.path,
                                color = ui.subText,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // زر (فوق): يطلع بتكبير زنبركي ويختفي بتصغير، والزر اللي جنبه ينزاح بنعومة
                    AnimatedVisibility(
                        visible = canGoUp,
                        enter = fadeIn(tween(200)) +
                            scaleIn(spring(dampingRatio = 0.6f, stiffness = 400f), initialScale = 0.4f) +
                            expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 400f)),
                        exit = fadeOut(tween(150)) +
                            scaleOut(tween(180), targetScale = 0.4f) +
                            shrinkHorizontally(tween(220))
                    ) {
                        Row {
                            RoundIconButton(ui, onClick = {
                                // السهم يطلع لفوق نطة صغيرة ويرجع
                                scope.launch {
                                    nudge.animateTo(-16f, tween(80))
                                    nudge.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 500f))
                                }
                                goUp()
                            }) {
                                GlyphUp(ui.text, Modifier.graphicsLayer { translationY = nudge.value })
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                    }

                    // زر (+): يدور 45° ويصير × بلون التطبيق وقت فتح خانة الاسم
                    val rot by animateFloatAsState(
                        targetValue = if (creating) 45f else 0f,
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
                        label = "plusRot"
                    )
                    val plusColor by animateColorAsState(
                        targetValue = if (creating) Color.White else ui.text,
                        animationSpec = tween(260),
                        label = "plusColor"
                    )
                    RoundIconButton(ui, active = creating, onClick = { creating = !creating }) {
                        GlyphPlus(plusColor, Modifier.graphicsLayer { rotationZ = rot })
                    }
                }

                // خانة اسم المجلد الجديد: تنفتح بتمدد زنبركي وتنطوي لما تسكّرها
                AnimatedVisibility(
                    visible = creating,
                    enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 380f)) + fadeIn(tween(200)),
                    exit = shrinkVertically(tween(220)) + fadeOut(tween(120))
                ) {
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
                        val canCreate = newName.isNotBlank()
                        val createAlpha by animateFloatAsState(
                            targetValue = if (canCreate) 1f else 0.4f,
                            animationSpec = tween(200),
                            label = "createAlpha"
                        )
                        Box(
                            Modifier
                                .alpha(createAlpha)
                                .bounceClick(0.88f, enabled = canCreate) { createFolder() }
                                .clip(CircleShape)
                                .background(ui.accent)
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("إنشاء", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // محتوى المجلد: كل مجلد صفحة مستقلة تنزلق عند الدخول والرجوع
                Box(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = current,
                        transitionSpec = { dirTransition(big = true) },
                        label = "dir"
                    ) { dir ->
                        DirContent(
                            dir = dir,
                            reload = reload,
                            ui = ui,
                            bg = bg,
                            bottomPad = navBottom + 100.dp,
                            gridState = scrollStates.getOrPut(dir.path) { LazyGridState() },
                            onOpen = { current = it }
                        )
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

            // زر الاختيار: لونه ونصه يتبدّلون بنعومة حسب قابلية الكتابة، ويبنّط بالضغط
            val pickBg by animateColorAsState(
                targetValue = if (writable) ui.accent else ui.fieldBg,
                animationSpec = tween(300),
                label = "pickBg"
            )
            val pickText by animateColorAsState(
                targetValue = if (writable) Color.White else ui.subText,
                animationSpec = tween(300),
                label = "pickText"
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = navBottom + 16.dp)
                    .bounceClick(0.96f, enabled = writable) { state.pick(current.path) }
                    .clip(CircleShape)
                    .background(pickBg)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (writable) "اختيار هذا المجلد" else "لا يمكن الحفظ في هذا المجلد",
                    color = pickText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** صفحة مجلد واحد: تحمّل محتواها بنفسها، عشان الصفحة القديمة تبقى سليمة وهي تنزلق للخارج */
@Composable
private fun DirContent(
    dir: File,
    reload: Int,
    ui: UiCtx,
    bg: Color,
    bottomPad: Dp,
    gridState: LazyGridState,
    onOpen: (File) -> Unit
) {
    val listing by produceState<List<BrowserEntry>?>(null, dir, reload) {
        value = withContext(Dispatchers.IO) {
            runCatching { listDir(dir) }.getOrDefault(emptyList())
        }
    }
    val list = listing
    // أول مرة يظهر المسار نشغّل ظهور المربعات المتدرج، وبعدها (تمرير) لا
    val seen = remember { HashSet<String>() }

    // خلفية صلبة عشان الصفحة اللي فوق تغطي اللي تحتها وقت الانزلاق
    Box(
        Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        when {
            list == null -> CenterMessage(ui = ui, text = "جارٍ التحميل...")
            list.isEmpty() -> CenterMessage(ui = ui, text = "المجلد فارغ")
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = bottomPad),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(list, key = { _, e -> e.file.path }) { i, e ->
                    val animateIn = remember { i < 18 && seen.add(e.file.path) }
                    EntryTile(e, ui, i, animateIn, onOpen = { onOpen(e.file) })
                }
            }
        }
    }
}

@Composable
private fun EntryTile(e: BrowserEntry, ui: UiCtx, index: Int, animateIn: Boolean, onOpen: () -> Unit) {
    val pop = Modifier.popIn(animateIn, index)
    val shape = RoundedCornerShape(6.dp)

    when {
        // مجلد: أيقونة بلون التطبيق واسمه، يبنّط بالضغط ويفتح
        e.isDir -> Column(
            pop
                .bounceClick(0.92f, onClick = onOpen)
                .aspectRatio(1f)
                .clip(shape)
                .background(ui.fieldBg)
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
        e.isImage -> ImageFileTile(e, ui, pop.aspectRatio(1f).clip(shape).alpha(0.6f))

        // أي ملف ثاني: أيقونة واسم، للعرض فقط
        else -> Column(
            pop
                .aspectRatio(1f)
                .clip(shape)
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

/** زر دائري: يبنّط بالضغط، ولما يكون active يتلوّن بلون التطبيق بنعومة */
@Composable
private fun RoundIconButton(
    ui: UiCtx,
    onClick: () -> Unit,
    active: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val bgc by animateColorAsState(
        targetValue = if (active) ui.accent else ui.fieldBg,
        animationSpec = tween(260),
        label = "btnBg"
    )
    Box(
        Modifier
            .bounceClick(0.86f, onClick = onClick)
            .size(40.dp)
            .clip(CircleShape)
            .background(bgc),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun GlyphUp(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val sw = 2.2.dp.toPx()
        drawLine(color, Offset(w / 2f, h * 0.9f), Offset(w / 2f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.44f), Offset(w / 2f, h * 0.1f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.84f, h * 0.44f), Offset(w / 2f, h * 0.1f), sw, StrokeCap.Round)
    }
}

@Composable
private fun GlyphPlus(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val sw = 2.2.dp.toPx()
        drawLine(color, Offset(w / 2f, h * 0.1f), Offset(w / 2f, h * 0.9f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.1f, h / 2f), Offset(w * 0.9f, h / 2f), sw, StrokeCap.Round)
    }
}
