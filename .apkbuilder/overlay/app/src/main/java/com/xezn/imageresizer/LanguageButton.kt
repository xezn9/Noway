package com.xezn.imageresizer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xezn.imageresizer.anim.LiquidMenuRequest
import com.xezn.imageresizer.anim.LocalLiquidMenu

/**
 * زر "اللغة" (منفصل عن بطاقة الإعدادات). الضغط عليه يحوّل الزر نفسه لقائمة بانيميشن LiquidMenuMorph
 * (نفس انيميشن باقي القوائم): الزر يتحول لقطرة ثم يتمدد لقائمة فيها النظام والعربية والإنجليزية، وعند الإغلاق
 * ترجع القائمة وتذوب داخل الزر.
 *
 * تبديل اللغة يقلب اتجاه الواجهة كله (RTL <-> LTR). عشان ما يبين أي شي مكسور بنص الحركة:
 *  - اللغة ما تنطبق وقت ما القائمة تغلق، تنتظر لين تخلص حركة الإغلاق كلها (الزر يرجع مستقر).
 *  - وقتها نستخدم انيميشن تبديل الثيم (صورة الشاشة + موجة النقاط)، فالقلب من اليمين لليسار يصير تحت الموجة
 *    وما يشوفه المستخدم يقفز.
 */
@Composable
fun LanguageButton(ui: UiCtx, settings: SettingsStore, modifier: Modifier = Modifier) {
    val menu = LocalLiquidMenu.current
    val reveal = LocalThemeReveal.current
    val ctx = LocalContext.current
    val key = remember { Any() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    // اللغة المختارة من القائمة وتنتظر لين يخلص إغلاق القائمة
    var pending by remember { mutableStateOf<LangMode?>(null) }
    // "النظام" أول خيار (الافتراضي)، بعده العربية والإنجليزية
    val langs = remember { LangMode.values().toList() }
    val curUi by rememberUpdatedState(ui)

    // نفس المحتوى بالضبط يُرسم بالزر الحقيقي وبالـ overlay (اللي يتحرك وقت الانيميشن)، فما فيه قفزة عند التسليم
    val body: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IosIcon(R.drawable.ic_row_globe, IosColors.Blue)
            Spacer(Modifier.width(12.dp))
            Text(tr("اللغة", "Language"), color = curUi.text, fontSize = 17.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(settings.languageMode.label(), color = curUi.subText, fontSize = 17.sp, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            IosChevron(curUi, upDown = true)
        }
    }

    // الزر الحقيقي كله (بخلفيته) يختفي وقت ما القائمة شغالة (الـ overlay يرسم نسخة طبق الأصل منه)
    val hidden = menu != null && menu.activeKey == key

    // تطبيق اللغة بعد ما تنتهي حركة الإغلاق (القائمة صارت Closed) وبانيميشن الموجة
    val idle = menu?.isClosed ?: true
    LaunchedEffect(pending, idle) {
        val target = pending ?: return@LaunchedEffect
        if (!idle) return@LaunchedEffect
        pending = null
        if (target == settings.languageMode) return@LaunchedEffect
        // لو اللغة الفعلية ما تتغير (مثلاً النظام والهاتف عربي، واختار العربية) ما نحتاج انيميشن القلب
        if (target.resolve() == settings.language) {
            settings.updateLanguageMode(target)
            return@LaunchedEffect
        }
        val window = ctx.findActivity()?.window
        if (reveal != null && window != null) {
            reveal.start(window, curUi.dark) { settings.updateLanguageMode(target) }
        } else {
            settings.updateLanguageMode(target)
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .graphicsLayer { alpha = if (hidden) 0f else 1f }
            .clip(RoundedCornerShape(percent = 50))
            .background(ui.cardBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                val b = bounds
                // ما نفتح وقت ما انيميشن تبديل اللغة شغال
                if (menu != null && b != null && reveal?.running != true) {
                    menu.open(
                        LiquidMenuRequest(
                            key = key,
                            anchor = b,
                            options = { langs.map { it.label() } },
                            selected = { langs.indexOf(settings.languageMode) },
                            onSelect = { pending = langs[it] },
                            anchorContent = body,
                            anchorFill = true,
                            anchorInset = DpSize.Zero,
                            anchorColor = curUi.cardBg,
                            matchAnchorWidth = true
                        )
                    )
                }
            }
    ) { body() }
}
