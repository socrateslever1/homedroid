package dev.homedroid

import org.junit.Assert.*
import org.junit.Test

class AgentMemoryCoreTest {
    @Test fun validatesAndClearsOwnerNotes() {
        assertEquals("prefer short reports", AgentMemoryCore.validate(" prefer short reports "))
        assertEquals("", AgentMemoryCore.validate(" "))
        assertEquals(4000, AgentMemoryCore.validate("a".repeat(4000)).length)
        for (bad in listOf(null, 3, "a".repeat(4001), "a\u0000b")) {
            assertThrows(IllegalArgumentException::class.java) { AgentMemoryCore.validate(bad) }
        }
    }
    @Test fun refusesCloudEvenWhenFallbackWasSelected() {
        AgentMemoryCore.requireLocal(false, false)
        AgentMemoryCore.requireLocal(true, true)
        assertThrows(IllegalArgumentException::class.java) { AgentMemoryCore.requireLocal(true, false) }
    }
}
