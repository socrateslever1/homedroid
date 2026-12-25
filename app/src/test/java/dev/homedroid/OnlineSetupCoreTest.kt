package dev.homedroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineSetupCoreTest {
    @Test fun serveModeRoundTrips() {
        for (mode in OnlineSetupCore.ServeMode.entries)
            assertEquals(mode, OnlineSetupCore.serveMode(OnlineSetupCore.serveValue(mode)))
        assertEquals(OnlineSetupCore.ServeMode.OFF, OnlineSetupCore.serveMode(null))
        assertEquals(OnlineSetupCore.ServeMode.OFF, OnlineSetupCore.serveMode("bogus"))
    }

    @Test fun stepsFollowTheGuidedFlow() {
        assertEquals(OnlineSetupCore.Step.ENABLE,
            OnlineSetupCore.step(false, null, OnlineSetupCore.ServeMode.OFF, null))
        assertEquals(OnlineSetupCore.Step.LOGIN,
            OnlineSetupCore.step(true, "NeedsLogin", OnlineSetupCore.ServeMode.TAILNET, null))
        assertEquals(OnlineSetupCore.Step.PUBLISH,
            OnlineSetupCore.step(true, "Running", OnlineSetupCore.ServeMode.OFF, null))
        assertEquals(OnlineSetupCore.Step.PUBLISH,
            OnlineSetupCore.step(true, "Running", OnlineSetupCore.ServeMode.TAILNET, "boom"))
        assertEquals(OnlineSetupCore.Step.READY,
            OnlineSetupCore.step(true, "Running", OnlineSetupCore.ServeMode.TAILNET, null))
    }

    @Test fun httpsFailureIsExplainedAsCertificates() {
        // The exact opaque failure seen on a real phone.
        assertEquals(OnlineSetupCore.Problem.HTTPS_CERTIFICATES, OnlineSetupCore.problem(
            "error enabling https feature: error 500 Internal Server Error: zero serverNoiseKey"))
        assertEquals(OnlineSetupCore.Problem.HTTPS_CERTIFICATES, OnlineSetupCore.problem(
            "Needs a tailnet setting: https://login.tailscale.com/f/https"))
        assertEquals(OnlineSetupCore.Problem.NONE, OnlineSetupCore.problem(null))
        assertEquals(OnlineSetupCore.Problem.NONE, OnlineSetupCore.problem("  "))
        assertEquals(OnlineSetupCore.Problem.AUTH_KEY, OnlineSetupCore.problem("invalid auth key"))
        assertEquals(OnlineSetupCore.Problem.NOT_RUNNING, OnlineSetupCore.problem("tailscaled isn't running"))
        assertEquals(OnlineSetupCore.Problem.GENERIC, OnlineSetupCore.problem("something else"))
    }

    @Test fun addressesOnlyFromReportedValues() {
        assertEquals(
            listOf("https://serverdroid.tail349084.ts.net", "serverdroid.tail349084.ts.net", "100.91.185.45"),
            OnlineSetupCore.addresses("serverdroid.tail349084.ts.net.", listOf("100.91.185.45", "fd7a::1"),
                OnlineSetupCore.ServeMode.TAILNET, running = true))
        // Not publishing: no HTTPS address is promised.
        assertEquals(listOf("serverdroid.tail349084.ts.net", "100.91.185.45"),
            OnlineSetupCore.addresses("serverdroid.tail349084.ts.net", listOf("100.91.185.45"),
                OnlineSetupCore.ServeMode.OFF, running = true))
        assertTrue(OnlineSetupCore.addresses("x.ts.net", listOf("100.1.2.3"),
            OnlineSetupCore.ServeMode.TAILNET, running = false).isEmpty())
        assertTrue(OnlineSetupCore.addresses("not-a-tailnet.example", emptyList(),
            OnlineSetupCore.ServeMode.TAILNET, running = true).isEmpty())
    }

    @Test fun searchIsAccentInsensitiveAndMultiWord() {
        assertTrue(OnlineSetupCore.search("tunel").any { it.id == "tunnel" })
        assertTrue(OnlineSetupCore.search("TÚNEL").any { it.id == "tunnel" })
        assertTrue(OnlineSetupCore.search("publicar painel").any { it.id == "online" })
        assertTrue(OnlineSetupCore.search("chave tailscale").any { it.id == "tailscale" })
        assertTrue(OnlineSetupCore.search("").isEmpty())
        assertTrue(OnlineSetupCore.search("xyzzy").isEmpty())
        // Every catalog id is unique, so the UI mapping stays one-to-one.
        assertEquals(OnlineSetupCore.CATALOG.size, OnlineSetupCore.CATALOG.map { it.id }.distinct().size)
    }

    @Test fun funnelNeedsConfirmationOnlyWhenNewlyChosen() {
        val m = OnlineSetupCore.ServeMode.entries
        for (stored in m) assertEquals(stored != OnlineSetupCore.ServeMode.FUNNEL,
            OnlineSetupCore.needsFunnelConfirm(OnlineSetupCore.ServeMode.FUNNEL, stored))
        assertFalse(OnlineSetupCore.needsFunnelConfirm(OnlineSetupCore.ServeMode.TAILNET, OnlineSetupCore.ServeMode.FUNNEL))
        assertTrue(OnlineSetupCore.needsLogin("NeedsLogin"))
        assertFalse(OnlineSetupCore.needsLogin("Running"))
    }
}
