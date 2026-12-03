package dev.homedroid

/** Monotonic time; limits apply for the lifetime of the server service. */
class RecoveryPolicy {
    companion object {
        val eligible = setOf("capitalflow-cloud", "navidrome", "radicale", "ntfy", "mosquitto")
        const val GRACE = 120_000L
        const val SAMPLE = 15_000L
        const val COOLDOWN = 600_000L
        const val WINDOW = 21_600_000L
    }
    private data class State(var failures: Int = 0, var lastSample: Long? = null, val attempts: ArrayDeque<Long> = ArrayDeque())
    private val states = mutableMapOf<String, State>()
    @Synchronized fun resetFailures() {
        states.values.forEach { it.failures = 0; it.lastSample = null }
    }
    @Synchronized fun observe(id: String, now: Long, age: Long, healthy: Boolean?, enabled: Boolean): Boolean {
        if (id !in eligible) return false
        val s = states.getOrPut(id) { State() }
        while (s.attempts.isNotEmpty() && now - s.attempts.first() >= WINDOW) s.attempts.removeFirst()
        if (!enabled || age < GRACE || healthy != false) {
            s.failures = 0; s.lastSample = null; return false
        }
        if (s.lastSample?.let { now - it < SAMPLE } == true) return false
        s.lastSample = now
        s.failures = (s.failures + 1).coerceAtMost(3)
        if (s.failures < 3 || s.attempts.size >= 3 || s.attempts.lastOrNull()?.let { now - it < COOLDOWN } == true) return false
        s.attempts.addLast(now)
        s.failures = 0
        return true
    }
}
object DeviceWarnings {
    enum class Kind { HEAT, BATTERY, STORAGE, MEMORY }
    fun detect(temp: Float, percent: Int, charging: Boolean, storage: Long, ram: Long, total: Long): Set<Kind> = buildSet {
        if (temp.isFinite() && temp >= 45f) add(Kind.HEAT)
        if (!charging && percent in 0..15) add(Kind.BATTERY)
        if (storage in 0..512) add(Kind.STORAGE)
        if (total > 0 && ram >= 0 && ram.toDouble() / total <= 0.08) add(Kind.MEMORY)
    }
}
