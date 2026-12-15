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

    /** Accept the proxy Host header but keep Caddy bound exclusively to loopback. */
    fun migrateLocalConfig(alpine: Alpine) {
        val root = base(alpine).canonicalFile
        val config = File(root, "current/Caddyfile").canonicalFile
        if (!config.path.startsWith(root.path + File.separator) || !config.isFile) return
        val old = config.readText()
        val updated = old.replace("http://127.0.0.1:3005 {", "http://:3005 {")
        if (old == updated || !updated.contains("bind 127.0.0.1")) return
        val atomic = android.util.AtomicFile(config)
        val stream = atomic.startWrite()
        try {
            stream.write(updated.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
    }

    private class EndpointFailure(val status: Int, val endpoint: String) : IOException("Update HTTP $status ($endpoint)")

    private fun fetch(url: String, hosts: Set<String>, max: Int, endpoint: String): ByteArray {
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
                    if (code != 200) throw EndpointFailure(code, endpoint)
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
        fetch(PRODUCTION, setOf("capflow.pages.dev"), 4096, "production").toString(Charsets.UTF_8)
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
            val current = File(base(alpine), "current/production-build")
            // The pinned first install has no production-build marker; its served
            // version.json carries the same build id and keeps anti-downgrade honest.
            val installedBuild = (if (current.isFile) current.readText().trim().ifEmpty { null } else null)
                ?: runCatching {
                    CapitalFlowUpdateCore.productionBuild(File(base(alpine), "current/site/version.json").readText())
                }.getOrNull()
            // An already verified local installation can be current even before a new channel manifest exists.
            if (installedBuild == build) {
                last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_CURRENT, installed, installed, checkedAt = now)
                return null
            }
            val manifest = CapitalFlowUpdateCore.verify(fetch(CHANNEL + "manifest.json", releaseHosts, 32768, "channel"), signer(ctx))
            // The channel publishes on a schedule and lags production; take the newest
            // signed package newer than the installed one, never a downgrade.
            if (CapitalFlowUpdateCore.decide(installedBuild, build, manifest.build) != CapitalFlowUpdateCore.Decision.UPDATE) {
                last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_OUTDATED, installed, build.take(12), checkedAt = now)
                return if (apply) "A versão nova do CapitalFlow ainda está sendo publicada no canal assinado; tente novamente mais tarde." else null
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
            // Production may already be ahead of the channel again; say so instead of claiming current.
            last = if (manifest.build == build)
                AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_CURRENT, manifest.commit.take(12), manifest.commit.take(12), checkedAt = now)
            else
                AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_OUTDATED, manifest.commit.take(12), build.take(12), checkedAt = now)
            if (ownsJob) Jobs.finish(null)
            null
        } catch (e: Exception) {
            val message = when {
                e is EndpointFailure && e.status == 404 && e.endpoint == "channel" -> "capitalflow_channel_unavailable"
                e is EndpointFailure && e.status == 404 && e.endpoint == "production" -> "capitalflow_production_unavailable"
                else -> e.message ?: "CapitalFlow update failed"
            }
            last = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_ERROR, installed, error = message, checkedAt = now)
            if (ownsJob) Jobs.finish(message)
            message
        }
    }
}
