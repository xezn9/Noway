package com.xezn.imageresizer

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * إعدادات الـ Liquid Glass اللي يتحكم فيها المستخدم من الإعدادات (كلها من 0 إلى 1):
 *  - الشفافية: كلما زادت صار الزجاج أصفى (طبقة اللون فوقه أخف)
 *  - الضبابية: قوة الـ blur للي وراه
 *  - الانكسار: قوة العدسة اللي تثني الخلفية عند الحواف
 * القيم الافتراضية تعطي نفس شكل التطبيق قبل ما نضيف الخيار.
 * ملاحظة: الشريط السفلي (Glasmio) ما يتأثر بهذي الإعدادات، يستخدم مادته الأصلية.
 * الخصائص تقرأ الـ state مباشرة، فتنقرأ داخل الرسم فقط (السحب ما يعيد تركيب الواجهة كلها).
 */
class GlassStyle(private val store: SettingsStore?) {
    val transparency: Float get() = store?.transparency ?: 0.5f
    val blur: Float get() = store?.blurLevel ?: (1f / 3f)
    val refraction: Float get() = store?.refraction ?: 0.5f

    /** نصف قطر الـ blur بالـ dp (الافتراضي 8dp) */
    val blurDp: Float get() = 24f * blur

    /** مضاعف العدسة (الافتراضي 1x) */
    val lensScale: Float get() = refraction * 2f

    /** شفافية طبقة لون البطاقات والأزرار (الافتراضي 0.4) */
    val surfaceAlpha: Float get() = 0.8f * (1f - transparency)

    /** مضاعف كثافة لون الأزرار (الافتراضي 1x) */
    val tintScale: Float get() = (1f - transparency) / 0.5f
}

val LocalGlass = staticCompositionLocalOf { GlassStyle(null) }
