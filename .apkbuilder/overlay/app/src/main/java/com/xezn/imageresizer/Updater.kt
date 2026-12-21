package com.xezn.imageresizer

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/*
 * نظام التحديث (Firebase + مثبّت داخلي):
 *
 *  1) عند فتح التطبيق يقرأ مستند Firestore  updates/imageresizer  (REST بدون SDK):
 *        version : نص، رقم الإصدار الجديد مثل 1.1.1   (لازم يكون أكبر من versionName بـ app/build.gradle.kts)
 *        apkUrl  : نص، رابط مباشر (https) لملف الـ APK
 *        notes   : نص (اختياري)، شنو الجديد
 *        size    : رقم (اختياري)، حجم الـ APK بالبايت
 *     إذا version أكبر من الإصدار الحالي تطلع نافذة "يتوفر تحديث جديد".
 *  2) المستخدم يضغط "تحديث الآن": ينزل الـ APK لمجلد التطبيق مع أنيميشن التنزيل.
 *  3) المثبّت الداخلي (PackageInstaller): التطبيق ينسخ الـ APK لجلسة تثبيت ويكمّلها بنفسه بواجهته الخاصة.
 *     أندرويد يطلب تأكيد من المستخدم (مرة وحدة على الأقل)، وبعد أول تحديث يسوّيه التطبيق بنفسه ممكن ينتقل لتحديث صامت
 *     على أندرويد 12+ إذا النظام يسمح. بعد التثبيت الأندرويد يسكّر التطبيق ويطلع "تم التحديث" عند فتحه ثاني مرة.
 *
 *  الأندرويد نفسه يرفض أي APK موقّع بمفتاح مختلف عن النسخة المثبتة (نفس imageresizer-release.jks).
 */

/** إعدادات Firebase. إذا غيّرت المشروع غيّر PROJECT_ID */
object UpdateConfig {
    const val PROJECT_ID = "imageresizer-d0fcd"

    const val DOC_URL = "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/updates/imageresizer"
}

data class UpdateInfo(
    /** أرقام الإصدار للمقارنة، مثل 1.1.1 -> [1, 1, 1] */
    val version: List<Int>,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val size: Long
)

enum class UpdateError { Network, NoRelease, Download, BadFile, Install, Cancelled, Unknown }

/** مراحل المثبّت الداخلي */
enum class InstallPhase { Preparing, Writing, Committing, Confirm }

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data class Available(val info: UpdateInfo) : UpdateStatus
    data class Downloading(val info: UpdateInfo) : UpdateStatus
    data class Ready(val versionName: String, val file: File) : UpdateStatus
    data class Installing(val phase: InstallPhase) : UpdateStatus
    data class Failed(val error: UpdateError, val detail: String? = null) : UpdateStatus
}

object UpdateManager {
    var status by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        private set
    var downloaded by mutableLongStateOf(0L)
        private set
    var total by mutableLongStateOf(0L)
        private set

    /** تقدّم نسخ الـ APK لجلسة التثبيت (0..1) */
    var installProgress by mutableFloatStateOf(0f)
        private set

    /** المستخدم لازم يسمح للتطبيق بتثبيت التطبيقات (يطلب أول مرة بس) */
    var needPermission by mutableStateOf(false)
        private set

    /** غير null إذا التطبيق انفتح بعد تحديث جديد (رقم الإصدار الجديد) */
    var justUpdated by mutableStateOf<String?>(null)
        private set

    val progress: Float
        get() = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var job: Job? = null
    private var lastInfo: UpdateInfo? = null
    private var lastReady: UpdateStatus.Ready? = null

    /** true بعد ما المستخدم يضغط "تحديث الآن": بعد التنزيل يكمل للتثبيت مباشرة */
    var userStarted = false
        private set
    private val prompted = HashSet<String>()

    private val VERSION_RE = Regex("""\d+(?:\.\d+)+""")
    private val APK_RE = Regex("""ImageResizer-(\d+(?:\.\d+)+)\.apk""")

    private fun versionOf(text: String): String? = VERSION_RE.find(text)?.value

    private fun parts(v: String): List<Int> = v.split('.').map { it.toIntOrNull() ?: 0 }

    /** مقارنة أرقام الإصدار: موجب = a أحدث من b */
    private fun cmp(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    /* ------------------------------------------------------------------ */
    /*  نسخة التطبيق الحالية                                               */
    /* ------------------------------------------------------------------ */

    private fun installedInfo(ctx: Context): PackageInfo =
        if (Build.VERSION.SDK_INT >= 33) ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") ctx.packageManager.getPackageInfo(ctx.packageName, 0)

    fun installedVersionName(ctx: Context): String = runCatching { installedInfo(ctx).versionName }.getOrNull() ?: ""

    private fun installedVersion(ctx: Context): List<Int> = parts(versionOf(installedVersionName(ctx)) ?: "0")

    private fun installedCode(ctx: Context): Long = runCatching { installedInfo(ctx).longVersionCode }.getOrDefault(0L)

    /* ------------------------------------------------------------------ */
    /*  الملفات                                                            */
    /* ------------------------------------------------------------------ */

    private fun dir(ctx: Context) = File(ctx.filesDir, "updates").apply { mkdirs() }
    private fun apkFile(ctx: Context, version: String) = File(dir(ctx), "ImageResizer-$version.apk")

    private fun archiveInfo(ctx: Context, f: File): PackageInfo? {
        if (!f.isFile || f.length() == 0L) return null
        val path = f.absolutePath
        return runCatching {
            if (Build.VERSION.SDK_INT >= 33) ctx.packageManager.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0))
            else @Suppress("DEPRECATION") ctx.packageManager.getPackageArchiveInfo(path, 0)
        }.getOrNull()
    }

    /** الملف APK سليم لهذا التطبيق وأحدث من النسخة المثبتة */
    private fun isNewerApk(ctx: Context, f: File): Boolean {
        val pi = archiveInfo(ctx, f) ?: return false
        return pi.packageName == ctx.packageName && pi.longVersionCode > installedCode(ctx)
    }

    /** يمسح الـ APK القديمة (الأقدم أو نفس النسخة المثبتة) والتنزيلات الناقصة لإصدارات ثانية */
    private fun cleanup(ctx: Context, keep: String? = null) {
        val cur = installedVersion(ctx)
        dir(ctx).listFiles()?.forEach { f ->
            val v = APK_RE.matchEntire(f.name.removeSuffix(".part"))?.groupValues?.get(1)
            val remove = v == null || cmp(parts(v), cur) <= 0 || (keep != null && v != keep)
            if (remove) f.delete()
        }
    }

    /** أحدث APK جاهز ومنزّل مسبقاً (لو موجود) */
    private fun findReady(ctx: Context): UpdateStatus.Ready? =
        dir(ctx).listFiles()
            ?.filter { it.name.endsWith(".apk") && APK_RE.matches(it.name) }
            ?.sortedWith { x, y ->
                cmp(
                    parts(APK_RE.matchEntire(y.name)!!.groupValues[1]),
                    parts(APK_RE.matchEntire(x.name)!!.groupValues[1])
                )
            }
            ?.firstOrNull { isNewerApk(ctx, it) }
            ?.let { UpdateStatus.Ready(archiveInfo(ctx, it)?.versionName ?: "", it) }

    /** إذا الإصدار الحالي أحدث من آخر إصدار شغّلناه = التطبيق انحدّث، نعرض "تم التحديث" */
    private fun detectJustUpdated(ctx: Context) {
        val prefs = ctx.getSharedPreferences("updater", Context.MODE_PRIVATE)
        val last = prefs.getString("last_version", null)
        val cur = installedVersionName(ctx)
        if (last != null && last != cur && cmp(parts(versionOf(cur) ?: "0"), parts(versionOf(last) ?: "0")) > 0) {
            justUpdated = cur
        }
        prefs.edit().putString("last_version", cur).apply()
    }

    /* ------------------------------------------------------------------ */
    /*  نقاط الدخول                                                        */
    /* ------------------------------------------------------------------ */

    /** عند فتح التطبيق: تنظيف، "تم التحديث" إذا انحدّث، تحديث منزّل مسبقاً، ثم الفحص من Firebase */
    fun onAppStart(ctx: Context) {
        val app = ctx.applicationContext
        job = scope.launch {
            mutex.withLock {
                safe(app, "UpdateManager.onAppStart") {
                    runCatching { cleanup(app) }
                    detectJustUpdated(app)
                    findReady(app)?.let { status = it }
                    runCheck(app)
                }
            }
        }
    }

    fun check(ctx: Context) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch { mutex.withLock { safe(app, "UpdateManager.check") { runCheck(app) } } }
    }

    /** المستخدم ضغط "تحديث الآن": تنزيل ثم تثبيت تلقائي */
    fun download(ctx: Context, info: UpdateInfo) {
        if (job?.isActive == true) return
        userStarted = true
        val app = ctx.applicationContext
        job = scope.launch { mutex.withLock { safe(app, "UpdateManager.download") { runDownload(app, info) } } }
    }

    /** تثبيت تحديث منزّل مسبقاً */
    fun install(ctx: Context, ready: UpdateStatus.Ready) {
        if (job?.isActive == true) return
        userStarted = true
        val app = ctx.applicationContext
        job = scope.launch { mutex.withLock { safe(app, "UpdateManager.install") { beginInstall(app, ready) } } }
    }

    /** إعادة المحاولة بعد فشل */
    fun retry(ctx: Context) {
        val info = lastInfo
        val ready = lastReady
        when ((status as? UpdateStatus.Failed)?.error) {
            UpdateError.Download, UpdateError.BadFile -> if (info != null) download(ctx, info) else check(ctx)
            UpdateError.Install, UpdateError.Cancelled -> if (ready != null) install(ctx, ready) else check(ctx)
            else -> check(ctx)
        }
    }

    fun dismissUpdated() {
        justUpdated = null
    }

    /** true أول مرة بس لكل مفتاح (حتى ما تطلع النافذة التلقائية أكثر من مرة بنفس الجلسة) */
    fun markPrompted(key: String): Boolean = prompted.add(key)

    /* ------------------------------------------------------------------ */
    /*  التحقق والتنزيل                                                    */
    /* ------------------------------------------------------------------ */

    /** أي خطأ غير متوقع ينكتب بملف التقرير (Download) ويظهر للمستخدم كفشل، بدل ما يكرش التطبيق */
    private fun safe(app: Context, where: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            CrashLogger.log(app, where, t)
            status = UpdateStatus.Failed(UpdateError.Unknown, t.message)
        }
    }

    private fun runCheck(app: Context) {
        if (status !is UpdateStatus.Ready) status = UpdateStatus.Checking
        val info = try {
            fetchLatest()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // رد غير متوقع من Firestore (مثل 403 = Rules غلط) نسجله بالتقرير حتى نعرف السبب
            if (t.message?.startsWith("HTTP") == true) CrashLogger.log(app, "Firestore ${t.message}", t)
            // ما فيه نت: إذا عندنا تحديث منزّل من قبل نعرضه
            status = findReady(app) ?: UpdateStatus.Failed(UpdateError.Network)
            return
        }
        if (info == null) {
            status = findReady(app) ?: UpdateStatus.Failed(UpdateError.NoRelease)
            return
        }
        lastInfo = info
        if (cmp(info.version, installedVersion(app)) <= 0) {
            cleanup(app)
            status = UpdateStatus.UpToDate
            return
        }
        val f = apkFile(app, info.versionName)
        status = if (isNewerApk(app, f)) UpdateStatus.Ready(info.versionName, f) else UpdateStatus.Available(info)
    }

    private fun runDownload(app: Context, info: UpdateInfo) {
        lastInfo = info
        status = UpdateStatus.Downloading(info)
        val f = apkFile(app, info.versionName)
        val part = File(f.parentFile, f.name + ".part")
        cleanup(app, keep = info.versionName)
        try {
            downloadTo(info, part)
            f.delete()
            if (!part.renameTo(f)) throw IOException("rename")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            status = UpdateStatus.Failed(UpdateError.Download)
            return
        }
        if (!isNewerApk(app, f)) {
            f.delete()
            status = UpdateStatus.Failed(UpdateError.BadFile)
            return
        }
        val ready = UpdateStatus.Ready(info.versionName, f)
        status = ready
        if (userStarted) beginInstall(app, ready)
    }

    /** آخر إصدار منشور بمستند Firestore: null لو ما فيه مستند أو بياناته ناقصة */
    private fun fetchLatest(): UpdateInfo? {
        val c = (URL(UpdateConfig.DOC_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ImageResizer-Updater")
        }
        try {
            val code = c.responseCode
            if (code == 404) return null
            if (code != 200) throw IOException("HTTP $code")
            val fields = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optJSONObject("fields") ?: return null
            fun str(key: String): String = fields.optJSONObject(key)?.optString("stringValue").orEmpty()
            val v = versionOf(str("version")) ?: return null
            val url = str("apkUrl").trim()
            if (!url.startsWith("https://")) return null
            val size = fields.optJSONObject("size")?.optString("integerValue")?.toLongOrNull() ?: 0L
            return UpdateInfo(parts(v), v, str("notes").trim(), url, size)
        } finally {
            c.disconnect()
        }
    }

    /** ينزّل الـ APK، ويكمل من وين وقف إذا فيه جزء منزّل (Range). التحويلات (github -> objects) نتبعها بنفسنا */
    private fun downloadTo(info: UpdateInfo, part: File) {
        var have = if (part.exists()) part.length() else 0L
        downloaded = have
        total = info.size

        var url = info.apkUrl
        var code = 0
        var connOpt: HttpURLConnection? = null
        var hops = 0
        while (true) {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("User-Agent", "ImageResizer-Updater")
                if (have > 0L) setRequestProperty("Range", "bytes=$have-")
            }
            code = c.responseCode
            if (code in 301..308 && code != 304) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc == null || ++hops > 6) throw IOException("redirect")
                url = URL(URL(url), loc).toString()
                continue
            }
            connOpt = c
            break
        }

        val conn = connOpt!!
        try {
            when (code) {
                416 -> {                      // الملف كامل من قبل
                    total = have
                    downloaded = have
                    return
                }
                206 -> {
                    val tot = conn.getHeaderField("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()
                    total = tot ?: (have + conn.contentLengthLong)
                }
                200 -> {
                    have = 0L                 // السيرفر تجاهل Range: نبدأ من الصفر
                    total = conn.contentLengthLong.coerceAtLeast(0L).let { if (it > 0L) it else info.size }
                }
                else -> throw IOException("HTTP $code")
            }
            FileOutputStream(part, code == 206).use { out ->
                conn.inputStream.use { inp ->
                    val buf = ByteArray(128 * 1024)
                    var got = have
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        got += n
                        downloaded = got
                    }
                }
            }
            if (total > 0L && part.length() < total) throw IOException("incomplete")
        } finally {
            conn.disconnect()
        }
    }

    /* ------------------------------------------------------------------ */
    /*  المثبّت الداخلي (PackageInstaller)                                 */
    /* ------------------------------------------------------------------ */

    private fun beginInstall(app: Context, ready: UpdateStatus.Ready) {
        lastReady = ready
        if (!app.packageManager.canRequestPackageInstalls()) {
            // أول مرة: لازم المستخدم يسمح للتطبيق بتثبيت التطبيقات (صفحة إعدادات النظام)
            needPermission = true
            status = ready
            app.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        needPermission = false
        runInstall(app, ready.file)
    }

    private fun runInstall(app: Context, file: File) {
        installProgress = 0f
        status = UpdateStatus.Installing(InstallPhase.Preparing)

        val installer = app.packageManager.packageInstaller
        // جلسات قديمة عالقة من محاولات سابقة
        runCatching { installer.mySessions.forEach { installer.abandonSession(it.sessionId) } }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(file.length())
            // تحديث صامت (بدون تأكيد) إذا النظام يسمح: أندرويد 12+ وبعد ما يكون هذا التطبيق هو المثبّت للنسخة الحالية
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                status = UpdateStatus.Installing(InstallPhase.Writing)
                val len = file.length().coerceAtLeast(1L)
                file.inputStream().use { input ->
                    session.openWrite("base.apk", 0, file.length()).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            installProgress = (done.toFloat() / len.toFloat()).coerceIn(0f, 1f)
                        }
                        session.fsync(out)
                    }
                }
                installProgress = 1f
                status = UpdateStatus.Installing(InstallPhase.Committing)
                val intent = Intent(app, InstallReceiver::class.java)
                val pending = PendingIntent.getBroadcast(
                    app, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(pending.intentSender)
            }
        } catch (t: Throwable) {
            runCatching { installer.abandonSession(id) }
            throw t
        }
    }

    /* يستدعيها InstallReceiver لما النظام يرد على جلسة التثبيت */

    internal fun onInstallConfirm() {
        if (status is UpdateStatus.Installing) status = UpdateStatus.Installing(InstallPhase.Confirm)
    }

    internal fun onInstallSuccess() {
        // عادة التطبيق ينسكّر قبل هذي النقطة لأن النظام يستبدله بالنسخة الجديدة
        status = UpdateStatus.UpToDate
    }

    internal fun onInstallFailed(context: Context, code: Int, message: String?) {
        if (code == PackageInstaller.STATUS_FAILURE_ABORTED) {
            status = UpdateStatus.Failed(UpdateError.Cancelled)
        } else {
            CrashLogger.log(context, "PackageInstaller status=$code", RuntimeException(message ?: "install failed"))
            status = UpdateStatus.Failed(UpdateError.Install, message)
        }
    }
}

/** يستقبل نتيجة جلسة التثبيت من النظام */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // النظام يحتاج تأكيد المستخدم: نفتح نافذة التأكيد حقته
                val confirm: Intent? =
                    if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                UpdateManager.onInstallConfirm()
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> UpdateManager.onInstallSuccess()
            else -> UpdateManager.onInstallFailed(context, code, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }
}
