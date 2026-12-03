package com.music.noidea

import android.app.Application
import com.music.noidea.crash.CrashHandler
import com.music.noidea.data.online.OnlineFetchCheck
import com.music.noidea.data.online.OnlineMusicRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject

@HiltAndroidApp
class ReviveApplication : Application() {

    @Inject
    lateinit var onlineMusicRepository: OnlineMusicRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // 初始化全局异常捕获
        CrashHandler.init(this)

        // Debug builds only: log a test fetch to Logcat (no UI). See OnlineFetchCheck.
        if (BuildConfig.DEBUG) {
            OnlineFetchCheck.run(appScope, onlineMusicRepository)
        }
    }
}
