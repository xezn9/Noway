package com.xezn.imageresizer

import android.content.res.Resources
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.LayoutDirection

/**
 * لغات التطبيق. الاتجاه (RTL/LTR) يتبع اللغة: العربية RTL، الإنجليزية LTR.
 * الاسم المعروض لكل لغة بلغتها نفسها (مثل iOS).
 */
enum class AppLang(val code: String, val nativeName: String, val rtl: Boolean) {
    Ar("ar", "العربية", true),
    En("en", "English", false);

    companion object {
        fun fromCode(code: String?): AppLang = values().firstOrNull { it.code == code } ?: Ar
    }
}

/**
 * خيار اللغة المحفوظ بالإعدادات: "النظام" (الافتراضي، ياخذ لغة الهاتف) أو لغة محددة.
 * [AppLang] هي اللغة الفعلية اللي تنطبق، و[LangMode] هو اختيار المستخدم.
 */
enum class LangMode(val code: String) {
    System("system"),
    Ar("ar"),
    En("en");

    /** اللغة الفعلية لهذا الخيار (النظام = لغة الهاتف الحالية). */
    fun resolve(): AppLang = when (this) {
        System -> systemAppLang()
        Ar -> AppLang.Ar
        En -> AppLang.En
    }

    /** الاسم المعروض بالقائمة: "النظام / System" تتبع لغة التطبيق، واللغات بأسمائها الأصلية. */
    fun label(): String = when (this) {
        System -> tr("النظام", "System")
        Ar -> AppLang.Ar.nativeName
        En -> AppLang.En.nativeName
    }

    companion object {
        fun fromCode(code: String?): LangMode = values().firstOrNull { it.code == code } ?: System
    }
}

/** لغة الهاتف مقصوصة على لغات التطبيق: عربي لو الهاتف عربي، غير ذلك إنجليزي. */
fun systemAppLang(): AppLang {
    val tag = Resources.getSystem().configuration.locales.let { if (it.isEmpty()) null else it.get(0).language }
    return if (tag == "ar") AppLang.Ar else AppLang.En
}

/**
 * اللغة الحالية (حالة Compose). أي Composable يقرأ [Lang.current] أو يستدعي [tr] يُعاد تركيبه
 * تلقائياً لما تتغير اللغة، والاستدعاء من خارج التركيب (رسائل الحفظ مثلاً) يرجّع اللغة الحالية وقتها.
 */
object Lang {
    var current by mutableStateOf(AppLang.Ar)

    val isRtl: Boolean get() = current.rtl
    val direction: LayoutDirection get() = if (current.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
}

/** نص بالعربي أو الإنجليزي حسب لغة التطبيق. */
fun tr(ar: String, en: String): String = if (Lang.current == AppLang.Ar) ar else en
