package dev.homedroid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Updates the app from the web dashboard: downloads the APK for this phone's CPU from the
 * latest GitHub release (or takes one uploaded from the browser), checks it is ServerDroid
 * signed with the same key, and hands it to PackageInstaller.
 *
 * Android asks for confirmation on the phone (a notification opens the prompt), except on
 * Android 12 and later once ServerDroid itself installed the version being replaced.
 */
object Updater {
    private const val REPO = "socrateslever1/homedroid"
    private const val CHANNEL = "updates"
    private const val NOTIFICATION_ID = 2
    private const val AVAILABILITY_CHANNEL = "available_updates"
    private const val AVAILABILITY_ID = 902
    private val checking = AtomicBoolean(false)
    private const val CHECK_EVERY_MS = 15 * 60_000L

    /** idle, downloading, installing (handed to Android), confirm (waiting on the phone), failed. */
    @Volatile var state = "idle"; private set
    @Volatile private var confirmSince = 0L
    @Volatile var error: String? = null; private set
    @Volatile private var done = 0L
    @Volatile private var total = 0L
    @Volatile private var latest: JSONObject? = null
    @Volatile private var checkedAt = 0L
    @Volatile private var checkError: String? = null

    fun json(ctx: Context, refresh: Boolean): JSONObject {
        if (refresh || System.currentTimeMillis() - checkedAt >= CHECK_EVERY_MS) checkAvailabilityAsync(ctx, force = refresh)
        return snapshot(ctx)
    }

    /** Read-only state for native UI. Never performs network I/O on the UI thread. */
    fun snapshot(ctx: Context): JSONObject {
        // Dismissing Android's prompt doesn't always report back; don't wait on it forever.
        if (state == "confirm" && System.currentTimeMillis() - confirmSince > 10 * 60_000L) state = "idle"
        val current = installed(ctx)
        val l = latest
        return JSONObject()
            .put("version", current.versionName)
            .put("versionCode", current.longVersionCode)
            .put("latest", l ?: JSONObject.NULL)
            .put("available", l != null && newer(l.getString("version"), current.versionName ?: ""))
            .put("downloaded", l != null && isStaged(ctx, l))
            .put("checking", checking.get())
            .put("checkError", checkError ?: JSONObject.NULL)
            .put("checkedAt", checkedAt / 1000)
            .put("state", state)
            .put("error", error ?: JSONObject.NULL)
            .put("done", done)
            .put("total", total)
            // Without "Install unknown apps", Android shows a settings shortcut in the prompt instead.
            .put("allowed", ctx.packageManager.canRequestPackageInstalls())
            .put("silent", Build.VERSION.SDK_INT >= 31 &&
                ctx.packageManager.getInstallSourceInfo(ctx.packageName).installingPackageName == ctx.packageName)
    }

    /** Single flight check; opening the app or running the server can announce a release. */
    fun checkAvailabilityAsync(ctx: Context, force: Boolean = false) {
        val app = ctx.applicationContext
        if (!checking.compareAndSet(false, true)) return
        Thread({
            try {
                val due = force || System.currentTimeMillis() - checkedAt >= CHECK_EVERY_MS
                if (due) check(app)
                if (checkError == null) {
                    if (due) prefetchLatest(app)
                    announce(app)
                }
            } finally {
                checking.set(false)
            }
        }, "update-availability").apply { isDaemon = true; start() }
    }

    fun shouldNotify(installed: String, available: String, lastNotified: String): Boolean =
        available.isNotBlank() && newer(available, installed) && available != lastNotified

    private fun announce(ctx: Context) {
        val localized = AppLocale.wrap(ctx, Config(ctx).language)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val release = latest
        val version = release?.optString("version").orEmpty()
        val installedVersion = installed(ctx).versionName.orEmpty()
        if (version.isBlank() || !newer(version, installedVersion)) {
            nm.cancel(AVAILABILITY_ID)
            return
        }
        if (release?.optString("apk").isNullOrBlank()) return
        val prefs = ctx.getSharedPreferences("update_notifications", Context.MODE_PRIVATE)
        val downloaded = isStaged(ctx, release ?: return)
        val noticeKey = if (downloaded) "last_downloaded_version" else "last_version"
        if (!shouldNotify(installedVersion, version, prefs.getString(noticeKey, "").orEmpty())) return
        if (!nm.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        nm.createNotificationChannel(NotificationChannel(AVAILABILITY_CHANNEL,
            localized.getString(R.string.update_channel), NotificationManager.IMPORTANCE_HIGH))
        if (nm.getNotificationChannel(AVAILABILITY_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val tap = PendingIntent.getActivity(ctx, AVAILABILITY_ID,
            Intent(ctx, NativeUpdateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            nm.notify(AVAILABILITY_ID, Notification.Builder(ctx, AVAILABILITY_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(localized.getString(R.string.update_available_title))
                .setContentText(localized.getString(if (downloaded) R.string.update_downloaded_body else R.string.update_available_body, version))
                .setContentIntent(tap)
                .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(ctx, R.drawable.ic_stat),
                    localized.getString(if (downloaded) R.string.update_install_downloaded else R.string.update_open), tap).build())
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build())
            prefs.edit().putString(noticeKey, version).apply()
        } catch (_: SecurityException) {
            // Permission may have changed between the check and notify. Do not mark as announced.
        }
    }

    /** Reads the newest release from GitHub and picks the APK for this phone. */
    @Synchronized
    private fun check(ctx: Context) {
        checkedAt = System.currentTimeMillis()
        try {
            // Not /releases/latest: GitHub leaves pre-releases out of it, and every beta is one.
            val conn = open("https://api.github.com/repos/$REPO/releases?per_page=20", ctx)
            val response = try { conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } } finally { conn.disconnect() }
            val rel = newest(JSONArray(response)) ?: throw IOException("no release with an APK yet")
            val assets = rel.getJSONArray("assets")
            val apks = (0 until assets.length()).map { assets.getJSONObject(it) }.filter { it.getString("name").endsWith(".apk") }
            val abi = when (Oci.archFor(Paths(ctx).libDir)) { "arm64" -> "arm64-v8a"; "arm" -> "armeabi-v7a"; else -> "x86_64" }
            val apk = apks.firstOrNull { it.getString("name").endsWith("-$abi.apk") }
                ?: apks.firstOrNull { it.getString("name").endsWith("-universal.apk") }
            latest = JSONObject()
                .put("version", rel.getString("tag_name").removePrefix("v"))
                .put("name", rel.optString("name"))
                .put("notes", rel.optString("body"))
                .put("url", rel.optString("html_url"))
                .put("published", rel.optString("published_at"))
                .put("apk", apk?.getString("browser_download_url") ?: JSONObject.NULL)
                .put("apkName", apk?.getString("name") ?: JSONObject.NULL)
                .put("size", apk?.optLong("size") ?: 0)
                .put("digest", apk?.optString("digest").orEmpty())
            checkError = null
        } catch (e: Exception) {
            checkError = "Couldn't check GitHub for updates: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private val busy get() = state == "downloading" || state == "installing" ||
        (state == "confirm" && System.currentTimeMillis() - confirmSince <= 10 * 60_000L)

    private fun stagedFile(ctx: Context) = File(ctx.cacheDir, "update-prefetched.apk")
    private fun stagePrefs(ctx: Context) = ctx.getSharedPreferences("update_stage", Context.MODE_PRIVATE)

    private fun isStaged(ctx: Context, selected: JSONObject): Boolean {
        val digest = UpdateDownloadCore.digestValue(selected.optString("digest")) ?: return false
        val file = stagedFile(ctx)
        val prefs = stagePrefs(ctx)
        return file.isFile && file.length() == selected.optLong("size") &&
            prefs.getString("version", "") == selected.optString("version") &&
            prefs.getString("digest", "") == digest
    }

    /** Downloads without installing or interrupting the running server. */
    private fun prefetchLatest(ctx: Context) {
        val selected = latest ?: return
        if (!newer(selected.optString("version"), installed(ctx).versionName.orEmpty()) ||
            selected.optString("apk").isBlank() || isStaged(ctx, selected)) return
        synchronized(this) {
            if (busy) return
            state = "downloading"; error = null; done = 0; total = selected.optLong("size")
        }
        val partial = File(ctx.cacheDir, "update-prefetched.part")
        val staged = stagedFile(ctx)
        try {
            partial.delete()
            downloadVerified(ctx, selected, partial)
            stagePrefs(ctx).edit().clear().commit()
            staged.delete()
            if (!partial.renameTo(staged)) throw IOException("Could not save verified update")
            if (!stagePrefs(ctx).edit()
                    .putString("version", selected.optString("version"))
                    .putString("digest", UpdateDownloadCore.digestValue(selected.optString("digest")))
                    .commit()) {
                staged.delete()
                throw IOException("Could not save update state")
            }
            state = "idle"
        } catch (e: Exception) {
            fail(e.message ?: e.toString())
        } finally {
            partial.delete()
        }
    }

    private fun downloadVerified(ctx: Context, selected: JSONObject, apk: File) {
        val url = selected.optString("apk").takeIf { it.startsWith("https://github.com/$REPO/releases/download/") }
            ?: throw IOException("No official APK in the selected release")
        val expected = UpdateDownloadCore.digestValue(selected.optString("digest"))
            ?: throw IOException("Missing release SHA-256")
        val size = selected.optLong("size")
        if (!UpdateDownloadCore.validSize(size)) throw IOException("Invalid update size")
        if (ctx.cacheDir.usableSpace < size) throw IOException("Not enough space for update")
        total = size
        val conn = open(url, ctx)
        try {
            val reported = conn.contentLengthLong
            if (reported >= 0 && reported != size) throw IOException("Update size mismatch")
            conn.inputStream.use { input ->
                apk.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (done + n > size) throw IOException("Update exceeds declared size")
                        out.write(buf, 0, n)
                        done += n
                    }
                }
            }
        } finally { conn.disconnect() }
        if (!UpdateDownloadCore.verify(apk, size, expected)) throw IOException("Update SHA-256 or size mismatch")
        validateApk(ctx, apk, selected.optString("version"))
    }

    /** Reuses the verified download, or fetches it on demand. Installation is user-triggered. */
    fun installLatest(ctx: Context): String? {
        val selected = latest ?: return "No APK in the latest release"
        if (checkError != null) return "Could not check the current release"
        if (!newer(selected.optString("version"), installed(ctx).versionName.orEmpty())) return "No newer version available"
        if (selected.optString("apk").isBlank()) return "No compatible APK in the latest release"
        return startJob(ctx) { apk ->
            val expected = UpdateDownloadCore.digestValue(selected.optString("digest"))
                ?: throw IOException("Missing release SHA-256")
            val size = selected.optLong("size")
            val staged = stagedFile(ctx)
            if (isStaged(ctx, selected) && UpdateDownloadCore.verify(staged, size, expected)) {
                if (!staged.renameTo(apk)) throw IOException("Could not prepare downloaded update")
                stagePrefs(ctx).edit().clear().apply()
                done = size; total = size
                validateApk(ctx, apk, selected.optString("version"))
            } else {
                downloadVerified(ctx, selected, apk)
            }
        }
    }

    /** Installs an APK uploaded from the browser. */
    fun installUpload(ctx: Context, r: Request): String? {
        if (r.length <= 0 || r.length > 512L shl 20) return "Upload an APK of up to 512 MB"
        return startJob(ctx, async = false) { apk ->
            total = r.length
            apk.outputStream().use { if (!r.bodyTo(it)) throw IOException("upload interrupted") }
            done = r.length
        }
    }

    private fun startJob(ctx: Context, async: Boolean = true, fetch: (File) -> Unit): String? {
        synchronized(this) {
            if (busy) return "An update is already in progress"
            state = "downloading"; error = null; done = 0
        }
        val work = {
            try {
                val apk = File(ctx.cacheDir, "update.apk").also { it.delete() }
                fetch(apk)
                state = "installing"
                install(ctx, apk)
            } catch (e: Exception) {
                File(ctx.cacheDir, "update.apk").delete()
                fail(e.message ?: e.toString())
            }
        }
        if (async) Thread(work, "updater").apply { isDaemon = true; start() } else work()
        return null
    }

    private fun fail(message: String) {
        error = message
        state = "failed"
    }

    private fun validateApk(ctx: Context, apk: File, expectedVersion: String? = null) {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        // Android 10 leaves signingInfo empty for archives unless GET_SIGNATURES is asked for too.
        val info = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES)
            ?: throw IOException("That file isn't an Android app")
        if (info.packageName != ctx.packageName) throw IOException("That APK is ${info.packageName}, not ServerDroid")
        if (expectedVersion != null && info.versionName != expectedVersion) throw IOException("Unexpected update version")
        val mine = installed(ctx)
        if (info.longVersionCode < mine.longVersionCode) {
            throw IOException("That APK is an older version (${info.versionName}); Android won't downgrade")
        }
        @Suppress("DEPRECATION")
        val theirs = (info.signingInfo?.apkContentsSigners ?: info.signatures).orEmpty().map { it.toCharsString() }.toSet()
        val ours = mine.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()
        if (theirs.isEmpty() || ours.isEmpty() || theirs != ours) throw IOException("That APK is signed with a different key (a debug build?), so it can't update this install")

    }

    private fun install(ctx: Context, apk: File) {
        validateApk(ctx, apk)
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("serverdroid.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // The server comes back after the update even if it doesn't start on boot.
            Config(ctx).resumeAfterUpdate = ServerService.running
            val done = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, UpdateReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(done.intentSender)
        }
        apk.delete()
    }

    private fun installed(ctx: Context): PackageInfo =
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)

    private fun open(url: String, ctx: Context): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "ServerDroid/${installed(ctx).versionName}")
        conn.setRequestProperty("Accept", if ("api.github.com" in url) "application/vnd.github+json" else "application/octet-stream")
        try {
            val status = conn.responseCode
            if (status != 200) throw IOException("$status from ${URL(url).host}")
        } catch (e: Exception) {
            conn.disconnect()
            throw e
        }
        return conn
    }

    /** The release with the highest version that isn't a draft and has an APK, pre-releases included. */
    fun newest(releases: JSONArray): JSONObject? =
        (0 until releases.length()).map { releases.getJSONObject(it) }
            .filter { r ->
                !r.optBoolean("draft") && r.optString("tag_name").isNotEmpty() &&
                    r.optString("tag_name") != "v2.0.2" &&
                    r.optJSONArray("assets")?.let { a ->
                        val apks = (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("name").endsWith(".apk") }
                        val digests = apks.map { it.optString("digest").lowercase(java.util.Locale.ROOT) }
                            .filter { it.matches(Regex("sha256:[a-f0-9]{64}")) }
                        apks.isNotEmpty() && digests.size == digests.toSet().size
                    } == true
            }
            .fold(null as JSONObject?) { best, r ->
                if (best == null || newer(r.getString("tag_name").removePrefix("v"), best.getString("tag_name").removePrefix("v"))) r else best
            }

    /** "0.8.10" > "0.8.9"; a pre-release suffix only breaks ties. */
    fun newer(a: String, b: String): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val (x, y) = parts(a) to parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return '-' in b && '-' !in a
    }

    /** Result of a PackageInstaller session. */
    class UpdateReceiver : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    state = "confirm"
                    confirmSince = System.currentTimeMillis()
                    askOnPhone(ctx, confirm)
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    state = "idle"
                    ctx.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
                    ctx.getSystemService(NotificationManager::class.java).cancel(AVAILABILITY_ID)
                }
                else -> {
                    Config(ctx).resumeAfterUpdate = false
                    ctx.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
                    fail(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android didn't install the update")
                }
            }
        }

        /**
         * Android won't let a background app open the prompt itself, so a notification does;
         * if the ServerDroid screen is open, the prompt appears straight away.
         */
        private fun askOnPhone(ctx: Context, confirm: Intent) {
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(confirm)
            } catch (_: Exception) {
            }
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val localized = AppLocale.wrap(ctx, Config(ctx).language)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, localized.getString(R.string.update_channel), NotificationManager.IMPORTANCE_HIGH))
            val tap = PendingIntent.getActivity(ctx, 0, confirm, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            nm.notify(
                NOTIFICATION_ID,
                Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(localized.getString(R.string.update_ready))
                    .setContentText(localized.getString(R.string.update_install_tap))
                    .setContentIntent(tap)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
