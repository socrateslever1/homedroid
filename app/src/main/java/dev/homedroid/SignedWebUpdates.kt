package dev.homedroid

import android.content.Context
import android.content.pm.PackageManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.CertificateFactory
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

/**
 * Runs only on ServerService's serialized installer queue. Applies signed
 * channel packages for "signed" catalog apps (see [SignedWebUpdateCore]);
 * no user data leaves the device.
 *
 * Update-over-the-top contract (2.0.17): the new package is downloaded,
 * verified and extracted beside the running one; only then is the service
 * paused gracefully, `current` swapped atomically, the service resumed and
 * the live response verified — with rollback to the previous package on any
 * failure after the swap. Every step has a total deadline and a named phase
 * in [Jobs]; a failure is a visible, retryable error, never a stuck
 * "Atualizando". Updating works whether the service is running, stopped or
 * disabled; uninstalling is never required. Signature, digest and
 * anti-replay (monotonic sequence) checks are unchanged.
 */
object SignedWebUpdates {
    private const val RELEASES = "https://github.com/socrateslever1/homedroid/releases/download/"
    private val releaseHosts = setOf(
        "github.com", "release-assets.githubusercontent.com",
        "objects.githubusercontent.com", "github-releases.githubusercontent.com",
    )
    private val last = ConcurrentHashMap<String, AppUpdatesCore.UpdateInfo>()

    /** Service pause/resume supplied by ServerService (owns the Supervisor). */
    class Hooks(
        /** Pauses the app's daemons gracefully; true if any was running. */
        val pause: () -> Boolean = { false },
        val resume: () -> Unit = {},
    )

    private fun base(alpine: Alpine, app: AppDef) = File(alpine.root, "opt/${app.id}")

    private fun readStamp(alpine: Alpine, app: AppDef): String? = runCatching {
        File(base(alpine, app), "current/source-commit").readText().trim()
            .takeIf { it.matches(Regex("[0-9a-f]{40}")) }
    }.getOrNull()

    /** Monotonic floor of the installed package; null on legacy installs without the stamp. */
    private fun readSequence(alpine: Alpine, app: AppDef): Long? = runCatching {
        File(base(alpine, app), "current/source-sequence").readText().trim().toLong()
            .takeIf { it > 0 }
    }.getOrNull() ?: installedBuild(alpine, app)?.let(SignedWebUpdateCore::buildSequence)

    /** Legacy production build marker (CapitalFlow), from the stamp or served version.json. */
    private fun installedBuild(alpine: Alpine, app: AppDef): String? =
        runCatching { File(base(alpine, app), "current/production-build").readText().trim().ifEmpty { null } }.getOrNull()
            ?: runCatching {
                CapitalFlowUpdateCore.productionBuild(
                    File(base(alpine, app), "current/site/version.json").readText())
            }.getOrNull()

    fun status(alpine: Alpine, app: AppDef): AppUpdatesCore.UpdateInfo {
        val info = last[app.id] ?: return AppUpdatesCore.UpdateInfo(
            AppUpdatesCore.STATUS_UNKNOWN, readStamp(alpine, app)?.take(12))
        // A checking state that outlived its deadline is dead, not progress:
        // surface it as a retryable error instead of spinning forever.
        if (StoreUpdateCore.isStaleCheck(info.status, info.checkedAt, System.currentTimeMillis() / 1000)) {
            val stale = info.copy(
                status = AppUpdatesCore.STATUS_ERROR,
                error = StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.TIMEOUT, app.name, true),
            )
            last[app.id] = stale
            return stale
        }
        return info
    }

    fun reset(appId: String? = null) {
        if (appId == null) last.clear() else last.remove(appId)
    }

    private class EndpointFailure(val status: Int, val endpoint: String) : IOException("Update HTTP $status ($endpoint)")
    private class UpdateFailure(val failure: StoreUpdateCore.Failure, message: String) : IOException(message)

    /** Fetches with a total deadline: a trickling body cannot hang the queue. */
    private fun fetch(url: String, max: Int, hosts: Set<String> = releaseHosts, endpoint: String = "channel"): ByteArray {
        val deadline = System.nanoTime() + StoreUpdateCore.FETCH_DEADLINE_MS * 1_000_000
        fun remainingMs(): Int {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) throw UpdateFailure(StoreUpdateCore.Failure.TIMEOUT, "Update check timed out ($endpoint)")
            return left.coerceAtMost(15_000).toInt().coerceAtLeast(1)
        }
        var next = URL(url)
        repeat(6) {
            require(next.protocol == "https" && next.host in hosts && next.userInfo == null &&
                (next.port == -1 || next.port == 443)) { "Unexpected update endpoint" }
            val conn = next.openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = remainingMs()
                conn.readTimeout = remainingMs()
                conn.useCaches = false
                conn.setRequestProperty("Cache-Control", "no-cache")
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
                            conn.readTimeout = remainingMs()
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

    /** Runs one script mode, translating SD_PHASE markers into Jobs phases. */
    private fun runScript(
        ctx: Context, alpine: Alpine, app: AppDef,
        manifest: SignedWebUpdateCore.Manifest, mode: String,
        extra: Map<String, String>, timeoutMs: Long, pt: Boolean,
    ): Pair<Int, Map<String, String>> {
        val script = ctx.assets.open("signed-web-update.sh").bufferedReader().use { it.readText() }
        val markers = mutableMapOf<String, String>()
        val rc = alpine.run(script, { line ->
            val phase = StoreUpdateCore.phaseOfMarker(line)
            when {
                phase != null -> if (Jobs.running) Jobs.phase(phase)
                line.startsWith("SD_") && '=' in line -> {
                    val (k, v) = line.split('=', limit = 2)
                    markers[k] = v.trim()
                }
                else -> Jobs.line(line)
            }
        }, mapOf(
            "SW_ID" to app.id, "SW_CHANNEL" to app.update.channel!!,
            "SW_DIGEST" to manifest.digest, "SW_COMMIT" to manifest.commit,
            "SW_SIZE" to manifest.size.toString(), "SW_PORT" to app.port.toString(),
            "SW_SEQUENCE" to manifest.sequence.toString(),
            "SW_BUNDLE" to (app.update.bundle ?: app.id),
            "SW_BUILD" to (manifest.build ?: ""),
            "SW_MODE" to mode,
        ) + extra, timeoutMs)
        if (rc == 124) throw UpdateFailure(
            StoreUpdateCore.Failure.TIMEOUT,
            StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.TIMEOUT, app.name, pt))
        return rc to markers
    }

    /** True when the local service serves exactly the staged version/index bytes. */
    private fun servesStaged(app: AppDef, stageDir: File): Boolean {
        val version = runCatching { File(stageDir, "site/version.json").readBytes() }.getOrNull() ?: return false
        val index = runCatching { File(stageDir, "site/index.html").readBytes() }.getOrNull() ?: return false
        fun get(path: String): ByteArray? {
            val conn = URL("http://127.0.0.1:${app.port}$path").openConnection() as HttpURLConnection
            return try {
                conn.connectTimeout = 3_000
                conn.readTimeout = 3_000
                conn.instanceFollowRedirects = false
                if (conn.responseCode != 200) null
                else conn.inputStream.use { it.readBytes() }
            } catch (_: Exception) {
                null
            } finally { conn.disconnect() }
        }
        return get("/version.json")?.contentEquals(version) == true &&
            get("/")?.contentEquals(index) == true
    }

    /**
     * Checks the signed channel and, when [apply], installs the newer package
     * over the top: prepare beside the current version, pause the service,
     * atomic switch, resume, verify live, roll back on failure.
     */
    fun sync(
        ctx: Context, alpine: Alpine, app: AppDef, apply: Boolean,
        hooks: Hooks = Hooks(),
    ): String? {
        val channel = app.update.channel
        val domain = app.update.domain
        require(SignedWebUpdateCore.validChannel(channel) && SignedWebUpdateCore.validDomain(domain)) {
            "Signed update spec is incomplete"
        }
        // The service context carries the phone's locale, not the language
        // chosen in the app, and these messages are shown in the app.
        val pt = LocaleCore.effective(Config(ctx).language, ctx.resources.configuration.locales[0]) ==
            LocaleCore.PORTUGUESE_BRAZIL
        val installed = readStamp(alpine, app)
        val now = System.currentTimeMillis() / 1000
        last[app.id] = AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_CHECKING, installed?.take(12), checkedAt = now)
        var ownsJob = false
        fun ownJob() {
            if (!Jobs.running) { Jobs.begin("Atualizando " + app.name); ownsJob = true }
            Jobs.phase(StoreUpdateCore.Phase.CHECK)
        }
        // Manual/batch updates already own a Job: show the check phase.
        // Automatic checks open a Job only once an update is decided, so a
        // periodic check never flashes the banner or erases a prior error.
        if (apply && Jobs.running) Jobs.phase(StoreUpdateCore.Phase.CHECK)
        return try {
            // Apps with a production endpoint (CapitalFlow) are current when the
            // installed build already matches production, even if the signed
            // channel has not published that build yet.
            // Best effort: production being down must not block the signed
            // channel, which alone decides what may install.
            val productionBuild = app.update.productionUrl?.let { url ->
                runCatching {
                    CapitalFlowUpdateCore.productionBuild(
                        fetch(url, 4096, setOf(URL(url).host), "production").toString(Charsets.UTF_8))
                }.getOrNull()
            }
            if (productionBuild != null && installedBuild(alpine, app) == productionBuild) {
                last[app.id] = AppUpdatesCore.UpdateInfo(
                    AppUpdatesCore.STATUS_CURRENT, installed?.take(12), installed?.take(12), checkedAt = now)
                if (ownsJob) Jobs.finish(null)
                return null
            }
            val manifest = try {
                SignedWebUpdateCore.verify(
                    fetch(RELEASES + channel + "/manifest.json", 32768), signer(ctx), domain!!)
            } catch (e: IllegalArgumentException) {
                throw UpdateFailure(StoreUpdateCore.Failure.VERIFY,
                    StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.VERIFY, app.name, pt))
            }
            if (productionBuild != null && manifest.build != null &&
                CapitalFlowUpdateCore.decide(installedBuild(alpine, app), productionBuild, manifest.build) ==
                    CapitalFlowUpdateCore.Decision.WAITING_CHANNEL) {
                last[app.id] = AppUpdatesCore.UpdateInfo(
                    AppUpdatesCore.STATUS_OUTDATED, installed?.take(12), productionBuild.take(12), checkedAt = now)
                val waiting = if (apply)
                    "A versão nova do ${app.name} ainda está sendo publicada no canal assinado; tente novamente mais tarde."
                else null
                if (ownsJob) Jobs.finish(waiting)
                return waiting
            }
            val installedSequence = readSequence(alpine, app)
            // Legacy build-id packages: a rebuild of the same commit with a
            // newer production build is an update, not "current".
            val decision = if (manifest.build != null &&
                CapitalFlowUpdateCore.isNewerBuild(manifest.build, installedBuild(alpine, app)))
                SignedWebUpdateCore.Decision.UPDATE
            else SignedWebUpdateCore.decide(installed, installedSequence, manifest)
            when (decision) {
                SignedWebUpdateCore.Decision.CURRENT -> {
                    // Same commit republished with a newer sequence: raise the
                    // floor so intermediate manifests cannot be replayed later.
                    if (installedSequence == null || manifest.sequence > installedSequence) runCatching {
                        File(base(alpine, app), "current/source-sequence")
                            .writeText(manifest.sequence.toString() + "\n")
                    }
                    last[app.id] = AppUpdatesCore.UpdateInfo(
                        AppUpdatesCore.STATUS_CURRENT, installed?.take(12), installed?.take(12), checkedAt = now)
                    if (ownsJob) Jobs.finish(null)
                    return null
                }
                SignedWebUpdateCore.Decision.REJECTED -> {
                    val message = StoreUpdateCore.failureMessage(
                        StoreUpdateCore.Failure.REJECTED, app.name, pt)
                    last[app.id] = AppUpdatesCore.UpdateInfo(
                        AppUpdatesCore.STATUS_ERROR, installed?.take(12), error = message, checkedAt = now)
                    if (ownsJob) Jobs.finish(message)
                    return message
                }
                SignedWebUpdateCore.Decision.UPDATE -> Unit
            }
            last[app.id] = AppUpdatesCore.UpdateInfo(
                AppUpdatesCore.STATUS_OUTDATED, installed?.take(12), manifest.commit.take(12), checkedAt = now)
            if (!apply) return null
            ownJob()
            // No "start it first" gate: stopped/disabled services update over
            // the top too; the verified files serve when next started.
            if (base(alpine, app).usableSpace < manifest.size + 256L * 1024 * 1024) {
                throw UpdateFailure(StoreUpdateCore.Failure.SPACE,
                    StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.SPACE, app.name, pt))
            }
            Jobs.line(app.name + ": pacote assinado " + manifest.commit.take(12))
            // 1) Prepare beside the running version (download/verify/extract).
            val (prepareRc, prepared) = runScript(
                ctx, alpine, app, manifest, "prepare", emptyMap(),
                StoreUpdateCore.prepareDeadlineMs(manifest.size), pt)
            val stage = prepared["SD_STAGE"]
            if (prepareRc != 0 || stage == null || !stage.matches(Regex("\\.release\\.[A-Za-z0-9]+"))) {
                throw UpdateFailure(StoreUpdateCore.Failure.NETWORK,
                    StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.NETWORK, app.name, pt))
            }
            if (prepared["SD_REUSED"] == "1") Jobs.line(
                if (pt) "Pacote já baixado e conferido; retomando a atualização."
                else "Package already downloaded and verified; resuming the update.")
            // 2) Pause gracefully, 3) atomic switch, 4) resume.
            Jobs.phase(StoreUpdateCore.Phase.STOP)
            var wasRunning = false
            var old: String? = null
            try {
                wasRunning = hooks.pause()
                val (switchRc, switched) = runScript(
                    ctx, alpine, app, manifest, "switch", mapOf("SW_STAGE" to stage),
                    StoreUpdateCore.SWITCH_DEADLINE_MS, pt)
                old = switched["SD_OLD"]
                if (switchRc != 0 || old == null) {
                    throw UpdateFailure(StoreUpdateCore.Failure.SWITCH,
                        StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.SWITCH, app.name, pt))
                }
            } finally {
                Jobs.phase(StoreUpdateCore.Phase.RESTART)
                hooks.resume()
            }
            // 5) Verify live when it was running; roll back if it does not serve.
            Jobs.phase(StoreUpdateCore.Phase.VERIFY_LIVE)
            val stageDir = File(base(alpine, app), stage)
            var serves = false
            // The server stopping (installer.shutdownNow) interrupts the wait.
            // The new package was never verified, so it is rolled back like a
            // failed check instead of staying installed as if it were current.
            var interrupted = false
            if (wasRunning) {
                val deadline = System.nanoTime() + StoreUpdateCore.LIVE_VERIFY_DEADLINE_MS * 1_000_000
                try {
                    while (System.nanoTime() < deadline) {
                        if (servesStaged(app, stageDir)) { serves = true; break }
                        Thread.sleep(1_000)
                    }
                } catch (_: InterruptedException) {
                    interrupted = true
                    // Clear the flag so the rollback script can still run.
                    Thread.interrupted()
                }
            }
            when (StoreUpdateCore.liveDecision(wasRunning, serves)) {
                StoreUpdateCore.LiveDecision.ROLLBACK -> {
                    Jobs.phase(StoreUpdateCore.Phase.ROLLBACK)
                    var rollbackRc = -1
                    // While the server is stopping its daemons are going down
                    // anyway: switch back without pausing or resuming them.
                    if (!interrupted) hooks.pause()
                    try {
                        rollbackRc = runScript(ctx, alpine, app, manifest, "rollback",
                            mapOf("SW_TARGET" to old!!), StoreUpdateCore.SWITCH_DEADLINE_MS, pt).first
                    } finally {
                        if (!interrupted) hooks.resume()
                    }
                    if (interrupted) {
                        Thread.currentThread().interrupt()
                        throw UpdateFailure(StoreUpdateCore.Failure.LIVE,
                            if (rollbackRc == 0) StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.LIVE, app.name, pt)
                            else if (pt) "O servidor parou durante a atualização de ${app.name} e não foi possível voltar para a versão anterior. Toque em Atualizar para tentar de novo."
                            else "The server stopped during the ${app.name} update and returning to the previous version failed. Tap Update to try again.")
                    }
                    // Drop the bad stage so a retry downloads afresh instead
                    // of reusing the package that just failed live.
                    runCatching {
                        runScript(ctx, alpine, app, manifest, "cleanup",
                            mapOf("SW_KEEP" to old!!), StoreUpdateCore.SWITCH_DEADLINE_MS, pt)
                    }
                    if (rollbackRc != 0) throw UpdateFailure(StoreUpdateCore.Failure.LIVE,
                        if (pt) "A nova versão de ${app.name} não respondeu e não foi possível voltar para a anterior. Reinicie o serviço ou toque em Atualizar para tentar de novo."
                        else "The new ${app.name} version did not respond and returning to the previous one failed. Restart the service or tap Update to try again.")
                    throw UpdateFailure(StoreUpdateCore.Failure.LIVE,
                        StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.LIVE, app.name, pt))
                }
                else -> Unit
            }
            // Keep the previous package for a future rollback; drop the rest.
            runCatching {
                runScript(ctx, alpine, app, manifest, "cleanup",
                    mapOf("SW_KEEP" to (old ?: "")), StoreUpdateCore.SWITCH_DEADLINE_MS, pt)
            }
            last[app.id] = if (productionBuild != null && manifest.build != productionBuild)
                AppUpdatesCore.UpdateInfo(AppUpdatesCore.STATUS_OUTDATED,
                    manifest.commit.take(12), productionBuild.take(12), checkedAt = now)
            else AppUpdatesCore.UpdateInfo(
                AppUpdatesCore.STATUS_CURRENT, manifest.commit.take(12), manifest.commit.take(12), checkedAt = now)
            if (ownsJob) Jobs.finish(null)
            null
        } catch (e: Exception) {
            val message = when {
                e is EndpointFailure && e.status == 404 && e.endpoint == "channel" &&
                    app.id == CapitalFlowUpdates.ID -> "capitalflow_channel_unavailable"
                e is EndpointFailure && e.status == 404 && e.endpoint == "production" &&
                    app.id == CapitalFlowUpdates.ID -> "capitalflow_production_unavailable"
                e is UpdateFailure -> e.message!!
                e is java.net.SocketTimeoutException || e is java.net.UnknownHostException ||
                    e is java.net.ConnectException ->
                    StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.NETWORK, app.name, pt)
                else -> e.message ?: StoreUpdateCore.failureMessage(
                    StoreUpdateCore.Failure.OTHER, app.name, pt)
            }
            // Keep the outdated signal when we already know a newer package
            // exists, so the button stays "Atualizar / Tentar de novo".
            val known = last[app.id]
            last[app.id] = AppUpdatesCore.UpdateInfo(
                if (known?.status == AppUpdatesCore.STATUS_OUTDATED && apply)
                    AppUpdatesCore.STATUS_OUTDATED else AppUpdatesCore.STATUS_ERROR,
                readStamp(alpine, app)?.take(12) ?: installed?.take(12),
                known?.availableVersion, error = message, checkedAt = now)
            if (ownsJob) Jobs.finish(message)
            message
        }
    }
}
