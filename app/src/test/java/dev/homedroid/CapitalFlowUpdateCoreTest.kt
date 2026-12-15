package dev.homedroid

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class CapitalFlowUpdateCoreTest {
    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val commit = "a".repeat(40)
    private val build = "aaaaaaaaaaaa-abc123-12345678"
    private val digest = "b".repeat(64)
    private fun envelope(size: Long = 100, signingKey: java.security.PrivateKey = keys.private): ByteArray {
        val data = JSONObject().put("schema", 1).put("commit", commit).put("productionBuildId", build)
            .put("sha256", digest).put("size", size).toString().toByteArray()
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(signingKey)
            update("HomeDroid CapitalFlow Cloud v1\n".toByteArray())
            update(data)
        }.sign()
        return JSONObject().put("payload", Base64.getEncoder().encodeToString(data))
            .put("signature", Base64.getEncoder().encodeToString(signature)).toString().toByteArray()
    }
    @Test fun acceptsSignedPackageEvenWhenProductionMovedAhead() {
        // The channel lags production; a signed package behind production is still installable.
        assertEquals(digest, CapitalFlowUpdateCore.verify(envelope(), keys.public).digest)
        assertThrows(IllegalArgumentException::class.java) {
            CapitalFlowUpdateCore.verify(envelope(CapitalFlowUpdateCore.MAX_PACKAGE + 1), keys.public)
        }
    }
    @Test fun decidesByBuildTimeWithoutDowngrading() {
        val installed = "aaaaaaaaaaaa-mxmgjrdl-506a9ed9"
        val channel = "bbbbbbbbbbbb-mxnvcrhm-1a85d67b"
        val production = "cccccccccccc-mxo00000-12345678"
        assertEquals(CapitalFlowUpdateCore.Decision.UPDATE, CapitalFlowUpdateCore.decide(installed, production, channel))
        assertEquals(CapitalFlowUpdateCore.Decision.WAITING_CHANNEL, CapitalFlowUpdateCore.decide(channel, production, channel))
        assertEquals(CapitalFlowUpdateCore.Decision.WAITING_CHANNEL, CapitalFlowUpdateCore.decide(channel, production, installed))
        assertEquals(CapitalFlowUpdateCore.Decision.CURRENT, CapitalFlowUpdateCore.decide(production, production, channel))
        assertEquals(CapitalFlowUpdateCore.Decision.UPDATE, CapitalFlowUpdateCore.decide(null, production, channel))
        assertFalse(CapitalFlowUpdateCore.isNewerBuild(installed, channel))
        assertTrue(CapitalFlowUpdateCore.isNewerBuild(channel, installed))
        assertFalse(CapitalFlowUpdateCore.isNewerBuild("not-a-build", installed))
    }
    @Test fun rejectsOtherSigningKeyAndTampering() {
        val other = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        assertThrows(IllegalArgumentException::class.java) {
            CapitalFlowUpdateCore.verify(envelope(signingKey = other.private), keys.public)
        }
        val obj = JSONObject(envelope().toString(Charsets.UTF_8))
        val data = JSONObject(String(Base64.getDecoder().decode(obj.getString("payload"))))
        data.put("sha256", "c".repeat(64))
        obj.put("payload", Base64.getEncoder().encodeToString(data.toString().toByteArray()))
        assertThrows(IllegalArgumentException::class.java) {
            CapitalFlowUpdateCore.verify(obj.toString().toByteArray(), keys.public)
        }
    }
}
