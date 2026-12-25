package dev.homedroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingCoreTest {
    private fun decide(signals: OnboardingCore.Signals) = OnboardingCore.decide(signals)

    @Test fun freshInstallSeesTheAssistant() {
        assertEquals(OnboardingCore.Decision.SHOW, decide(OnboardingCore.Signals()))
    }

    @Test fun finishedOrSkippedNeverShowsAgain() {
        assertEquals(OnboardingCore.Decision.SKIP_DONE,
            decide(OnboardingCore.Signals(done = true)))
        // Done wins even over a stale resume step.
        assertEquals(OnboardingCore.Decision.SKIP_DONE,
            decide(OnboardingCore.Signals(done = true, savedStep = "online")))
    }

    @Test fun existingUsersNeverSeeTheAssistant() {
        // Updated over an earlier install.
        assertEquals(OnboardingCore.Decision.SKIP_EXISTING,
            decide(OnboardingCore.Signals(updatedOverInstall = true)))
        // Saved settings from before the assistant existed.
        assertEquals(OnboardingCore.Decision.SKIP_EXISTING,
            decide(OnboardingCore.Signals(hasPriorConfig = true)))
        // Services already installed.
        assertEquals(OnboardingCore.Decision.SKIP_EXISTING,
            decide(OnboardingCore.Signals(hasInstalledApps = true)))
        // Alpine already set up.
        assertEquals(OnboardingCore.Decision.SKIP_EXISTING,
            decide(OnboardingCore.Signals(hasAlpine = true)))
    }

    @Test fun startedAssistantResumesDespiteItsOwnSettings() {
        // Earlier steps already wrote the server name / Tailscale choices, so
        // prior-config signals are expected on resume and must not cancel it.
        assertEquals(OnboardingCore.Decision.RESUME,
            decide(OnboardingCore.Signals(savedStep = "services", hasPriorConfig = true)))
        assertEquals(OnboardingCore.Decision.RESUME,
            decide(OnboardingCore.Signals(savedStep = "welcome")))
    }

    @Test fun stepsWalkForwardBackAndClamp() {
        assertEquals(OnboardingCore.Step.NAME, OnboardingCore.next(OnboardingCore.Step.WELCOME))
        assertEquals(OnboardingCore.Step.DONE, OnboardingCore.next(OnboardingCore.Step.DONE))
        assertEquals(OnboardingCore.Step.WELCOME, OnboardingCore.previous(OnboardingCore.Step.WELCOME))
        assertEquals(OnboardingCore.Step.PERMISSIONS, OnboardingCore.previous(OnboardingCore.Step.DONE))
        assertEquals(1, OnboardingCore.position(OnboardingCore.Step.WELCOME))
        assertEquals(OnboardingCore.STEPS.size, OnboardingCore.position(OnboardingCore.Step.DONE))
    }

    @Test fun resumeValueRoundTripsAndUnknownRestarts() {
        for (step in OnboardingCore.STEPS)
            assertEquals(step, OnboardingCore.restore(OnboardingCore.store(step)))
        assertEquals(OnboardingCore.Step.WELCOME, OnboardingCore.restore(null))
        assertEquals(OnboardingCore.Step.WELCOME, OnboardingCore.restore(""))
        assertEquals(OnboardingCore.Step.WELCOME, OnboardingCore.restore("bogus"))
        assertEquals(OnboardingCore.Step.ONLINE, OnboardingCore.restore(" Online "))
    }

    private val catalog = listOf(
        OnboardingCore.Candidate("immich", "≈ 1.6 GB"),
        OnboardingCore.Candidate("n8n", "≈ 650 MB"),
        OnboardingCore.Candidate("aria2", "≈ 5 MB"),
        OnboardingCore.Candidate("simplecapital", "≈ 30 MB"),
        OnboardingCore.Candidate("capitalflow-cloud", "≈ 200 MB"),
        OnboardingCore.Candidate("jellyfin", "≈ 420 MB"),
        OnboardingCore.Candidate("mystery", ""),
    )

    @Test fun suggestionsComeFirstThenLightestFirst() {
        assertEquals(
            listOf("capitalflow-cloud", "simplecapital", "n8n", "aria2", "jellyfin", "immich", "mystery"),
            OnboardingCore.ordered(catalog).map { it.id })
    }

    @Test fun onlySuggestionsStartChecked() {
        assertEquals(setOf("capitalflow-cloud", "simplecapital", "n8n"),
            OnboardingCore.preselected(catalog))
    }

    @Test fun installedOrIncompatibleSuggestionsAreNotPrechecked() {
        val changed = catalog.map {
            when (it.id) {
                "n8n" -> it.copy(installed = true)
                "simplecapital" -> it.copy(compatible = false)
                else -> it
            }
        }
        assertEquals(setOf("capitalflow-cloud"), OnboardingCore.preselected(changed))
    }

    @Test fun heavyMeansFourHundredMiBOrMore() {
        assertTrue(OnboardingCore.isHeavy("≈ 420 MB"))
        assertTrue(OnboardingCore.isHeavy("≈ 1.6 GB"))
        assertFalse(OnboardingCore.isHeavy("≈ 200 MB"))
        assertFalse(OnboardingCore.isHeavy(""))
    }

    @Test fun toInstallSkipsInstalledAndIncompatible() {
        val changed = catalog.map {
            when (it.id) {
                "n8n" -> it.copy(installed = true)
                "immich" -> it.copy(compatible = false)
                else -> it
            }
        }
        assertEquals(listOf("capitalflow-cloud", "aria2"),
            OnboardingCore.toInstall(setOf("aria2", "n8n", "immich", "capitalflow-cloud"), changed))
        assertEquals(emptyList<String>(), OnboardingCore.toInstall(emptySet(), catalog))
    }

    @Test fun totalSizeAddsEstimatesAndIgnoresUnknown() {
        assertEquals(880L, OnboardingCore.totalMiB(
            setOf("capitalflow-cloud", "simplecapital", "n8n", "mystery"), catalog))
        assertEquals(0L, OnboardingCore.totalMiB(emptySet(), catalog))
    }

    @Test fun redoReflectsRealPublishState() {
        val off = OnlineSetupCore.ServeMode.OFF
        val tailnet = OnlineSetupCore.ServeMode.TAILNET
        val funnel = OnlineSetupCore.ServeMode.FUNNEL
        // Already connected: the choice starts at the real state, so Continue
        // alone never publishes (OFF) nor unpublishes Funnel.
        assertEquals(off, OnboardingCore.initialPublishMode(true, off))
        assertEquals(tailnet, OnboardingCore.initialPublishMode(true, tailnet))
        assertEquals(funnel, OnboardingCore.initialPublishMode(true, funnel))
        // Not connected yet: tailnet-only is the suggested default, but a
        // stored Funnel choice is respected, not silently downgraded.
        assertEquals(tailnet, OnboardingCore.initialPublishMode(false, off))
        assertEquals(tailnet, OnboardingCore.initialPublishMode(false, tailnet))
        assertEquals(funnel, OnboardingCore.initialPublishMode(false, funnel))
        // Continue only applies an explicit change on a connected phone.
        assertFalse(OnboardingCore.publishChanged(true, off, off))
        assertFalse(OnboardingCore.publishChanged(true, funnel, funnel))
        assertTrue(OnboardingCore.publishChanged(true, tailnet, off))
        assertTrue(OnboardingCore.publishChanged(true, off, funnel))
        assertFalse(OnboardingCore.publishChanged(false, tailnet, off))
        // Tri-state on redo and whenever Funnel is the current choice.
        assertTrue(OnboardingCore.showTriState(redo = true, off))
        assertTrue(OnboardingCore.showTriState(redo = false, funnel))
        assertFalse(OnboardingCore.showTriState(redo = false, tailnet))
    }

    @Test fun summaryClaimsOnlyTheRealOnlineState() {
        assertEquals(OnboardingCore.OnlineSummary.OFF,
            OnboardingCore.onlineSummary(false, OnlineSetupCore.ServeMode.FUNNEL))
        assertEquals(OnboardingCore.OnlineSummary.UNPUBLISHED,
            OnboardingCore.onlineSummary(true, OnlineSetupCore.ServeMode.OFF))
        assertEquals(OnboardingCore.OnlineSummary.TAILNET,
            OnboardingCore.onlineSummary(true, OnlineSetupCore.ServeMode.TAILNET))
        assertEquals(OnboardingCore.OnlineSummary.FUNNEL,
            OnboardingCore.onlineSummary(true, OnlineSetupCore.ServeMode.FUNNEL))
    }

    @Test fun selectionAsAWholeCanExceedFreeSpace() {
        // Each fits alone in 1 GB free; together (880 MB + reserve) they do not.
        val picked = setOf("capitalflow-cloud", "simplecapital", "n8n")
        assertTrue(OnboardingCore.exceedsFreeSpace(picked, catalog, freeMiB = 1024))
        assertFalse(OnboardingCore.exceedsFreeSpace(picked, catalog, freeMiB = 2048))
        assertFalse(OnboardingCore.exceedsFreeSpace(emptySet(), catalog, freeMiB = 0))
        // Already installed picks cost nothing.
        val installed = catalog.map { if (it.id in picked) it.copy(installed = true) else it }
        assertEquals(0L, OnboardingCore.installMiB(picked, installed))
        assertFalse(OnboardingCore.exceedsFreeSpace(picked, installed, freeMiB = 0))
    }

    @Test fun mainAsksNotificationsOnceOnlyWhenAssistantNeverExplained() {
        // Skipped before the permissions step: Main still asks, once.
        assertTrue(OnboardingCore.shouldAskNotificationsInMain(
            granted = false, permissionsSeen = false, askedInMain = false))
        assertFalse(OnboardingCore.shouldAskNotificationsInMain(
            granted = false, permissionsSeen = false, askedInMain = true))
        // Permissions step seen (granted or not): no second ask from Main.
        assertFalse(OnboardingCore.shouldAskNotificationsInMain(
            granted = false, permissionsSeen = true, askedInMain = false))
        assertFalse(OnboardingCore.shouldAskNotificationsInMain(
            granted = true, permissionsSeen = false, askedInMain = false))
    }

    @Test fun serverNameIsNormalizedOrRejected() {
        assertEquals("serverdroid", OnboardingCore.normalizeName("  ServerDroid "))
        assertEquals("casa-1", OnboardingCore.normalizeName("casa-1"))
        assertNull(OnboardingCore.normalizeName(""))
        assertNull(OnboardingCore.normalizeName("com espaço"))
        assertNull(OnboardingCore.normalizeName("-comeca-mal"))
        assertNull(OnboardingCore.normalizeName("a".repeat(64)))
    }

    @Test fun summaryNeverClaimsSuccessWhileLoginIsMissing() {
        assertEquals(OnboardingCore.OnlineSummary.NEEDS_LOGIN,
            OnboardingCore.onlineSummary(true, OnlineSetupCore.ServeMode.TAILNET, "NeedsLogin"))
        assertEquals(OnboardingCore.OnlineSummary.TAILNET,
            OnboardingCore.onlineSummary(true, OnlineSetupCore.ServeMode.TAILNET, "Running"))
        assertEquals(OnboardingCore.OnlineSummary.OFF,
            OnboardingCore.onlineSummary(false, OnlineSetupCore.ServeMode.TAILNET, "NeedsLogin"))
    }

    @Test fun continueWaitsForTailscaleAfterConnecting() {
        assertTrue(OnboardingCore.onlineSettled(false, null))
        assertFalse(OnboardingCore.onlineSettled(true, null))
        assertFalse(OnboardingCore.onlineSettled(true, "Starting"))
        assertTrue(OnboardingCore.onlineSettled(true, "Running"))
        assertTrue(OnboardingCore.onlineSettled(true, "NeedsLogin"))
    }
}
