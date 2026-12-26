package dev.homedroid

import android.content.Context

/** User settings, persisted in private SharedPreferences. */
class Config(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("config", Context.MODE_PRIVATE)
    /** Tokens and passwords, encrypted with a keystore key (older plaintext values move over on read). */
    private val secrets = SecretStore(prefs)

    /**
     * App language: [LocaleCore.SYSTEM] follows the phone, [LocaleCore.ENGLISH] and
     * [LocaleCore.PORTUGUESE_BRAZIL] pin it. Read by [MobileActivity] before the screen is built.
     */
    var language: String
        get() = LocaleCore.normalize(prefs.getString("language", LocaleCore.DEFAULT))
        set(v) = prefs.edit().putString("language", LocaleCore.normalize(v)).apply()

    /** Native phone interface only: system, light, dark or oled (true black for OLED screens). */
    var appearance: String
        get() = prefs.getString("appearance", "system")!!
        set(v) = prefs.edit().putString("appearance", v).apply()

    /** Native phone interface only: colours from the wallpaper on Android 12+. */
    var dynamicColor: Boolean
        get() = prefs.getBoolean("dynamic_color", true)
        set(v) = prefs.edit().putBoolean("dynamic_color", v).apply()

    /** Overview only: hold the screen on, for a phone used as a status display. Off lets it time out. */
    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", false)
        set(v) = prefs.edit().putBoolean("keep_screen_on", v).apply()

    /** Switch an untouched Overview to a dim, drifting standby view (see [BurnIn]). */
    var burnInProtection: Boolean
        get() = prefs.getBoolean("burn_in", true)
        set(v) = prefs.edit().putBoolean("burn_in", v).apply()

    /** Minutes without a touch before the standby view. */
    var standbyMinutes: Int
        get() = prefs.getInt("standby_minutes", BurnIn.DEFAULT_MINUTES).coerceIn(1, 60)
        set(v) = prefs.edit().putInt("standby_minutes", v.coerceIn(1, 60)).apply()

    /** Automatic signed CapitalFlow frontend updates, while the local service runs. */
    var capitalFlowAutoUpdate: Boolean
        get() = prefs.getBoolean("capitalflow_auto_update", true)
        set(v) = prefs.edit().putBoolean("capitalflow_auto_update", v).apply()

    /** Automatic signed-channel updates for "signed" web apps, while the local service runs. */
    var signedWebAutoUpdate: Boolean
        get() = prefs.getBoolean("signed_web_auto_update", true)
        set(v) = prefs.edit().putBoolean("signed_web_auto_update", v).apply()

    // --- First-run setup assistant (see OnboardingCore) -------------------------------------
    // Its keys share the "onboarding_" prefix so [hasPriorConfig] can tell the
    // assistant's own bookkeeping apart from settings that predate it.

    /** The assistant was finished or skipped; it never appears on its own again. */
    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(v) = prefs.edit().putBoolean("onboarding_done", v).apply()

    /** Where an unfinished assistant resumes; null when it was never started. */
    var onboardingStep: String?
        get() = prefs.getString("onboarding_step", null)
        set(v) = prefs.edit().apply {
            if (v == null) remove("onboarding_step") else putString("onboarding_step", v)
        }.apply()

    /** Services picked in the assistant, so leaving and coming back keeps the choice. */
    var onboardingServices: Set<String>
        get() = prefs.getString("onboarding_services", null)
            ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
            ?: emptySet()
        set(v) = prefs.edit().putString("onboarding_services", v.joinToString(",")).apply()

    /** Whether the services choice was already saved once (an empty choice is a choice). */
    val onboardingServicesChosen: Boolean
        get() = prefs.contains("onboarding_services")

    /** The assistant's permissions step was shown, so notifications were explained there. */
    var onboardingPermissionsSeen: Boolean
        get() = prefs.getBoolean("onboarding_permissions_seen", false)
        set(v) = prefs.edit().putBoolean("onboarding_permissions_seen", v).apply()

    /** The main screen already made its one notification request (skip-before-permissions path). */
    var onboardingNotificationsAsked: Boolean
        get() = prefs.getBoolean("onboarding_notifications_asked", false)
        set(v) = prefs.edit().putBoolean("onboarding_notifications_asked", v).apply()

    /**
     * Saved settings that are not the assistant's own bookkeeping. Read-only:
     * checking must never create configuration (secrets are only made on read
     * through their own getters, which this deliberately avoids).
     */
    fun hasPriorConfig(): Boolean = prefs.all.keys.any { !it.startsWith("onboarding_") }

    var healthAlerts: Boolean
        get() = prefs.getBoolean("health_alerts", false)
        set(v) = prefs.edit().putBoolean("health_alerts", v).apply()
    var healthRecovery: Boolean
        get() = prefs.getBoolean("health_recovery", false)
        set(v) = prefs.edit().putBoolean("health_recovery", v).apply()

    /** One-tap "home server" mode (see HomeServerCore); never enables public exposure. */
    var homeServerMode: Boolean
        get() = prefs.getBoolean("home_server_mode", false)
        set(v) = prefs.edit().putBoolean("home_server_mode", v).apply()

    /** Switch values from before home-server mode, so disabling restores only its changes. */
    var homeServerPrior: HomeServerCore.Switches?
        get() = prefs.getString("home_server_prior", null)?.split(',')?.takeIf { it.size == 3 }
            ?.let { HomeServerCore.Switches(it[0] == "1", it[1] == "1", it[2] == "1") }
        set(v) = prefs.edit().apply {
            if (v == null) remove("home_server_prior")
            else putString("home_server_prior",
                listOf(v.autostart, v.healthAlerts, v.healthRecovery).joinToString(",") { if (it) "1" else "0" })
        }.apply()

    /** The home-server switches as one value (autostart, alerts, recovery). */
    var homeSwitches: HomeServerCore.Switches
        get() = HomeServerCore.Switches(autostart, healthAlerts, healthRecovery)
        set(v) { autostart = v.autostart; healthAlerts = v.healthAlerts; healthRecovery = v.healthRecovery }

    /**
     * Last quick-tunnel target (JSON, same shape as a domain target), kept
     * only to prefill the guided flow. Whether the tunnel is ON is never
     * persisted: a reboot or app restart must not republish a site with a
     * new public address nobody has seen (see QuickTunnel).
     */
    var quickTunnelTarget: String
        get() = prefs.getString("quick_tunnel_target", "").orEmpty()
        set(v) = prefs.edit().putString("quick_tunnel_target", v).apply()

    /** Optional module installed state (see ModulesCore/docs/MODULES.md). */
    fun moduleInstalled(id: String): Boolean =
        ModulesCore.installed(id,
            if (prefs.contains("module_$id")) prefs.getBoolean("module_$id", false) else null,
            ModulesCore.hasPriorConfig(prefs.all.keys))

    fun setModuleInstalled(id: String, installed: Boolean) {
        // On a fresh install, the first explicit choice freezes the lean
        // default for every other module, so installing one never
        // silently installs the rest. Removing keeps data and the
        // on/off choice, so reinstalling picks up where it left off;
        // callers stop the runtime (Dashboard.applyModule).
        val fresh = !ModulesCore.hasPriorConfig(prefs.all.keys)
        prefs.edit().apply {
            if (fresh) for (m in ModulesCore.OPTIONAL) {
                if (!prefs.contains("module_${m.id}")) putBoolean("module_${m.id}", false)
            }
            putBoolean("module_$id", installed)
        }.apply()
    }

    var cameraEnabled: Boolean
        get() = prefs.getBoolean("camera", false)
        set(v) = prefs.edit().putBoolean("camera", v).apply()

    var wolEnabled: Boolean
        get() = prefs.getBoolean("wol", false)
        set(v) = prefs.edit().putBoolean("wol", v).apply()

    /** The Cloudflare solver (see [Solver]): a FlareSolverr-compatible service for Prowlarr, on this phone only. */
    var solverEnabled: Boolean
        get() = prefs.getBoolean("solver", false)
        set(v) = prefs.edit().putBoolean("solver", v).apply()

    /** The Wi-Fi repeater (see [WifiRepeater]); it starts and stops with the server while this is on. */
    var repeaterEnabled: Boolean
        get() = prefs.getBoolean("repeater", false)
        set(v) = prefs.edit().putBoolean("repeater", v).apply()

    var repeaterName: String
        get() = RepeaterCore.networkName(prefs.getString("repeater_name", "").orEmpty())
        set(v) = prefs.edit().putString("repeater_name", RepeaterCore.networkName(v)).apply()

    /** The group's WPA2 passphrase, made on first use. */
    var repeaterPassphrase: String
        get() = secrets.get("repeater_passphrase")?.takeIf(RepeaterCore::validPassphrase)
            ?: RepeaterCore.newPassphrase().also { secrets.put("repeater_passphrase", it) }
        set(v) = secrets.put("repeater_passphrase", v)

    /** "auto", "2.4" or "5". */
    var repeaterBand: String
        get() = prefs.getString("repeater_band", "auto")!!.let { RepeaterCore.bandName(RepeaterCore.bandCode(it) ?: 0) }
        set(v) = prefs.edit().putString("repeater_band", RepeaterCore.bandName(RepeaterCore.bandCode(v) ?: 0)).apply()

    /** Whether repeater clients may also reach devices on the home network (they only reach the internet otherwise). */
    var repeaterAllowLan: Boolean
        get() = prefs.getBoolean("repeater_lan", false)
        set(v) = prefs.edit().putBoolean("repeater_lan", v).apply()

    /** Set while an update from the dashboard installs, so the server comes back afterwards. */
    var resumeAfterUpdate: Boolean
        get() = prefs.getBoolean("resume_after_update", false)
        // commit(), not apply(): the process is killed as soon as the update installs.
        set(v) { prefs.edit().putBoolean("resume_after_update", v).commit() }

    var autostart: Boolean
        get() = prefs.getBoolean("autostart", true)
        set(v) = prefs.edit().putBoolean("autostart", v).apply()

    var sshEnabled: Boolean
        get() = prefs.getBoolean("ssh", true)
        set(v) = prefs.edit().putBoolean("ssh", v).apply()

    var webEnabled: Boolean
        get() = prefs.getBoolean("web", true)
        set(v) = prefs.edit().putBoolean("web", v).apply()

    var tunnelToken: String
        get() = secrets.get("tunnel_token").orEmpty()
        set(v) = secrets.put("tunnel_token", v)

    var tailscaleEnabled: Boolean
        get() = prefs.getBoolean("tailscale", false)
        set(v) = prefs.edit().putBoolean("tailscale", v).apply()

    /** Optional; without one, the dashboard shows a login link instead. */
    var tailscaleAuthKey: String
        get() = secrets.get("tailscale_authkey").orEmpty()
        set(v) = secrets.put("tailscale_authkey", v)

    var tailscaleHostname: String
        get() = prefs.getString("tailscale_hostname", null) ?: "serverdroid"
        set(v) = prefs.edit().putString("tailscale_hostname", v).apply()

    var tailscaleExitNode: Boolean
        get() = prefs.getBoolean("tailscale_exit_node", false)
        set(v) = prefs.edit().putBoolean("tailscale_exit_node", v).apply()

    /** Subnets to advertise, comma-separated CIDRs, e.g. the home LAN. */
    var tailscaleRoutes: String
        get() = prefs.getString("tailscale_routes", "")!!
        set(v) = prefs.edit().putString("tailscale_routes", v).apply()

    var tailscaleTags: String
        get() = prefs.getString("tailscale_tags", "")!!
        set(v) = prefs.edit().putString("tailscale_tags", v).apply()

    /** How the dashboard is published over HTTPS: "off", "tailnet" (Serve) or "funnel". */
    var tailscaleServe: String
        get() = prefs.getString("tailscale_serve", "off")!!
        set(v) = prefs.edit().putString("tailscale_serve", v).apply()

    /** A SOCKS5 and HTTP proxy on localhost so programs on the phone can reach the tailnet. */
    var tailscaleProxy: Boolean
        get() = prefs.getBoolean("tailscale_proxy", false)
        set(v) = prefs.edit().putBoolean("tailscale_proxy", v).apply()

    /** Host folder for an app's bulk data, or null to keep it inside Alpine. */
    fun storageDir(app: AppDef): String? = prefs.getString("storage.${app.storageKey}", null)

    fun setStorageDir(app: AppDef, dir: String?) =
        prefs.edit().apply {
            if (dir == null) remove("storage.${app.storageKey}") else putString("storage.${app.storageKey}", dir)
        }.apply()

    /** Installed apps the user switched off; they stay installed but don't run. */
    fun isDisabled(id: String) = prefs.getBoolean("disabled.$id", false)

    fun setDisabled(id: String, off: Boolean) = prefs.edit().putBoolean("disabled.$id", off).apply()

    /** Password for the web dashboard, generated on first use. */
    var dashboardPassword: String
        // An unreadable one is not replaced: no password matches "" until the keystore recovers
        // or the user sets a new password on the phone.
        get() = secrets.get("dashboard_password")
            ?: if (secrets.unreadable("dashboard_password")) "" else randomPassword().also { secrets.put("dashboard_password", it) }
        set(value) = secrets.put("dashboard_password", value)

    private fun randomPassword(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        val rnd = java.security.SecureRandom()
        return (1..12).map { alphabet[rnd.nextInt(alphabet.length)] }.chunked(4)
            .joinToString("-") { it.joinToString("") }
    }

    /** Expiring hashed sessions and failed-password counters. Legacy sessions require a new login. */
    var dashboardAuth: String
        get() = prefs.getString("dashboard_auth_v2", "{}")!!
        set(v) {
            // Persist before accepting a new session or another attempt, including across process death.
            check(prefs.edit().remove("dashboard_sessions").putString("dashboard_auth_v2", v).commit()) {
                "Could not persist authentication state"
            }
        }

    /** The built-in MCP server (see [Mcp]); off until the user turns it on. */
    var mcpEnabled: Boolean
        get() = prefs.getBoolean("mcp", false)
        set(v) = prefs.edit().putBoolean("mcp", v).apply()

    /** Lets MCP clients use tools that change things (restarts, redeploys, wake on LAN). */
    var mcpAllowWrite: Boolean
        get() = prefs.getBoolean("mcp_write", false)
        set(v) = prefs.edit().putBoolean("mcp_write", v).apply()

    /** The MCP clients' bearer token, made on first use. */
    var mcpToken: String
        get() = secrets.get("mcp_token")
            ?: if (secrets.unreadable("mcp_token")) "" else McpCore.newToken().also { secrets.put("mcp_token", it) }
        set(v) = secrets.put("mcp_token", v)

    val dashboardPort: Int get() = 8800

    /** DNS servers for Alpine and apps, comma-separated; empty uses the network's (see [DnsConfig]). */
    var appsDns: String
        get() = prefs.getString("apps_dns", "")!!
        set(v) = prefs.edit().putString("apps_dns", v).apply()

    /** Another SSH server on the phone (Termux's, for one) may already hold 8022. */
    var sshPort: Int
        get() = prefs.getInt("ssh_port", DEFAULT_SSH_PORT).takeIf { validPort(it) } ?: DEFAULT_SSH_PORT
        set(v) {
            require(validPort(v)) { "port must be between 1024 and 65535" }
            prefs.edit().putInt("ssh_port", v).apply()
        }
    val webPort: Int get() = 8080

    companion object {
        const val DEFAULT_SSH_PORT = 8022

        /** Ports an app may listen on, minus the ones ServerDroid itself uses. */
        fun validPort(port: Int) = port in 1024..65535 && port != 8800 && port != 8801 && port != 8080
    }
}
