package com.xezn.imageresizer

import io.github.neoruaa.glasmio.icons.SfIcon
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xezn.imageresizer.anim.LiquidMenuRequest
import com.xezn.imageresizer.anim.LocalLiquidMenu

/*
 * مكوّنات قوائم iOS المجمّعة (grouped list): بطاقة داكنة بزوايا كبيرة، صفوف بأيقونة ملوّنة،
 * فواصل رفيعة، سهم جانبي، وشرح صغير تحت المجموعة.
 */

val UiCtx.cardBg: Color get() = if (dark) Color(0xFF1C1C1E) else Color.White
val UiCtx.dividerColor: Color get() = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.12f)

/** المجموعة: بطاقة واحدة فيها عدة صفوف. */
@Composable
fun IosGroup(ui: UiCtx, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(ui.cardBg),
        content = content
    )
}

/** فاصل بين صفين. withIcon = الصف اللي فوقه فيه أيقونة، فالفاصل يبدأ من النص مو من الحافة. */
@Composable
fun IosDivider(ui: UiCtx, withIcon: Boolean = true) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = if (withIcon) 58.dp else 16.dp, end = 16.dp)
            .height(0.5.dp)
            .background(ui.dividerColor)
    )
}

/** الشرح الصغير الرمادي تحت المجموعة. */
@Composable
fun IosFooter(ui: UiCtx, text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = ui.subText,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    )
}

/** المربع الملوّن اللي فيه الأيقونة. */
@Composable
fun IosIcon(icon: Int, bg: Color) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(icon, 19.dp)
    }
}

@Composable
fun IosChevron(ui: UiCtx, upDown: Boolean = false) {
    // السهم الجانبي يشير لجهة "الأمام": يسار في RTL (العربية)، ويمين في LTR (الإنجليزية)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    SfIcon(
        when {
            upDown -> "chevron.up.chevron.down"
            rtl -> "chevron.left"
            else -> "chevron.right"
        },
        contentDescription = null,
        tint = ui.subText.copy(alpha = 0.75f),
        size = if (upDown) 18.dp else 16.dp
    )
}

/**
 * صف عام: [أيقونة] العنوان ........ trailing.
 * fillTrailing = true لما الـ trailing يبي ياخذ كل المساحة الباقية (مثل خانة الكتابة).
 */
@Composable
fun IosRow(
    ui: UiCtx,
    title: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    iconBg: Color = Color.Gray,
    onClick: (() -> Unit)? = null,
    fillTrailing: Boolean = false,
    titleMaxLines: Int = 1,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (pressed && onClick != null) ui.text.copy(alpha = 0.08f) else Color.Transparent)
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick
                ) else Modifier
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            IosIcon(icon, iconBg)
            Spacer(Modifier.width(12.dp))
        }
        // العنوان ياخذ المتبقي ويقص بـ … لو ضاق المكان، والقيمة (trailing) تنقاس أول وتبقى سطر واحد (ما تنكسر)
        Text(
            title, color = ui.text, fontSize = 17.sp,
            maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis,
            modifier = if (fillTrailing) Modifier else Modifier.weight(1f)
        )
        if (!fillTrailing) Spacer(Modifier.width(8.dp))
        trailing()
    }
}

/** صف "القيمة + سهم" مثل "تاريخ الإنشاء ‹". */
@Composable
fun IosValueRow(
    ui: UiCtx,
    title: String,
    value: String,
    icon: Int? = null,
    iconBg: Color = Color.Gray,
    onClick: (() -> Unit)? = null
) {
    IosRow(ui, title, icon = icon, iconBg = iconBg, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (value.isNotEmpty()) Text(value, color = ui.subText, fontSize = 17.sp, maxLines = 1, softWrap = false)
            IosChevron(ui)
        }
    }
}

/**
 * صف قائمة منسدلة: القيمة الحالية + سهمين. الضغط يشغّل انيميشن LiquidMenuMorph:
 * النص نفسه يتحرك ويتحول لقطرة ثم لقائمة، وعند الإغلاق ترجع القائمة وتذوب داخل النص.
 */
@Composable
fun IosMenuRow(
    ui: UiCtx,
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    icon: Int? = null,
    iconBg: Color = Color.Gray
) {
    val menu = LocalLiquidMenu.current
    val key = remember { Any() }
    // الـ overlay يقرأ آخر قيمة دايماً (حتى لو تغيرت وقت الإغلاق)
    val curOptions by rememberUpdatedState(options)
    val curSelected by rememberUpdatedState(selected)
    val curOnSelect by rememberUpdatedState(onSelect)
    var bounds by remember { mutableStateOf<Rect?>(null) }

    // نفس مظهر النص بالضبط: يُستخدم في الصف وفي الـ overlay
    val anchorContent: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(curOptions.getOrElse(curSelected) { "" }, color = ui.subText, fontSize = 17.sp, maxLines = 1, softWrap = false)
            IosChevron(ui, upDown = true)
        }
    }
    val hidden = menu != null && menu.activeKey == key

    IosRow(
        ui, title, icon = icon, iconBg = iconBg,
        onClick = {
            val b = bounds
            if (menu != null && b != null) {
                menu.open(
                    LiquidMenuRequest(
                        key = key,
                        anchor = b,
                        options = { curOptions },
                        selected = { curSelected },
                        onSelect = { curOnSelect(it) },
                        anchorContent = anchorContent
                    )
                )
            }
        }
    ) {
        Box(
            Modifier
                .onGloballyPositioned { bounds = it.boundsInRoot() }
                .graphicsLayer { alpha = if (hidden) 0f else 1f }
        ) { anchorContent() }
    }
}

/**
 * صف زر يفتح قائمة بمحتوى مخصص (شبكة ألوان، سلايدرات...) بنفس انيميشن LiquidMenuMorph:
 * الـ [anchor] (معاينة صغيرة + سهمين) يتحول لقطرة ثم لقائمة بحجم [contentSize]،
 * وعند الإغلاق ترجع القائمة وتذوب داخله. [panel] يستقبل دالة الإغلاق.
 */
@Composable
fun IosPanelMenuRow(
    ui: UiCtx,
    title: String,
    contentSize: DpSize,
    anchor: @Composable () -> Unit,
    panel: @Composable (close: () -> Unit) -> Unit,
    icon: Int? = null,
    iconBg: Color = Color.Gray,
    timeScale: Float = 2.1f
) {
    val menu = LocalLiquidMenu.current
    val key = remember { Any() }
    val curAnchor by rememberUpdatedState(anchor)
    val curPanel by rememberUpdatedState(panel)
    var bounds by remember { mutableStateOf<Rect?>(null) }

    // نفس مظهر الطرف بالضبط: يُستخدم في الصف وفي الـ overlay
    val anchorContent: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            curAnchor()
            IosChevron(ui, upDown = true)
        }
    }
    val hidden = menu != null && menu.activeKey == key

    IosRow(
        ui, title, icon = icon, iconBg = iconBg,
        onClick = {
            val b = bounds
            if (menu != null && b != null) {
                menu.open(
                    LiquidMenuRequest(
                        key = key,
                        anchor = b,
                        anchorContent = anchorContent,
                        contentSize = contentSize,
                        content = { close -> curPanel(close) },
                        timeScale = timeScale
                    )
                )
            }
        }
    ) {
        Box(
            Modifier
                .onGloballyPositioned { bounds = it.boundsInRoot() }
                .graphicsLayer { alpha = if (hidden) 0f else 1f }
        ) { anchorContent() }
    }
}

/** صف فيه خانة كتابة على الطرف الثاني. */
@Composable
fun IosFieldRow(
    ui: UiCtx,
    title: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Number,
    icon: Int? = null,
    iconBg: Color = Color.Gray
) {
    IosRow(ui, title, icon = icon, iconBg = iconBg, fillTrailing = true) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = ui.text, fontSize = 17.sp, textAlign = TextAlign.End),
            cursorBrush = SolidColor(ui.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            color = ui.subText.copy(alpha = 0.6f),
                            fontSize = 17.sp,
                            textAlign = TextAlign.End
                        )
                    }
                    inner()
                }
            }
        )
    }
}

/** ألوان مربعات الأيقونات (نفس ألوان iOS). */
object IosColors {
    val Blue = Color(0xFF0A84FF)
    val Indigo = Color(0xFF5E5CE6)
    val Purple = Color(0xFFBF5AF2)
    val Green = Color(0xFF30D158)
    val Orange = Color(0xFFFF9F0A)
    val Pink = Color(0xFFFF375F)
    val Cyan = Color(0xFF32ADE6)
    val Telegram = Color(0xFF229ED9)
    val TikTok = Color(0xFFFE2C55)
}
