package dev.homedroid

import org.junit.Assert.*
import org.junit.Test

class StoreCoreTest {
    @Test fun sizeEstimates() {
        assertEquals(420L, StoreCore.estimatedMiB("≈ 420 MB"))
        assertEquals(1639L, StoreCore.estimatedMiB("≈ 1.6 GB"))
        assertNull(StoreCore.estimatedMiB("unknown"))
        assertNull(StoreCore.estimatedMiB("0 MB"))
    }

    @Test fun compatibilityAndStorage() {
        val arches = listOf("arm64", "amd64")
        assertEquals(StoreCore.Block.CPU, StoreCore.check("arm", arches, "5 MB", 10000).block)
        assertEquals(StoreCore.Block.CPU, StoreCore.check(null, emptyList(), "5 MB", 10000).block)
        assertEquals(StoreCore.Block.SPACE, StoreCore.check("arm64", arches, "5 MB", 260).block)
        assertNull(StoreCore.check("arm64", arches, "5 MB", 261).block)
        assertNull(StoreCore.check("arm", emptyList(), "5 MB", 261).block)
    }

    @Test fun serviceReadinessPolicy() {
        assertTrue(StoreCore.requiresMailSetup("stalwart", false))
        assertFalse(StoreCore.requiresMailSetup("stalwart", true))
        assertFalse(StoreCore.requiresMailSetup("immich", false))
        assertEquals("/api/server/ping", StoreCore.healthPath("immich"))
        assertEquals("/jsonrpc", StoreCore.healthPath("aria2"))
        assertFalse(StoreCore.healthyHttp("jellyfin", 404))
        assertFalse(StoreCore.healthyHttp("immich", 500))
        assertTrue(StoreCore.healthyHttp("immich", 200))
        assertTrue(StoreCore.healthyHttp("adguard", 401))
        assertFalse(StoreCore.healthyHttp("adguard", 404))
        assertEquals(setOf(
            "jellyfin", "immich", "syncthing", "adguard", "vaultwarden", "homeassistant",
            "qbittorrent", "aria2", "prowlarr", "radarr", "sonarr", "seerr", "stalwart",
            "navidrome", "radicale", "ntfy", "mosquitto", "capitalflow-cloud", "hermes-agent", "n8n", "simplecapital"
        ), StoreCore.sources.keys)
        assertEquals("https://github.com/NousResearch/hermes-agent", StoreCore.sources["hermes-agent"])
        assertNotNull(StoreCore.entry("hermes-agent"))
        assertEquals("/version.json", StoreCore.healthPath("capitalflow-cloud"))
        assertFalse(StoreCore.healthyHttp("capitalflow-cloud", 404))
        assertEquals("/v1/health", StoreCore.healthPath("ntfy"))
        assertEquals("/healthz", StoreCore.healthPath("n8n"))
        assertEquals("/version.json", StoreCore.healthPath("simplecapital"))
        assertFalse(StoreCore.healthyHttp("simplecapital", 404))
        assertNotNull(StoreCore.entry("simplecapital"))
        assertFalse(StoreCore.healthyHttp("n8n", 404))
        assertNotNull(StoreCore.entry("n8n"))
        assertFalse(StoreCore.healthyHttp("ntfy", 403))
        assertNotNull(StoreCore.credentialFile("mosquitto"))
        assertNull(StoreCore.credentialFile("../etc/passwd"))
        assertTrue(StoreCore.sources.values.all { it.startsWith("https://github.com/") })
    }

    @Test fun searchAndPersonalSetup() {
        assertTrue(StoreCore.matches("fotos privado", "Immich", StoreCore.entry("immich")!!.pt))
        assertFalse(StoreCore.matches("minecraft", "Immich", "Fotos"))
        assertTrue(StoreCore.matches(" ", "anything"))
        assertTrue(StoreCore.entry("vaultwarden")!!.setup.contains("HTTPS"))
    }
}
