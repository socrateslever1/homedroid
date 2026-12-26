package dev.homedroid

/**
 * Pure logic for the one-tap "home server" mode: what it turns on, how
 * turning it off restores exactly what it changed (never settings the user
 * already had), the readiness checklist and the down-service alert policy.
 * No Android imports, so JVM tests cover it.
 *
 * The mode never enables any public exposure: it only keeps the phone
 * awake and reachable at home (autostart on boot, health alerts, recovery
 * of unresponsive services; the foreground service already holds the
 * wakelock and Wi-Fi lock while the server runs).
 */
object HomeServerCore {
    /** The switches the mode owns, in checklist order. */
    enum class Step { BATTERY, AUTOSTART, ALERTS, RECOVERY }

    data class Switches(
        val autostart: Boolean,
        val healthAlerts: Boolean,
        val healthRecovery: Boolean,
    )

    /** What enabling the mode sets: everything on, whatever it was before. */
    fun enable(current: Switches): Switches =
        Switches(autostart = true, healthAlerts = true, healthRecovery = true)

    /**
     * What disabling restores: the values from before the mode was enabled,
     * so a switch the user already had on stays on. Without a recorded
     * [prior] (mode enabled by an older version), switches stay as they are.
     */
    fun disable(current: Switches, prior: Switches?): Switches = prior ?: current

    /** Checklist state for the guided sheet; battery is the only manual step. */
    fun checklist(modeOn: Boolean, batteryUnrestricted: Boolean, switches: Switches): List<Pair<Step, Boolean>> =
        listOf(
            Step.BATTERY to batteryUnrestricted,
            Step.AUTOSTART to switches.autostart,
            Step.ALERTS to switches.healthAlerts,
            Step.RECOVERY to switches.healthRecovery,
        )

    /** Ready means the mode is on and every step, battery included, is done. */
    fun ready(modeOn: Boolean, batteryUnrestricted: Boolean, switches: Switches): Boolean =
        modeOn && checklist(modeOn, batteryUnrestricted, switches).all { it.second }

    // --- Down-service alerts ---------------------------------------------------
    // A service counts as down only after a startup grace period, and the
    // same set of down services alerts at most once per cooldown, so a
    // restart loop cannot turn into a notification storm.

    const val DOWN_GRACE_MS = 120_000L
    const val DOWN_COOLDOWN_MS = 600_000L

    /**
     * Whether to notify now about [down] (names of enabled services that are
     * not responding). [lastAlertAt]/[lastAlertSet] describe the previous
     * notification; a changed set alerts again after the cooldown, and an
     * empty set never alerts (recovery is silent).
     */
    fun shouldAlertDown(
        down: Set<String>,
        supervisorAgeMs: Long,
        nowMs: Long,
        lastAlertAtMs: Long?,
        lastAlertSet: Set<String>,
    ): Boolean {
        if (down.isEmpty() || supervisorAgeMs < DOWN_GRACE_MS) return false
        if (lastAlertAtMs == null) return true
        if (nowMs - lastAlertAtMs < DOWN_COOLDOWN_MS) return false
        return down != lastAlertSet
    }

    /**
     * The alert memory to keep after observing [down]: an empty set means
     * everything recovered, so the memory clears and the same service
     * falling again later alerts again instead of staying silent forever.
     */
    fun downMemory(down: Set<String>, lastAlertAtMs: Long?, lastAlertSet: Set<String>):
        Pair<Long?, Set<String>> =
        if (down.isEmpty()) null to emptySet() else lastAlertAtMs to lastAlertSet
}
