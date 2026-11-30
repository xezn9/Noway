package com.apkbuilder.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apkbuilder.BuildViewModel
import com.apkbuilder.engine.Phase

/** يمنع انقلاب الرموز اللاتينية (@ و / …) داخل واجهة RTL. */
private fun ltr(s: String) = "\u200E$s"

/**
 * صفحة Home (تبويب «البناء») بستايل iOS 27 — Liquid Glass المُحسَّن:
 * توهّج لوني خفيف أعلى الصفحة، بطاقات زجاجية بطبقات، أيقونات بزجاج داخلي،
 * وبطاقة بناء رئيسية واحدة تجمع الحالة والأزرار.
 * الشريط السفلي لا يتغير — فقط نترك له مساحة أسفل المحتوى.
 */
@Composable
fun HomeScreen(vm: BuildViewModel, pickProject: () -> Unit) {
    val accent = LocalAccent.current
    val st = vm.settings
    val canStart = vm.isConnected && st.repo.isNotBlank() && !vm.detecting
    val ctx = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var tokenInput by remember { mutableStateOf("") }
    var showRepos by remember { mutableStateOf(false) }

    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val barVisible by remember { derivedStateOf { scroll.value > with(density) { 70.dp.toPx() } } }
    val barAlpha by animateFloatAsState(if (barVisible) 1f else 0f, tween(180), label = "home-bar")

    Box(Modifier.fillMaxSize().background(Ios.Bg)) {
        // توهّج لوني ناعم خلف العنوان (طبقة المادة في iOS 27)
        Box(
            Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.24f), Color.Transparent)))
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .statusBarsPadding()
                .padding(horizontal = Ios.PageMargin)
                .padding(bottom = 130.dp)
        ) {
            I27Header("ApkBuilder", "ابنِ مشروعك على GitHub وخذ الـ APK", Icons.Filled.Build, accent)

            // ------------------------------------------------------------ شارات الحالة
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (vm.isConnected) {
                    I27Chip(ltr("@${vm.login}"), Ios.Green)
                    if (st.repo.isNotBlank()) I27Chip(ltr(st.repo.substringAfter('/')), accent, dot = false)
                } else {
                    I27Chip("غير متصل", Ios.Secondary)
                }
            }

            if (!vm.isConnected) {
                // -------------------------------------------------------- ربط الحساب
                I27Group(header = "ربط حساب GitHub") {
                    StepRow(1, "اضغط «إنشاء التوكن» — تُفتح صفحة GitHub وصلاحيتا repo و workflow محددتان مسبقاً.", accent)
                    I27Divider(hasIcon = true)
                    StepRow(2, "سجّل دخولك ثم اضغط الزر الأخضر Generate token.", accent)
                    I27Divider(hasIcon = true)
                    StepRow(3, "انسخ التوكن (يظهر مرة واحدة فقط) وارجع هنا واضغط أيقونة اللصق.", accent)
                }
                I27Group(footer = vm.githubError, footerColor = Ios.Red) {
                    I27Row(
                        "إنشاء التوكن من GitHub", Icons.AutoMirrored.Filled.OpenInNew, Ios.Indigo,
                        chevron = true, divider = true,
                        onClick = { uriHandler.openUri("https://github.com/settings/tokens/new?scopes=repo,workflow&description=ApkBuilder") }
                    )
                    TokenRow(
                        value = tokenInput,
                        onChange = { tokenInput = it.trim() },
                        accent = accent,
                        onPaste = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim()?.let { tokenInput = it }
                        }
                    )
                }
                I27Button(
                    text = if (vm.githubBusy) "جارٍ الاتصال…" else "ربط الحساب",
                    color = accent, icon = Icons.Filled.Link,
                    enabled = tokenInput.isNotBlank() && !vm.githubBusy,
                    onClick = { vm.connect(tokenInput) }
                )
                Spacer(Modifier.height(22.dp))
            } else {
                // -------------------------------------------------------- الحساب والمستودع
                I27Group(footer = vm.githubError, footerColor = Ios.Red) {
                    I27Row("الحساب", Icons.Filled.AccountCircle, Ios.Gray, value = ltr("@${vm.login}"), divider = true)
                    I27Row(
                        "المستودع", Icons.Filled.Folder, Ios.Blue,
                        value = if (st.repo.isBlank()) "اختر مستودعاً" else ltr(st.repo),
                        chevron = true, enabled = !vm.isRunning, onClick = { showRepos = true }
                    )
                }

                // -------------------------------------------------------- المشروع
                val showDetect = vm.detecting || vm.detectedLabel != null
                val showClear = vm.projectName != null && !vm.isRunning
                I27Group(
                    footer = vm.detectError
                        ?: "اختر ملف zip للمشروع، أو اتركه فارغاً ليبني التطبيق المشروع الموجود في المستودع. يتعرف على نوع المشروع ويجهّز ملف البناء بنفسه.",
                    footerColor = if (vm.detectError != null) Ios.Red else Ios.Secondary
                ) {
                    I27Row(
                        "ملف المشروع (zip)", Icons.Filled.FolderZip, Ios.Orange,
                        value = vm.projectName?.let { ltr(it) } ?: "لم يُختر",
                        chevron = true, enabled = !vm.isRunning, divider = showDetect || showClear,
                        onClick = pickProject
                    )
                    if (vm.detecting) {
                        I27Row("نوع المشروع", Icons.Filled.Info, Ios.Teal, value = "جارٍ التعرف…", divider = showClear)
                    } else if (vm.detectedLabel != null) {
                        I27Row("نوع المشروع", Icons.Filled.CheckCircle, Ios.Green, value = vm.detectedLabel, divider = showClear)
                    }
                    if (showClear) {
                        I27Row("إزالة الملف", Icons.Filled.Close, Ios.Red, titleColor = Ios.Red, onClick = vm::clearProject)
                    }
                }
            }

            // ------------------------------------------------------------ بطاقة البناء الرئيسية
            BuildCard(vm, accent, canStart)

            // ------------------------------------------------------------ ملفات APK
            if (vm.savedApks.isNotEmpty()) {
                I27Group(header = "ملفات APK الناتجة") {
                    vm.savedApks.forEachIndexed { i, apk ->
                        I27Row(ltr(apk), Icons.Filled.FolderZip, Ios.Green, compact = true, divider = i < vm.savedApks.lastIndex)
                    }
                }
            }
        }

        // شريط علوي صغير يظهر عند التمرير
        Column(
            Modifier
                .fillMaxWidth()
                .alpha(barAlpha)
                .background(Ios.Bg.copy(alpha = 0.86f))
        ) {
            Box(Modifier.statusBarsPadding().fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
                Text("ApkBuilder", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.12f)))
        }
    }

    if (showRepos) {
        PickDialog("اختر المستودع", vm.repos, { ltr(it) }, { vm.selectRepo(it); showRepos = false }) { showRepos = false }
    }
}

/** بطاقة البناء: الحالة + المؤشر أثناء العمل + أزرار (ابدأ / استئناف / إيقاف). */
@Composable
private fun BuildCard(vm: BuildViewModel, accent: Color, canStart: Boolean) {
    val running = vm.isRunning
    val (icon, color, title) = when {
        running -> Triple(Icons.Filled.Build, accent, "جارٍ البناء")
        vm.phase == Phase.SUCCESS -> Triple(Icons.Filled.CheckCircle, Ios.Green, "نجح البناء")
        vm.phase == Phase.FAILED -> Triple(Icons.Filled.Error, Ios.Red, "فشل البناء")
        vm.phase == Phase.CANCELLED -> Triple(Icons.Filled.Warning, Ios.Orange, "أُلغي")
        else -> Triple(Icons.Filled.Info, accent, "جاهز للبناء")
    }
    val tint by animateColorAsState(color.copy(alpha = 0.12f), tween(350), label = "build-tint")

    I27Group(tint = tint) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                I27Badge(icon, color, size = 46.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    if (!running) {
                        Text(vm.statusText, color = Ios.Secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            if (running) {
                Spacer(Modifier.height(10.dp))
                BuildLoader(
                    if (vm.phase == Phase.PAUSED) vm.pausedFrom else vm.phase,
                    vm.statusText, vm.startedAt, paused = vm.phase == Phase.PAUSED
                )
            }

            if (vm.errors.isNotEmpty()) {
                Row(
                    Modifier.padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.BugReport, null, tint = Ios.Red, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (running) "${vm.errors.size} خطأ حتى الآن — تبويب «السجل»"
                        else "${vm.errors.size} خطأ — افتح تبويب «السجل»",
                        color = Ios.Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            if (running) {
                I27Button("إيقاف البناء", Ios.Red, icon = Icons.Filled.Stop, tonal = true, onClick = vm::cancel)
            } else {
                vm.resumable?.let { saved ->
                    I27Button(
                        "استئناف من «${saved.stage.label}»", Ios.Green,
                        icon = Icons.Filled.Refresh, tonal = true, onClick = vm::resume
                    )
                    Spacer(Modifier.height(10.dp))
                }
                I27Button(
                    text = if (vm.resumable != null) "بناء جديد من البداية" else "ابدأ البناء",
                    color = accent, icon = Icons.Filled.PlayArrow, enabled = canStart, onClick = vm::start
                )
            }
        }
    }
}

/** خطوة مرقّمة في شرح الحصول على التوكن. */
@Composable
private fun StepRow(n: Int, text: String, accent: Color) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Text("$n", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(16.dp))
        Text(text, color = Color.White.copy(alpha = 0.88f), fontSize = 14.5.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
    }
}

/** حقل التوكن داخل صف بستايل iOS 27. */
@Composable
private fun TokenRow(value: String, onChange: (String) -> Unit, accent: Color, onPaste: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        I27Badge(Icons.Filled.Key, Ios.Gray)
        Spacer(Modifier.width(16.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
            cursorBrush = SolidColor(accent),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text("الصق التوكن هنا (ghp_… أو github_pat_…)", color = Ios.Secondary, fontSize = 16.sp, maxLines = 1)
                    inner()
                }
            }
        )
        Icon(
            Icons.Filled.ContentPaste, "لصق", tint = accent,
            modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onPaste).padding(9.dp)
        )
    }
}

@Composable
private fun <T> PickDialog(title: String, items: List<T>, label: (T) -> String, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C1E),
        shape = RoundedCornerShape(30.dp),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(Modifier.height(340.dp)) {
                items(items) { item ->
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(item) }.padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            I27Badge(Icons.Filled.Folder, Ios.Blue, size = 30.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(label(item), fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        }
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.10f)))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = LocalAccent.current) } }
    )
}
