package com.music.noidea.crash

import android.content.Context
import android.content.Intent
import android.os.Process

/**
 * Global uncaught-exception handler.
 *
 * On a crash it (1) writes the report as a .txt file to the Downloads folder via [CrashLogger],
 * (2) tries to open [CrashReportActivity], and (3) hands over to the previous handler.
 */
object CrashHandler : Thread.UncaughtExceptionHandler {

    private const val EXTRA_CRASH_INFO = "crash_info"

    private lateinit var context: Context
    private var defaultHandler: Thread.UncaughtExceptionHandler? = null

    fun init(context: Context) {
        this.context = context.applicationContext
        CrashLogger.init(this.context)
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        val crashInfo = CrashLogger.logFatal(thread, throwable)
        startCrashReportActivity(crashInfo)

        // Let the previous handler finish the job (or kill the process if there is none)
        defaultHandler?.uncaughtException(thread, throwable) ?: run {
            Process.killProcess(Process.myPid())
            System.exit(1)
        }
    }

    private fun startCrashReportActivity(crashInfo: String) {
        try {
            val intent = Intent(context, CrashReportActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(EXTRA_CRASH_INFO, crashInfo)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
