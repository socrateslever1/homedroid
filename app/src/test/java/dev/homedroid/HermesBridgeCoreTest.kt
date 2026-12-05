package dev.homedroid

import org.junit.Assert.*
import org.junit.Test

class HermesBridgeCoreTest {
    @Test fun onlyLocalConnectionsWithDedicatedKeyAreAccepted() {
        assertTrue(HermesBridgeCore.authorized("127.0.0.1", "secret", "secret"))
        for (host in listOf("192.168.0.2", "::1", "127.0.0.2", "8.8.8.8"))
            assertFalse(HermesBridgeCore.authorized(host, "secret", "secret"))
        assertFalse(HermesBridgeCore.authorized("127.0.0.1", "general", "secret"))
        assertFalse(HermesBridgeCore.authorized("127.0.0.1", "", ""))
        assertFalse(HermesBridgeCore.authorized("127.0.0.1", null, "secret"))
        assertFalse(HermesBridgeCore.authorized("127.0.0.1", "old", "new"))
    }
    @Test fun exposesOnlySelectedLocalModel() {
        assertEquals(emptyList<String>(), HermesBridgeCore.models(null))
        assertEquals(listOf("local/qwen"), HermesBridgeCore.models("qwen"))
    }
}
