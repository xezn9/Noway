package com.xezn.imageresizer

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

val AccentColors: List<Color> = listOf(
    Color(0xFF2D6BFF), Color(0xFF7C3AED), Color(0xFFEC4899), Color(0xFFEF4444),
    Color(0xFFF97316), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF14B8A6),
    Color(0xFF06B6D4), Color(0xFF4F46E5), Color(0xFF84CC16), Color(0xFFF43F5E),
    Color(0xFF64748B), Color(0xFF92400E),
    // ألوان إضافية
    Color(0xFF0EA5E9), Color(0xFFD946EF), Color(0xFFA855F7), Color(0xFFEAB308),
    Color(0xFF22C55E), Color(0xFF2DD4BF), Color(0xFFFF6B6B), Color(0xFFFDBA74),
    Color(0xFF1E3A8A), Color(0xFF9F1239), Color(0xFF65A30D), Color(0xFFD6B88A),
    Color(0xFFE5E7EB), Color(0xFFFACC15)
)

/**
 * ألوان الأيقونات الثمان (لون القطرة اللزجة عند نزول الأيقونة). الترتيب:
 * 0 الاسفنجة (الأساسية)، 1 الهامستر، 2 الأحمر (أمونغ)، 3 رائد الفضاء، 4 الكمبيوتر القديم، 5 الماك، 6 البطة، 7 الطيارة.
 */
val IconBackgrounds: List<Color> = listOf(
    Color(0xFF2F8CE8), Color(0xFFD9A774), Color(0xFFC62F3C), Color(0xFF9DB7D0),
    Color(0xFFD8D2C4), Color(0xFFC9CDD2), Color(0xFF3B9BFF), Color(0xFFB00012)
)

data class ExportPrefs(
    val format: String,
    val useCustomName: Boolean,
    val customName: String,
    val useCustomFolder: Boolean,
    val folderUri: String,
    val folderPath: String = ""
)

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var format by mutableStateOf(prefs.getString("format", "JPG") ?: "JPG")
        private set
    var useCustomName by mutableStateOf(prefs.getBoolean("use_custom_name", false))
        private set
    var customName by mutableStateOf(prefs.getString("custom_name", "") ?: "")
        private set
    var useCustomFolder by mutableStateOf(prefs.getBoolean("use_custom_folder", false))
        private set
    var folderUri by mutableStateOf(prefs.getString("folder_uri", "") ?: "")
        private set
    /** مسار المجلد المختار من المستعرض المدمج (له الأولوية على folderUri القديم المختار من مستعرض النظام) */
    var folderPath by mutableStateOf(prefs.getString("folder_path", "") ?: "")
        private set
    var darkMode by mutableStateOf(prefs.getBoolean("dark_mode", true))
        private set
    /** true = تحديث تلقائي (ينزّل التحديث لحاله ويطلع للمستخدم زر تثبيت عند فتح التطبيق)، false = تحديث يدوي. الافتراضي تلقائي */
    var autoUpdate by mutableStateOf(prefs.getBoolean("auto_update", true))
        private set
    /** عنوان سيرفر إزالة الخلفية (FastAPI + rembg)، مثل http://192.168.1.5:8000 */
    var bgServerUrl by mutableStateOf(prefs.getString("bg_server_url", "") ?: "")
        private set
    /**
     * نمط الخلفية: 0 = سادة، 1 = منقطة (الافتراضي)، 2 = شبكية (مربعات صغيرة)، 3 = مائلة (خطوط مائلة رفيعة).
     * للمستخدمين القدام: لو ما فيه "bg_style" نحوّل قيمة "bg_dots" القديمة (true = منقطة، false = سادة).
     */
    var bgStyle by mutableIntStateOf(
        if (prefs.contains("bg_style")) prefs.getInt("bg_style", 1).coerceIn(0, 3)
        else if (prefs.getBoolean("bg_dots", true)) 1 else 0
    )
        private set
    /** true = الشريط السفلي يصغر شوي لما تنزل بالصفحة ويرجع لما تطلع (الافتراضي) */
    var barShrinkEnabled by mutableStateOf(prefs.getBoolean("bar_shrink", true))
        private set
    /** true = أسماء التبويبات تختفي وقت ما الشريط السفلي يكون مصغّر (الافتراضي: ما تختفي) */
    var barHideLabels by mutableStateOf(prefs.getBoolean("bar_hide_labels", false))
        private set
    var accentIndex by mutableIntStateOf(prefs.getInt("accent_index", 0).coerceIn(0, AccentColors.size - 1))
        private set
    var customAccent by mutableStateOf(prefs.getBoolean("accent_custom", false))
        private set
    var accentHue by mutableFloatStateOf(prefs.getFloat("accent_h", 210f))
        private set
    var accentSat by mutableFloatStateOf(prefs.getFloat("accent_s", 0.85f))
        private set
    var accentVal by mutableFloatStateOf(prefs.getFloat("accent_v", 1f))
        private set
    /** سرعة الانيميشن: 0.5x أسرع، 1x الافتراضي، 1.2x أبطأ. تنطبق على كل انيميشنات التطبيق. */
    var animSpeed by mutableStateOf(AnimSpeed.fromIndex(prefs.getInt("anim_speed", AnimSpeed.Normal.ordinal)))
        private set
    /** انيميشن التنقل بين التبويبات: 0 = الموجة (الأساسي)، 1 = انزلاق جانبي، 2 = مكعب ثلاثي الأبعاد، 3 = عمق، 4 = قلب، 5 = فسيفساء. الأساليب 1-5 تتبع اتجاه مؤشر الشريط السفلي */
    var tabAnim by mutableIntStateOf(prefs.getInt("tab_anim", 0).coerceIn(0, 5))
        private set
    var iconIndex by mutableIntStateOf(prefs.getInt("icon_index", 0).coerceIn(0, IconBackgrounds.size - 1))
        private set
    /** آخر واجهة انفتحت بتبويب "تعديل": 0 = الأبعاد، 1 = الحجم، 2 = الصيغة (الافتراضي) */
    var editView by mutableIntStateOf(prefs.getInt("edit_view", 2).coerceIn(0, 2))
        private set
    /**
     * خيار اللغة: النظام (افتراضي، ياخذ لغة الهاتف) أو العربية أو الإنجليزية.
     * لو المستخدم كان مختار لغة قبل (المفتاح القديم "language") يبقى اختياره كما هو.
     */
    var languageMode by mutableStateOf(LangMode.fromCode(prefs.getString("language_mode", null) ?: prefs.getString("language", null)))
        private set
    /** اللغة الفعلية الحالية (ناتجة من [languageMode]). تغييرها يقلب اتجاه الواجهة RTL <-> LTR. */
    var language by mutableStateOf(languageMode.resolve())
        private set

    init {
        // اللغة المحفوظة تنطبق قبل أول رسم للواجهة
        Lang.current = language
        // سرعة الانيميشن المحفوظة تنطبق قبل أول رسم للواجهة
        AnimSpeedState.factor = animSpeed.factor
        // مجموعة الأيقونات تغيّرت كلها (5 → 8): مرة وحدة بعد التحديث نرجّع الأيقونة الأساسية (الاسفنجة)،
        // لأن الرقم المحفوظ من المجموعة القديمة صار يشير لصورة ثانية.
        if (prefs.getInt("icon_set_version", 1) < 2) {
            prefs.edit().putInt("icon_set_version", 2).apply()
            updateIcon(0)
        } else if (prefs.getInt("icon_index", 0) > IconBackgrounds.size - 1) {
            updateIcon(iconIndex)
        }
        // لو اللون المستخدم جاهز (مو مخصص)، نسب اللون المخصص تتطابق معه
        if (!customAccent) syncCustomFromPreset(accentIndex)
    }

    /** يحط نسب (الدرجة/التشبّع/السطوع) حق اللون المخصص مساوية للون جاهز، بدون ما يفعّل اللون المخصص */
    private fun syncCustomFromPreset(index: Int) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(AccentColors[index].toArgb(), hsv)
        accentHue = hsv[0].coerceIn(0f, 359.9f)
        accentSat = hsv[1].coerceIn(0f, 1f)
        accentVal = hsv[2].coerceIn(0f, 1f)
    }
    var refraction by mutableFloatStateOf(prefs.getFloat("glass_refraction", 0.5f))
        private set
    var blurLevel by mutableFloatStateOf(prefs.getFloat("glass_blur", 1f / 3f))
        private set
    var transparency by mutableFloatStateOf(prefs.getFloat("glass_transparency", 0.5f))
        private set
    var iridescence by mutableFloatStateOf(prefs.getFloat("iridescence", 0.35f))
        private set

    fun updateLanguageMode(value: LangMode) {
        languageMode = value
        val resolved = value.resolve()
        language = resolved
        Lang.current = resolved
        prefs.edit().putString("language_mode", value.code).apply()
    }

    /** يُستدعى لما يرجع التطبيق للواجهة: لو الخيار "النظام" وتغيّرت لغة الهاتف، يتبعها مباشرة. */
    fun refreshSystemLanguage() {
        if (languageMode != LangMode.System) return
        val resolved = systemAppLang()
        if (resolved != language) {
            language = resolved
            Lang.current = resolved
        }
    }

    fun updateAnimSpeed(value: AnimSpeed) {
        animSpeed = value
        AnimSpeedState.factor = value.factor
        prefs.edit().putInt("anim_speed", value.ordinal).apply()
    }

    fun updateBgServerUrl(value: String) {
        bgServerUrl = value.trim()
        prefs.edit().putString("bg_server_url", bgServerUrl).apply()
    }

    fun updateEditView(value: Int) {
        editView = value.coerceIn(0, 2)
        prefs.edit().putInt("edit_view", editView).apply()
    }

    fun updateTabAnim(value: Int) {
        tabAnim = value.coerceIn(0, 5)
        prefs.edit().putInt("tab_anim", tabAnim).apply()
    }

    fun updateFormat(value: String) {
        format = value
        prefs.edit().putString("format", value).apply()
    }

    fun updateAutoUpdate(value: Boolean) {
        autoUpdate = value
        prefs.edit().putBoolean("auto_update", value).apply()
    }

    fun updateUseCustomName(value: Boolean) {
        useCustomName = value
        prefs.edit().putBoolean("use_custom_name", value).apply()
    }

    fun updateCustomName(value: String) {
        customName = value
        prefs.edit().putString("custom_name", value).apply()
    }

    fun updateUseCustomFolder(value: Boolean) {
        useCustomFolder = value
        prefs.edit().putBoolean("use_custom_folder", value).apply()
    }

    fun updateFolderUri(value: String) {
        folderUri = value
        prefs.edit().putString("folder_uri", value).apply()
    }

    fun updateFolderPath(value: String) {
        folderPath = value
        prefs.edit().putString("folder_path", value).apply()
    }

    fun updateBgStyle(value: Int) {
        bgStyle = value.coerceIn(0, 3)
        prefs.edit().putInt("bg_style", bgStyle).apply()
    }

    fun updateBarShrink(value: Boolean) {
        barShrinkEnabled = value
        prefs.edit().putBoolean("bar_shrink", value).apply()
    }

    fun updateBarHideLabels(value: Boolean) {
        barHideLabels = value
        prefs.edit().putBoolean("bar_hide_labels", value).apply()
    }

    fun updateDarkMode(value: Boolean) {
        darkMode = value
        prefs.edit().putBoolean("dark_mode", value).apply()
    }

    /** لون التطبيق الحالي: الجاهز المختار، أو اللون المخصص (HSV) لو فعّله المستخدم */
    val accentColor: Color
        get() = if (customAccent) hsvColor(accentHue, accentSat, accentVal)
        else AccentColors[accentIndex]

    fun updateAccent(value: Int) {
        accentIndex = value
        customAccent = false
        // اللون المخصص ياخذ نفس اللون اللي اخترته (النسب تتغير وتصير مثله)
        syncCustomFromPreset(value)
        prefs.edit()
            .putInt("accent_index", value)
            .putBoolean("accent_custom", false)
            .putFloat("accent_h", accentHue)
            .putFloat("accent_s", accentSat)
            .putFloat("accent_v", accentVal)
            .apply()
    }

    fun updateCustomAccent(h: Float = accentHue, s: Float = accentSat, v: Float = accentVal) {
        accentHue = h.coerceIn(0f, 359.9f)
        accentSat = s.coerceIn(0f, 1f)
        accentVal = v.coerceIn(0f, 1f)
        customAccent = true
        prefs.edit()
            .putFloat("accent_h", accentHue)
            .putFloat("accent_s", accentSat)
            .putFloat("accent_v", accentVal)
            .putBoolean("accent_custom", true)
            .apply()
    }

    fun updateRefraction(value: Float) {
        refraction = value
        prefs.edit().putFloat("glass_refraction", value).apply()
    }

    fun updateBlur(value: Float) {
        blurLevel = value
        prefs.edit().putFloat("glass_blur", value).apply()
    }

    fun updateIridescence(value: Float) {
        iridescence = value
        prefs.edit().putFloat("iridescence", value).apply()
    }

    fun updateTransparency(value: Float) {
        transparency = value
        prefs.edit().putFloat("glass_transparency", value).apply()
    }

    /** يرجّع الشفافية والضبابية والانكسار للقيم الافتراضية */
    fun resetBarControls() {
        updateTransparency(0.5f)
        updateBlur(1f / 3f)
        updateRefraction(0.5f)
        updateIridescence(0.35f)
    }

    fun updateIcon(index: Int) {
        iconIndex = index
        prefs.edit().putInt("icon_index", index).apply()
        val pm = appContext.packageManager
        // فعّل الأيقونة الجديدة أولاً ثم عطّل الباقي
        pm.setComponentEnabledSetting(
            ComponentName(appContext.packageName, "com.xezn.imageresizer.Icon$index"),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        for (i in IconBackgrounds.indices) {
            if (i != index) {
                pm.setComponentEnabledSetting(
                    ComponentName(appContext.packageName, "com.xezn.imageresizer.Icon$i"),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    fun exportPrefs(): ExportPrefs = ExportPrefs(
        format = format,
        useCustomName = useCustomName,
        customName = customName,
        useCustomFolder = useCustomFolder,
        folderUri = folderUri,
        folderPath = folderPath
    )
}
