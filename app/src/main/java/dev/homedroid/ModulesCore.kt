package dev.homedroid

/**
 * Optional feature modules, preserved and installable on demand.
 *
 * The lean core is the server, the store, putting it online and the
 * CapitalFlow/SimpleCapital/n8n services. Everything below is an optional
 * module: it is only active after the user installs it, its data is kept
 * when it is removed, and nothing here is deleted from the product without
 * an explicit decision by the owner (see docs/MODULES.md).
 */
object ModulesCore {
    data class Module(val id: String, val core: Boolean = false)

    val CORE = listOf("server", "store", "online", "capitalflow-cloud", "simplecapital", "n8n")
        .map { Module(it, core = true) }

    /** Optional modules: installable, removable (data kept), never auto-removed. */
    val OPTIONAL = listOf(
        Module("dock"),          // bedside clock, dream, charging launcher, clock widget
        Module("macropads"),     // MacroPads deck + editor
        Module("desktop"),       // Desktop companion link + webcam
        Module("repeater"),      // Wi-Fi repeater (Wi-Fi Direct + proxies)
        Module("solver"),        // Cloudflare solver for Prowlarr
    )

    fun isOptional(id: String): Boolean = OPTIONAL.any { it.id == id }

    /**
     * Whether [id] counts as installed. Existing installs (any prior config)
     * keep every module they already had; a fresh install starts lean and
     * each optional module is installed explicitly. An explicit choice
     * always wins over both defaults.
     */
    fun installed(id: String, explicit: Boolean?, hasPriorConfig: Boolean): Boolean =
        explicit ?: hasPriorConfig
}
