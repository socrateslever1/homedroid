package dev.homedroid

import org.json.JSONObject
import java.security.PublicKey
import java.security.Signature
import java.util.Base64

/**
 * Generic signed-channel updates for static web apps served from this phone
 * (the "signed" update driver). A channel is a GitHub release tag carrying an
 * immutable `<id>-<sha256>.tar.gz` bundle plus a `manifest.json` envelope
 * signed by the APK's own production certificate under a per-app domain, so a
 * package for one app can never be replayed into another.
 */
object SignedWebUpdateCore {
    private val commitPattern = Regex("[0-9a-f]{40}")
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val channelPattern = Regex("[a-z0-9][a-z0-9-]{2,63}")
    private val domainPattern = Regex("[A-Za-z0-9 ._-]{3,80}")
    const val MAX_PACKAGE = 150L * 1024 * 1024

    data class Manifest(val commit: String, val digest: String, val size: Long)

    fun validChannel(channel: String?): Boolean = channel != null && channelPattern.matches(channel)
    fun validDomain(domain: String?): Boolean = domain != null && domainPattern.matches(domain)

    /** The signed payload domain for a catalog entry, e.g. "ServerDroid SimpleCapital v1". */
    fun domainBytes(domain: String): ByteArray {
        require(validDomain(domain)) { "Invalid signed-channel domain" }
        return "$domain\n".toByteArray(Charsets.UTF_8)
    }

    enum class Decision { CURRENT, UPDATE }

    /** The channel only advances along the upstream main branch; a different commit is an update. */
    fun decide(installedCommit: String?, manifestCommit: String): Decision =
        if (installedCommit != null && installedCommit == manifestCommit) Decision.CURRENT else Decision.UPDATE

    fun verify(envelope: ByteArray, key: PublicKey, domain: String): Manifest {
        require(envelope.size in 1..32768)
        val obj = JSONObject(envelope.toString(Charsets.UTF_8))
        val decoder = Base64.getDecoder()
        val payload = decoder.decode(obj.getString("payload"))
        val signature = decoder.decode(obj.getString("signature"))
        require(payload.size in 1..4096 && signature.size in 1..8192)
        val verifier = Signature.getInstance(CapitalFlowUpdateCore.algorithm(key))
        verifier.initVerify(key)
        verifier.update(domainBytes(domain))
        verifier.update(payload)
        require(verifier.verify(signature)) { "Invalid signed-channel signature" }
        val data = JSONObject(payload.toString(Charsets.UTF_8))
        require(data.getInt("schema") == 1)
        val commit = data.getString("commit")
        val digest = data.getString("sha256")
        val size = data.getLong("size")
        require(commitPattern.matches(commit) && digestPattern.matches(digest))
        require(size in 1..MAX_PACKAGE)
        return Manifest(commit, digest, size)
    }
}
