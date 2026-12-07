package com.xezn.imageresizer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import java.io.File
import com.kyant.backdrop.catalog.components.LiquidSlider
import com.kyant.backdrop.catalog.components.LiquidToggle
import com.xezn.imageresizer.anim.Cascade
import com.xezn.imageresizer.anim.FadeIn
import com.xezn.imageresizer.anim.POWER4_OUT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val IconBgRes = listOf(
    R.drawable.ic_icon_bg_0, R.drawable.ic_icon_bg_1, R.drawable.ic_icon_bg_2,
    R.drawable.ic_icon_bg_3, R.drawable.ic_icon_bg_4, R.drawable.ic_icon_bg_5
)
private val IconFgRes = listOf(
    R.drawable.ic_icon_fg_0, R.drawable.ic_icon_fg_1, R.drawable.ic_icon_fg_2,
    R.drawable.ic_icon_fg_3, R.drawable.ic_icon_fg_4, R.drawable.ic_icon_fg_5
)

private fun toast(ctx: Context, msg: String) {
    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
}

/**
 * Reveal من HyperSpringAnimations.kt على شكل Modifier (نفس الحركة: 760ms + POWER4_OUT + ارتفاع 22dp).
 * كل عنصر ياخذ دوره من الـ Cascade فيطلع بعد اللي قبله.
 */
@Composable
private fun Modifier.rise(c: Cascade, dy: Dp = 22.dp): Modifier {
    val delayMs = remember { c.take() }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(760, easing = POWER4_OUT))
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * dy.toPx()
    }
}

/**
 * الصفحة تتمدد على كامل الشاشة: الـ padding حق شريط الحالة وشريط التنقل "داخل" الـ scroll،
 * فالمحتوى يمر تحت الشريطين بدل ما ينقص عند حافتهم.
 */
@Composable
private fun ScreenColumn(revealBase: Int, content: @Composable ColumnScope.(Cascade) -> Unit) {
    val cascade = remember { Cascade(revealBase) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        content = { this.content(cascade) }
    )
}

/** العنوان الكبير مثل iOS */
@Composable
private fun Title(ui: UiCtx, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = ui.text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = ui.subText, fontSize = 14.sp)
    }
}

/** مجموعة (بطاقة صفوف) + شرح صغير تحتها، وتطلع مع الـ Cascade. */
@Composable
private fun Section(
    c: Cascade,
    ui: UiCtx,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .rise(c),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IosGroup(ui, content = content)
        if (footer != null) IosFooter(ui, footer)
    }
}

@Composable
private fun PreviewBox(ui: UiCtx, image: LoadedImage?, ratio: Float, newW: Int = 0, newH: Int = 0, boxHeight: Dp = 300.dp) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(boxHeight),
        contentAlignment = Alignment.Center
    ) {
        if (image == null) {
            Text("لم يتم اختيار صورة بعد", color = ui.subText, fontSize = 14.sp)
        } else {
            val ow = image.origW.toFloat()
            val oh = image.origH.toFloat()
            val hasNew = newW > 0 && newH > 0
            val nw = if (hasNew) newW.toFloat() else ow
            val nh = if (hasNew) newH.toFloat() else oh
            // المقياس: أكبر قياس (الأصلي أو الجديد) يملأ المربع، فيبين الفرق بالحجم فعلياً
            val fit = min(maxWidth.value / max(ow, nw), maxHeight.value / max(oh, nh))
            if (hasNew && (newW != image.origW || newH != image.origH)) {
                // إطار خفيف يمثل الحجم الأصلي للمقارنة
                Box(
                    modifier = Modifier
                        .size((ow * fit).coerceAtLeast(4f).dp, (oh * fit).coerceAtLeast(4f).dp)
                        .border(1.dp, ui.subText.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                )
            }
            Image(
                bitmap = image.preview.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size((nw * fit).coerceAtLeast(4f).dp, (nh * fit).coerceAtLeast(4f).dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, ui.accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            )
        }
    }
}

/* ------------------------------------------------------------------ */
/*  تبويب 1: تحديد الأبعاد                                              */
/* ------------------------------------------------------------------ */
/** خانة رقم كبيرة (عرض / طول): أيقونة صغيرة + رقم كبير بالنص + وحدة. الضغط على البطاقة يفتح الكتابة. */
@Composable
private fun DimCard(
    ui: UiCtx,
    title: String,
    value: String,
    icon: Int,
    iconBg: Color,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) ui.accent else Color.Transparent,
        animationSpec = tween(220),
        label = "dimBorder"
    )
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(ui.cardBg)
            .border(1.5.dp, borderColor, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { focus.requestFocus() }
            .padding(horizontal = 12.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IosIcon(icon, iconBg)
            Text(title, color = ui.subText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(
                color = ui.text,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            cursorBrush = SolidColor(ui.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (value.isEmpty()) {
                        Text(
                            "0",
                            color = ui.subText.copy(alpha = 0.5f),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                    inner()
                }
            }
        )
        Text("بكسل", color = ui.subText.copy(alpha = 0.7f), fontSize = 12.sp)
    }
}

/** زر القفل الدائري بين العرض والطول (بدل صف المفتاح القديم). */
@Composable
private fun RatioLock(ui: UiCtx, locked: Boolean, onToggle: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (locked) IosColors.Orange else ui.fieldBg,
        animationSpec = tween(260),
        label = "lockBg"
    )
    val scale by animateFloatAsState(
        targetValue = if (locked) 1f else 0.9f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "lockScale"
    )
    Box(
        modifier = Modifier
            .size(46.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_row_lock),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            colorFilter = ColorFilter.tint(if (locked) Color.White else ui.subText)
        )
    }
}

/** شريحة نسبة سريعة (25% / 50% ...). */
@Composable
private fun ScaleChip(ui: UiCtx, label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (selected) ui.accent else ui.cardBg,
        animationSpec = tween(220),
        label = "chipBg"
    )
    Box(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Color.White else ui.text,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

/** بطاقة المعاينة: المعاينة نفسها هي زر اختيار الصورة، وتحتها شريط الأصلي ← الجديد. */
@Composable
private fun DimPreviewCard(
    ui: UiCtx,
    image: LoadedImage?,
    ratio: Float,
    w: Int,
    h: Int,
    busy: Boolean,
    onPick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(ui.cardBg)
    ) {
        if (image == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !busy,
                        onClick = onPick
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(ui.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_row_photo),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        colorFilter = ColorFilter.tint(ui.accent)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    if (busy) "جارٍ التحميل..." else "اضغط لاختيار صورة",
                    color = ui.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text("لم يتم اختيار صورة بعد", color = ui.subText, fontSize = 13.sp)
            }
        } else {
            Box(Modifier.fillMaxWidth().padding(14.dp)) {
                PreviewBox(ui, image, ratio, w, h, boxHeight = 260.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clip(CircleShape)
                        .background(ui.fieldBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = !busy,
                            onClick = onPick
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        if (busy) "جارٍ التحميل..." else "تغيير الصورة",
                        color = ui.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(0.5.dp)
                    .background(ui.dividerColor)
            )
            // شريط الأصلي ← الجديد
            val hasNew = w > 0 && h > 0
            val sx = if (hasNew) w.toFloat() / image.origW else 1f
            val sy = if (hasNew) h.toFloat() / image.origH else 1f
            val badge = when {
                !hasNew -> "-"
                w == image.origW && h == image.origH -> "كما هي"
                kotlin.math.abs(sx - sy) < 0.02f -> "${(sx * 100f).roundToInt()}%"
                sx <= 1f && sy <= 1f -> "تصغير"
                sx >= 1f && sy >= 1f -> "تكبير"
                else -> "تغيير"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("الأصلية", color = ui.subText, fontSize = 12.sp)
                    Spacer(Modifier.height(2.dp))
                    Text("${image.origW} × ${image.origH}", color = ui.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ui.accent.copy(alpha = 0.18f))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(badge, color = ui.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("الجديدة", color = ui.subText, fontSize = 12.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${if (w > 0) w else "-"} × ${if (h > 0) h else "-"}",
                        color = ui.accent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun ResizeScreen(ui: UiCtx, settings: SettingsStore, revealBase: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf<LoadedImage?>(null) }
    var wText by remember { mutableStateOf("") }
    var hText by remember { mutableStateOf("") }
    var lockRatio by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }

    val gallery = LocalGallery.current
    fun onPicked(uri: Uri) {
        scope.launch {
            busy = true
            val loaded = withContext(Dispatchers.IO) {
                runCatching { ImageUtils.loadImage(ctx, uri) }.getOrNull()
            }
            busy = false
            if (loaded != null) {
                image = loaded
                wText = loaded.origW.toString()
                hText = loaded.origH.toString()
            } else {
                toast(ctx, "تعذر فتح الصورة")
            }
        }
    }
    // احتياط: مستعرض النظام لو المستعرض المدمج مو متوفر
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    val openPicker: () -> Unit = {
        if (gallery != null) gallery.open { onPicked(it) }
        else picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val w = wText.toIntOrNull() ?: 0
    val h = hText.toIntOrNull() ?: 0
    val current = image
    val ratio = if (w > 0 && h > 0) w.toFloat() / h.toFloat()
    else if (current != null) current.origW.toFloat() / current.origH.toFloat() else 1f

    ScreenColumn(revealBase) { c ->
        Title(ui, "الأبعاد", "اختر صورة وحدّد الطول والعرض وشاهد النتيجة فوراً", Modifier.rise(c))

        DimPreviewCard(
            ui = ui,
            image = current,
            ratio = ratio,
            w = w,
            h = h,
            busy = busy,
            onPick = openPicker,
            modifier = Modifier.rise(c)
        )

        // العرض | قفل النسبة | الطول
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .rise(c),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DimCard(
                    ui = ui,
                    title = "العرض",
                    value = wText,
                    icon = R.drawable.ic_row_width,
                    iconBg = IosColors.Indigo,
                    modifier = Modifier.weight(1f),
                    onChange = { v ->
                        val d = v.filter { it.isDigit() }.take(5)
                        wText = d
                        val img = image
                        val num = d.toIntOrNull()
                        if (lockRatio && img != null && num != null) {
                            hText = max(1, (num.toDouble() * img.origH / img.origW).roundToInt()).toString()
                        }
                    }
                )
                RatioLock(ui, lockRatio) { lockRatio = !lockRatio }
                DimCard(
                    ui = ui,
                    title = "الطول",
                    value = hText,
                    icon = R.drawable.ic_row_height,
                    iconBg = IosColors.Purple,
                    modifier = Modifier.weight(1f),
                    onChange = { v ->
                        val d = v.filter { it.isDigit() }.take(5)
                        hText = d
                        val img = image
                        val num = d.toIntOrNull()
                        if (lockRatio && img != null && num != null) {
                            wText = max(1, (num.toDouble() * img.origW / img.origH).roundToInt()).toString()
                        }
                    }
                )
            }
            IosFooter(
                ui,
                if (lockRatio) "الأبعاد بالبكسل. النسبة مقفلة: تغيير قياس يعدّل الثاني تلقائياً."
                else "الأبعاد بالبكسل. النسبة حرة: كل قياس يتغير لوحده."
            )
        }

        // نسب سريعة
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .rise(c),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "تحجيم سريع",
                color = ui.subText,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                fun scaled(orig: Int, p: Int): Int =
                    max(1, (orig * p / 100.0).roundToInt()).coerceAtMost(99999)
                listOf(25, 50, 75, 100, 150, 200).forEach { p ->
                    val img = current
                    val selected = img != null && w > 0 && h > 0 &&
                        w == scaled(img.origW, p) && h == scaled(img.origH, p)
                    ScaleChip(ui, "$p%", selected, enabled = img != null) {
                        if (img != null) {
                            wText = scaled(img.origW, p).toString()
                            hText = scaled(img.origH, p).toString()
                        }
                    }
                }
            }
        }

        GlassButton(
            text = if (busy) "جارٍ التصدير..." else "تصدير الصورة",
            ui = ui,
            enabled = !busy && current != null,
            modifier = Modifier.fillMaxWidth().rise(c)
        ) {
            val img = image
            if (img == null) {
                toast(ctx, "اختر صورة أولاً")
            } else if (w < 1 || h < 1 || w > 12000 || h > 12000 || w.toLong() * h > 50_000_000L) {
                toast(ctx, "أبعاد غير صالحة (الحد الأقصى 12000 بكسل وأقل من 50 مليون بكسل)")
            } else {
                val prefs = settings.exportPrefs()
                scope.launch {
                    busy = true
                    val result = withContext(Dispatchers.Default) {
                        runCatching { ImageUtils.exportResized(ctx, img, w, h, prefs) }
                            .getOrElse { SaveResult(false, "فشل التصدير: ${it.message}") }
                    }
                    busy = false
                    toast(ctx, result.message)
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/*  تبويب 2: تحديد الحجم                                                */
/* ------------------------------------------------------------------ */
@Composable
fun SizeScreen(ui: UiCtx, settings: SettingsStore, revealBase: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf<LoadedImage?>(null) }
    var sizeText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(0) } // 0 = KB, 1 = MB
    var busy by remember { mutableStateOf(false) }

    val gallery = LocalGallery.current
    fun onPicked(uri: Uri) {
        scope.launch {
            busy = true
            val loaded = withContext(Dispatchers.IO) {
                runCatching { ImageUtils.loadImage(ctx, uri) }.getOrNull()
            }
            busy = false
            if (loaded != null) {
                image = loaded
            } else {
                toast(ctx, "تعذر فتح الصورة")
            }
        }
    }
    // احتياط: مستعرض النظام لو المستعرض المدمج مو متوفر
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }

    val current = image
    val ratio = if (current != null) current.origW.toFloat() / current.origH.toFloat() else 1f

    ScreenColumn(revealBase) { c ->
        Title(ui, "الحجم", "اختر صورة وحدّد الحجم المطلوب بالكيلوبايت أو الميجابايت", Modifier.rise(c))

        Section(c, ui) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreviewBox(ui, current, ratio)
                if (current != null) {
                    Text(
                        text = "الحجم الحالي: ${formatBytes(current.sizeBytes)}   |   ${current.origW} × ${current.origH}",
                        color = ui.subText,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        GlassButton(
            text = if (busy) "جارٍ التحميل..." else if (current == null) "اختيار صورة" else "تغيير الصورة",
            ui = ui,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().rise(c)
        ) {
            if (gallery != null) gallery.open { onPicked(it) }
            else picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        Section(
            c, ui,
            footer = "يطلع الملف بالحجم المطلوب بالضبط (بالبايت)، وإذا الحجم أكبر من الصورة يُضاف حشو غير مرئي ولا يتأثر شكل الصورة. وإذا أصغر منها تُضغط بأعلى جودة ممكنة، وصيغة PNG لا تدعم ضبط الجودة فتُصغَّر الأبعاد تلقائياً. الحجم محسوب بنظام 1 KB = 1024 بايت."
        ) {
            IosFieldRow(
                ui = ui,
                title = "الحجم المطلوب",
                value = sizeText,
                placeholder = "0",
                keyboardType = KeyboardType.Decimal,
                icon = R.drawable.ic_tab_size,
                iconBg = IosColors.Blue,
                onChange = { v -> sizeText = v.filter { it.isDigit() || it == '.' }.take(8) }
            )
            IosDivider(ui)
            IosMenuRow(
                ui = ui,
                title = "الوحدة",
                options = listOf("كيلوبايت (KB)", "ميجابايت (MB)"),
                selected = unit,
                onSelect = { unit = it },
                icon = R.drawable.ic_tab_resize,
                iconBg = IosColors.Green
            )
        }

        GlassButton(
            text = if (busy) "جارٍ المعالجة..." else "ضغط وتصدير",
            ui = ui,
            enabled = !busy && current != null,
            modifier = Modifier.fillMaxWidth().rise(c)
        ) {
            val img = image
            val value = sizeText.toDoubleOrNull()
            if (img == null) {
                toast(ctx, "اختر صورة أولاً")
            } else if (value == null || value <= 0.0) {
                toast(ctx, "أدخل حجماً صحيحاً")
            } else {
                val target = (value * (if (unit == 0) 1024.0 else 1024.0 * 1024.0)).toLong()
                if (target < 5 * 1024L) {
                    toast(ctx, "الحجم صغير جداً (الحد الأدنى 5 KB)")
                } else if (target > 2000L * 1024L * 1024L) {
                    toast(ctx, "الحجم كبير جداً (الحد الأقصى 2000 MB)")
                } else {
                    val prefs = settings.exportPrefs()
                    scope.launch {
                        busy = true
                        val result = withContext(Dispatchers.Default) {
                            runCatching { ImageUtils.exportToSize(ctx, img, target, prefs) }
                                .getOrElse { SaveResult(false, "فشل التصدير: ${it.message}") }
                        }
                        busy = false
                        toast(ctx, result.message)
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/*  تبويب 3: تواصل                                                      */
/* ------------------------------------------------------------------ */
private fun openLink(ctx: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    } catch (_: Exception) {
        toast(ctx, "تعذر فتح الرابط")
    }
}

@Composable
fun ContactScreen(ui: UiCtx, revealBase: Int) {
    // واجهة التواصل بتصميم KV Freight (KvContact.kt): تيليجرام @xezn9 وتيك توك @xezn99
    val ctx = LocalContext.current
    KvContact(revealBase, ui.accent) { url -> openLink(ctx, url) }
}

/** صف سلايدر: [أيقونة] العنوان ... النسبة، وتحته LiquidSlider */
@Composable
private fun GlassSliderRow(
    ui: UiCtx,
    title: String,
    icon: Int,
    iconBg: Color,
    value: Float,
    onChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IosIcon(icon, iconBg)
            Spacer(Modifier.width(12.dp))
            Text(title, color = ui.text, fontSize = 17.sp)
            Spacer(Modifier.weight(1f))
            Text("${(value * 100f).roundToInt()}%", color = ui.subText, fontSize = 15.sp)
        }
        LiquidSlider(
            value = { value },
            onValueChange = onChange,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            backdrop = ui.backdrop,
            dark = ui.dark
        )
    }
}

/* ------------------------------------------------------------------ */
/*  تبويب 4: الإعدادات                                                  */
/* ------------------------------------------------------------------ */
@Composable
fun SettingsScreen(ui: UiCtx, settings: SettingsStore, revealBase: Int) {
    val ctx = LocalContext.current
    val fileBrowser = LocalFileBrowser.current
    val themeReveal = LocalThemeReveal.current
    // قيمة الزر المتوقعة أثناء التقاط صورة الشاشة (PixelCopy غير متزامن ياخذ عدة إطارات).
    // بدونها الزر يشوف settings.darkMode القديمة فيرجع لمكانه ثم يقفز لما يتبدّل الثيم.
    var pendingDark by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(settings.darkMode) { pendingDark = null }

    // مستعرض النظام: يبقى كخيار احتياطي لو المستخدم ما يبي يعطي إذن الوصول لكل الملفات
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            settings.updateFolderUri(uri.toString())
            settings.updateFolderPath("")
            settings.updateUseCustomFolder(true)
        }
    }

    // صف الاسم المخصص يبقى مركّب لين تخلص حركة الذوبان (وقت اختيار "الاسم الأصلي")، وبعدها يُحذف
    var nameRowVisible by remember { mutableStateOf(settings.useCustomName) }
    var nameRowAnimateIn by remember { mutableStateOf(false) }   // true = الصف انولد توه لأن المستخدم اختار الخيار (يكبر من الدائرة)
    LaunchedEffect(settings.useCustomName) {
        if (settings.useCustomName && !nameRowVisible) {
            nameRowAnimateIn = true
            nameRowVisible = true
        }
    }

    ScreenColumn(revealBase) { c ->
        Title(ui, "الإعدادات", "خصّص التطبيق كما تريد", Modifier.rise(c))

        Section(c, ui) {
            IosMenuRow(
                ui = ui,
                title = "صيغة الصورة",
                options = listOf("PNG", "JPG"),
                selected = if (settings.format == "PNG") 0 else 1,
                onSelect = { settings.updateFormat(if (it == 0) "PNG" else "JPG") },
                icon = R.drawable.ic_row_photo,
                iconBg = IosColors.Indigo
            )
            IosDivider(ui)
            IosMenuRow(
                ui = ui,
                title = "اسم الملف",
                options = listOf("الاسم الأصلي", "اسم مخصص"),
                selected = if (settings.useCustomName) 1 else 0,
                onSelect = { settings.updateUseCustomName(it == 1) },
                icon = R.drawable.ic_row_text,
                iconBg = IosColors.Purple
            )
            // صف "الاسم المخصص": الخانة هي الزر (pill) وتتحرك بانيميشن AttachMicPill (PillFieldRow.kt):
            // عند اختيار "اسم مخصص" تكبر الخانة من دائرة صغيرة بلون التطبيق، وعند "الاسم الأصلي" تذوب راجعة لدائرة ثم يُحذف الصف.
            if (nameRowVisible) {
                FadeIn(0) { IosDivider(ui) }
                IosPillFieldRow(
                    ui = ui,
                    title = "الاسم المخصص",
                    value = settings.customName,
                    onChange = { settings.updateCustomName(it) },
                    placeholder = "اكتب الاسم",
                    icon = R.drawable.ic_row_text,
                    iconBg = IosColors.Purple,
                    shown = settings.useCustomName,
                    animateFirst = nameRowAnimateIn,
                    onExited = {
                        nameRowVisible = false
                        nameRowAnimateIn = false
                    }
                )
            }
        }

        val folderName = remember(settings.folderPath, settings.folderUri) {
            when {
                settings.folderPath.isNotBlank() -> File(settings.folderPath).name
                settings.folderUri.isBlank() -> null
                else -> runCatching {
                    DocumentFile.fromTreeUri(ctx, Uri.parse(settings.folderUri))?.name
                }.getOrNull()
            }
        }
        val folderLabel = remember(settings.folderPath, folderName) {
            if (settings.folderPath.isNotBlank()) storageRelativeLabel(File(settings.folderPath)) else folderName
        }
        Section(
            c, ui,
            footer = if (settings.useCustomFolder) {
                if (folderLabel != null) "المجلد الحالي: $folderLabel" else "لم يتم اختيار مجلد (سيتم الحفظ في التنزيلات)"
            } else null
        ) {
            IosMenuRow(
                ui = ui,
                title = "مكان الحفظ",
                options = listOf("مجلد التنزيلات", "مجلد مخصص"),
                selected = if (settings.useCustomFolder) 1 else 0,
                onSelect = { settings.updateUseCustomFolder(it == 1) },
                icon = R.drawable.ic_row_folder,
                iconBg = IosColors.Blue
            )
            if (settings.useCustomFolder) {
                FadeIn(0) {
                    Column {
                        IosDivider(ui)
                        IosValueRow(
                            ui = ui,
                            title = "اختيار المجلد",
                            value = folderName ?: "",
                            icon = R.drawable.ic_row_folder,
                            iconBg = IosColors.Cyan,
                            onClick = {
                                if (fileBrowser != null) {
                                    // مستعرض الملفات المدمج (نفس شكل مستعرض الصور)
                                    fileBrowser.open(
                                        startPath = settings.folderPath,
                                        onSystemPicker = { folderPicker.launch(null) }
                                    ) { path ->
                                        settings.updateFolderPath(path)
                                        settings.updateFolderUri("")
                                        settings.updateUseCustomFolder(true)
                                    }
                                } else {
                                    folderPicker.launch(null)
                                }
                            }
                        )
                    }
                }
            }
        }

        Section(c, ui) {
            IosRow(ui, "الوضع الداكن", icon = R.drawable.ic_row_moon, iconBg = IosColors.Cyan) {
                LiquidToggle(
                    selected = { pendingDark ?: settings.darkMode },
                    onSelect = { v ->
                        val window = ctx.findActivity()?.window
                        if (themeReveal != null && window != null) {
                            pendingDark = v   // الزر يتحرك فوراً حسب اختيار المستخدم، والثيم ينتظر لين تخلص حركته
                        } else {
                            settings.updateDarkMode(v)
                        }
                    },
                    // الحركة خلصت (الإبهام استقر): هسه نلتقط الشاشة ونشغّل موجة النقاط مباشرة
                    onSettled = { v ->
                        val window = ctx.findActivity()?.window
                        if (themeReveal != null && window != null) {
                            if (v == settings.darkMode) {
                                pendingDark = null   // رجع لنفس القيمة: ما في شي يتبدّل
                            } else {
                                themeReveal.start(window, v) {
                                    settings.updateDarkMode(v)
                                    pendingDark = null
                                }
                            }
                        }
                    },
                    backdrop = ui.backdrop,
                    dark = ui.dark
                )
            }
        }

        Section(c, ui, footer = "تتحكم بالشريط السفلي والأزرار الزجاجية، وتشوف التغيير مباشرة وأنت تسحب.") {
            GlassSliderRow(
                ui = ui,
                title = "الشفافية",
                icon = R.drawable.ic_row_palette,
                iconBg = IosColors.Cyan,
                value = settings.transparency,
                onChange = { settings.updateTransparency(it) }
            )
            IosDivider(ui)
            GlassSliderRow(
                ui = ui,
                title = "الضبابية",
                icon = R.drawable.ic_row_photo,
                iconBg = IosColors.Indigo,
                value = settings.blurLevel,
                onChange = { settings.updateBlur(it) }
            )
            IosDivider(ui)
            GlassSliderRow(
                ui = ui,
                title = "الانكسار",
                icon = R.drawable.ic_row_app,
                iconBg = IosColors.Purple,
                value = settings.refraction,
                onChange = { settings.updateRefraction(it) }
            )
            IosDivider(ui)
            IosRow(ui, "إعادة الضبط", onClick = { settings.resetBarControls() }) {
                IosChevron(ui)
            }
        }

        Section(c, ui) {
            IosRow(ui, "أيقونة التطبيق", icon = R.drawable.ic_row_app, iconBg = IosColors.Pink)
            IosDivider(ui)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconBackgrounds.indices.forEach { i ->
                    val selected = settings.iconIndex == i
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(
                                if (selected) 3.dp else 1.dp,
                                if (selected) ui.text else Color.White.copy(alpha = 0.3f),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                settings.updateIcon(i)
                                toast(ctx, "تم تغيير الأيقونة (قد يتطلب الأمر لحظات لتظهر في الشاشة الرئيسية)")
                            }
                    ) {
                        // نفس الأيقونة الحقيقية: الخلفية + الرمز (الجزء الظاهر من الأيقونة التكيّفية هو الوسط)
                        Image(
                            painter = painterResource(IconBgRes[i]),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().scale(1.5f)
                        )
                        Image(
                            painter = painterResource(IconFgRes[i]),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().scale(1.5f)
                        )
                    }
                }
            }
        }

        Section(c, ui) {
            IosRow(ui, "لون الأزرار", icon = R.drawable.ic_row_palette, iconBg = IosColors.Orange)
            IosDivider(ui)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccentColors.chunked(7).forEachIndexed { rowIndex, rowColors ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        rowColors.forEachIndexed { colIndex, col ->
                            val index = rowIndex * 7 + colIndex
                            val selected = !settings.customAccent && settings.accentIndex == index
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(
                                        if (selected) 3.dp else 1.dp,
                                        if (selected) ui.text else Color.White.copy(alpha = 0.3f),
                                        CircleShape
                                    )
                                    .clickable { settings.updateAccent(index) }
                            )
                        }
                    }
                }
            }
        }

        Section(c, ui, footer = "اسحب لأي لون تريده، والتغيير ينطبق على التطبيق كله مباشرة.") {
            CustomAccentRows(ui, settings)
        }
    }
}
