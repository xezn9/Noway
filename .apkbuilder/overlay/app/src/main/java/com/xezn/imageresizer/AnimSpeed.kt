package com.xezn.imageresizer

import androidx.compose.animation.core.AnimationConstants
import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec
import kotlin.math.roundToInt

/**
 * سرعة الانيميشن (خيار بالإعدادات).
 * [factor] هو مضروب المدة: 0.5 = أسرع من الافتراضي (نص المدة)، 1 = الافتراضي، 1.2 = أبطأ من الافتراضي.
 */
enum class AnimSpeed(val factor: Float, val label: String) {
    Fast(0.5f, "0.5x"),
    Normal(1f, "1x"),
    Slow(1.2f, "1.2x");

    companion object {
        fun fromIndex(i: Int): AnimSpeed = values().getOrElse(i) { Normal }
    }
}

/** القيمة الحالية للمضروب. يحدّثها [SettingsStore]، وتُقرأ لحظة بدء كل انيميشن. */
object AnimSpeedState {
    @Volatile
    var factor: Float = 1f
}

/*
 * بدائل tween و spring و delay: كل ملفات التطبيق تستورد هذي النسخ بدل نسخ المكتبة،
 * فأي انيميشن مكتوب بالتطبيق يتأثر بالسرعة تلقائياً بدون ما نعدّل كل استدعاء.
 * المضروب يُقرأ وقت بدء الانيميشن (vectorize)، فتغيير الخيار ينطبق مباشرة حتى على الـ specs المحفوظة مسبقاً.
 */

private data class ScaledTweenSpec<T>(
    val durationMillis: Int,
    val delayMillis: Int,
    val easing: Easing
) : FiniteAnimationSpec<T> {
    override fun <V : AnimationVector> vectorize(
        converter: TwoWayConverter<T, V>
    ): VectorizedFiniteAnimationSpec<V> {
        val f = AnimSpeedState.factor
        return TweenSpec<T>(
            (durationMillis * f).roundToInt(),
            (delayMillis * f).roundToInt(),
            easing
        ).vectorize(converter)
    }
}

private data class ScaledSpringSpec<T>(
    val dampingRatio: Float,
    val stiffness: Float,
    val visibilityThreshold: T?
) : FiniteAnimationSpec<T> {
    override fun <V : AnimationVector> vectorize(
        converter: TwoWayConverter<T, V>
    ): VectorizedFiniteAnimationSpec<V> {
        val f = AnimSpeedState.factor
        // مدة السبرنغ تتناسب مع 1/√stiffness، فلتكبير المدة f مرة نقسم الـ stiffness على f²
        return SpringSpec<T>(dampingRatio, stiffness / (f * f), visibilityThreshold).vectorize(converter)
    }
}

fun <T> tween(
    durationMillis: Int = AnimationConstants.DefaultDurationMillis,
    delayMillis: Int = 0,
    easing: Easing = FastOutSlowInEasing
): FiniteAnimationSpec<T> = ScaledTweenSpec(durationMillis, delayMillis, easing)

fun <T> spring(
    dampingRatio: Float = Spring.DampingRatioNoBouncy,
    stiffness: Float = Spring.StiffnessMedium,
    visibilityThreshold: T? = null
): FiniteAnimationSpec<T> = ScaledSpringSpec(dampingRatio, stiffness, visibilityThreshold)

/** نفس delay حق الكوروتين بس يتأثر بسرعة الانيميشن (التأخيرات بين مراحل الحركات). */
suspend fun delay(timeMillis: Long) {
    kotlinx.coroutines.delay((timeMillis * AnimSpeedState.factor).toLong())
}
