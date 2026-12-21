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
        val payload = """{"schema":1,"commit":"$commit","sha256":"$digest","size":1234}"""
        val manifest = SignedWebUpdateCore.verify(
            envelope("ServerDroid SimpleCapital v1", payload), keys.public, "ServerDroid SimpleCapital v1")
        assertEquals(commit, manifest.commit)
        assertEquals(digest, manifest.digest)
        assertEquals(1234L, manifest.size)
    }

    @Test fun rejectsOtherAppsDomainAndTampering() {
        val payload = """{"schema":1,"commit":"$commit","sha256":"$digest","size":1234}"""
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
        assertEquals(SignedWebUpdateCore.Decision.CURRENT, SignedWebUpdateCore.decide(commit, commit))
        assertEquals(SignedWebUpdateCore.Decision.UPDATE, SignedWebUpdateCore.decide(null, commit))
        assertEquals(SignedWebUpdateCore.Decision.UPDATE, SignedWebUpdateCore.decide("a".repeat(40), commit))
        assertTrue(SignedWebUpdateCore.validChannel("simplecapital-stable"))
        assertFalse(SignedWebUpdateCore.validChannel("../etc"))
        assertFalse(SignedWebUpdateCore.validChannel(null))
        assertTrue(SignedWebUpdateCore.validDomain("ServerDroid SimpleCapital v1"))
        assertFalse(SignedWebUpdateCore.validDomain("bad\ndomain"))
    }
}
