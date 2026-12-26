package dev.homedroid

/**
 * Pure policy for store updates that must never look stuck: named phases with
 * a real fraction, total deadlines, stale-check recovery and the decision to
 * reuse a prepared package, accept files while stopped, or roll back.
 * No Android imports; covered by StoreUpdateCoreTest.
 */
object StoreUpdateCore {
    enum class Phase(val fraction: Float, val pt: String, val en: String) {
        CHECK(0.05f, "Verificando a versão assinada", "Checking the signed version"),
        DOWNLOAD(0.20f, "Baixando o pacote assinado", "Downloading the signed package"),
        VERIFY(0.60f, "Conferindo assinatura e integridade", "Verifying signature and integrity"),
        PREPARE(0.70f, "Preparando a nova versão ao lado da atual", "Preparing the new version beside the current one"),
        STOP(0.78f, "Parando o serviço com segurança", "Stopping the service safely"),
        SWITCH(0.86f, "Trocando para a nova versão", "Switching to the new version"),
        RESTART(0.92f, "Religando o serviço", "Restarting the service"),
        VERIFY_LIVE(0.97f, "Confirmando que a nova versão responde", "Confirming the new version responds"),
        ROLLBACK(0.90f, "Voltando para a versão anterior", "Returning to the previous version"),
        DONE(1.00f, "Atualização concluída", "Update complete"),
    }

    fun label(phase: Phase, pt: Boolean) = if (pt) phase.pt else phase.en

    /** Script phase markers (`SD_PHASE=<name>`) map to a phase; unknown markers are ignored. */
    fun phaseOfMarker(line: String): Phase? =
        line.trim().removePrefix("SD_PHASE=").takeIf { line.trim().startsWith("SD_PHASE=") }
            ?.let { name -> Phase.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }

    // Total deadlines: a trickling connection or a hung guest process must end
    // in a visible, retryable error instead of an eternal "Atualizando".
    const val FETCH_DEADLINE_MS = 45_000L
    const val LIVE_VERIFY_DEADLINE_MS = 45_000L
    const val SWITCH_DEADLINE_MS = 60_000L
    const val STALE_CHECK_SECONDS = 90L

    /** Prepare (download + extract + validate) budget, scaled by package size, hard-capped. */
    fun prepareDeadlineMs(sizeBytes: Long): Long {
        val mib = (sizeBytes.coerceAtLeast(0) + (1024L * 1024L) - 1) / (1024L * 1024L)
        // ~20 s base + 4 s/MiB (a slow 250 KiB/s link), between 3 and 15 minutes.
        return (20_000L + mib * 4_000L).coerceIn(180_000L, 900_000L)
    }

    /** A "checking" status older than this is dead state, not work in progress. */
    fun isStaleCheck(status: String, checkedAtSeconds: Long, nowSeconds: Long): Boolean =
        status == AppUpdatesCore.STATUS_CHECKING &&
            (checkedAtSeconds <= 0 || nowSeconds - checkedAtSeconds > STALE_CHECK_SECONDS)

    /**
     * Whether tapping Update may start a real update attempt. Error/unknown and
     * stale-checking states must retry the update itself; only a fresh check or
     * a verified current version may short-circuit to "check again".
     */
    fun canAttemptUpdate(status: String, checkedAtSeconds: Long, nowSeconds: Long): Boolean = when (status) {
        AppUpdatesCore.STATUS_OUTDATED, AppUpdatesCore.STATUS_ERROR, AppUpdatesCore.STATUS_UNKNOWN -> true
        AppUpdatesCore.STATUS_CHECKING -> isStaleCheck(status, checkedAtSeconds, nowSeconds)
        else -> false
    }

    enum class Prepared { REUSE, DISCARD }

    /** A staged package is reused (retomada) only when every signed stamp matches. */
    fun preparedDecision(
        stagedDigest: String?, stagedCommit: String?, stagedSequence: Long?,
        manifest: SignedWebUpdateCore.Manifest,
    ): Prepared =
        if (stagedDigest == manifest.digest && stagedCommit == manifest.commit &&
            stagedSequence == manifest.sequence
        ) Prepared.REUSE else Prepared.DISCARD

    enum class LiveDecision { ACCEPT, ACCEPT_STOPPED, ROLLBACK }

    /**
     * After the atomic switch: a service that was running must serve the new
     * files or the previous package is restored; a service that was stopped or
     * disabled accepts the verified files and serves them when next started —
     * updating never requires uninstalling or starting it first.
     */
    fun liveDecision(wasRunning: Boolean, servesNewPackage: Boolean): LiveDecision = when {
        servesNewPackage -> LiveDecision.ACCEPT
        wasRunning -> LiveDecision.ROLLBACK
        else -> LiveDecision.ACCEPT_STOPPED
    }

    enum class Failure { TIMEOUT, NETWORK, VERIFY, SWITCH, LIVE, SPACE, REJECTED, OTHER }

    /** Visible, retryable failure copy; always says the installed version was kept. */
    fun failureMessage(failure: Failure, appName: String, pt: Boolean): String {
        val kept = if (pt) "A versão instalada foi mantida; toque em Atualizar para tentar de novo."
        else "The installed version was kept; tap Update to try again."
        val what = when (failure) {
            Failure.TIMEOUT -> if (pt) "A atualização de $appName demorou demais e foi interrompida."
            else "Updating $appName took too long and was stopped."
            Failure.NETWORK -> if (pt) "Não foi possível baixar a atualização de $appName (rede)."
            else "Could not download the $appName update (network)."
            Failure.VERIFY -> if (pt) "O pacote de $appName não passou na conferência de assinatura/integridade."
            else "The $appName package failed signature/integrity verification."
            Failure.SWITCH -> if (pt) "Não foi possível trocar $appName para a nova versão."
            else "Could not switch $appName to the new version."
            Failure.LIVE -> if (pt) "A nova versão de $appName não respondeu após religar o serviço."
            else "The new $appName version did not respond after restarting the service."
            Failure.SPACE -> if (pt) "Espaço insuficiente para atualizar $appName com segurança."
            else "Not enough space to update $appName safely."
            Failure.REJECTED -> if (pt) "O canal assinado ofereceu uma versão antiga de $appName; a troca foi recusada."
            else "The signed channel offered an older $appName package; the switch was refused."
            Failure.OTHER -> if (pt) "A atualização de $appName não terminou."
            else "Updating $appName did not finish."
        }
        return "$what $kept"
    }

    /** Elapsed clock for the progress banner, e.g. "0:42" / "12:05". */
    fun elapsed(startedAtMs: Long, nowMs: Long): String {
        val seconds = ((nowMs - startedAtMs).coerceAtLeast(0)) / 1000
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }
}
