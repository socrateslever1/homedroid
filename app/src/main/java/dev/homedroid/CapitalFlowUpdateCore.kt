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

    fun verify(envelope: ByteArray, key: PublicKey, production: String): Manifest {
        require(envelope.size in 1..32768)
        require(buildPattern.matches(production))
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
        require(build == production && build.startsWith(commit.take(12) + "-")) { "Package is not the current production build" }
        require(size in 1..MAX_PACKAGE)
        return Manifest(commit, build, digest, size)
    }
}
