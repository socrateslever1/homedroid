package dev.homedroid

import org.junit.Assert.*
import org.junit.Test

class StoreUpdateCoreTest {
    private val manifest = SignedWebUpdateCore.Manifest("a".repeat(40), "b".repeat(64), 1024, 2000)

    @Test fun phasesAreOrderedWithPtBrLabels() {
        // Main path is monotonic; ROLLBACK is a side path back from VERIFY_LIVE.
        val main = StoreUpdateCore.Phase.entries.filter { it != StoreUpdateCore.Phase.ROLLBACK }
            .map { it.fraction }
        assertEquals(main.sorted(), main)
        assertEquals("Baixando o pacote assinado", StoreUpdateCore.label(StoreUpdateCore.Phase.DOWNLOAD, true))
        assertEquals(StoreUpdateCore.Phase.SWITCH, StoreUpdateCore.phaseOfMarker("SD_PHASE=switch"))
        assertNull(StoreUpdateCore.phaseOfMarker("downloading..."))
        assertNull(StoreUpdateCore.phaseOfMarker("SD_PHASE=bogus"))
    }

    @Test fun deadlinesAreBounded() {
        assertEquals(180_000L, StoreUpdateCore.prepareDeadlineMs(1))
        assertTrue(StoreUpdateCore.prepareDeadlineMs(50L * 1024 * 1024) in 180_001L..900_000L)
        assertEquals(620_000L, StoreUpdateCore.prepareDeadlineMs(150L * 1024 * 1024))
        assertEquals(900_000L, StoreUpdateCore.prepareDeadlineMs(1024L * 1024 * 1024))
    }

    @Test fun staleCheckingAndErrorStatesRetryTheUpdate() {
        // Regression: a dead "checking"/error state used to loop on "Verificar"
        // forever, leaving uninstall/reinstall as the only way out.
        assertTrue(StoreUpdateCore.canAttemptUpdate(AppUpdatesCore.STATUS_OUTDATED, 0, 1000))
        assertTrue(StoreUpdateCore.canAttemptUpdate(AppUpdatesCore.STATUS_ERROR, 0, 1000))
        assertTrue(StoreUpdateCore.canAttemptUpdate(AppUpdatesCore.STATUS_UNKNOWN, 0, 1000))
        assertFalse(StoreUpdateCore.canAttemptUpdate(AppUpdatesCore.STATUS_CHECKING, 990, 1000))
        assertTrue(StoreUpdateCore.canAttemptUpdate(AppUpdatesCore.STATUS_CHECKING, 100, 1000))
        assertTrue(StoreUpdateCore.canAttemptUpdate(AppUpdatesCore.STATUS_CHECKING, 0, 1000))
        assertFalse(StoreUpdateCore.canAttemptUpdate(AppUpdatesCore.STATUS_CURRENT, 990, 1000))
    }

    @Test fun preparedPackageIsReusedOnlyOnExactSignedStamps() {
        assertEquals(StoreUpdateCore.Prepared.REUSE,
            StoreUpdateCore.preparedDecision(manifest.digest, manifest.commit, manifest.sequence, manifest))
        assertEquals(StoreUpdateCore.Prepared.DISCARD,
            StoreUpdateCore.preparedDecision("c".repeat(64), manifest.commit, manifest.sequence, manifest))
        assertEquals(StoreUpdateCore.Prepared.DISCARD,
            StoreUpdateCore.preparedDecision(manifest.digest, manifest.commit, manifest.sequence - 1, manifest))
        assertEquals(StoreUpdateCore.Prepared.DISCARD,
            StoreUpdateCore.preparedDecision(null, null, null, manifest))
    }

    @Test fun stoppedServiceAcceptsFilesRunningServiceRollsBack() {
        assertEquals(StoreUpdateCore.LiveDecision.ACCEPT, StoreUpdateCore.liveDecision(true, true))
        assertEquals(StoreUpdateCore.LiveDecision.ACCEPT_STOPPED, StoreUpdateCore.liveDecision(false, false))
        assertEquals(StoreUpdateCore.LiveDecision.ROLLBACK, StoreUpdateCore.liveDecision(true, false))
    }

    @Test fun failuresAreVisibleAndRetryable() {
        val msg = StoreUpdateCore.failureMessage(StoreUpdateCore.Failure.TIMEOUT, "CapitalFlow Cloud", true)
        assertTrue(msg.contains("demorou demais"))
        assertTrue(msg.contains("versão instalada foi mantida"))
        assertTrue(msg.contains("tentar de novo"))
        assertEquals("0:42", StoreUpdateCore.elapsed(1000, 43_000))
        assertEquals("12:05", StoreUpdateCore.elapsed(0, 725_000))
    }
}
