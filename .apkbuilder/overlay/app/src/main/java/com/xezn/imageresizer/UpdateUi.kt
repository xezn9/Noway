package com.xezn.imageresizer

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xezn.imageresizer.anim.LiquidMenuRequest
import com.xezn.imageresizer.anim.LocalLiquidMenu
import java.util.Locale

/*
 * واجهة التحديث:
 *  - UpdateMenuRow : صف "التحقق من وجود تحديثات" بالإعدادات. الضغط عليه يفتح قائمة (LiquidMenuMorph) فيها خيارين:
 *                    تحديث يدوي / تحديث تلقائي. الاختيار يحفظ الوضع ويفحص التحديث ويفتح النافذة.
 *  - UpdateOverlay : نافذة الحالة (جاري التحقق، آخر إصدار، إصدار جديد، تنزيل، جاهز للتثبيت، خطأ).
 *                    بالوضع التلقائي تطلع لحالها أول ما يدخل المستخدم التطبيق إذا فيه تحديث منزّل جاهز.
 */

class UpdateDialogState {
    var visible by mutableStateOf(false)
        private set

    fun open() {
        visible = true
    }

    fun close() {
        visible = false
    }
}

val LocalUpdateDialog = staticCompositionLocalOf<UpdateDialogState?> { null }

@Composable
fun UpdateMenuRow(ui: UiCtx, settings: SettingsStore) {
    val ctx = LocalContext.current
    val menu = LocalLiquidMenu.current
    val dialog = LocalUpdateDialog.current
    val key = remember { Any() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    // النافذة تنفتح بعد ما تخلص حركة إغلاق القائمة (حتى ما تتداخل الحركتين)
    var pendingOpen by remember { mutableStateOf(false) }

    val options = listOf(tr("تحديث يدوي", "Manual update"), tr("تحديث تلقائي", "Automatic update"))
    val curOptions by rememberUpdatedState(options)
    val curAuto by rememberUpdatedState(settings.autoUpdate)

    val anchorContent: @Composable () -> Unit = { IosChevron(ui) }
    val hidden = menu != null && menu.activeKey == key

    val idle = menu?.isClosed ?: true
    LaunchedEffect(pendingOpen, idle) {
        if (pendingOpen && idle) {
            pendingOpen = false
            dialog?.open()
        }
    }

    IosRow(
        ui, tr("التحقق من وجود تحديثات", "Check for updates"),
        icon = R.drawable.ic_row_app,
        iconBg = IosColors.Green,
        onClick = {
            val b = bounds
            if (menu != null && b != null) {
                menu.open(
                    LiquidMenuRequest(
                        key = key,
                        anchor = b,
                        options = { curOptions },
                        selected = { if (curAuto) 1 else 0 },
                        onSelect = { i ->
                            val auto = i == 1
                            settings.updateAutoUpdate(auto)
                            UpdateManager.applyMode(ctx, auto)
                            UpdateManager.check(ctx, autoDownload = auto)
                            pendingOpen = true
                        },
                        anchorContent = anchorContent
                    )
                )
            }
        }
    ) {
        Box(
            Modifier
                .onGloballyPositioned { bounds = it.boundsInRoot() }
                .graphicsLayer { alpha = if (hidden) 0f else 1f }
        ) { anchorContent() }
    }
}

@Composable
fun UpdateOverlay(state: UpdateDialogState, ui: UiCtx, settings: SettingsStore) {
    val ctx = LocalContext.current
    val status = UpdateManager.status
    val auto = settings.autoUpdate
    var permHint by remember { mutableStateOf(false) }

    // الوضع التلقائي: إذا فيه تحديث جاهز (منزّل) تطلع النافذة مرة وحدة لكل إصدار وما على المستخدم إلا يثبّت
    LaunchedEffect(status, auto) {
        if (auto && status is UpdateStatus.Ready && UpdateManager.markPrompted(status.versionName)) state.open()
    }
    LaunchedEffect(state.visible) { if (!state.visible) permHint = false }

    BackHandler(enabled = state.visible) { state.close() }

    val a by animateFloatAsState(if (state.visible) 1f else 0f, tween(220), label = "updateDialog")
    if (a > 0.001f) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = a }
                .background(Color.Black.copy(alpha = 0.5f))
                .pointerInput(Unit) { detectTapGestures { state.close() } },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(horizontal = 28.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val s = 0.94f + 0.06f * a
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(32.dp))
                    .background(if (ui.dark) Color(0xFF1C1C1E) else Color.White)
                    .pointerInput(Unit) { detectTapGestures { } }   // اللمس داخل البطاقة ما يغلقها
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (val s = status) {
                    is UpdateStatus.Idle, is UpdateStatus.Checking -> {
                        CircularProgressIndicator(color = ui.accent, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                        DTitle(ui, tr("جاري التحقق من التحديثات…", "Checking for updates…"))
                        DButtons(ui) { UBtn(ui, tr("إغلاق", "Close"), false, Modifier.weight(1f)) { state.close() } }
                    }

                    is UpdateStatus.UpToDate -> {
                        DTitle(ui, tr("أنت على آخر إصدار", "You're up to date"))
                        DSub(ui, tr("الإصدار الحالي: ", "Current version: ") + UpdateManager.installedVersionName(ctx))
                        DButtons(ui) { UBtn(ui, tr("تمام", "OK"), true, Modifier.weight(1f)) { state.close() } }
                    }

                    is UpdateStatus.Available -> {
                        DTitle(ui, tr("يتوفر إصدار جديد", "A new version is available"))
                        DSub(ui, tr("الإصدار ", "Version ") + s.info.versionName + sizeText(s.info.size))
                        if (s.info.notes.isNotBlank()) {
                            Text(
                                s.info.notes, color = ui.subText, fontSize = 14.sp, maxLines = 6,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                            )
                        }
                        DButtons(ui) {
                            UBtn(ui, tr("لاحقاً", "Later"), false, Modifier.weight(1f)) { state.close() }
                            UBtn(ui, tr("تنزيل", "Download"), true, Modifier.weight(1f)) { UpdateManager.download(ctx, s.info) }
                        }
                    }

                    is UpdateStatus.Downloading -> {
                        DTitle(ui, tr("جاري تنزيل التحديث", "Downloading the update"))
                        val p = UpdateManager.progress
                        LinearProgressIndicator(
                            progress = { p },
                            color = ui.accent,
                            trackColor = ui.fieldBg,
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        )
                        DSub(
                            ui,
                            "${(p * 100).toInt()}%" +
                                if (UpdateManager.total > 0L) "  ·  ${mb(UpdateManager.downloaded)} / ${mb(UpdateManager.total)} MB" else ""
                        )
                        DButtons(ui) { UBtn(ui, tr("إخفاء", "Hide"), false, Modifier.weight(1f)) { state.close() } }
                    }

                    is UpdateStatus.Ready -> {
                        DTitle(ui, tr("التحديث جاهز للتثبيت", "The update is ready to install"))
                        if (s.versionName.isNotBlank()) DSub(ui, tr("الإصدار ", "Version ") + s.versionName)
                        if (permHint) {
                            Text(
                                tr(
                                    "فعّل خيار \"السماح من هذا المصدر\" بالإعدادات اللي انفتحت، ثم ارجع واضغط تثبيت",
                                    "Turn on \"Allow from this source\" in the settings that opened, then come back and tap Install"
                                ),
                                color = ui.accent, fontSize = 14.sp, textAlign = TextAlign.Center
                            )
                        }
                        DButtons(ui) {
                            UBtn(ui, tr("لاحقاً", "Later"), false, Modifier.weight(1f)) { state.close() }
                            UBtn(ui, tr("تثبيت", "Install"), true, Modifier.weight(1f)) {
                                when (UpdateManager.install(ctx, s.file)) {
                                    InstallResult.Started -> { permHint = false; state.close() }
                                    InstallResult.NeedPermission -> permHint = true
                                    InstallResult.Failed -> Toast.makeText(
                                        ctx, tr("تعذر فتح التثبيت", "Couldn't start the installer"), Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    }

                    is UpdateStatus.Failed -> {
                        DTitle(ui, tr("ما كملت العملية", "Something went wrong"))
                        DSub(
                            ui,
                            when (s.error) {
                                UpdateError.Network -> tr("تعذر الاتصال بالسيرفر، تأكد من الإنترنت وحاول مرة ثانية", "Couldn't reach the server. Check your connection and try again")
                                UpdateError.NoRelease -> tr("ما فيه إصدار منشور بعد", "No release has been published yet")
                                UpdateError.Download -> tr("فشل تنزيل التحديث", "The update download failed")
                                UpdateError.BadFile -> tr("ملف التحديث غير صالح", "The update file is not valid")
                                UpdateError.Unknown -> tr("صار خطأ غير متوقع، انحفظ تقرير بمجلد Download", "Unexpected error. A report was saved to the Download folder")
                            }
                        )
                        DButtons(ui) {
                            UBtn(ui, tr("إغلاق", "Close"), false, Modifier.weight(1f)) { state.close() }
                            if (s.error != UpdateError.NoRelease) {
                                UBtn(ui, tr("إعادة المحاولة", "Retry"), true, Modifier.weight(1f)) { UpdateManager.retry(ctx, auto) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun mb(bytes: Long): String = String.format(Locale.US, "%.1f", bytes / 1048576.0)

private fun sizeText(bytes: Long): String = if (bytes > 0L) "  ·  ${mb(bytes)} MB" else ""

@Composable
private fun DTitle(ui: UiCtx, text: String) {
    Text(text, color = ui.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}

@Composable
private fun DSub(ui: UiCtx, text: String) {
    Text(text, color = ui.subText, fontSize = 15.sp, textAlign = TextAlign.Center)
}

@Composable
private fun DButtons(ui: UiCtx, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
private fun UBtn(ui: UiCtx, text: String, filled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val onAccent = if (ui.accent.luminance() > 0.6f) Color(0xFF101828) else Color.White
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (filled) ui.accent else ui.fieldBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (filled) onAccent else ui.text, fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1
        )
    }
}
