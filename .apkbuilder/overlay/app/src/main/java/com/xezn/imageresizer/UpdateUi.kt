package com.xezn.imageresizer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween as coreTween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * واجهة التحديث:
 *  - عند فتح التطبيق إذا فيه إصدار جديد تطلع نافذة "يتوفر تحديث جديد" (تحديث الآن / لاحقاً).
 *  - أنيميشن التنزيل: كرة سائل (موجتين) ترتفع مع النسبة + حلقة تقدّم + سهم نازل.
 *  - المثبّت الداخلي: بطاقة التطبيق المتوهجة + مدار دوّار + 3 مراحل (تجهيز / نسخ / تثبيت).
 *  - بعد التحديث وفتح التطبيق: نافذة "تم التحديث بنجاح" مع علامة صح متحركة.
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

@Composable
fun UpdateOverlay(state: UpdateDialogState, ui: UiCtx) {
    val ctx = LocalContext.current
    val status = UpdateManager.status
    val updated = UpdateManager.justUpdated

    // فتح النافذة تلقائياً (مرة وحدة لكل حالة) عند: تحديث جديد، تحديث منزّل جاهز، تم التحديث، أو بدء التثبيت
    LaunchedEffect(status, updated) {
        val open = when {
            updated != null -> UpdateManager.markPrompted("updated-$updated")
            status is UpdateStatus.Available -> UpdateManager.markPrompted("avail-${status.info.versionName}")
            status is UpdateStatus.Ready -> UpdateManager.markPrompted("ready-${status.versionName}")
            status is UpdateStatus.Installing -> UpdateManager.markPrompted("installing")
            status is UpdateStatus.Failed -> UpdateManager.userStarted
            else -> false
        }
        if (open) state.open()
    }

    val locked by rememberUpdatedState(status is UpdateStatus.Installing)
    BackHandler(enabled = state.visible && !locked) { state.close() }

    val a by animateFloatAsState(if (state.visible) 1f else 0f, coreTween(220), label = "updateDialog")
    if (a > 0.001f) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = a }
                .background(Color.Black.copy(alpha = 0.55f))
                .pointerInput(Unit) { detectTapGestures { if (!locked) state.close() } },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(horizontal = 28.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val s = 0.92f + 0.08f * a
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(32.dp))
                    .background(if (ui.dark) Color(0xFF1C1C1E) else Color.White)
                    .pointerInput(Unit) { detectTapGestures { } }   // اللمس داخل البطاقة ما يغلقها
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (updated != null) {
                    // تم التحديث بنجاح
                    SuccessBadge()
                    DTitle(ui, tr("تم التحديث بنجاح", "Updated successfully"))
                    DSub(ui, tr("أنت هسه على الإصدار ", "You're now on version ") + updated)
                    DButtons {
                        UBtn(ui, tr("تمام", "OK"), true, Modifier.weight(1f)) {
                            UpdateManager.dismissUpdated()
                            val s = UpdateManager.status
                            if (s !is UpdateStatus.Available && s !is UpdateStatus.Ready) state.close()
                        }
                    }
                } else when (val s = status) {
                    is UpdateStatus.Available -> {
                        ArrowBadge(ui)
                        DTitle(ui, tr("يتوفر تحديث جديد", "A new version is available"))
                        DSub(ui, tr("الإصدار ", "Version ") + s.info.versionName + sizeText(s.info.size))
                        if (s.info.notes.isNotBlank()) {
                            Text(
                                s.info.notes, color = ui.subText, fontSize = 14.sp, maxLines = 6,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                            )
                        }
                        DButtons {
                            UBtn(ui, tr("لاحقاً", "Later"), false, Modifier.weight(1f)) { state.close() }
                            UBtn(ui, tr("تحديث الآن", "Update now"), true, Modifier.weight(1f)) { UpdateManager.download(ctx, s.info) }
                        }
                    }

                    is UpdateStatus.Downloading -> {
                        DownloadOrb(UpdateManager.progress, ui)
                        DTitle(ui, tr("جاري تنزيل التحديث", "Downloading the update"))
                        val total = UpdateManager.total
                        Text(
                            if (total > 0L) "${mb(UpdateManager.downloaded)} / ${mb(total)} MB" else "${mb(UpdateManager.downloaded)} MB",
                            color = ui.subText, fontSize = 15.sp, textAlign = TextAlign.Center,
                            style = TextStyle(textDirection = TextDirection.Ltr)
                        )
                        DButtons { UBtn(ui, tr("إخفاء", "Hide"), false, Modifier.weight(1f)) { state.close() } }
                    }

                    is UpdateStatus.Ready -> {
                        ArrowBadge(ui)
                        DTitle(ui, tr("التحديث جاهز للتثبيت", "The update is ready to install"))
                        if (s.versionName.isNotBlank()) DSub(ui, tr("الإصدار ", "Version ") + s.versionName)
                        if (UpdateManager.needPermission) {
                            Text(
                                tr(
                                    "فعّل خيار \"السماح من هذا المصدر\" بالإعدادات اللي انفتحت، ثم ارجع واضغط تثبيت",
                                    "Turn on \"Allow from this source\" in the settings that opened, then come back and tap Install"
                                ),
                                color = ui.accent, fontSize = 14.sp, textAlign = TextAlign.Center
                            )
                        }
                        DButtons {
                            UBtn(ui, tr("لاحقاً", "Later"), false, Modifier.weight(1f)) { state.close() }
                            UBtn(ui, tr("تثبيت", "Install"), true, Modifier.weight(1f)) { UpdateManager.install(ctx, s) }
                        }
                    }

                    is UpdateStatus.Installing -> {
                        InstallerView(s.phase, ui)
                        DTitle(
                            ui,
                            when (s.phase) {
                                InstallPhase.Preparing -> tr("جاري تجهيز التثبيت…", "Preparing the installation…")
                                InstallPhase.Writing -> tr("جاري نسخ الملفات للنظام…", "Copying files to the system…")
                                InstallPhase.Committing -> tr("جاري التثبيت…", "Installing…")
                                InstallPhase.Confirm -> tr("أكّد التثبيت من نافذة النظام", "Confirm in the system dialog")
                            }
                        )
                        if (s.phase == InstallPhase.Confirm) {
                            DSub(ui, tr("بعد التأكيد يسكّر التطبيق، افتحه مرة ثانية وتلقاه بالإصدار الجديد", "The app will close after you confirm. Open it again to use the new version"))
                        }
                        StepsRow(s.phase, ui)
                        InstallBar(s.phase, ui)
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
                                UpdateError.Install -> tr("فشل التثبيت", "The installation failed")
                                UpdateError.Cancelled -> tr("انلغى التثبيت", "The installation was cancelled")
                                UpdateError.Unknown -> tr("صار خطأ غير متوقع، انحفظ تقرير بمجلد Download", "Unexpected error. A report was saved to the Download folder")
                            }
                        )
                        if (!s.detail.isNullOrBlank()) {
                            Text(
                                s.detail, color = ui.subText, fontSize = 12.sp, maxLines = 4,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                style = TextStyle(textDirection = TextDirection.Ltr)
                            )
                        }
                        DButtons {
                            UBtn(ui, tr("إغلاق", "Close"), false, Modifier.weight(1f)) { state.close() }
                            if (s.error != UpdateError.NoRelease) {
                                UBtn(ui, tr("إعادة المحاولة", "Retry"), true, Modifier.weight(1f)) { UpdateManager.retry(ctx) }
                            }
                        }
                    }

                    else -> Box(Modifier.size(1.dp))   // جاري الفحص / آخر إصدار: ما نعرض شي
                }
            }
        }
    }
}

private fun mb(bytes: Long): String = String.format(Locale.US, "%.1f", bytes / 1048576.0)

private fun sizeText(bytes: Long): String = if (bytes > 0L) "  ·  ${mb(bytes)} MB" else ""

/* ====================================================================== */
/*  أنيميشن التنزيل: كرة سائل                                              */
/* ====================================================================== */

@Composable
private fun DownloadOrb(progress: Float, ui: UiCtx) {
    val smooth by animateFloatAsState(progress, coreTween(350), label = "dlProgress")
    val inf = rememberInfiniteTransition(label = "orb")
    val phase by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(coreTween(2200, easing = LinearEasing)), label = "wave")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(coreTween(3200, easing = LinearEasing)), label = "spin")
    val pulse by inf.animateFloat(0.94f, 1.04f, infiniteRepeatable(coreTween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val bounce by inf.animateFloat(0f, 1f, infiniteRepeatable(coreTween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bounce")

    Box(Modifier.size(172.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val ringStroke = 8.dp.toPx()
            val ringInset = ringStroke / 2f + 2.dp.toPx()
            val ringSize = Size(d - 2f * ringInset, d - 2f * ringInset)

            // توهج خفيف خلف الكرة
            drawCircle(
                brush = Brush.radialGradient(listOf(ui.accent.copy(alpha = 0.30f), Color.Transparent), center = center, radius = d / 2f),
                radius = d / 2f * pulse
            )

            // الحلقة: مسار + تقدّم + لمعة تدور
            drawArc(ui.fieldBg, 0f, 360f, false, Offset(ringInset, ringInset), ringSize, style = Stroke(ringStroke))
            drawArc(
                ui.accent, -90f, 360f * smooth, false, Offset(ringInset, ringInset), ringSize,
                style = Stroke(ringStroke, cap = StrokeCap.Round)
            )
            drawArc(
                Color.White.copy(alpha = 0.28f), spin, 36f, false, Offset(ringInset, ringInset), ringSize,
                style = Stroke(ringStroke, cap = StrokeCap.Round)
            )

            // قرص السائل
            val inner = d - 2f * (ringInset + 10.dp.toPx())
            val left = (d - inner) / 2f
            val top = (d - inner) / 2f
            val disc = Path().apply { addOval(Rect(Offset(left, top), Size(inner, inner))) }
            drawPath(disc, ui.fieldBg)
            clipPath(disc) {
                val level = top + inner * (1f - smooth)
                val amp = 7.dp.toPx() * (0.35f + 0.65f * sin(PI.toFloat() * smooth))
                fun wave(ph: Float, a: Float, alpha: Float) {
                    val steps = 56
                    val p = Path()
                    p.moveTo(left, top + inner)
                    p.lineTo(left, level)
                    for (i in 0..steps) {
                        val fx = i / steps.toFloat()
                        p.lineTo(left + fx * inner, level + a * sin(fx * 2f * PI.toFloat() * 1.5f + ph))
                    }
                    p.lineTo(left + inner, top + inner)
                    p.close()
                    drawPath(p, ui.accent.copy(alpha = alpha))
                }
                wave(phase + 1.9f, amp * 1.25f, 0.45f)
                wave(phase, amp, 0.85f)
            }
        }
        // سهم نازل + النسبة
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(width = 26.dp, height = 26.dp)) {
                val off = 4.dp.toPx() * bounce
                drawArrowDown(size.width / 2f, 2.dp.toPx() + off, size.height - 8.dp.toPx(), Color.White, 3.dp.toPx())
            }
            Text(
                "${(smooth * 100).toInt()}%",
                color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 8f))
            )
        }
    }
}

private fun DrawScope.drawArrowDown(cx: Float, top: Float, h: Float, color: Color, w: Float) {
    val head = h * 0.42f
    drawLine(color, Offset(cx, top), Offset(cx, top + h), w, StrokeCap.Round)
    drawLine(color, Offset(cx - head, top + h - head), Offset(cx, top + h), w, StrokeCap.Round)
    drawLine(color, Offset(cx + head, top + h - head), Offset(cx, top + h), w, StrokeCap.Round)
}

/* ====================================================================== */
/*  المثبّت الداخلي                                                         */
/* ====================================================================== */

@Composable
private fun InstallerView(phase: InstallPhase, ui: UiCtx) {
    val inf = rememberInfiniteTransition(label = "inst")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(coreTween(2600, easing = LinearEasing)), label = "spin")
    val breathe by inf.animateFloat(0.95f, 1.05f, infiniteRepeatable(coreTween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val fall by inf.animateFloat(0f, 1f, infiniteRepeatable(coreTween(1100, easing = LinearEasing)), label = "fall")
    val smooth by animateFloatAsState(UpdateManager.installProgress, coreTween(200), label = "instProg")
    val onAccent = if (ui.accent.luminance() > 0.6f) Color(0xFF101828) else Color.White

    Box(Modifier.size(156.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val stroke = 6.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val arcSize = Size(d - 2f * inset, d - 2f * inset)
            val c = center

            // توهج
            drawCircle(
                brush = Brush.radialGradient(listOf(ui.accent.copy(alpha = 0.30f), Color.Transparent), center = c, radius = d / 2f),
                radius = d / 2f
            )

            // الحلقة: مسار + (تقدّم النسخ) أو (قوس يدور)
            drawArc(ui.fieldBg, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (phase == InstallPhase.Writing) {
                drawArc(ui.accent, -90f, 360f * smooth, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            } else {
                drawArc(ui.accent, spin, 110f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }

            // 3 نقاط تدور بمدار داخلي
            val orbit = d / 2f - inset - 16.dp.toPx()
            for (i in 0 until 3) {
                val ang = ((spin * 1.7f + i * 120f) * PI / 180.0).toFloat()
                drawCircle(
                    ui.accent.copy(alpha = 0.55f),
                    radius = 3.5.dp.toPx(),
                    center = Offset(c.x + cos(ang) * orbit, c.y + sin(ang) * orbit)
                )
            }

            // بطاقة التطبيق المتوهجة
            val tile = 78.dp.toPx() * breathe
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(ui.accent, ui.accent.copy(alpha = 0.6f)),
                    start = Offset(c.x - tile / 2f, c.y - tile / 2f),
                    end = Offset(c.x + tile / 2f, c.y + tile / 2f)
                ),
                topLeft = Offset(c.x - tile / 2f, c.y - tile / 2f),
                size = Size(tile, tile),
                cornerRadius = CornerRadius(tile * 0.28f)
            )
            // سهم يسقط داخل البطاقة
            val ah = tile * 0.36f
            val y0 = c.y - tile * 0.30f + (tile * 0.20f) * fall
            drawArrowDown(c.x, y0, ah, onAccent.copy(alpha = 1f - 0.6f * fall), tile * 0.07f)
            drawLine(onAccent, Offset(c.x - tile * 0.2f, c.y + tile * 0.30f), Offset(c.x + tile * 0.2f, c.y + tile * 0.30f), tile * 0.06f, StrokeCap.Round)
        }
    }
}

@Composable
private fun StepsRow(phase: InstallPhase, ui: UiCtx) {
    val idx = when (phase) {
        InstallPhase.Preparing -> 0
        InstallPhase.Writing -> 1
        else -> 2
    }
    val labels = listOf(tr("تجهيز", "Prepare"), tr("نسخ", "Copy"), tr("تثبيت", "Install"))
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        labels.forEachIndexed { i, l -> StepDot(i, idx, l, ui) }
    }
}

@Composable
private fun StepDot(i: Int, active: Int, label: String, ui: UiCtx) {
    val done = i < active
    val cur = i == active
    val inf = rememberInfiniteTransition(label = "dot")
    val pulse by inf.animateFloat(0.6f, 1f, infiniteRepeatable(coreTween(800), RepeatMode.Reverse), label = "p")
    val onAccent = if (ui.accent.luminance() > 0.6f) Color(0xFF101828) else Color.White
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(if (done) ui.accent else ui.fieldBg),
            contentAlignment = Alignment.Center
        ) {
            if (done) {
                Text("✓", color = onAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            } else if (cur) {
                Box(
                    Modifier
                        .size(12.dp)
                        .graphicsLayer { scaleX = pulse; scaleY = pulse }
                        .clip(CircleShape)
                        .background(ui.accent)
                )
            }
        }
        Text(label, color = if (done || cur) ui.text else ui.subText, fontSize = 13.sp)
    }
}

@Composable
private fun InstallBar(phase: InstallPhase, ui: UiCtx) {
    val target = when (phase) {
        InstallPhase.Preparing -> 0.08f
        InstallPhase.Writing -> 0.10f + 0.60f * UpdateManager.installProgress
        InstallPhase.Committing -> 0.85f
        InstallPhase.Confirm -> 0.95f
    }
    val p by animateFloatAsState(target, coreTween(300), label = "instBar")
    LinearProgressIndicator(
        progress = { p },
        color = ui.accent,
        trackColor = ui.fieldBg,
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
    )
}

/* ====================================================================== */
/*  شارات وأزرار                                                           */
/* ====================================================================== */

/** شارة سهم التحديث مع هالة تنبض */
@Composable
private fun ArrowBadge(ui: UiCtx) {
    val inf = rememberInfiniteTransition(label = "badge")
    val halo by inf.animateFloat(0f, 1f, infiniteRepeatable(coreTween(1600, easing = FastOutSlowInEasing)), label = "halo")
    val bob by inf.animateFloat(0f, 1f, infiniteRepeatable(coreTween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    val onAccent = if (ui.accent.luminance() > 0.6f) Color(0xFF101828) else Color.White
    Canvas(Modifier.size(96.dp)) {
        val c = center
        val r = 30.dp.toPx()
        drawCircle(ui.accent.copy(alpha = 0.35f * (1f - halo)), radius = r + 18.dp.toPx() * halo)
        drawCircle(
            Brush.linearGradient(listOf(ui.accent, ui.accent.copy(alpha = 0.6f)), start = Offset(c.x - r, c.y - r), end = Offset(c.x + r, c.y + r)),
            radius = r, center = c
        )
        drawArrowDown(c.x, c.y - r * 0.45f + 3.dp.toPx() * bob, r * 0.9f, onAccent, 4.dp.toPx())
    }
}

/** علامة صح خضراء تنرسم بحركة */
@Composable
private fun SuccessBadge() {
    val scale = remember { Animatable(0f) }
    val check = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, coreTween(380, easing = FastOutSlowInEasing))
        check.animateTo(1f, coreTween(380, easing = FastOutSlowInEasing))
    }
    Canvas(Modifier.size(88.dp)) {
        val s = size.minDimension
        drawCircle(
            Brush.linearGradient(listOf(Color(0xFF34C759), Color(0xFF248A3D))),
            radius = s / 2f * scale.value
        )
        val c = check.value
        if (c > 0f) {
            val a = Offset(s * 0.28f, s * 0.52f)
            val b = Offset(s * 0.44f, s * 0.68f)
            val d = Offset(s * 0.74f, s * 0.36f)
            val w = s * 0.085f
            val t1 = (c / 0.4f).coerceIn(0f, 1f)
            drawLine(Color.White, a, Offset(a.x + (b.x - a.x) * t1, a.y + (b.y - a.y) * t1), w, StrokeCap.Round)
            if (c > 0.4f) {
                val t2 = ((c - 0.4f) / 0.6f).coerceIn(0f, 1f)
                drawLine(Color.White, b, Offset(b.x + (d.x - b.x) * t2, b.y + (d.y - b.y) * t2), w, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun DTitle(ui: UiCtx, text: String) {
    Text(text, color = ui.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}

@Composable
private fun DSub(ui: UiCtx, text: String) {
    Text(text, color = ui.subText, fontSize = 15.sp, textAlign = TextAlign.Center)
}

@Composable
private fun DButtons(content: @Composable RowScope.() -> Unit) {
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
