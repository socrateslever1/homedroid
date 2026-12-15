package dev.homedroid

import org.json.JSONObject
import java.security.PublicKey
import java.security.Signature
import java.util.Base64

/** Only a manifest signed by the APK's own production certificate is trusted. */
object CapitalFlowUpdateCore {
    private const val DOMAIN = "HomeDroid CapitalFlow Cloud v1\n"
    private val commitPattern = Regex("[0-9a-f]{40}")
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val buildPattern = Regex("[0-9a-f]{12}-[a-z0-9]{1,24}-[0-9a-f]{8}")
    const val MAX_PACKAGE = 150L * 1024 * 1024
    data class Manifest(val commit: String, val build: String, val digest: String, val size: Long)

    fun algorithm(key: PublicKey): String = when (key.algorithm) {
        "RSA" -> "SHA256withRSA"
        "EC" -> "SHA256withECDSA"
        else -> error("Unsupported signing key")
    }

    fun productionBuild(json: String): String =
        JSONObject(json).getString("buildId").also { require(buildPattern.matches(it)) }

    /** Build ids are `<commit12>-<base36 build time>-<random>`; compare the time segment numerically. */
    private fun stamp(build: String): String? =
        build.takeIf { buildPattern.matches(it) }?.split('-')?.getOrNull(1)?.trimStart('0')?.ifEmpty { "0" }

    /** True when [candidate] was built after [installed]; an unknown installed build accepts the signed channel. */
    fun isNewerBuild(candidate: String, installed: String?): Boolean {
        val next = stamp(candidate) ?: return false
        val current = installed?.let { stamp(it) } ?: return true
        return next.length > current.length || (next.length == current.length && next > current)
    }

    enum class Decision { CURRENT, UPDATE, WAITING_CHANNEL }

    /**
     * The signed channel publishes on a schedule, so it routinely lags production.
     * Install the newest signed package that is newer than the installed one instead
     * of demanding an exact production match that almost never holds at check time.
     */
    fun decide(installedBuild: String?, production: String, manifestBuild: String): Decision = when {
        installedBuild == production -> Decision.CURRENT
        isNewerBuild(manifestBuild, installedBuild) -> Decision.UPDATE
        else -> Decision.WAITING_CHANNEL
    }

    fun verify(envelope: ByteArray, key: PublicKey): Manifest {
        require(envelope.size in 1..32768)
        val obj = JSONObject(envelope.toString(Charsets.UTF_8))
        val decoder = Base64.getDecoder()
        val payload = decoder.decode(obj.getString("payload"))
        val signature = decoder.decode(obj.getString("signature"))
        require(payload.size in 1..4096 && signature.size in 1..8192)
        val verifier = Signature.getInstance(algorithm(key))
        verifier.initVerify(key)
        verifier.update(DOMAIN.toByteArray(Charsets.UTF_8))
        verifier.update(payload)
        require(verifier.verify(signature)) { "Invalid CapitalFlow signature" }
        val data = JSONObject(payload.toString(Charsets.UTF_8))
        require(data.getInt("schema") == 1)
        val commit = data.getString("commit")
        val build = data.getString("productionBuildId")
        val digest = data.getString("sha256")
        val size = data.getLong("size")
        require(commitPattern.matches(commit) && digestPattern.matches(digest))
        require(buildPattern.matches(build) && build.startsWith(commit.take(12) + "-")) { "Package build does not match its commit" }
        require(size in 1..MAX_PACKAGE)
        return Manifest(commit, build, digest, size)
    }
}
