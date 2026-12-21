package com.xezn.imageresizer

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/*
 * نظام التحديث عن طريق Firebase (مشروع imageresizer-d0fcd) بدون أي SDK:
 *
 *  - بالـ Firestore مستند وحيد  updates/imageresizer  فيه حقول:
 *        version : نص، رقم الإصدار الجديد مثل 1.1.1   (لازم يكون أكبر من versionName بـ app/build.gradle.kts)
 *        apkUrl  : نص، رابط مباشر (https) لملف الـ APK (مثلاً رابط الـ APK من Release بـ GitHub)
 *        notes   : نص (اختياري)، شنو الجديد
 *        size    : رقم (اختياري)، حجم الـ APK بالبايت
 *  - التطبيق يقرأ المستند عن طريق Firestore REST API (قراءة عامة، والكتابة مقفلة بالـ Rules).
 *    إذا version أكبر من الإصدار الحالي = فيه تحديث.
 *
 *  تحديث يدوي : المستخدم يضغط فيتحقق التطبيق، ويعرض له الإصدار الجديد، والمستخدم هو اللي يضغط تنزيل ثم تثبيت.
 *  تحديث تلقائي: العمل يتم لحاله (عند فتح التطبيق + كل 6 ساعات بالخلفية عن طريق JobScheduler حق النظام): يتحقق وينزّل
 *               الـ APK ويخزنه، وأول ما يدخل المستخدم التطبيق تطلع له نافذة "التحديث جاهز" وما عليه إلا يضغط تثبيت.
 *
 *  الـ APK يتخزن في filesDir/updates ويتأكد التطبيق منه (نفس الحزمة + versionCode أعلى) قبل ما يعرضه للتثبيت.
 *  الأندرويد نفسه يرفض أي APK موقّع بمفتاح مختلف عن النسخة المثبتة (نفس imageresizer-release.jks).
 */

/** إعدادات Firebase. إذا غيّرت المشروع غيّر PROJECT_ID */
object UpdateConfig {
    const val PROJECT_ID = "imageresizer-d0fcd"

    const val DOC_URL = "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/updates/imageresizer"
    const val JOB_ID = 7301
}

data class UpdateInfo(
    /** أرقام الإصدار للمقارنة، مثل 1.1.1 -> [1, 1, 1] */
    val version: List<Int>,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val size: Long
)

enum class UpdateError { Network, NoRelease, Download, BadFile, Unknown }

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data class Available(val info: UpdateInfo) : UpdateStatus
    data class Downloading(val info: UpdateInfo) : UpdateStatus
    data class Ready(val versionName: String, val file: File) : UpdateStatus
    data class Failed(val error: UpdateError) : UpdateStatus
}

enum class InstallResult { Started, NeedPermission, Failed }

object UpdateManager {
    var status by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        private set
    var downloaded by mutableLongStateOf(0L)
        private set
    var total by mutableLongStateOf(0L)
        private set

    val progress: Float
        get() = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var job: Job? = null
    private var lastInfo: UpdateInfo? = null
    private val prompted = HashSet<String>()

    private val VERSION_RE = Regex("""\d+(?:\.\d+)+""")
    private val APK_RE = Regex("""ImageResizer-(\d+(?:\.\d+)+)\.apk""")

    /** "ImageResizer-v1.1.1" -> "1.1.1" */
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

    /* ------------------------------------------------------------------ */
    /*  نقاط الدخول                                                        */
    /* ------------------------------------------------------------------ */

    /** عند فتح التطبيق: تنظيف، فحص إذا فيه تحديث منزّل، وتشغيل/إيقاف العمل بالخلفية حسب الوضع */
    fun onAppStart(ctx: Context, auto: Boolean) {
        val app = ctx.applicationContext
        applyMode(app, auto)
        // كل شي بالخلفية (قراءة الـ APK المنزّل تاخذ شوية وقت)، وما نعطّل فتح التطبيق
        job = scope.launch {
            mutex.withLock {
                safe(app, "UpdateManager.onAppStart") {
                    runCatching { cleanup(app) }
                    findReady(app)?.let { status = it }
                    if (auto) runCheck(app, true)
                }
            }
        }
    }

    /** تشغيل التحديث التلقائي بالخلفية (كل 6 ساعات، يحتاج نت) أو إيقافه. JobScheduler حق النظام بدون مكتبات */
    fun applyMode(ctx: Context, auto: Boolean) {
        try {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (auto) {
                if (js.getPendingJob(UpdateConfig.JOB_ID) != null) return
                val info = JobInfo.Builder(UpdateConfig.JOB_ID, ComponentName(ctx, UpdateJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(6L * 60L * 60L * 1000L)
                    .setPersisted(true)
                    .build()
                js.schedule(info)
            } else {
                js.cancel(UpdateConfig.JOB_ID)
            }
        } catch (t: Throwable) {
            // فشل الجدولة ما يكرّش التطبيق: يتسجل بالتقرير، والتحقق عند فتح التطبيق يبقى شغال
            CrashLogger.log(ctx, "UpdateManager.applyMode", t)
        }
    }

    /** يتحقق من GitHub. [autoDownload] = true ينزّل التحديث مباشرة إذا لقاه (الوضع التلقائي) */
    fun check(ctx: Context, autoDownload: Boolean) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch { mutex.withLock { safe(app, "UpdateManager.check") { runCheck(app, autoDownload) } } }
    }

    /** يستدعيه الـ Worker (يشتغل بالخلفية حتى لو التطبيق مسكّر) */
    suspend fun runAuto(ctx: Context) = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        mutex.withLock { safe(app, "UpdateManager.runAuto") { runCheck(app, true) } }
    }

    /** المستخدم ضغط "تنزيل" (الوضع اليدوي) */
    fun download(ctx: Context, info: UpdateInfo) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch { mutex.withLock { safe(app, "UpdateManager.download") { runDownload(app, info) } } }
    }

    /** إعادة المحاولة بعد فشل */
    fun retry(ctx: Context, auto: Boolean) {
        val info = lastInfo
        val e = (status as? UpdateStatus.Failed)?.error
        if (info != null && (e == UpdateError.Download || e == UpdateError.BadFile)) download(ctx, info)
        else check(ctx, auto)
    }

    /** true أول مرة بس لكل إصدار (حتى ما تطلع النافذة التلقائية أكثر من مرة بنفس الجلسة) */
    fun markPrompted(version: String): Boolean = prompted.add(version)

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
            status = UpdateStatus.Failed(UpdateError.Unknown)
        }
    }

    private fun runCheck(app: Context, autoDownload: Boolean) {
        if (status !is UpdateStatus.Ready) status = UpdateStatus.Checking
        val info = try {
            fetchLatest()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // رد غير متوقع من Firestore (مثل 403 = Rules غلط) نسجله بالتقرير حتى نعرف السبب
            if (t.message?.startsWith("HTTP") == true) CrashLogger.log(app, "Firestore ${t.message}", t)
            // ما فيه نت: إذا عندنا تحديث منزّل من قبل نعرضه
            val ready = findReady(app)
            status = ready ?: UpdateStatus.Failed(UpdateError.Network)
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
        if (isNewerApk(app, f)) {
            status = UpdateStatus.Ready(info.versionName, f)
            return
        }
        if (autoDownload) runDownload(app, info) else status = UpdateStatus.Available(info)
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
        if (isNewerApk(app, f)) {
            status = UpdateStatus.Ready(info.versionName, f)
        } else {
            f.delete()
            status = UpdateStatus.Failed(UpdateError.BadFile)
        }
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
    /*  التثبيت                                                            */
    /* ------------------------------------------------------------------ */

    fun install(ctx: Context, file: File): InstallResult {
        return try {
            if (!ctx.packageManager.canRequestPackageInstalls()) {
                // أول مرة: لازم المستخدم يسمح للتطبيق بتثبيت التطبيقات (صفحة إعدادات النظام)
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return InstallResult.NeedPermission
            }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            InstallResult.Started
        } catch (t: Throwable) {
            InstallResult.Failed
        }
    }
}

/** يشتغل بالخلفية كل 6 ساعات لما يكون الوضع "تحديث تلقائي": يتحقق وينزّل التحديث ويخليه جاهز للتثبيت */
class UpdateJobService : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        work = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                UpdateManager.runAuto(app)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                CrashLogger.log(app, "UpdateJobService", t)
            }
            jobFinished(params, false)
        }
        return true   // الشغل مستمر بالخلفية
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true   // النظام يعيد جدولته
    }
}
