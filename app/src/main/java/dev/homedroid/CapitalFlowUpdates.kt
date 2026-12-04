package dev.homedroid

import android.content.Context
import android.content.pm.PackageManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection

/** Runs only on ServerService's serialized installer queue. No user data leaves the device. */
object CapitalFlowUpdates {
    const val ID = "capitalflow-cloud"
    private const val CHANNEL = "https://github.com/socrateslever1/homedroid/releases/download/capitalflow-cloud-stable/"
    private const val PRODUCTION = "https://capflow.pages.dev/version.json"
    private val releaseHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com")
    @Volatile private var last: AppUpdatesCore.UpdateInfo? = null

    private fun base(alpine: Alpine) = File(alpine.root, "opt/capitalflow-cloud")
    private fun readStamp(alpine: Alpine): String? = runCatching {
        File(base(alpine), "current/source-commit").readText().trim().take(12)
    }.getOrNull()

    fun status(alpine: Alpine): AppUpdatesCore.UpdateInfo =
        last ?: AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_UNKNOWN, readStamp(alpine))

    fun reset() { last = null }

    private fun fetch(url: String, hosts: Set<String>, max: Int): ByteArray {
        var next = URL(url)
        repeat(6) {
            require(next.protocol == "https" && next.host in hosts && next.userInfo == null &&
                (next.port == -1 || next.port == 443)) { "Unexpected update endpoint" }
            val conn = next.openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.useCaches = false
                conn.setRequestProperty("Cache-Control", "no-cache")
                conn.setRequestProperty("Accept", "application/json")
                val code = conn.responseCode
                if (code in 300..399) {
                    next = URL(next, conn.getHeaderField("Location") ?: throw IOException("Missing redirect"))
                } else {
                    if (code != 200) throw IOException("Update HTTP $code")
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

    private fun production(): String = CapitalFlowUpdateCore.productionBuild(
        fetch(PRODUCTION, setOf("capflow.pages.dev"), 4096).toString(Charsets.UTF_8)
    )

    private fun signer(ctx: Context): java.security.PublicKey {
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.singleOrNull() ?: error("APK signing certificate missing or ambiguous")
        return CertificateFactory.getInstance("X.509").generateCertificate(sig.toByteArray().inputStream()).publicKey
    }

    fun sync(ctx: Context, alpine: Alpine, apply: Boolean): String? {
        val installed = readStamp(alpine)
        val now = System.currentTimeMillis() / 1000
        last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_CHECKING, installed, checkedAt = now)
        var ownsJob = false
        return try {
            val build = production()
            val manifest = CapitalFlowUpdateCore.verify(fetch(CHANNEL + "manifest.json", releaseHosts, 32768), signer(ctx), build)
            val current = File(base(alpine), "current/production-build")
            if (current.isFile && current.readText().trim() == manifest.build) {
                last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_CURRENT, manifest.commit.take(12), manifest.commit.take(12), checkedAt = now)
                return null
            }
            last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_OUTDATED, installed, manifest.commit.take(12), checkedAt = now)
            if (!apply) return null
            require(!Config(ctx).isDisabled(ID)) { "Start CapitalFlow before updating" }
            require(base(alpine).usableSpace >= manifest.size + 768L * 1024 * 1024) { "Insufficient space for a safe update" }
            // Ensure the local service is healthy before attempting any change.
            val local = URL("http://127.0.0.1:3005/version.json").openConnection() as java.net.HttpURLConnection
            try {
                local.connectTimeout = 3000
                local.readTimeout = 3000
                local.instanceFollowRedirects = false
                require(local.responseCode == 200) { "Start CapitalFlow before updating" }
            } finally { local.disconnect() }
            val script = ctx.assets.open("capitalflow-update.sh").bufferedReader().use { it.readText() }
            if (!Jobs.running) { Jobs.begin("Atualizando CapitalFlow Cloud"); ownsJob = true }
            Jobs.line("CapitalFlow: installing signed production build " + manifest.commit.take(12))
            val rc = alpine.run(script, Jobs::line, mapOf(
                "CF_DIGEST" to manifest.digest, "CF_COMMIT" to manifest.commit,
                "CF_BUILD" to manifest.build, "CF_SIZE" to manifest.size.toString()
            ))
            if (rc != 0) throw IOException("CapitalFlow update failed ($rc); previous version preserved if switch failed")
            last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_CURRENT, manifest.commit.take(12), manifest.commit.take(12), checkedAt = now)
            if (ownsJob) Jobs.finish(null)
            null
        } catch (e: Exception) {
            val message = e.message ?: "CapitalFlow update failed"
            last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_ERROR, installed, error = message, checkedAt = now)
            if (ownsJob) Jobs.finish(message)
            message
        }
    }
}
