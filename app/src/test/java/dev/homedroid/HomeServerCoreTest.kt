package dev.homedroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeServerCoreTest {
    @Test fun enableTurnsEverythingOn() {
        val on = HomeServerCore.enable(HomeServerCore.Switches(false, false, false))
        assertEquals(HomeServerCore.Switches(true, true, true), on)
    }

    @Test fun disableRestoresOnlyWhatModeChanged() {
        // Autostart was already on before the mode: it stays on afterwards.
        val prior = HomeServerCore.Switches(autostart = true, healthAlerts = false, healthRecovery = false)
        val restored = HomeServerCore.disable(HomeServerCore.enable(prior), prior)
        assertEquals(prior, restored)
        // No recorded prior: disabling changes nothing.
        val current = HomeServerCore.Switches(true, true, true)
        assertEquals(current, HomeServerCore.disable(current, null))
    }

    @Test fun checklistAndReadyNeedBatteryToo() {
        val on = HomeServerCore.Switches(true, true, true)
        assertTrue(HomeServerCore.ready(true, batteryUnrestricted = true, on))
        assertFalse(HomeServerCore.ready(true, batteryUnrestricted = false, on))
        assertFalse(HomeServerCore.ready(false, batteryUnrestricted = true, on))
        val steps = HomeServerCore.checklist(true, batteryUnrestricted = false, on)
        assertEquals(HomeServerCore.Step.BATTERY, steps.first().first)
        assertFalse(steps.first().second)
        assertTrue(steps.drop(1).all { it.second })
    }

    @Test fun downAlertHasGraceAndCooldown() {
        val down = setOf("n8n")
        // Startup grace: services are still coming up.
        assertFalse(HomeServerCore.shouldAlertDown(down, 60_000, 60_000, null, emptySet()))
        // First real failure alerts.
        assertTrue(HomeServerCore.shouldAlertDown(down, 300_000, 300_000, null, emptySet()))
        // Same set inside the cooldown: silent.
        assertFalse(HomeServerCore.shouldAlertDown(down, 400_000, 400_000, 300_000, down))
        // Same set after the cooldown: still silent, nothing changed.
        assertFalse(HomeServerCore.shouldAlertDown(down, 1_000_000, 1_000_000, 300_000, down))
        // A different set after the cooldown alerts again.
        assertTrue(HomeServerCore.shouldAlertDown(setOf("n8n", "jellyfin"), 1_000_000, 1_000_000, 300_000, down))
        // Recovery never alerts.
        assertFalse(HomeServerCore.shouldAlertDown(emptySet(), 1_000_000, 1_000_000, 300_000, down))
        // Recovery clears the memory, so the same service falling again alerts again.
        val cleared = HomeServerCore.downMemory(emptySet(), 300_000, down)
        assertEquals(null, cleared.first); assertTrue(cleared.second.isEmpty())
        assertTrue(HomeServerCore.shouldAlertDown(down, 2_000_000, 2_000_000, cleared.first, cleared.second))
        assertEquals(300_000L to down, HomeServerCore.downMemory(down, 300_000, down))
    }
}
