package dev.homedroid

/**
 * Optional feature modules, preserved and installable on demand.
 *
 * The lean core is only the server, the store and putting it online
 * (Tailscale); CapitalFlow/SimpleCapital/n8n are store services. Everything
 * below is an optional module living in the single "Modules" section (phone
 * app and web dashboard): it is only active after the user installs it, its
 * data is kept when it is removed, and nothing here is deleted from the
 * product without an explicit decision by the owner (see docs/MODULES.md).
 */
object ModulesCore {
    /** [tab] is the dashboard view that opens the installed module, if any. */
    data class Module(val id: String, val tab: String? = null, val core: Boolean = false)

    val CORE = listOf("server", "store", "online")
        .map { Module(it, core = true) }

    /** Optional modules: installable, removable (data kept), never auto-removed. */
    val OPTIONAL = listOf(
        Module("dock"),                       // bedside clock, dream, charging launcher, clock widget
        Module("macropads", "desktop"),       // MacroPads deck + editor
        Module("desktop", "desktop"),         // Desktop companion link + webcam
        Module("repeater", "repeater"),       // Wi-Fi repeater (Wi-Fi Direct + proxies)
        Module("solver"),                     // Cloudflare solver for Prowlarr
        Module("ai", "ai"),                   // local AI, Hermes agent and routines
        Module("cluster", "cluster"),         // several phones as one server
        Module("ddns", "ddns"),               // dynamic DNS updates
        Module("domains", "domains"),         // custom domains, Cloudflare Tunnel, request logs
        Module("deploys", "deploys"),         // deployments from Git/archives + hooks
        Module("documents", "documents"),     // built-in JSON document store
        Module("databases", "databases"),     // SQLite browser/SQL console
        Module("firewall", "firewall"),       // dashboard/sites allow-deny rules
        Module("diagnostics"),                // diagnostics center (phone app)
        Module("backup", "modules"),          // export/move apps and their data
        Module("terminal", "ssh"),            // terminal + SSH/SFTP admin access
        Module("wol", "wol"),                 // Wake on LAN
        Module("network", "network"),         // network tools (speed test, discovery)
        Module("mcp", "mcp"),                 // MCP server for AI assistants
        Module("mail", "mail"),               // mail server setup/checks (service itself is in the store)
        Module("camera", "camera"),           // IPCam: camera, microphone, motion
        Module("applock"),                    // PIN/biometric app lock
    )

    fun isOptional(id: String): Boolean = OPTIONAL.any { it.id == id }

    fun module(id: String): Module? = OPTIONAL.firstOrNull { it.id == id }

    /**
     * Whether [id] counts as installed. Existing installs (any prior config)
     * keep every module they already had; a fresh install starts lean and
     * each optional module is installed explicitly. An explicit choice
     * always wins over both defaults.
     */
    fun installed(id: String, explicit: Boolean?, hasPriorConfig: Boolean): Boolean =
        explicit ?: hasPriorConfig

    /**
     * Whether saved preference [keys] mean an existing install (keep every
     * module) rather than a fresh one. Onboarding bookkeeping, module
     * choices themselves and secrets generated on first use do not count:
     * opening a fresh install must not install everything.
     */
    fun hasPriorConfig(keys: Set<String>): Boolean = keys.any { key ->
        !key.startsWith("onboarding_") && !key.startsWith("module_") &&
            key !in GENERATED_KEYS
    }

    private val GENERATED_KEYS = setOf(
        "dashboard_password", "dashboard_auth_v2", "dashboard_sessions",
        "mcp_token", "repeater_passphrase",
    )

    /** Display state for the Modules section. */
    fun state(installed: Boolean, running: Boolean): String = when {
        !installed -> "not-installed"
        running -> "running"
        else -> "installed"
    }

    /** Dashboard view -> owning optional module; core views return null. */
    fun moduleForTab(tab: String): String? = when (tab) {
        "cameras" -> "camera"
        "desktop" -> "desktop"
        "request-logs" -> "domains"
        else -> OPTIONAL.firstOrNull { it.tab == tab && it.id != "backup" }?.id
    }

    /**
     * API path segments (after /api/, or the raw first segment for /mcp,
     * /hooks and /desktop) -> owning optional module. Null means core:
     * overview, modules/store, files, settings, status, online/Tailscale.
     */
    fun moduleForApi(seg: List<String>): String? = when (seg.firstOrNull()) {
        "ai" -> "ai"
        "cluster", "nodes" -> "cluster"
        "ddns" -> "ddns"
        "domains" -> "domains"
        "deploys", "hooks" -> "deploys"
        "docs" -> "documents"
        "db" -> "databases"
        "firewall" -> "firewall"
        "terminal", "ssh" -> "terminal"
        "wol" -> "wol"
        "network" -> "network"
        "mcp" -> "mcp"
        "mail" -> "mail"
        "camera" -> "camera"
        "desktop" -> "desktop"
        "macropads" -> "macropads"
        "repeater" -> "repeater"
        else -> null
    }
}
