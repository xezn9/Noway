package io.github.neoruaa.glasmio.icons

import android.graphics.Typeface
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Resolves semantic system names without requiring a bundled font or a resource ID. */
fun interface GlasmioIconResolver {
    fun resolve(systemName: String): ImageVector?
}

/** Optional host-owned symbol font. The library never ships or loads an Apple font. */
val LocalGlasmioSymbolTypeface = staticCompositionLocalOf<Typeface?> { null }
val LocalGlasmioIconResolver = staticCompositionLocalOf<GlasmioIconResolver> { MaterialGlasmioIconResolver }
/** Evaluated at each icon call site so nested theme and row locals remain visible. */
val LocalGlasmioIconTint = staticCompositionLocalOf<@Composable () -> Color> {
    { LocalContentColor.current }
}

/** An Apache-2.0 Material icon fallback for the controls included in Glasmio. */
object MaterialGlasmioIconResolver : GlasmioIconResolver {
    private val progressIndicator by lazy {
        ImageVector.Builder("ProgressIndicator", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.5f, strokeLineCap = StrokeCap.Round) {
                repeat(8) { spoke ->
                    val angle = spoke * PI / 4.0
                    val dx = cos(angle).toFloat()
                    val dy = sin(angle).toFloat()
                    moveTo(12f + 5.5f * dx, 12f + 5.5f * dy)
                    lineTo(12f + 9.25f * dx, 12f + 9.25f * dy)
                }
            }
        }.build()
    }

    // مجرد بديل مؤقت لين تنحمل رموز SF. نستخدم فقط أيقونات material-icons-core (صغيرة)،
    // وغير الموجود فيها يرجع أيقونة فاضية بدل ما نضم material-icons-extended كاملة (حجمها كبير).
    private val blank by lazy {
        ImageVector.Builder("Blank", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Transparent)) { moveTo(0f, 0f) }
        }.build()
    }

    override fun resolve(systemName: String): ImageVector = when {
        systemName == "xmark" || systemName.startsWith("xmark.circle") -> Icons.Default.Close
        systemName.startsWith("checkmark") -> Icons.Default.Check
        systemName == "plus" || systemName.startsWith("plus.") -> Icons.Default.Add
        systemName.startsWith("chevron.backward") || systemName.startsWith("arrow.backward") -> Icons.AutoMirrored.Filled.ArrowBack
        systemName.startsWith("chevron.forward") || systemName.startsWith("arrow.forward") -> Icons.AutoMirrored.Filled.ArrowForward
        systemName.startsWith("arrow.uturn.backward") -> Icons.AutoMirrored.Filled.ArrowBack
        systemName.startsWith("rectangle.portrait.and.arrow") -> Icons.AutoMirrored.Filled.ExitToApp
        systemName.startsWith("chevron.left") || systemName.startsWith("arrow.left") -> Icons.Default.ArrowBack
        systemName.startsWith("chevron.right") || systemName.startsWith("arrow.right") -> Icons.Default.ArrowForward
        systemName.startsWith("chevron.up") -> Icons.Default.KeyboardArrowUp
        systemName.startsWith("chevron.down") -> Icons.Default.KeyboardArrowDown
        systemName == "progress.indicator" -> progressIndicator
        systemName.startsWith("arrow.clockwise") || systemName.startsWith("arrow.triangle") -> Icons.Default.Refresh
        systemName.startsWith("magnifyingglass") -> Icons.Default.Search
        systemName.startsWith("house") -> Icons.Default.Home
        systemName.startsWith("gear") -> Icons.Default.Settings
        systemName.startsWith("heart") -> Icons.Default.Favorite
        systemName.startsWith("star") -> Icons.Default.Star
        systemName.startsWith("person") -> Icons.Default.Person
        systemName.startsWith("play") -> Icons.Default.PlayArrow
        systemName.startsWith("exclamationmark") -> Icons.Default.Warning
        systemName.startsWith("trash") -> Icons.Default.Delete
        systemName.startsWith("pencil") -> Icons.Default.Edit
        systemName.startsWith("square.and.arrow.up") -> Icons.Default.Share
        systemName.startsWith("calendar") -> Icons.Default.DateRange
        systemName.startsWith("lock") -> Icons.Default.Lock
        systemName.startsWith("bell") -> Icons.Default.Notifications
        systemName.startsWith("info") -> Icons.Default.Info
        systemName.startsWith("line.3.horizontal") || systemName.startsWith("list.") -> Icons.Default.Menu
        else -> blank
    }
}

@Composable
fun GlasmioIconProvider(
    resolver: GlasmioIconResolver = MaterialGlasmioIconResolver,
    symbolTypeface: Typeface? = null,
    defaultTint: @Composable () -> Color = { LocalContentColor.current },
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalGlasmioIconResolver provides resolver,
        LocalGlasmioSymbolTypeface provides symbolTypeface,
        LocalGlasmioIconTint provides defaultTint,
        content = content,
    )
}

@Composable
internal fun GlasmioResolvedIcon(
    vector: ImageVector,
    contentDescription: String?,
    modifier: Modifier,
    tint: Color,
    size: Dp,
    mirrored: Boolean,
    alignInkToStart: Boolean,
) {
    val ink = if (alignInkToStart) remember(vector) {
        // The fallback checkmark is a single filled path with padding in its viewport.
        val path = vector.root.singleOrNull() as? VectorPath
        path?.let { PathParser().addPathNodes(it.pathData).toPath().getBounds() }
    } else null
    val inkAlignment = if (ink != null) Modifier.drawWithContent {
        val aspect = vector.defaultWidth.value / vector.defaultHeight.value
        val drawnWidth = minOf(this.size.width, this.size.height * aspect)
        val scale = drawnWidth / vector.viewportWidth
        val inkCenter = center.x + (ink.center.x - vector.viewportWidth / 2f) * scale
        translate(left = symbolInkCenterX(ink.width * scale, alignInkToStart) - inkCenter) {
            this@drawWithContent.drawContent()
        }
    } else Modifier
    Icon(vector, contentDescription,
        modifier.size(size).then(inkAlignment)
            .then(if (mirrored && !vector.autoMirror) Modifier.scale(-1f, 1f) else Modifier), tint)
}

@Composable
fun GlasmioIcon(
    systemName: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalGlasmioIconTint.current(),
    size: Dp = 24.dp,
) = SfIcon(systemName, contentDescription, modifier, tint, size)
