package com.xezn.imageresizer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.xezn.imageresizer.anim.EXPO_OUT

/** ارتفاع الورقة من ارتفاع الشاشة (الباقي فوقها يبقى ظاهر: عنوان الصفحة) */
private const val SHEET_FRACTION = 0.8f

/*
 * الورقة السفلية المشتركة بين مستعرض الصور ومستعرض الملفات:
 * حركة الفتح/الإغلاق، السحب للأسفل بالشريط الأبيض أو بسحب المحتوى وهو بأوله، واللمس برا الورقة يغلقها.
 *
 * visible     : true تفتح الورقة، false تنزل وبعدها يُستدعى onDismissed عشان المستدعي يشيلها من التركيب
 * onBack      : زر الرجوع. الافتراضي يغلق الورقة، والمستعرض يغيّره عشان يطلع مجلد لفوق أول
 * content     : محتوى الورقة (BoxScope عشان تقدر تثبّت عناصر بالأسفل مثل زر الاختيار)
 */
@Composable
fun PullSheet(
    visible: Boolean,
    onClose: () -> Unit,
    onDismissed: () -> Unit,
    background: Color,
    handleColor: Color = Color.White.copy(alpha = 0.92f),
    onBack: () -> Unit = onClose,
    content: @Composable BoxScope.() -> Unit
) {
    val closeNow by rememberUpdatedState(onClose)
    val dismissedNow by rememberUpdatedState(onDismissed)

    BackHandler(enabled = visible) { onBack() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val sheetHeight = maxHeight * SHEET_FRACTION
        val sheetPx = with(density) { sheetHeight.toPx() }

        // مقدار نزول الورقة بالبكسل: 0 = مفتوحة بالكامل، sheetPx = مخفية تحت الشاشة
        var dragY by remember { mutableFloatStateOf(sheetPx) }

        LaunchedEffect(visible) {
            if (visible) {
                animate(dragY, 0f, animationSpec = tween(460, easing = EXPO_OUT)) { v, _ -> dragY = v }
            } else {
                animate(dragY, sheetPx, animationSpec = tween(260, easing = FastOutSlowInEasing)) { v, _ -> dragY = v }
                dismissedNow()
            }
        }

        // بعد ما يترك المستخدم السحب: إما نغلق أو نرجّع الورقة لمكانها
        suspend fun settle(velocityY: Float) {
            if (dragY > sheetPx * 0.3f || velocityY > 1400f) {
                closeNow()
            } else {
                animate(
                    dragY, 0f, initialVelocity = velocityY,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)
                ) { v, _ -> dragY = v }
            }
        }

        // سحب المحتوى للأسفل وهو بأوله يسحب الورقة معاه
        val nested = remember(sheetPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val y = available.y
                    if (y < 0f && dragY > 0f) {
                        val new = (dragY + y).coerceAtLeast(0f)
                        val used = new - dragY
                        dragY = new
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    val y = available.y
                    if (y > 0f && source == NestedScrollSource.UserInput) {
                        dragY += y
                        return Offset(0f, y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dragY > 0f) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        // اللمس برا الورقة (فوقها) يغلقها
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { closeNow() } }
        )

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(sheetHeight)
                .graphicsLayer { translationY = dragY }
                .clip(RoundedCornerShape(topStart = 56.dp, topEnd = 56.dp))
                .background(background)
                .nestedScroll(nested)
                .pointerInput(Unit) { detectTapGestures { } }   // يمنع اللمس يوصل للصفحة اللي تحت
        ) {
            content()

            // الشريط الأبيض: يسحبه المستخدم للأسفل فتنغلق الورقة (ومنطقة اللمس أعرض من الشريط نفسه)
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                        onDragStopped = { velocity -> settle(velocity) }
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    Modifier
                        .padding(top = 14.dp)
                        .size(width = 72.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(handleColor)
                )
            }
        }
    }
}
