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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.xezn.imageresizer.anim.LiquidMenuHost
import com.xezn.imageresizer.anim.TabRevealHost
import com.xezn.imageresizer.liquid.LiquidBottomTab
import com.xezn.imageresizer.liquid.LiquidBottomTabs
import com.xezn.imageresizer.liquid.LiveBackgroundLayer
import com.xezn.imageresizer.liquid.liveBackgroundTouch
import com.xezn.imageresizer.liquid.rememberLiveBackground

/** iconRes = أيقونة عادية (outline)، iconFillRes = نفس الأيقونة معبّأة وتظهر لما يكون التبويب مختار (مثل iOS) */
data class TabItem(val label: String, val iconRes: Int, val iconFillRes: Int)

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

    val colorScheme = if (dark) {
        darkColorScheme(primary = accent)
    } else {
        lightColorScheme(primary = accent)
    }

    MaterialTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalGallery provides gallery,
            LocalFileBrowser provides fileBrowser,
            LocalThemeReveal provides themeReveal,
            LocalGlass provides glassStyle
        ) {
            // الأزرار والبطاقات تأخذ الخلفية فقط، والشريط السفلي يأخذ كل المحتوى
            val uiForContent = UiCtx(backdropBg, dark, accent)
            val tabs = listOf(
                TabItem("الأبعاد", R.drawable.ic_tab_resize, R.drawable.ic_tab_resize_fill),
                TabItem("الحجم", R.drawable.ic_tab_size, R.drawable.ic_tab_size_fill),
                TabItem("تواصل", R.drawable.ic_tab_contact, R.drawable.ic_tab_contact_fill),
                TabItem("الإعدادات", R.drawable.ic_tab_settings, R.drawable.ic_tab_settings_fill)
            )

            // مكان الشريط السفلي ومكان منطقة الصفحات، عشان موجة التبديل تطلع من الزر اللي انضغط
            val density = LocalDensity.current
            var barBounds by remember { mutableStateOf<Rect?>(null) }
            var hostOrigin by remember { mutableStateOf(Offset.Zero) }

            // القوائم المنسدلة (LiquidMenuMorph) تنرسم فوق كل شي، حتى الشريط السفلي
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
                        tabCenter = { i ->
                            val b = barBounds
                            if (b == null) {
                                null
                            } else {
                                // نفس حسابات LiquidBottomTabs: بادينق 4dp، والتبويب 0 على اليمين (RTL)
                                val inner = with(density) { 4.dp.toPx() }
                                val tabW = (b.width - 2f * inner) / tabs.size
                                Offset(
                                    b.right - inner - tabW * (i + 0.5f) - hostOrigin.x,
                                    b.center.y - hostOrigin.y
                                )
                            }
                        },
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
                val contentColor = if (onPaper) Color(0xFF201C15) else if (dark) Color.White else Color(0xFF101828)
                LiquidBottomTabs(
                    selectedTabIndex = { tab },
                    onTabSelected = { tab = it },
                    backdrop = backdropAll,
                    tabsCount = tabs.size,
                    dark = dark && !onPaper,
                    accentColor = accent,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 36.dp, vertical = 16.dp)
                        .onGloballyPositioned { barBounds = it.boundsInRoot() }
                ) {
                    tabs.forEachIndexed { index, item ->
                        LiquidBottomTab({ tab = index }) {
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .paint(
                                        painterResource(if (tab == index) item.iconFillRes else item.iconRes),
                                        colorFilter = ColorFilter.tint(contentColor)
                                    )
                            )
                            BasicText(
                                item.label,
                                style = TextStyle(contentColor, 11.sp)
                            )
                        }
                    }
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
