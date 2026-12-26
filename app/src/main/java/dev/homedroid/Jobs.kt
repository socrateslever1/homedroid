package dev.homedroid

/**
 * State of the current (or last) app install/uninstall, shown by [AppsActivity].
 * Carries a named phase, a real fraction and start/heartbeat times so a long
 * operation always shows what it is doing and for how long — never a silent,
 * apparently stuck "Atualizando".
 */
object Jobs {
    @Volatile var title: String? = null; private set
    @Volatile var running = false; private set
    @Volatile var error: String? = null; private set
    @Volatile var phase: StoreUpdateCore.Phase? = null; private set
    @Volatile var fraction: Float? = null; private set
    @Volatile var startedAtMs = 0L; private set
    @Volatile var updatedAtMs = 0L; private set
    val log = LogRing(400)

    fun begin(title: String) {
        this.title = title
        error = null
        phase = null
        fraction = null
        startedAtMs = System.currentTimeMillis()
        updatedAtMs = startedAtMs
        running = true
        log.add("── $title")
    }

    fun step(title: String) {
        this.title = title
        updatedAtMs = System.currentTimeMillis()
        log.add("── $title")
    }

    /** Records a named update phase (PT-BR/EN label comes from [StoreUpdateCore]). */
    fun phase(phase: StoreUpdateCore.Phase) {
        this.phase = phase
        fraction = phase.fraction
        updatedAtMs = System.currentTimeMillis()
        log.add("── " + StoreUpdateCore.label(phase, true))
    }

    fun finish(error: String?) {
        this.error = error
        running = false
        updatedAtMs = System.currentTimeMillis()
        if (error == null) {
            phase = StoreUpdateCore.Phase.DONE
            fraction = 1f
        }
        log.add(if (error == null) "── done" else "── failed: $error")
    }

    fun line(s: String) {
        updatedAtMs = System.currentTimeMillis()
        log.add(s)
    }
}
