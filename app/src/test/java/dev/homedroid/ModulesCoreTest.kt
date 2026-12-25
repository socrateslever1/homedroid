package dev.homedroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModulesCoreTest {
    @Test fun optionalModulesArePreservedAndListed() {
        assertEquals(
            listOf("dock", "macropads", "desktop", "repeater", "solver", "ai", "cluster",
                "ddns", "domains", "deploys", "documents", "databases", "firewall",
                "diagnostics", "backup", "terminal", "wol", "network", "mcp", "mail",
                "camera", "applock"),
            ModulesCore.OPTIONAL.map { it.id })
        assertEquals(ModulesCore.OPTIONAL.size, ModulesCore.OPTIONAL.map { it.id }.distinct().size)
        assertTrue(ModulesCore.isOptional("dock"))
        assertTrue(ModulesCore.isOptional("ai"))
        assertFalse(ModulesCore.isOptional("simplecapital"))
        assertFalse(ModulesCore.isOptional("tailscale"))
    }

    @Test fun existingInstallsKeepModulesFreshInstallsStartLean() {
        assertTrue(ModulesCore.installed("dock", null, hasPriorConfig = true))
        assertFalse(ModulesCore.installed("dock", null, hasPriorConfig = false))
        assertTrue(ModulesCore.installed("ai", true, hasPriorConfig = false))
        assertFalse(ModulesCore.installed("ai", false, hasPriorConfig = true))
    }

    @Test fun freshInstallBookkeepingIsNotPriorConfig() {
        assertFalse(ModulesCore.hasPriorConfig(emptySet()))
        assertFalse(ModulesCore.hasPriorConfig(setOf("onboarding_done", "module_ai",
            "dashboard_password", "dashboard_auth_v2", "mcp_token")))
        assertTrue(ModulesCore.hasPriorConfig(setOf("language")))
        assertTrue(ModulesCore.hasPriorConfig(setOf("module_ai", "tailscale")))
    }

    @Test fun stateNamesCoverTheModulesSection() {
        assertEquals("not-installed", ModulesCore.state(installed = false, running = false))
        assertEquals("not-installed", ModulesCore.state(installed = false, running = true))
        assertEquals("installed", ModulesCore.state(installed = true, running = false))
        assertEquals("running", ModulesCore.state(installed = true, running = true))
    }

    @Test fun tabsAndApiRoutesMapToTheirModule() {
        assertEquals("ai", ModulesCore.moduleForTab("ai"))
        assertEquals("camera", ModulesCore.moduleForTab("cameras"))
        assertEquals("domains", ModulesCore.moduleForTab("request-logs"))
        assertEquals("terminal", ModulesCore.moduleForTab("ssh"))
        assertNull(ModulesCore.moduleForTab("overview"))
        assertNull(ModulesCore.moduleForTab("modules"))
        assertNull(ModulesCore.moduleForTab("files"))
        assertNull(ModulesCore.moduleForTab("settings"))

        assertEquals("deploys", ModulesCore.moduleForApi(listOf("hooks", "x")))
        assertEquals("documents", ModulesCore.moduleForApi(listOf("docs")))
        assertEquals("databases", ModulesCore.moduleForApi(listOf("db", "app")))
        assertEquals("terminal", ModulesCore.moduleForApi(listOf("terminal")))
        assertEquals("cluster", ModulesCore.moduleForApi(listOf("nodes", "a", "status")))
        assertNull(ModulesCore.moduleForApi(listOf("modules")))
        assertNull(ModulesCore.moduleForApi(listOf("overview")))
        assertNull(ModulesCore.moduleForApi(listOf("tailscale")))
        assertNull(ModulesCore.moduleForApi(listOf("files")))
        assertNull(ModulesCore.moduleForApi(emptyList()))
    }
}
