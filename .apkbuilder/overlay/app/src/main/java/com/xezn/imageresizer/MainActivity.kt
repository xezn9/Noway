package com.xezn.imageresizer

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.xezn.imageresizer.anim.LiquidMenuHost
import com.xezn.imageresizer.anim.TabRevealHost
import com.xezn.imageresizer.liquid.LiveBackgroundLayer
import com.xezn.imageresizer.liquid.liveBackgroundTouch
import com.xezn.imageresizer.liquid.rememberLiveBackground
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.LocalGlasmioDisplayCutoutFixEnabled
import io.github.neoruaa.glasmio.core.glasmioColorScheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.glassBackdropSource
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop as rememberGlasmioLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.LocalGlasmioNavigationLabelVisibility

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // بدون هذا النظام يرسم طبقة شبه معتمة تحت شريط التنقل ولا تبقى الواجهة كاملة الشاشة
        window.isNavigationBarContrastEnforced = false
        // تنزيل إطارات حركة صفحة التواصل (مرة وحدة، ويكمل من وين وقف إذا انقطع)
        KvFrames.start(applicationContext)
        // تنزيل صور الأيقونات الثمان (مرة وحدة) لمعاينتها في الإعدادات
        IconArt.start(applicationContext)
        val settings = SettingsStore(this).also { appSettings = it }
        // لو التطبيق كرّش قبل، نعلم المستخدم وين انحفظ تقرير السبب
        CrashLogger.takePendingNotice(this)?.let {
            Toast.makeText(
                this,
                tr("صار كراش وانحفظ تقريره بمجلد Download باسم:\n$it", "A crash happened. The report was saved in Download as:\n$it"),
                Toast.LENGTH_LONG
            ).show()
        }
        // التحديثات: تنظيف، إظهار التحديث المنزّل (إن وجد)، وتشغيل التحديث التلقائي بالخلفية إذا كان مفعّل
        UpdateManager.onAppStart(applicationContext, settings.autoUpdate)
        setContent { App(settings) }
    }

    private var appSettings: SettingsStore? = null

    // النظام ممكن يرجّع شريط الحالة لما يرجع التطبيق من الخلفية أو بعد نافذة نظام، فنخفيه مرة ثانية
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideStatusBar(this)
    }

    override fun onResume() {
        super.onResume()
        // لو لغة التطبيق على "النظام" وغيّر المستخدم لغة الهاتف، التطبيق يتبعها لما يرجع له
        appSettings?.refreshSystemLanguage()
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
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    // شريط الحالة مخفي بكل الواجهات (السحب من فوق يطلعه مؤقتاً ويرجع ينخفي)
    LaunchedEffect(Unit) { hideStatusBar(view.context as? Activity) }

    val gallery = remember { GalleryState() }
    val fileBrowser = remember { FileBrowserState() }
    val contact = remember { ContactState() }
    val animSpeedScreen = remember { AnimSpeedScreenState() }
    val themeReveal = remember { ThemeRevealState() }
    val themeStudio = remember { ThemeStudioState() }
    val updateDialog = remember { UpdateDialogState() }
    val glassStyle = remember(settings) { GlassStyle(settings) }
    val backdropAll = rememberLayerBackdrop()
    val backdropBg = rememberLayerBackdrop()
    // خلفية الشريط السفلي (Glasmio) تسجّل نفس المحتوى، منفصلة عن backdrop حق باقي التطبيق
    val glasmioBackdrop = rememberGlasmioLayerBackdrop()
    // الخلفية فقط (بدون البطاقات والأزرار) لزجاج Glasmio حق الأزرار والعجلة
    val glasmioBg = rememberGlasmioLayerBackdrop()

    // الخلفية السوداء المنقطة (محوّلة من LiveBackground.java حق HyperSpring)
    val liveBg = rememberLiveBackground(
        dark, accent,
        style = settings.bgStyle,
        paused = { themeReveal.overlayVisible || settings.bgStyle == 0 || themeStudio.progress.value >= 1f }
    )

    val colorScheme = if (dark) {
        darkColorScheme(primary = accent)
    } else {
        lightColorScheme(primary = accent)
    }

    MaterialTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(
            LocalLayoutDirection provides Lang.direction,
            LocalGallery provides gallery,
            LocalFileBrowser provides fileBrowser,
            LocalContact provides contact,
            LocalAnimSpeedScreen provides animSpeedScreen,
            LocalThemeReveal provides themeReveal,
            LocalThemeStudio provides themeStudio,
            LocalUpdateDialog provides updateDialog,
            LocalGlass provides glassStyle
        ) {
            // الأزرار والبطاقات تأخذ الخلفية فقط، والشريط السفلي يأخذ كل المحتوى
            val uiForContent = UiCtx(backdropBg, dark, accent, glasmioBg)
            // أيقونات الشريط من مكتبة الأيقونات (SF Symbols)
            val tabs = remember(Lang.current) {
                listOf(
                    GlasmioTabItem(0, tr("خلفية", "Background"), SfSymbol.LassoSparkles),
                    GlasmioTabItem(1, tr("الحجم", "Size"), SfSymbol.Document),
                    GlasmioTabItem(2, tr("تعديل", "Edit"), SfSymbol.DocRichtext),
                    GlasmioTabItem(3, tr("الإعدادات", "Settings"), SfSymbol.SliderHorizontal3)
                )
            }

            // مراكز أزرار الشريط ومكان منطقة الصفحات (بإحداثيات النافذة)، عشان موجة التبديل تطلع من الزر اللي انضغط
            val tabCenters = remember { HashMap<Int, Offset>() }
            var hostOrigin by remember { mutableStateOf(Offset.Zero) }
            val compactProgress = remember { mutableStateOf(0f) }

            // حركة الشريط السفلي: يصغر شوي لما تنزل بأي صفحة ويرجع لما تطلع (تنطفي من الإعدادات)
            val barShrink = remember { BarShrinkState() }
            val barDensity = LocalDensity.current
            val barConnection = remember(settings) {
                BarShrinkConnection(
                    state = barShrink,
                    enabled = { settings.barShrinkEnabled },
                    downPx = with(barDensity) { 28.dp.toPx() },
                    upPx = with(barDensity) { 14.dp.toPx() }
                )
            }
            val barScale = animateFloatAsState(
                targetValue = if (barShrink.compact && settings.barShrinkEnabled) BarShrink.Scale else 1f,
                animationSpec = BarShrink.spec(),
                label = "barShrinkScale"
            )
            // خيار "إخفاء التسمية أثناء التصغير": أسماء التبويبات تخفت وتنطوي لما الشريط يكون مصغّر
            val labelVisibility = animateFloatAsState(
                targetValue = if (barShrink.compact && settings.barShrinkEnabled && settings.barHideLabels) 0f else 1f,
                animationSpec = tween(BarShrink.LabelFadeMs),
                label = "barLabelVisibility"
            )
            // تبديل التبويب = صفحة جديدة من فوق، فالشريط يرجع طبيعي
            LaunchedEffect(tab) { barShrink.compact = false }

            // القوائم المنسدلة (LiquidMenuMorph) تنرسم فوق كل شي، حتى الشريط السفلي
            LiquidMenuHost(
                dark = dark,
                accent = accent,
                textColor = if (dark) Color.White else Color(0xFF101828),
                modifier = Modifier.fillMaxSize(),
                // قوائم الألوان تاخذ زجاج Glasmio
                glassBackdrop = glasmioBackdrop
            ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .liveBackgroundTouch(liveBg)
            ) {
                // كل شي تحت واجهة سرعة الانيميشن: يتغبش ويصغر شوي مع تقدم فتحها (الزر يتحول للواجهة)
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = animSpeedScreen.progress.value
                            val r = p * 26.dp.toPx()
                            renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                            val s = 1f - 0.03f * p
                            scaleX = s
                            scaleY = s
                        }
                ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .islandWave()   // موجة الجزيرة (الضغط على الجزيرة بالإعدادات): تنحني فيها الصفحة كلها
                        .nestedScroll(barConnection)
                        .layerBackdrop(backdropAll)
                        .glassBackdropSource(glasmioBackdrop)
                        .trackBackdropPosition(glasmioBackdrop)
                ) {
                    TabRevealHost(
                        selectedTab = tab,
                        tabCenter = { i -> tabCenters[i]?.let { it - hostOrigin } },
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { hostOrigin = it.positionInWindow() },
                        accent = accent,
                        // الخلفية تنرسم داخل المضيف (مرة وحدة تحت الصفحات)، وموجة الانتقال تثني نقاطها/خطوطها
                        // معها. الخلفية السادة ما فيها شي يبين، فنتجاوز التأثير عليها.
                        background = {
                            if (settings.bgStyle != 0) {
                                LiveBackgroundLayer(
                                    liveBg,
                                    Modifier
                                        .fillMaxSize()
                                        .glassBackdropSource(glasmioBg)
                                        .trackBackdropPosition(glasmioBg)
                                        .layerBackdrop(backdropBg)
                                )
                            } else {
                                // خلفية سادة بدون نقاط (سوداء بالوضع الداكن)
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .glassBackdropSource(glasmioBg)
                                        .trackBackdropPosition(glasmioBg)
                                        .background(if (dark) Color.Black else Color(0xFFF4F4F7))
                                        .layerBackdrop(backdropBg)
                                )
                            }
                        },
                        backgroundWave = settings.bgStyle != 0,
                        style = settings.tabAnim
                    ) { index, revealBase ->
                        when (index) {
                            0 -> BackgroundScreen(uiForContent, settings, revealBase)
                            1 -> SizeScreen(uiForContent, settings, revealBase)
                            2 -> EditScreen(uiForContent, settings, revealBase)
                            else -> SettingsScreen(uiForContent, settings, revealBase)
                        }
                    }

                    // واجهة "ثيم التطبيق" فوق الصفحات
                    ThemeStudioOverlay(themeStudio, uiForContent, settings)
                }

                // تغبيش تدريجي بأعلى الشاشة (المحتوى يمر تحت شريط الحالة)
                TopProgressiveBlur(backdropAll, Modifier.align(Alignment.TopCenter))

                // قطرة الكاميرا بالإعدادات (فوق التغبيش)
                if (tab == 3 && themeStudio.progress.value == 0f) {
                    CameraDropOverlay(accent, settings.iconIndex, backdropAll)
                }

                val barDark = dark
                // الشريط السفلي من مكتبة Glasmio (الثيم هنا يخص الشريط فقط، وباقي التطبيق ما يتأثر)
                CompositionLocalProvider(
                    LocalGlasmioDisplayCutoutFixEnabled provides false,
                    LocalGlasmioNavigationLabelVisibility provides labelVisibility
                ) {
                    GlasmioTheme(
                        isDark = barDark,
                        colorScheme = remember(barDark, accent) { glasmioColorScheme(barDark, accent) }
                    ) {
                        // الشريط يستخدم مادة Glasmio الأصلية، وما يتأثر بسلايدرات الشفافية والضبابية والانكسار
                        GlasmioBackdropProvider(glasmioBackdrop) {
                            GlasmioNavigationBar(
                                items = tabs,
                                selectedKey = tab,
                                onSelected = { tab = it },
                                onExpand = { compactProgress.value = 0f },
                                compactProgress = compactProgress,
                                compactSize = CompactBottomControlSize,
                                onItemBoundsChanged = { key, bounds -> tabCenters[key] = bounds.center },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 20.dp, vertical = 16.dp)
                                    .graphicsLayer {
                                        val sc = barScale.value
                                        scaleX = sc
                                        scaleY = sc
                                        // الشريط ينزل ويختفي لما تنفتح واجهة الثيم
                                        translationY = themeStudio.progress.value * size.height * 2f
                                        transformOrigin = TransformOrigin(0.5f, 1f)
                                    }
                            )
                        }
                    }
                }

                }

                // مستعرض الصور المدمج: شاشة كاملة فوق كل شي (حتى الشريط السفلي)
                GalleryOverlay(gallery, uiForContent)

                // مستعرض الملفات المدمج (اختيار مجلد الحفظ): نفس الورقة السفلية
                FileBrowserOverlay(fileBrowser, uiForContent)

                // صفحة التواصل (تنفتح من زر بالإعدادات): ورقة سفلية بنفس أسلوب المستعرضين
                ContactOverlay(contact, uiForContent)

                // واجهة سرعة الانيميشن (تنفتح من زر بالإعدادات): شاشة كاملة فيها معاينة للسرعات
                AnimSpeedOverlay(animSpeedScreen, uiForContent, settings)

                // نافذة التحديث (يدوي/تلقائي): التحقق، التنزيل، والتثبيت
                UpdateOverlay(updateDialog, uiForContent, settings)

                // انيميشن تبديل الثيم: صورة الشاشة القديمة تنثقب بدائرة تكبر من الزر
                ThemeRevealOverlay(themeReveal)
            }
            }
        }
    }
}


private fun hideStatusBar(activity: Activity?) {
    val window = activity?.window ?: return
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.statusBars())
}
