package dev.homedroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class SignedWebUpdateCoreTest {
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val commit = "c".repeat(40)
    private val digest = "d".repeat(64)

    private fun envelope(domain: String, payload: String): ByteArray {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keys.private)
        signer.update(SignedWebUpdateCore.domainBytes(domain))
        signer.update(payload.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return ("{\"payload\":\"" + b64.encodeToString(payload.toByteArray(Charsets.UTF_8)) +
            "\",\"signature\":\"" + b64.encodeToString(signer.sign()) + "\"}").toByteArray(Charsets.UTF_8)
    }

    @Test fun verifiesSignedManifest() {
        val payload = """{"schema":1,"commit":"$commit","sha256":"$digest","size":1234,"sequence":1797828528}"""
        val manifest = SignedWebUpdateCore.verify(
            envelope("ServerDroid SimpleCapital v1", payload), keys.public, "ServerDroid SimpleCapital v1")
        assertEquals(commit, manifest.commit)
        assertEquals(digest, manifest.digest)
        assertEquals(1234L, manifest.size)
        assertEquals(1797828528L, manifest.sequence)
    }

    @Test fun verifiesLegacyCapitalFlowManifest() {
        // CapitalFlow's channel predates sequences: productionBuildId carries
        // the monotonic build-time floor instead.
        val build = commit.take(12) + "-mabc1234-deadbeef"
        val payload = """{"schema":1,"commit":"$commit","productionBuildId":"$build","sha256":"$digest","size":1234}"""
        val manifest = SignedWebUpdateCore.verify(
            envelope("HomeDroid CapitalFlow Cloud v1", payload), keys.public, "HomeDroid CapitalFlow Cloud v1")
        assertEquals(build, manifest.build)
        assertEquals("mabc1234".toLong(36), manifest.sequence)
        assertEquals(manifest.sequence, SignedWebUpdateCore.buildSequence(build))
    }

    @Test fun rejectsOtherAppsDomainAndTampering() {
        val payload = """{"schema":1,"commit":"$commit","sha256":"$digest","size":1234,"sequence":1797828528}"""
        try {
            SignedWebUpdateCore.verify(
                envelope("ServerDroid SimpleCapital v1", payload), keys.public, "HomeDroid CapitalFlow Cloud v1")
            fail("cross-app replay must fail")
        } catch (_: Exception) { /* expected */ }
        val tampered = payload.replace("1234", "9999")
        try {
            SignedWebUpdateCore.verify(
                envelope("ServerDroid SimpleCapital v1", payload).also {
                    // Rebuild envelope with tampered payload but the original signature.
                    val original = String(it, Charsets.UTF_8)
                    val signature = original.substringAfter("\"signature\":\"").substringBefore("\"")
                    val b64 = Base64.getEncoder()
                    val forged = "{\"payload\":\"" + b64.encodeToString(tampered.toByteArray(Charsets.UTF_8)) +
                        "\",\"signature\":\"" + signature + "\"}"
                    SignedWebUpdateCore.verify(forged.toByteArray(Charsets.UTF_8), keys.public, "ServerDroid SimpleCapital v1")
                }, keys.public, "ServerDroid SimpleCapital v1")
            fail("tampered payload must fail")
        } catch (_: Exception) { /* expected */ }
    }

    @Test fun decideAndValidation() {
        val manifest = SignedWebUpdateCore.Manifest(commit, digest, 1234, 2000)
        assertEquals(SignedWebUpdateCore.Decision.CURRENT,
            SignedWebUpdateCore.decide(commit, 2000, manifest))
        // Same commit republished newer is still CURRENT (floor is raised by caller).
        assertEquals(SignedWebUpdateCore.Decision.CURRENT,
            SignedWebUpdateCore.decide(commit, 1000, manifest))
        // First install (nothing installed) and legacy install without a
        // sequence stamp accept the first signed channel package.
        assertEquals(SignedWebUpdateCore.Decision.UPDATE,
            SignedWebUpdateCore.decide(null, null, manifest))
        assertEquals(SignedWebUpdateCore.Decision.UPDATE,
            SignedWebUpdateCore.decide("a".repeat(40), null, manifest))
        // Strictly newer sequence upgrades.
        assertEquals(SignedWebUpdateCore.Decision.UPDATE,
            SignedWebUpdateCore.decide("a".repeat(40), 1999, manifest))
        // Downgrade and replay of an older (or equal-sequence) signed
        // manifest for a different commit are refused.
        assertEquals(SignedWebUpdateCore.Decision.REJECTED,
            SignedWebUpdateCore.decide("a".repeat(40), 2001, manifest))
        assertEquals(SignedWebUpdateCore.Decision.REJECTED,
            SignedWebUpdateCore.decide("a".repeat(40), 2000, manifest))
        assertTrue(SignedWebUpdateCore.validChannel("simplecapital-stable"))
        assertFalse(SignedWebUpdateCore.validChannel("../etc"))
        assertFalse(SignedWebUpdateCore.validChannel(null))
        for (bad in listOf(
            """{"schema":1,"commit":"$commit","sha256":"$digest","size":1234}""",
            """{"schema":1,"commit":"$commit","sha256":"$digest","size":1234,"sequence":0}""",
            """{"schema":1,"commit":"$commit","sha256":"$digest","size":1234,"sequence":99999999999}""")) {
            try {
                SignedWebUpdateCore.verify(
                    envelope("ServerDroid SimpleCapital v1", bad), keys.public, "ServerDroid SimpleCapital v1")
                fail("manifest without a valid sequence must fail: $bad")
            } catch (_: Exception) { /* expected */ }
        }
        assertTrue(SignedWebUpdateCore.validDomain("ServerDroid SimpleCapital v1"))
        assertFalse(SignedWebUpdateCore.validDomain("bad\ndomain"))
    }
}
