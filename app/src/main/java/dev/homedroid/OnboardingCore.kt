package dev.homedroid

/**
 * Pure logic for the first-run setup assistant: whether it may appear at all,
 * step order/resume, and which store services start pre-checked.
 * No Android imports, so JVM tests cover it (see OnboardingCoreTest).
 */
object OnboardingCore {

    /** The assistant's screens, in the order the user walks through them. */
    enum class Step { WELCOME, NAME, ONLINE, SERVICES, PERMISSIONS, DONE }

    val STEPS: List<Step> = Step.entries

    /** The stored resume value for [step] (stable across versions; never rename). */
    fun store(step: Step): String = step.name.lowercase()

    /** The step a stored resume value means; unknown values restart at the welcome screen. */
    fun restore(saved: String?): Step =
        Step.entries.firstOrNull { store(it) == saved?.trim()?.lowercase() } ?: Step.WELCOME

    fun next(step: Step): Step = STEPS[(STEPS.indexOf(step) + 1).coerceAtMost(STEPS.lastIndex)]

    fun previous(step: Step): Step = STEPS[(STEPS.indexOf(step) - 1).coerceAtLeast(0)]

    /** 1-based position for the "step X of Y" label. */
    fun position(step: Step): Int = STEPS.indexOf(step) + 1

    /**
     * What the phone looked like before the assistant ever ran. Every signal is
     * read without writing anything, so checking never creates the very
     * configuration it is looking for.
     */
    data class Signals(
        /** The assistant was finished or skipped for good. */
        val done: Boolean = false,
        /** A resume step was saved: the assistant was started and left midway. */
        val savedStep: String? = null,
        /** The APK was installed over an earlier install (firstInstallTime != lastUpdateTime). */
        val updatedOverInstall: Boolean = false,
        /** Saved settings exist beyond the assistant's own keys. */
        val hasPriorConfig: Boolean = false,
        /** At least one store service is already installed. */
        val hasInstalledApps: Boolean = false,
        /** Alpine (the services' Linux) is already set up. */
        val hasAlpine: Boolean = false,
    )

    enum class Decision { SHOW, RESUME, SKIP_DONE, SKIP_EXISTING }

    /**
     * Only a genuinely fresh install sees the assistant. Anyone who already
     * uses ServerDroid — updated over an old install, saved settings, services
     * installed — never does; when in doubt, do not show it. The one exception
     * is an assistant the user themselves started and left midway: it resumes
     * even though its own earlier steps already wrote settings.
     */
    fun decide(signals: Signals): Decision = when {
        signals.done -> Decision.SKIP_DONE
        !signals.savedStep.isNullOrBlank() -> Decision.RESUME
        signals.updatedOverInstall || signals.hasPriorConfig ||
            signals.hasInstalledApps || signals.hasAlpine -> Decision.SKIP_EXISTING
        else -> Decision.SHOW
    }

    // ---- Services step --------------------------------------------------------------------

    /**
     * Declarative starter suggestions, in display order: the maintainer's own
     * three (finances + automation). This is data, not logic — the selection
     * rules below treat every catalog entry the same way.
     */
    val SUGGESTED: List<String> = listOf("capitalflow-cloud", "simplecapital", "n8n")

    /** At or above this estimated size a service carries a "heavy" warning. */
    const val HEAVY_MIB = 400L

    fun isSuggested(id: String): Boolean = id in SUGGESTED

    fun isHeavy(size: String): Boolean = (StoreCore.estimatedMiB(size) ?: 0L) >= HEAVY_MIB

    /** One catalog row as the services step needs it. */
    data class Candidate(
        val id: String,
        val size: String,
        val installed: Boolean = false,
        /** False when the phone cannot run it (CPU/space); shown, never pre-checked. */
        val compatible: Boolean = true,
    )

    /**
     * Display order: suggestions first (in [SUGGESTED] order), then everything
     * else lightest first, so the cheap choices are the easy ones to reach.
     * Unknown sizes sort last, ties keep catalog order.
     */
    fun ordered(candidates: List<Candidate>): List<Candidate> {
        val suggested = SUGGESTED.mapNotNull { id -> candidates.firstOrNull { it.id == id } }
        val rest = candidates.filter { !isSuggested(it.id) }
            .sortedBy { StoreCore.estimatedMiB(it.size) ?: Long.MAX_VALUE }
        return suggested + rest
    }

    /**
     * What starts checked: suggestions that are not installed yet and can run
     * here. Heavy non-suggestions are never pre-checked; an already installed
     * service is shown as installed, not as a new choice.
     */
    fun preselected(candidates: List<Candidate>): Set<String> =
        candidates.filter { isSuggested(it.id) && !it.installed && it.compatible }
            .map { it.id }.toSet()

    /** Selected ids that still need installing (installed ones are left alone). */
    fun toInstall(selected: Set<String>, candidates: List<Candidate>): List<String> =
        ordered(candidates).filter { it.id in selected && !it.installed && it.compatible }
            .map { it.id }

    /** Total estimated download/install size of [selected], for the summary line. */
    fun totalMiB(selected: Set<String>, candidates: List<Candidate>): Long =
        candidates.filter { it.id in selected }.sumOf { StoreCore.estimatedMiB(it.size) ?: 0L }

    /** Estimated size of what would actually install (already installed services cost nothing). */
    fun installMiB(selected: Set<String>, candidates: List<Candidate>): Long =
        totalMiB(toInstall(selected, candidates).toSet(), candidates)

    /**
     * Each candidate is checked against free space on its own; the selection
     * as a whole can still not fit. True when installing everything selected
     * would leave less than the store's reserve.
     */
    fun exceedsFreeSpace(selected: Set<String>, candidates: List<Candidate>, freeMiB: Long): Boolean {
        val needed = installMiB(selected, candidates)
        return needed > 0 && needed + StoreCore.RESERVE_MIB > freeMiB
    }

    // ---- Put it online ----------------------------------------------------------------------

    /**
     * The publish choice the online step starts with. Someone who already
     * connected sees their real state — redoing the assistant and pressing
     * Continue must never publish a dashboard they had left unpublished, nor
     * silently turn Funnel off. Only a phone that has not connected yet gets
     * the recommended tailnet-only default (a stored Funnel choice is still
     * respected rather than downgraded behind the user's back).
     */
    fun initialPublishMode(
        tailscaleEnabled: Boolean,
        stored: OnlineSetupCore.ServeMode,
    ): OnlineSetupCore.ServeMode = when {
        tailscaleEnabled -> stored
        stored == OnlineSetupCore.ServeMode.FUNNEL -> OnlineSetupCore.ServeMode.FUNNEL
        else -> OnlineSetupCore.ServeMode.TAILNET
    }

    /** Whether Continue has a publish change to apply (never for a not-yet-connected phone). */
    fun publishChanged(
        tailscaleEnabled: Boolean,
        chosen: OnlineSetupCore.ServeMode,
        stored: OnlineSetupCore.ServeMode,
    ): Boolean = tailscaleEnabled && chosen != stored

    /**
     * Whether Continue may leave the online step. After a connect it waits for
     * tailscaled to answer with something the user can act on, so the login
     * link or the failure is seen before the step disappears.
     */
    fun onlineSettled(connecting: Boolean, state: String?): Boolean =
        !connecting || state == "Running" || OnlineSetupCore.needsLogin(state)

    /** The tri-state OFF/TAILNET/FUNNEL choice shows on a redo, and whenever Funnel is in play. */
    fun showTriState(redo: Boolean, chosen: OnlineSetupCore.ServeMode): Boolean =
        redo || chosen == OnlineSetupCore.ServeMode.FUNNEL

    /** What the summary may claim about online access, from the real stored state. */
    enum class OnlineSummary { OFF, NEEDS_LOGIN, UNPUBLISHED, TAILNET, FUNNEL }

    /**
     * [liveState] is tailscaled's real BackendState when known (null while unknown):
     * a stored "on" never claims success while the account still needs to sign in.
     */
    fun onlineSummary(
        tailscaleEnabled: Boolean,
        stored: OnlineSetupCore.ServeMode,
        liveState: String? = null,
    ): OnlineSummary =
        if (!tailscaleEnabled) OnlineSummary.OFF
        else if (OnlineSetupCore.needsLogin(liveState)) OnlineSummary.NEEDS_LOGIN
        else when (stored) {
            OnlineSetupCore.ServeMode.OFF -> OnlineSummary.UNPUBLISHED
            OnlineSetupCore.ServeMode.TAILNET -> OnlineSummary.TAILNET
            OnlineSetupCore.ServeMode.FUNNEL -> OnlineSummary.FUNNEL
        }

    // ---- Notifications ----------------------------------------------------------------------

    /**
     * The main screen asks for notifications once, and only when the assistant
     * never explained them: skipping before the permissions step must not
     * silently lose the request, and reaching that step (grant or not) means
     * the user already decided with the explanation in front of them.
     */
    fun shouldAskNotificationsInMain(
        granted: Boolean,
        permissionsSeen: Boolean,
        askedInMain: Boolean,
    ): Boolean = !granted && !permissionsSeen && !askedInMain

    // ---- Server name ----------------------------------------------------------------------

    const val DEFAULT_NAME = "serverdroid"

    /**
     * The name as it will be saved: trimmed and lowercased, or null when it is
     * not a valid device name (same rule the Tailscale setup already uses).
     */
    fun normalizeName(raw: String): String? =
        raw.trim().lowercase().takeIf { PhoneSettings.validHostname(it) }
}
