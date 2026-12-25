package dev.homedroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModulesCoreTest {
    @Test fun optionalModulesArePreservedAndListed() {
        assertEquals(listOf("dock", "macropads", "desktop", "repeater", "solver"),
            ModulesCore.OPTIONAL.map { it.id })
        assertTrue(ModulesCore.isOptional("dock"))
        assertFalse(ModulesCore.isOptional("simplecapital"))
    }

    @Test fun existingInstallsKeepModulesFreshInstallsStartLean() {
        assertTrue(ModulesCore.installed("dock", null, hasPriorConfig = true))
        assertFalse(ModulesCore.installed("dock", null, hasPriorConfig = false))
        assertTrue(ModulesCore.installed("dock", true, hasPriorConfig = false))
        assertFalse(ModulesCore.installed("dock", false, hasPriorConfig = true))
    }
}
