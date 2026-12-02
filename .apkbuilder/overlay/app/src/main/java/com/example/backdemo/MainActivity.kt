package com.example.backdemo

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.LongPressBackButton

private const val HOME = "الإعدادات"
private val items = listOf("المجلدات", "المظهر", "الإشعارات", "الخصوصية", "حول التطبيق")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // أندرويد 9 وأقل يحتاج إذن تخزين حتى ينحفظ ملف الكراش بالتنزيلات.
        if (Build.VERSION.SDK_INT <= 28 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
        }
        setContent {
            // واجهة عربية: الزر يكون يمين الشاشة والكبسولة تنفتح لليسار.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                App()
            }
        }
    }
}

@Composable
private fun App() {
    var page by rememberSaveable { mutableStateOf<String?>(null) } // null = شاشة الإعدادات

    BackHandler(enabled = page != null) { page = null }

    Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        if (page == null) {
            SettingsScreen(onOpen = { page = it })
        } else {
            DetailScreen(title = page!!, onBack = { page = null })
        }
    }
}

@Composable
private fun SettingsScreen(onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(44.dp + 24.dp))
        BasicText(
            HOME,
            style = TextStyle(color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(24.dp))
        items.forEach { name ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF181818))
                    .clickable { onOpen(name) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF1A73AA)))
                BasicText(name, style = TextStyle(color = Color(0xFFF0F0F0), fontSize = 16.sp))
            }
        }
        // لاختبار مسجّل الكراش: يسوي كراش متعمد ويطلع ملف txt بالتنزيلات.
        BasicText(
            "اختبار تسجيل الكراش (يسوي كراش متعمد)",
            style = TextStyle(color = Color(0xFFE5484D), fontSize = 14.sp),
            modifier = Modifier
                .padding(top = 20.dp)
                .clickable { throw IllegalStateException("كراش تجريبي من زر الاختبار") },
        )
    }
}

@Composable
private fun DetailScreen(title: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        // زر الرجوع: ضغطة قصيرة = رجوع، ضغطة مطولة = كبسولة باسم الصفحة اللي ترجعلها.
        LongPressBackButton(
            pageName = HOME,
            onBack = onBack,
            contentDescription = "رجوع",
            modifier = Modifier.padding(start = 16.dp, top = 24.dp),
        )
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(44.dp + 24.dp))
            BasicText(
                title,
                style = TextStyle(color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(16.dp))
            BasicText(
                "اضغط مطولاً على زر الرجوع لتشوف الأنيميشن،\nأو اضغطه ضغطة قصيرة للرجوع.",
                style = TextStyle(color = Color(0xFF8C8C8C), fontSize = 15.sp, lineHeight = 24.sp),
            )
        }
    }
}
