package com.xezn.imageresizer

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.xezn.imageresizer.anim.EXPO_OUT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * مستعرض الصور المدمج: بدل مستعرض النظام، شاشة كاملة داخل التطبيق تعرض صور الجهاز (MediaStore)
 * بشبكة مصغّرات، مع شرائح للألبومات. لو الإذن مرفوض يطلعله زر يطلب الإذن، وزر احتياطي لمستعرض النظام.
 *
 * الاستعمال: val gallery = LocalGallery.current;  gallery?.open { uri -> ... }
 */

class GalleryState {
    var visible by mutableStateOf(false)
        private set
    private var onPick: ((Uri) -> Unit)? = null

    fun open(onPick: (Uri) -> Unit) {
        this.onPick = onPick
        visible = true
    }

    fun close() {
        visible = false
    }

    internal fun pick(uri: Uri) {
        val cb = onPick
        visible = false
        cb?.invoke(uri)
    }
}

val LocalGallery = staticCompositionLocalOf<GalleryState?> { null }

private class GalleryImage(val id: Long, val uri: Uri, val bucket: String)

private val thumbCache = LruCache<Long, ImageBitmap>(500)

private fun readPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun granted(ctx: Context, p: String) =
    ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

/** عندنا وصول للصور (كامل أو جزئي من أندرويد 14) */
private fun hasAccess(ctx: Context): Boolean = when {
    Build.VERSION.SDK_INT >= 34 ->
        granted(ctx, Manifest.permission.READ_MEDIA_IMAGES) ||
            granted(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> granted(ctx, Manifest.permission.READ_MEDIA_IMAGES)
    else -> granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** وصول كامل (مو بس الصور اللي اختارها المستخدم) */
private fun hasFullAccess(ctx: Context): Boolean = when {
    Build.VERSION.SDK_INT >= 33 -> granted(ctx, Manifest.permission.READ_MEDIA_IMAGES)
    else -> granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun queryImages(ctx: Context): List<GalleryImage> {
    val out = ArrayList<GalleryImage>()
    val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.BUCKET_DISPLAY_NAME
    )
    ctx.contentResolver.query(base, projection, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")
        ?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                out.add(GalleryImage(id, ContentUris.withAppendedId(base, id), c.getString(bucketCol) ?: "أخرى"))
            }
        }
    return out
}

@Composable
fun GalleryOverlay(state: GalleryState, ui: UiCtx) {
    // الورقة تبقى مركّبة لين تخلص حركة النزول، بعدها نشيلها
    var mounted by remember { mutableStateOf(state.visible) }
    LaunchedEffect(state.visible) { if (state.visible) mounted = true }
    if (mounted) {
        GalleryContent(state, ui, onDismissed = { if (!state.visible) mounted = false })
    }
}

/** ارتفاع الورقة من ارتفاع الشاشة (الباقي فوقها يبقى ظاهر: عنوان الصفحة) */
private const val SHEET_FRACTION = 0.8f

@Composable
private fun GalleryContent(state: GalleryState, ui: UiCtx, onDismissed: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(enabled = state.visible) { state.close() }

    var access by remember { mutableStateOf(hasAccess(ctx)) }
    var full by remember { mutableStateOf(hasFullAccess(ctx)) }
    var images by remember { mutableStateOf<List<GalleryImage>?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = hasAccess(ctx)
        full = hasFullAccess(ctx)
        reload++
    }
    val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) state.pick(uri)
    }

    // أول ما تنفتح: لو ما عندنا إذن نطلبه
    LaunchedEffect(Unit) {
        if (!access) permLauncher.launch(readPermissions())
    }
    LaunchedEffect(access, reload) {
        if (access) {
            images = withContext(Dispatchers.IO) {
                runCatching { queryImages(ctx) }.getOrDefault(emptyList())
            }
        }
    }

    val bg = if (ui.dark) Color.Black else Color(0xFFF2F2F7)
    val list = images

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val sheetHeight = maxHeight * SHEET_FRACTION
        val sheetPx = with(density) { sheetHeight.toPx() }

        // مقدار نزول الورقة بالبكسل: 0 = مفتوحة بالكامل، sheetPx = مخفية تحت الشاشة
        var dragY by remember { mutableFloatStateOf(sheetPx) }

        LaunchedEffect(state.visible) {
            if (state.visible) {
                animate(dragY, 0f, animationSpec = tween(460, easing = EXPO_OUT)) { v, _ -> dragY = v }
            } else {
                animate(dragY, sheetPx, animationSpec = tween(260, easing = FastOutSlowInEasing)) { v, _ -> dragY = v }
                onDismissed()
            }
        }

        // بعد ما يترك المستخدم السحب: إما نغلق أو نرجّع الورقة لمكانها
        suspend fun settle(velocityY: Float) {
            if (dragY > sheetPx * 0.3f || velocityY > 1400f) {
                state.close()
            } else {
                animate(
                    dragY, 0f, initialVelocity = velocityY,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)
                ) { v, _ -> dragY = v }
            }
        }

        // سحب الشبكة للأسفل وهي بأولها يسحب الورقة معاها
        val nested = remember(sheetPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val y = available.y
                    if (y < 0f && dragY > 0f) {
                        val new = (dragY + y).coerceAtLeast(0f)
                        val used = new - dragY
                        dragY = new
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    val y = available.y
                    if (y > 0f && source == NestedScrollSource.UserInput) {
                        dragY += y
                        return Offset(0f, y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dragY > 0f) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        // اللمس برا الورقة (فوقها) يغلقها
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { state.close() } }
        )

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(sheetHeight)
                .graphicsLayer { translationY = dragY }
                .clip(RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp))
                .background(bg)
                .nestedScroll(nested)
                .pointerInput(Unit) { detectTapGestures { } }   // يمنع اللمس يوصل للصفحة اللي تحت
        ) {
            when {
                !access -> CenterMessage(
                    ui = ui,
                    text = "نحتاج إذن الوصول للصور حتى نعرضها هنا",
                    primary = "السماح بالوصول" to { permLauncher.launch(readPermissions()) },
                    secondary = "استخدام مستعرض النظام" to {
                        systemPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )

                list == null -> CenterMessage(ui = ui, text = "جارٍ تحميل الصور...")

                list.isEmpty() -> CenterMessage(
                    ui = ui,
                    text = "ما لقيت صور بالجهاز",
                    primary = "استخدام مستعرض النظام" to {
                        systemPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )

                else -> {
                    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = 0.dp, bottom = navBottom + 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // أندرويد 14: لو المستخدم سمح بصور محددة بس، نبيّن له كيف يوسّع الوصول
                        if (Build.VERSION.SDK_INT >= 34 && !full) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "تظهر فقط الصور اللي سمحت بها",
                                        color = ui.subText,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "عرض الكل",
                                        color = ui.accent,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clickable { permLauncher.launch(readPermissions()) }
                                            .padding(8.dp)
                                    )
                                }
                            }
                        }
                        items(list, key = { it.id }) { img ->
                            Thumb(
                                img, ui,
                                Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { state.pick(img.uri) }
                            )
                        }
                    }
                }
            }

            // الشريط الأبيض: يسحبه المستخدم للأسفل فتنغلق الورقة (ومنطقة اللمس أعرض من الشريط نفسه)
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                        onDragStopped = { velocity -> settle(velocity) }
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    Modifier
                        .padding(top = 14.dp)
                        .size(width = 72.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.92f))
                )
            }
        }
    }
}

@Composable
private fun Thumb(img: GalleryImage, ui: UiCtx, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(thumbCache.get(img.id), img.id) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.loadThumbnail(img.uri, android.util.Size(320, 320), null).asImageBitmap()
                }.getOrNull()
            }?.also { thumbCache.put(img.id, it) }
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
    }
}

@Composable
private fun CenterMessage(
    ui: UiCtx,
    text: String,
    primary: Pair<String, () -> Unit>? = null,
    secondary: Pair<String, () -> Unit>? = null
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text, color = ui.subText, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (primary != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(ui.accent)
                    .clickable(onClick = primary.second)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(primary.first, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (secondary != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(ui.fieldBg)
                    .clickable(onClick = secondary.second)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(secondary.first, color = ui.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
