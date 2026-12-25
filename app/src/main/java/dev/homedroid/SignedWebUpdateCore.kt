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
 * package for one app can never be replayed into another. The signed payload
 * also carries a monotonic [Manifest.sequence] (the upstream commit's
 * committer epoch), so an older signed manifest replayed later — a downgrade
 * or rollback to a vulnerable build — is refused even though its signature
 * is genuine.
 */
object SignedWebUpdateCore {
    private val commitPattern = Regex("[0-9a-f]{40}")
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val channelPattern = Regex("[a-z0-9][a-z0-9-]{2,63}")
    private val domainPattern = Regex("[A-Za-z0-9 ._-]{3,80}")
    const val MAX_PACKAGE = 150L * 1024 * 1024

    data class Manifest(val commit: String, val digest: String, val size: Long, val sequence: Long, val build: String? = null)

    fun validChannel(channel: String?): Boolean = channel != null && channelPattern.matches(channel)
    fun validDomain(domain: String?): Boolean = domain != null && domainPattern.matches(domain)

    /** The signed payload domain for a catalog entry, e.g. "ServerDroid SimpleCapital v1". */
    fun domainBytes(domain: String): ByteArray {
        require(validDomain(domain)) { "Invalid signed-channel domain" }
        return "$domain\n".toByteArray(Charsets.UTF_8)
    }

    enum class Decision { CURRENT, UPDATE, REJECTED }

    /**
     * Only a strictly newer sequence may replace the installed package. The
     * same commit is CURRENT; a different commit whose sequence is not newer
     * than the installed one is a downgrade/replay and is REJECTED. With no
     * installed sequence (first install, whose package is pinned by the
     * signed APK catalog, or a legacy install predating the stamp) the first
     * signed channel package is accepted and its sequence recorded, after
     * which the monotonic floor applies.
     */
    fun decide(installedCommit: String?, installedSequence: Long?, manifest: Manifest): Decision = when {
        installedCommit != null && installedCommit == manifest.commit -> Decision.CURRENT
        installedSequence != null && manifest.sequence <= installedSequence -> Decision.REJECTED
        else -> Decision.UPDATE
    }

    /** Monotonic floor encoded in a legacy production build id, or null. */
    fun buildSequence(build: String): Long? {
        val stamp = build.split('-').getOrNull(1)?.takeIf { it.length in 1..11 } ?: return null
        return stamp.toLongOrNull(36)?.takeIf { it > 0 }
    }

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
        // Legacy CapitalFlow channel: no sequence, but a production build id
        // "<commit12>-<base36 build time>-<random>". The build time is the
        // monotonic floor, so old signed manifests still cannot downgrade.
        val build = data.optString("productionBuildId").ifEmpty { null }
        if (build != null) {
            require(build.startsWith(commit.take(12) + "-")) { "Package build does not match its commit" }
            val sequence = buildSequence(build) ?: error("Invalid signed-channel build")
            return Manifest(commit, digest, size, sequence, build)
        }
        val sequence = data.getLong("sequence")
        // Committer epoch of the upstream commit; reject nonsense far-future floors.
        require(sequence in 1..4102444800L) { "Invalid signed-channel sequence" }
        return Manifest(commit, digest, size, sequence)
    }
}
