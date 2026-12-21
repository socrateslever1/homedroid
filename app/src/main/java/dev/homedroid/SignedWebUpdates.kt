package dev.homedroid

import android.content.Context
import android.content.pm.PackageManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.cert.CertificateFactory
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

/**
 * Runs only on ServerService's serialized installer queue. Applies signed
 * channel packages for "signed" catalog apps (see [SignedWebUpdateCore]);
 * no user data leaves the device.
 */
object SignedWebUpdates {
    private const val RELEASES = "https://github.com/socrateslever1/homedroid/releases/download/"
    private val releaseHosts = setOf(
        "github.com", "release-assets.githubusercontent.com",
        "objects.githubusercontent.com", "github-releases.githubusercontent.com",
    )
    private val last = ConcurrentHashMap<String, AppUpdatesCore.UpdateInfo>()

    private fun base(alpine: Alpine, app: AppDef) = File(alpine.root, "opt/${app.id}")

    private fun readStamp(alpine: Alpine, app: AppDef): String? = runCatching {
        File(base(alpine, app), "current/source-commit").readText().trim()
            .takeIf { it.matches(Regex("[0-9a-f]{40}")) }
    }.getOrNull()

    /** Monotonic floor of the installed package; null on legacy installs without the stamp. */
    private fun readSequence(alpine: Alpine, app: AppDef): Long? = runCatching {
        File(base(alpine, app), "current/source-sequence").readText().trim().toLong()
            .takeIf { it in 1..4102444800L }
    }.getOrNull()

    fun status(alpine: Alpine, app: AppDef): AppUpdatesCore.UpdateInfo =
        last[app.id] ?: AppUpdatesCore.UpdateInfo(
            AppUpdatesCore.STATUS_UNKNOWN, readStamp(alpine, app)?.take(12))

    fun reset(appId: String? = null) {
        if (appId == null) last.clear() else last.remove(appId)
    }

    private fun fetch(url: String, max: Int): ByteArray {
        var next = URL(url)
        repeat(6) {
            require(next.protocol == "https" && next.host in releaseHosts && next.userInfo == null &&
                (next.port == -1 || next.port == 443)) { "Unexpected update endpoint" }
            val conn = next.openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.useCaches = false
                conn.setRequestProperty("Cache-Control", "no-cache")
                val code = conn.responseCode
                if (code in 300..399) {
                    next = URL(next, conn.getHeaderField("Location") ?: throw IOException("Missing redirect"))
                } else {
                    if (code != 200) throw IOException("Update channel HTTP $code")
                    require(conn.contentLengthLong <= max)
                    return conn.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (out.size() + n > max) throw IOException("Update response too large")
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }
            } finally { conn.disconnect() }
        }
        throw IOException("Too many update redirects")
    }

    private fun signer(ctx: Context): java.security.PublicKey {
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.singleOrNull()
            ?: error("APK signing certificate missing or ambiguous")
        return CertificateFactory.getInstance("X.509").generateCertificate(sig.toByteArray().inputStream()).publicKey
    }

    /** Checks the signed channel and, when [apply], installs the newer package atomically. */
    fun sync(ctx: Context, alpine: Alpine, app: AppDef, apply: Boolean): String? {
        val channel = app.update.channel
        val domain = app.update.domain
        require(SignedWebUpdateCore.validChannel(channel) && SignedWebUpdateCore.validDomain(domain)) {
            "Signed update spec is incomplete"
        }
        val installed = readStamp(alpine, app)
        val now = System.currentTimeMillis() / 1000
        last[app.id] = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_CHECKING, installed?.take(12), checkedAt = now)
        var ownsJob = false
        return try {
            val manifest = SignedWebUpdateCore.verify(
                fetch(RELEASES + channel + "/manifest.json", 32768), signer(ctx), domain!!)
            val installedSequence = readSequence(alpine, app)
            when (SignedWebUpdateCore.decide(installed, installedSequence, manifest)) {
                SignedWebUpdateCore.Decision.CURRENT -> {
                    // Same commit republished with a newer sequence: raise the
                    // floor so intermediate manifests cannot be replayed later.
                    if (installedSequence == null || manifest.sequence > installedSequence) runCatching {
                        File(base(alpine, app), "current/source-sequence")
                            .writeText(manifest.sequence.toString() + "\n")
                    }
                    last[app.id] = AppUpdatesCore.UpdateInfo(
                        AppUpdatesCore.STATUS_CURRENT, installed?.take(12), installed?.take(12), checkedAt = now)
                    return null
                }
                SignedWebUpdateCore.Decision.REJECTED -> {
                    val message = "${app.name} update refused: signed channel offered an older " +
                        "package (sequence ${manifest.sequence} <= installed $installedSequence); " +
                        "downgrade/replay blocked, current version kept"
                    last[app.id] = AppUpdatesCore.UpdateInfo(
                        AppUpdatesCore.STATUS_ERROR, installed?.take(12), error = message, checkedAt = now)
                    return message
                }
                SignedWebUpdateCore.Decision.UPDATE -> Unit
            }
            last[app.id] = AppUpdatesCore.UpdateInfo(
                AppUpdatesCore.STATUS_OUTDATED, installed?.take(12), manifest.commit.take(12), checkedAt = now)
            if (!apply) return null
            require(!Config(ctx).isDisabled(app.id)) { "Start ${app.name} before updating" }
            require(base(alpine, app).usableSpace >= manifest.size + 256L * 1024 * 1024) {
                "Insufficient space for a safe update"
            }
            val local = URL("http://127.0.0.1:${app.port}/version.json").openConnection()
                as java.net.HttpURLConnection
            try {
                local.connectTimeout = 3000
                local.readTimeout = 3000
                local.instanceFollowRedirects = false
                require(local.responseCode == 200) { "Start ${app.name} before updating" }
            } finally { local.disconnect() }
            val script = ctx.assets.open("signed-web-update.sh").bufferedReader().use { it.readText() }
            if (!Jobs.running) { Jobs.begin("Atualizando " + app.name); ownsJob = true }
            Jobs.line(app.name + ": installing signed package " + manifest.commit.take(12))
            val rc = alpine.run(script, Jobs::line, mapOf(
                "SW_ID" to app.id, "SW_CHANNEL" to channel!!,
                "SW_DIGEST" to manifest.digest, "SW_COMMIT" to manifest.commit,
                "SW_SIZE" to manifest.size.toString(), "SW_PORT" to app.port.toString(),
                "SW_SEQUENCE" to manifest.sequence.toString(),
            ))
            if (rc != 0) throw IOException("${app.name} update failed ($rc); previous version preserved if switch failed")
            last[app.id] = AppUpdatesCore.UpdateInfo(
                AppUpdatesCore.STATUS_CURRENT, manifest.commit.take(12), manifest.commit.take(12), checkedAt = now)
            if (ownsJob) Jobs.finish(null)
            null
        } catch (e: Exception) {
            val message = e.message ?: "${app.name} update failed"
            last[app.id] = AppUpdatesCore.UpdateInfo(
                AppUpdatesCore.STATUS_ERROR, installed?.take(12), error = message, checkedAt = now)
            if (ownsJob) Jobs.finish(message)
            message
        }
    }
}
