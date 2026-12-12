package com.xezn.imageresizer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/*
 * صفحة التواصل (KV Freight) صارت تنفتح من زر "تواصل" بالإعدادات كورقة سفلية (PullSheet)،
 * مثل مستعرض الصور والملفات: تنسحب للأسفل أو يرجع المستخدم بزر الرجوع.
 *
 * الاستعمال: LocalContact.current?.open()
 */
class ContactState {
    var visible by mutableStateOf(false)
        private set

    fun open() {
        visible = true
    }

    fun close() {
        visible = false
    }
}

val LocalContact = staticCompositionLocalOf<ContactState?> { null }

@Composable
fun ContactOverlay(state: ContactState, ui: UiCtx) {
    // الورقة تبقى مركّبة لين تخلص حركة النزول، بعدها نشيلها
    var mounted by remember { mutableStateOf(state.visible) }
    LaunchedEffect(state.visible) { if (state.visible) mounted = true }
    if (mounted) {
        val ctx = LocalContext.current
        PullSheet(
            visible = state.visible,
            onClose = { state.close() },
            onDismissed = { if (!state.visible) mounted = false },
            // نفس خلفية صفحة التواصل حسب وضع التطبيق (داكن/فاتح)
            background = if (ui.dark) Color(0xFF1C1C1E) else Color.White,
            handleColor = if (ui.dark) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.22f)
        ) {
            KvContact(300, ui.accent, ui.dark) { url -> openLink(ctx, url) }
        }
    }
}
