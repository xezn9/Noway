package com.xezn.imageresizer

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Typography
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.glasmioColorScheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import com.xezn.imageresizer.anim.LiquidMenuHost
import com.xezn.imageresizer.anim.TabRevealHost
import com.xezn.imageresizer.liquid.LiveBackgroundLayer
import com.xezn.imageresizer.liquid.liveBackgroundTouch
import com.xezn.imageresizer.liquid.rememberLiveBackground

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // بدون هذا النظام يرسم طبقة شبه معتمة تحت شريط التنقل ولا تبقى الواجهة كاملة الشاشة
        window.isNavigationBarContrastEnforced = false
        // تنزيل إطارات حركة صفحة التواصل (مرة وحدة، ويكمل من وين وقف إذا انقطع)
        KvFrames.start(applicationContext)
        val settings = SettingsStore(this)
        setContent { App(settings) }
    }
}

@Composable
fun App(settings: SettingsStore) {
    val dark = settings.darkMode
    val accent = settings.accentColor
    var tab by rememberSaveable { mutableStateOf(0) }

    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            // تبويب التواصل أبيض (KV Freight)، فأيقونات شريط الحالة والتنقل تصير غامقة
            controller.isAppearanceLightStatusBars = !dark || tab == 2
            controller.isAppearanceLightNavigationBars = !dark || tab == 2
        }
    }

    val gallery = remember { GalleryState() }
    val fileBrowser = remember { FileBrowserState() }
    val themeReveal = remember { ThemeRevealState() }
    val glassStyle = remember(settings) { GlassStyle(settings) }
    val backdropAll = rememberLayerBackdrop()
    val backdropBg = rememberLayerBackdrop()

    // الخلفية السوداء المنقطة (محوّلة من LiveBackground.java حق HyperSpring)
    val liveBg = rememberLiveBackground(dark, accent, paused = { themeReveal.overlayVisible })

    GlasmioTheme(
        isDark = dark,
        colorScheme = remember(dark, accent) { glasmioColorScheme(dark, accent) },
        typography = Typography()
    ) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalGallery provides gallery,
            LocalFileBrowser provides fileBrowser,
            LocalThemeReveal provides themeReveal,
            LocalGlass provides glassStyle
        ) {
            // الأزرار والبطاقات تأخذ الخلفية فقط، والشريط السفلي يأخذ كل المحتوى
            val uiForContent = UiCtx(backdropBg, dark, accent)
            val tabs = remember {
                listOf(
                    GlasmioTabItem(0, "الأبعاد", SfSymbol.Resize),
                    GlasmioTabItem(1, "الحجم", SfSymbol.ArchiveBoxFilled),
                    GlasmioTabItem(2, "تواصل", SfSymbol.PaperplaneFilled),
                    GlasmioTabItem(3, "الإعدادات", SfSymbol.GearshapeFilled)
                )
            }

            // مكان كل تبويب بالشريط ومكان منطقة الصفحات، عشان موجة التبديل تطلع من الزر اللي انضغط
            val tabCenters = remember { arrayOfNulls<Offset>(4) }
            var hostOrigin by remember { mutableStateOf(Offset.Zero) }

            // القوائم المنسدلة (LiquidMenuMorph) تنرسم فوق كل شي، حتى الشريط السفلي
            GlasmioBackdropProvider(backdropBg) {
            LiquidMenuHost(
                dark = dark,
                accent = accent,
                textColor = if (dark) Color.White else Color(0xFF101828),
                modifier = Modifier.fillMaxSize()
            ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .liveBackgroundTouch(liveBg)
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdropAll)
                ) {
                    LiveBackgroundLayer(
                        liveBg,
                        Modifier
                            .fillMaxSize()
                            .layerBackdrop(backdropBg)
                    )

                    TabRevealHost(
                        selectedTab = tab,
                        tabCenter = { i -> tabCenters[i]?.let { it - hostOrigin } },
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { hostOrigin = it.positionInRoot() },
                        accent = accent
                    ) { index, revealBase ->
                        when (index) {
                            0 -> ResizeScreen(uiForContent, settings, revealBase)
                            1 -> SizeScreen(uiForContent, settings, revealBase)
                            2 -> ContactScreen(uiForContent, revealBase)
                            else -> SettingsScreen(uiForContent, settings, revealBase)
                        }
                    }
                }

                // تغبيش تدريجي بأعلى الشاشة (المحتوى يمر تحت شريط الحالة)
                TopProgressiveBlur(backdropAll, Modifier.align(Alignment.TopCenter))

                val onPaper = tab == 2
                val compact = remember { mutableFloatStateOf(0f) }
                ProvideUserGlass(dark && !onPaper, accent) {
                    GlasmioNavigationBar(
                        items = tabs,
                        selectedKey = tab,
                        onSelected = { tab = it },
                        onExpand = { compact.floatValue = 0f },
                        compactProgress = compact,
                        compactSize = 48.dp,
                        backdrop = backdropAll,
                        onItemBoundsChanged = { key, bounds -> tabCenters[key] = bounds.center },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                            .fillMaxWidth()
                    )
                }

                // مستعرض الصور المدمج: شاشة كاملة فوق كل شي (حتى الشريط السفلي)
                GalleryOverlay(gallery, uiForContent)

                // مستعرض الملفات المدمج (اختيار مجلد الحفظ): نفس الورقة السفلية
                FileBrowserOverlay(fileBrowser, uiForContent)

                // انيميشن تبديل الثيم: صورة الشاشة القديمة تنثقب بدائرة تكبر من الزر
                ThemeRevealOverlay(themeReveal)
            }
            }
            }
        }
    }
}
