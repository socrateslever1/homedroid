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

    @Test fun searchAndPersonalSetup() {
        assertTrue(StoreCore.matches("fotos privado", "Immich", StoreCore.entry("immich")!!.pt))
        assertFalse(StoreCore.matches("minecraft", "Immich", "Fotos"))
        assertTrue(StoreCore.matches(" ", "anything"))
        assertTrue(StoreCore.entry("vaultwarden")!!.setup.contains("HTTPS"))
    }
}
