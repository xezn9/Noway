package com.xezn.imageresizer

import android.app.Application
import android.content.Context

/** كلاس التطبيق: يركّب مسجّل الكراش بأبكر وقت ممكن (attachBaseContext يشتغل قبل أي ContentProvider أو مكتبة) */
class ImageResizerApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        CrashLogger.install(base)
    }
}
