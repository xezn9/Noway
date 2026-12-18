package com.xezn.imageresizer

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
