package dev.homedroid

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import java.io.File
import java.util.Locale

/** Phone settings, grouped by topic; edits happen in bottom sheets and apply when saved. */
class SettingsActivity : MobileActivity() {
    companion object {
        const val EXTRA_FOCUS = "focus"
        private const val DEFAULT_SSH = Config.DEFAULT_SSH_PORT
        private const val REQUEST_REPEATER = 77
    }
    private lateinit var cfg: Config
    private val p get() = design.p
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var keepOn: MobileUi.SwitchRow
    private lateinit var burnIn: MobileUi.SwitchRow
    private lateinit var standbyAfter: MobileUi.ListRow
    private lateinit var autostart: MobileUi.SwitchRow
    private lateinit var homeServer: MobileUi.ListRow
    private lateinit var publish: MobileUi.ListRow
    private lateinit var ssh: MobileUi.SwitchRow
    private lateinit var sshPort: MobileUi.ListRow
    private lateinit var web: MobileUi.SwitchRow
    private lateinit var tailscale: MobileUi.SwitchRow
    private lateinit var tunnel: MobileUi.ListRow
    private lateinit var repeater: MobileUi.SwitchRow
    private lateinit var repeaterInfo: MobileUi.ListRow
    private lateinit var dns: MobileUi.ListRow
    private lateinit var mcp: MobileUi.SwitchRow
    private lateinit var mcpWrite: MobileUi.SwitchRow
    private lateinit var mcpToken: MobileUi.ListRow
    private lateinit var lock: MobileUi.SwitchRow
    private lateinit var changePin: MobileUi.ListRow
    private var biometric: MobileUi.SwitchRow? = null
    private lateinit var lockAfter: MobileUi.ListRow
    private lateinit var background: MobileUi.ListRow
    private lateinit var backgroundPill: MobileUi.Pill
    /** Search targets on this page, filled as groups are built; read at tap time. */
    private val searchTargets = mutableMapOf<String, View>()

    /** Seconds before the app lock asks for the PIN again, in the order the sheet shows them. */
    private val lockTimes = listOf(0, 60, 300, 900)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)
        val page = design.page(SettingsActivity::class.java, getString(R.string.nav_settings))

        // Guided online setup: the one place to connect and publish, as the
        // brand hero card at the top instead of one more identical list row.
        val online = design.column().apply {
            background = design.shape(Brand.NAVY, Shape.XL - 4)
            setPadding(design.dp(Space.LG), design.dp(Space.LG), design.dp(Space.LG), design.dp(Space.LG))
            layoutParams = design.lp(top = Space.MD, bottom = Space.SM)
        }
        val onlineHead = design.row()
        onlineHead.addView(design.iconBadge(Icon.Globe, Brand.LIME, Brand.ON_LIME, 40, Shape.MD),
            design.lp(design.dp(40), design.dp(40), end = Space.MD))
        val onlineWords = design.column()
        onlineWords.addView(design.text(getString(R.string.online_title), TypeStyle.TitleMedium, Brand.ON_NAVY))
        onlineWords.addView(design.text(getString(R.string.online_body), TypeStyle.BodyMedium, Brand.ON_NAVY_MUTED),
            design.lp(top = 2))
        onlineHead.addView(onlineWords, design.lp(0, -2, 1f))
        online.addView(onlineHead)
        online.addView(design.button(getString(R.string.online_setup), ButtonKind.Filled, Icon.Globe) {
            onlineSheet()
        }.apply { paint(Brand.LIME, Brand.ON_LIME) }, design.lp(top = Space.MD))
        page.addView(online)
        searchTargets["online"] = online

        // Settings search: find any adjustment by name (PT-BR or EN, accents optional).
        val searchResults = design.column()
        val searchField = design.field(page, getString(R.string.settings_search), "",
            hint = getString(R.string.settings_search_hint))
        page.addView(searchResults)
        searchField.edit.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { showSearchResults(searchResults, s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        // Language (applies to the phone app only; the web dashboard and help pages stay English)
        val language = design.group(page)
        searchTargets["language"] = language
        language.item(design.listRow(Icon.Globe, getString(R.string.settings_language),
            getString(R.string.settings_language_body), value = languageName(cfg.language)) {
            val values = LocaleCore.offered
            val follows = if (LocaleCore.pinned(cfg.language)) null else
                getString(R.string.settings_language_follows, languageName(LocaleCore.effective(cfg.language, Locale.getDefault())))
            design.choose(getString(R.string.settings_language), values.map { languageName(it) to null },
                values.indexOf(cfg.language), follows) { i ->
                cfg.language = values[i]
                ui.postDelayed({ recreate() }, 180)
            }
        }.view)

        // Display
        val look = design.group(page, getString(R.string.settings_display))
        searchTargets["theme"] = look; searchTargets["dock"] = look
        look.item(design.column().apply {
            setPadding(design.dp(Space.MD), design.dp(Space.SM), design.dp(Space.MD), design.dp(Space.SM))
            val head = design.row()
            head.addView(design.iconBadge(Icon.Contrast, sizeDp = 32), design.lp(design.dp(32), design.dp(32), end = Space.MD))
            val words = design.column()
            words.addView(design.text(getString(R.string.settings_theme), TypeStyle.BodyLarge))
            words.addView(design.text(getString(R.string.settings_theme_body), TypeStyle.BodyMedium, p.onSurfaceVariant))
            head.addView(words, design.lp(0, -2, 1f))
            addView(head)
            val values = listOf("system", "light", "dark", "oled")
            addView(design.segmented(listOf(getString(R.string.settings_theme_auto), getString(R.string.settings_theme_light),
                getString(R.string.settings_theme_dark), getString(R.string.settings_theme_oled)), values.indexOf(cfg.appearance).coerceAtLeast(0)) { i ->
                cfg.appearance = values[i]; ui.postDelayed({ recreate() }, 180)
            }.view, design.lp(top = Space.SM))
        })
        if (Palette.dynamicAvailable()) look.item(design.switchRow(Icon.Swatch, getString(R.string.settings_wallpaper), getString(R.string.settings_wallpaper_body), cfg.dynamicColor) {
            cfg.dynamicColor = it; ui.postDelayed({ recreate() }, 250)
        }.view)
        keepOn = design.switchRow(Icon.Phone, getString(R.string.settings_keep_on), getString(R.string.settings_keep_on_body),
            cfg.keepScreenOn) { cfg.keepScreenOn = it }
        look.item(keepOn.view)
        burnIn = design.switchRow(Icon.Shield, getString(R.string.settings_burn_in), "", cfg.burnInProtection) { cfg.burnInProtection = it; bind() }
        look.item(burnIn.view)
        standbyAfter = design.listRow(Icon.Clock, getString(R.string.settings_standby), getString(R.string.settings_standby_body)) {
            design.choose(getString(R.string.settings_standby), BurnIn.MINUTES.map { getString(R.string.settings_minutes_short, it) to null },
                BurnIn.MINUTES.indexOf(cfg.standbyMinutes)) { i -> cfg.standbyMinutes = BurnIn.MINUTES[i]; bind() }
        }
        look.item(standbyAfter.view)
        page.addView(design.text(getString(R.string.settings_dock_note),
            TypeStyle.BodySmall, p.onSurfaceVariant), design.lp(top = Space.SM, start = Space.LG, end = Space.LG))

        // Server
        val server = design.group(page, getString(R.string.settings_server))
        searchTargets["autostart"] = server
        autostart = design.switchRow(Icon.Power, getString(R.string.settings_start_on_boot), getString(R.string.settings_start_on_boot_body), cfg.autostart) { cfg.autostart = it }
        server.item(autostart.view)
        homeServer = design.listRow(Icon.Home, getString(R.string.home_title), getString(R.string.home_body)) { homeSheet() }
        server.item(homeServer.view)
        publish = design.listRow(Icon.Globe, getString(R.string.publish_title), getString(R.string.publish_body)) { openPublish() }
        server.item(publish.view)
        searchTargets["home"] = server; searchTargets["publish"] = server

        // Services & connections
        val services = design.group(page, getString(R.string.settings_services), getString(R.string.settings_services_body))
        searchTargets["repeater"] = services; searchTargets["web"] = services
        ssh = design.switchRow(Icon.Terminal, getString(R.string.service_ssh), "", cfg.sshEnabled) { cfg.sshEnabled = it; applyServices() }
        if (cfg.moduleInstalled("terminal")) services.item(ssh.view)
        sshPort = design.listRow(Icon.Plug, getString(R.string.settings_ssh_port), getString(R.string.settings_ssh_port_body)) { editSshPort() }
        if (cfg.moduleInstalled("terminal")) services.item(sshPort.view)
        web = design.switchRow(Icon.Globe, getString(R.string.service_web), getString(R.string.settings_web_body, cfg.webPort), cfg.webEnabled) { cfg.webEnabled = it; applyServices() }
        services.item(web.view)
        tailscale = design.switchRow(Icon.Nodes, getString(R.string.service_tailscale), getString(R.string.settings_tailscale_body), cfg.tailscaleEnabled) { cfg.tailscaleEnabled = it; applyServices() }
        services.item(tailscale.view)
        repeater = design.switchRow(Icon.Wifi, getString(R.string.settings_repeater), "", cfg.repeaterEnabled) { setRepeater(it) }
        if (cfg.moduleInstalled("repeater")) services.item(repeater.view)
        repeaterInfo = design.listRow(Icon.Key, getString(R.string.settings_repeater_network), getString(R.string.settings_repeater_network_body)) { repeaterSheet() }
        if (cfg.moduleInstalled("repeater")) services.item(repeaterInfo.view)
        tunnel = design.listRow(Icon.Cloud, getString(R.string.service_cloudflare), getString(R.string.settings_tunnel_body)) { editTunnel() }
        if (cfg.moduleInstalled("domains")) services.item(tunnel.view)
        dns = design.listRow(Icon.Server, getString(R.string.settings_dns), getString(R.string.settings_dns_body)) { editDns() }
        services.item(dns.view)
        services.item(design.listRow(Icon.Layers, getString(R.string.modules_title), getString(R.string.home_modules_body)) {
            startActivity(Intent(this, ModulesActivity::class.java))
        }.view)

        // MCP server
        val ai = design.group(if (cfg.moduleInstalled("mcp")) page else null, getString(R.string.settings_mcp), getString(R.string.settings_mcp_body))
        searchTargets["mcp"] = ai
        mcp = design.switchRow(Icon.Sparkle, getString(R.string.settings_mcp_enable), "", cfg.mcpEnabled) { on ->
            cfg.mcpEnabled = on; bind()
            if (on) design.snackbar(getString(R.string.settings_mcp_on_snackbar), getString(R.string.settings_token)) { tokenSheet() }
        }
        ai.item(mcp.view)
        mcpWrite = design.switchRow(Icon.Shield, getString(R.string.settings_mcp_write), "", cfg.mcpAllowWrite) { cfg.mcpAllowWrite = it; bind() }
        ai.item(mcpWrite.view)
        mcpToken = design.listRow(Icon.Key, getString(R.string.settings_mcp_token), getString(R.string.settings_mcp_token_body)) { tokenSheet() }
        ai.item(mcpToken.view)

        // App lock
        val security = design.group(if (cfg.moduleInstalled("applock")) page else null, getString(R.string.settings_app_lock), getString(R.string.settings_app_lock_body))
        searchTargets["lock"] = security
        lock = design.switchRow(Icon.Lock, getString(R.string.settings_pin_lock), getString(R.string.settings_pin_lock_body), AppLock.enabled(this)) { on -> if (on) setPin(change = false) else removePin() }
        security.item(lock.view)
        changePin = design.listRow(Icon.Key, getString(R.string.settings_change_pin), null) { setPin(change = true) }
        security.item(changePin.view)
        if (AppLock.biometricAvailable(this)) {
            biometric = design.switchRow(Icon.Fingerprint, getString(R.string.settings_biometric), getString(R.string.settings_biometric_body), AppLock.biometricEnabled(this)) {
                AppLock.setBiometricEnabled(this, it)
            }.also { security.item(it.view) }
        }
        lockAfter = design.listRow(Icon.Clock, getString(R.string.settings_lock_after), getString(R.string.settings_lock_after_body)) {
            val current = lockTimes.indexOf(AppLock.timeoutSeconds(this))
            design.choose(getString(R.string.settings_lock_after), lockTimes.map { lockLabel(it) to null }, current) { i ->
                AppLock.setTimeoutSeconds(this, lockTimes[i]); bind()
            }
        }
        security.item(lockAfter.view)

        // Access & security
        val access = design.group(page, getString(R.string.settings_access))
        access.item(design.listRow(Icon.Nodes, getString(R.string.settings_remote_setup), getString(R.string.settings_remote_setup_body), Trailing.External) {
            DashboardActivity.open(this, "settings")
        }.view)
        access.item(design.listRow(Icon.Key, getString(R.string.settings_dashboard_password), getString(R.string.settings_dashboard_password_body)) { editPassword() }.view)
        if (cfg.moduleInstalled("terminal")) access.item(design.listRow(Icon.Shield, getString(R.string.settings_ssh_keys), getString(R.string.settings_ssh_keys_body)) { editKeys() }.view)

        // Phone & permissions
        val phone = design.group(page, getString(R.string.settings_phone))
        searchTargets["background"] = phone; searchTargets["permissions"] = phone; searchTargets["storage"] = phone
        background = design.listRow(Icon.Bolt, getString(R.string.settings_background), "") {
            val pm = getSystemService(PowerManager::class.java)
            val intent = if (pm.isIgnoringBatteryOptimizations(packageName)) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                else Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            systemSettings(intent)
        }
        backgroundPill = design.pill()
        background.end.addView(backgroundPill.view, 0, design.lp(-2, -2, start = Space.SM))
        phone.item(background.view)
        phone.item(design.listRow(Icon.Bell, getString(R.string.settings_permissions), getString(R.string.settings_permissions_body), Trailing.External) {
            systemSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }.view)
        phone.item(design.listRow(Icon.Folder, getString(R.string.settings_storage), getString(R.string.settings_storage_body), Trailing.External) { Storage.requestAccess(this) }.view)
        if (Build.VERSION.SDK_INT >= 31) phone.item(design.listRow(Icon.Info, getString(R.string.settings_phantom), getString(R.string.settings_phantom_body)) {
            val s = design.sheet(getString(R.string.settings_phantom), getString(R.string.settings_phantom_sheet_body))
            s.body.addView(design.text(getString(R.string.phantom_tip), TypeStyle.BodyMedium, p.onSurfaceVariant).apply {
                setTextIsSelectable(true); background = design.shape(p.surfaceHighest, Shape.MD)
                setPadding(design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD))
            }, design.lp(top = Space.SM))
            s.done(); s.show()
        }.view)

        // About
        val about = design.group(page, getString(R.string.settings_about))
        about.item(design.listRow(Icon.Refresh, getString(R.string.onboarding_redo),
            getString(R.string.onboarding_redo_body)) {
            startActivity(Intent(this, OnboardingActivity::class.java)
                .putExtra(OnboardingActivity.EXTRA_REDO, true))
        }.view)
        about.item(design.listRow(Icon.Download, getString(R.string.settings_updates), getString(R.string.settings_updates_body)) { startActivity(Intent(this, NativeUpdateActivity::class.java)) }.view)
        about.item(design.listRow(Icon.Logs, getString(R.string.release_history_title), getString(R.string.release_history_body)) {
            startActivity(Intent(this, ReleaseHistoryActivity::class.java))
        }.view)
        about.item(design.listRow(Icon.Sparkle, getString(R.string.edition_improvements), getString(R.string.edition_improvements_subtitle)) {
            startActivity(Intent(this, ReleaseHistoryActivity::class.java).putExtra(ReleaseHistoryActivity.EXTRA_IMPROVEMENTS, true))
        }.view)
        EditionAbout.addCredits(design, page)
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        page.addView(design.text(getString(R.string.settings_version, version), TypeStyle.BodySmall, p.onSurfaceVariant).apply {
            gravity = android.view.Gravity.CENTER
        }, design.lp(top = Space.MD))

        bind()
        if (savedInstanceState == null) design.enter(page)
    }

    override fun onResumeUnlocked() = bind()

    /** Shows the current values; settings can also change from the web dashboard. */
    private fun bind() {
        keepOn.set(cfg.keepScreenOn, animate = false)
        burnIn.set(cfg.burnInProtection, animate = false)
        burnIn.row.setSupporting(if (cfg.burnInProtection) getString(R.string.settings_burn_in_on_body)
            else getString(R.string.settings_burn_in_off_body))
        standbyAfter.setVisible(cfg.burnInProtection)
        standbyAfter.setValue(getString(R.string.settings_minutes_short, cfg.standbyMinutes))
        autostart.set(cfg.autostart, animate = false)
        val batteryOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        homeServer.setValue(when {
            HomeServerCore.ready(cfg.homeServerMode, batteryOk, cfg.homeSwitches) -> getString(R.string.home_ready)
            cfg.homeServerMode -> getString(R.string.home_pending)
            else -> getString(R.string.settings_tunnel_off)
        })
        ssh.set(cfg.sshEnabled, animate = false)
        ssh.row.setSupporting(getString(R.string.settings_ssh_support, cfg.sshPort))
        sshPort.setValue(cfg.sshPort.toString())
        web.set(cfg.webEnabled, animate = false)
        tailscale.set(cfg.tailscaleEnabled, animate = false)
        val rep = WifiRepeater.get(this).json()
        repeater.set(cfg.repeaterEnabled, animate = false)
        repeater.row.setSupporting(when (rep.getString("state")) {
            "running" -> getString(R.string.settings_repeater_on, rep.getJSONObject("network").getString("name"), rep.getJSONObject("clients").getInt("count"))
            "off" -> getString(R.string.settings_repeater_off_body)
            else -> rep.getString("message").ifEmpty { getString(R.string.settings_starting) }
        })
        repeaterInfo.setVisible(cfg.repeaterEnabled)
        tunnel.setValue(if (cfg.tunnelToken.isNotEmpty()) getString(R.string.settings_tunnel_connected) else getString(R.string.settings_tunnel_off))
        dns.setValue(cfg.appsDns.ifEmpty { getString(R.string.settings_automatic) })

        mcp.set(cfg.mcpEnabled, animate = false)
        val ip = Device.localIps().firstOrNull()
        mcp.row.setSupporting(if (!cfg.mcpEnabled) getString(R.string.settings_mcp_off_body) else if (ip != null) getString(R.string.settings_mcp_on_body, ip, cfg.dashboardPort) else getString(R.string.settings_mcp_no_ip))
        mcpWrite.set(cfg.mcpAllowWrite, animate = false)
        mcpWrite.setEnabled(cfg.mcpEnabled)
        mcpWrite.row.setSupporting(if (cfg.mcpAllowWrite) getString(R.string.settings_mcp_write_body) else getString(R.string.settings_mcp_readonly_body))
        mcpToken.setEnabled(cfg.mcpEnabled)

        val locked = AppLock.enabled(this)
        lock.set(locked, animate = false)
        changePin.setVisible(locked)
        lockAfter.setVisible(locked)
        lockAfter.setValue(lockValue(AppLock.timeoutSeconds(this)))
        biometric?.let { it.row.setVisible(locked); it.set(AppLock.biometricEnabled(this), animate = false) }

        val allowed = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        background.setSupporting(if (allowed) getString(R.string.settings_battery_ok) else getString(R.string.settings_battery_action))
        backgroundPill.set(if (allowed) getString(R.string.settings_allowed) else getString(R.string.settings_action_needed), if (allowed) Tone.Success else Tone.Warning)
    }

    /** A language preference as the label shown in Settings. */
    private fun languageName(pref: String): String = when (LocaleCore.normalize(pref)) {
        LocaleCore.ENGLISH -> getString(R.string.settings_language_english)
        LocaleCore.PORTUGUESE_BRAZIL -> getString(R.string.settings_language_portuguese)
        else -> getString(R.string.settings_language_system)
    }

    /** "Immediately" or "After 5 minutes", for the lock-after sheet. */
    private fun lockLabel(seconds: Int): String {
        if (seconds == 0) return getString(R.string.settings_lock_immediately)
        val minutes = seconds / 60
        return resources.getQuantityString(R.plurals.settings_lock_after_minutes, minutes, minutes)
    }

    /** The compact value shown on the lock-after row. */
    private fun lockValue(seconds: Int): String = when {
        seconds == 0 -> getString(R.string.settings_lock_immediately)
        seconds % 60 == 0 -> getString(R.string.settings_lock_minutes_value, seconds / 60)
        else -> getString(R.string.settings_lock_seconds_value, seconds)
    }

    private fun systemSettings(intent: Intent) {
        try { startActivity(intent) } catch (_: android.content.ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private var repeaterPending = false

    private fun setRepeater(on: Boolean) {
        val r = WifiRepeater.get(this)
        if (on && !r.hasPermission()) {
            repeaterPending = true
            requestPermissions(arrayOf(WifiRepeater.permission()), REQUEST_REPEATER)
            return
        }
        applyRepeater(on)
    }

    private fun applyRepeater(on: Boolean) {
        val problem = WifiRepeater.get(this).setEnabled(on)
        if (problem != null) design.snackbar(problem)
        else if (on) design.snackbar(if (ServerService.active) getString(R.string.settings_repeater_creating) else getString(R.string.settings_repeater_on_snackbar))
        ui.postDelayed({ bind() }, 1500)
        bind()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_REPEATER || !repeaterPending) return
        repeaterPending = false
        if (grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) applyRepeater(true)
        else { repeater.set(false); design.snackbar(getString(R.string.settings_repeater_permission)) }
    }

    private fun repeaterSheet() {
        val j = WifiRepeater.get(this).json()
        val net = j.getJSONObject("network")
        val proxy = j.getJSONObject("proxy")
        val s = design.sheet(getString(R.string.settings_repeater_network), getString(R.string.settings_repeater_join))
        val text = getString(R.string.settings_repeater_details, net.getString("name"), net.getString("passphrase"),
            proxy.getString("http"), proxy.getString("socks"), proxy.getString("pac"))
        s.body.addView(design.text(text, TypeStyle.BodyMedium, p.onSurface).apply {
            setTextIsSelectable(true); background = design.shape(p.surfaceHighest, Shape.MD)
            setPadding(design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD))
        }, design.lp(top = Space.SM))
        s.done(); s.show()
    }

    private fun applyServices() { if (ServerService.active) ServerService.restart(this) }

    private fun saved(message: String = getString(R.string.common_saved)) = design.snackbar(if (ServerService.active) getString(R.string.common_saved_restarting, message) else message)

    /** A bottom sheet with fields; [save] returns true when the input was valid and applied. */
    private fun editor(title: String, subtitle: String?, action: String = getString(R.string.common_save), build: (MobileUi.Sheet) -> (() -> Boolean)) {
        val s = design.sheet(title, subtitle)
        val save = build(s)
        s.actions(action) { save() }
        s.show()
    }

    // --- services ---------------------------------------------------------------------------

    private fun editSshPort() = editor(getString(R.string.settings_ssh_port), getString(R.string.settings_ssh_port_sheet_body, DEFAULT_SSH)) { s ->
        val port = design.field(s.body, getString(R.string.settings_port), cfg.sshPort.toString(), numeric = true, supporting = getString(R.string.settings_port_support))
        val save: () -> Boolean = save@{
            port.error(null)
            val value = port.value.trim().toIntOrNull()
            if (value == null || !Config.validPort(value)) { port.error(getString(R.string.settings_port_error)); return@save false }
            if (value != cfg.sshPort) {
                if (!portFree(value) || Deploys(this, Paths(this)).usesPort(value)) { port.error(getString(R.string.settings_port_taken, value)); return@save false }
                cfg.sshPort = value
                if (cfg.sshEnabled && ServerService.active) ServerService.restart(this)
                design.snackbar(getString(R.string.settings_ssh_port_changed, value) + if (cfg.sshEnabled && ServerService.active) getString(R.string.settings_restarting_suffix) else ".")
            }
            bind(); true
        }
        save
    }

    private fun portFree(port: Int) = try { java.net.ServerSocket(port).close(); true } catch (_: java.io.IOException) { false }

    private fun editDns() = editor(getString(R.string.settings_dns),
        getString(R.string.settings_dns_sheet_body)) { s ->
        val field = design.field(s.body, getString(R.string.settings_dns_servers), cfg.appsDns, hint = getString(R.string.settings_automatic),
            supporting = getString(R.string.settings_dns_support))
        val presets = FlowLayout(this, design.dp(Space.SM), 0)
        listOf("Cloudflare" to "1.1.1.1, 1.0.0.1", "Google" to "8.8.8.8, 8.8.4.4", "Quad9" to "9.9.9.9, 149.112.112.112", getString(R.string.settings_automatic) to "").forEach { (name, value) ->
            presets.addView(design.chip(name, if (value.isEmpty()) Icon.Refresh else Icon.Server) { field.edit.setText(value); field.error(null) })
        }
        s.body.addView(presets, design.lp(top = Space.SM))
        val save: () -> Boolean = save@{
            field.error(null)
            val list = DnsConfig.parseCustom(field.value) ?: run { field.error(getString(R.string.settings_dns_error)); return@save false }
            cfg.appsDns = list.joinToString(", ")
            val ctx = applicationContext
            Thread({ runCatching { Alpine(ctx, Paths(ctx)).refresh() } }, "dns").start()
            design.snackbar(if (list.isEmpty()) getString(R.string.settings_dns_auto_saved) else getString(R.string.settings_dns_saved, cfg.appsDns))
            bind(); true
        }
        save
    }

    /** Guided publish lives in one place: the Domains page of the dashboard. */
    private fun openPublish() {
        if (!cfg.moduleInstalled("domains")) {
            design.snackbar(getString(R.string.publish_needs_module))
            startActivity(Intent(this, ModulesActivity::class.java))
            return
        }
        if (!ServerService.active) ServerService.start(this)
        DashboardActivity.open(this, "domains")
    }

    /**
     * One-tap home server: battery without restriction (the only manual
     * step, with the real state shown), restart on boot, health alerts and
     * recovery. Turning it off restores the switches from before.
     */
    private fun homeSheet() {
        val s = design.sheet(getString(R.string.home_title), getString(R.string.home_sheet_body))
        val batteryOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val steps = HomeServerCore.checklist(cfg.homeServerMode, batteryOk, cfg.homeSwitches)
        fun stepRow(icon: Icon, title: String, body: String?, done: Boolean, action: (() -> Unit)? = null) {
            val row = design.listRow(icon, title, body, value = if (done) getString(R.string.home_ready) else null) { action?.invoke() }
            s.body.addView(row.view, design.lp(top = Space.SM))
        }
        stepRow(Icon.Battery, getString(R.string.home_step_battery),
            if (batteryOk) getString(R.string.home_step_battery_ok) else getString(R.string.home_step_battery_action),
            steps[0].second) {
            val pm = getSystemService(PowerManager::class.java)
            systemSettings(if (pm.isIgnoringBatteryOptimizations(packageName))
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            else Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        stepRow(Icon.Power, getString(R.string.home_step_autostart), null, steps[1].second)
        stepRow(Icon.Bell, getString(R.string.home_step_alerts), null, steps[2].second)
        stepRow(Icon.Refresh, getString(R.string.home_step_recovery), null, steps[3].second)
        stepRow(Icon.Bolt, getString(R.string.home_step_awake), null, ServerService.active)
        val actions = FlowLayout(this, design.dp(Space.SM), design.dp(Space.SM))
        if (!cfg.homeServerMode) {
            actions.addView(design.button(getString(R.string.home_enable), ButtonKind.Filled, Icon.Home) {
                // The sheet stays open after the first tap: a second tap must
                // not overwrite the switches saved from before the mode.
                if (cfg.homeServerMode) return@button
                cfg.homeServerPrior = cfg.homeSwitches
                cfg.homeSwitches = HomeServerCore.enable(cfg.homeSwitches)
                cfg.homeServerMode = true
                if (!ServerService.active) ServerService.start(this)
                bind()
                s.snackbar(getString(R.string.home_enabled_snack))
                if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
                    systemSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                }
            })
        } else {
            actions.addView(design.button(getString(R.string.home_disable), ButtonKind.Outlined, Icon.Power) {
                if (!cfg.homeServerMode) return@button
                cfg.homeSwitches = HomeServerCore.disable(cfg.homeSwitches, cfg.homeServerPrior)
                cfg.homeServerPrior = null
                cfg.homeServerMode = false
                bind()
                s.snackbar(getString(R.string.home_disabled_snack))
            })
        }
        s.body.addView(actions, design.lp(top = Space.LG))
        s.onClosed = { bind() }
        s.done(); s.show()
    }

    private fun editTunnel() = editor(getString(R.string.service_cloudflare), getString(R.string.settings_tunnel_sheet_body)) { s ->
        val token = design.field(s.body, getString(R.string.settings_tunnel_token), cfg.tunnelToken, secret = true, supporting = getString(R.string.settings_tunnel_support))
        val save: () -> Boolean = { cfg.tunnelToken = token.value.trim(); applyServices(); saved(if (cfg.tunnelToken.isEmpty()) getString(R.string.settings_tunnel_disconnected) else getString(R.string.settings_tunnel_saved)); bind(); true }
        save
    }


    // --- settings search + guided online setup ----------------------------------------------

    private fun searchTitle(id: String): String = getString(when (id) {
        "online" -> R.string.online_title
        "publish" -> R.string.publish_title
        "home" -> R.string.home_title
        "onboarding" -> R.string.onboarding_redo
        "tailscale" -> R.string.settings_tailscale_setup
        "tunnel" -> R.string.service_cloudflare
        "dns" -> R.string.settings_dns
        "ssh" -> R.string.settings_ssh_port
        "ssh_keys" -> R.string.settings_ssh_keys
        "password" -> R.string.settings_dashboard_password
        "language" -> R.string.settings_language
        "theme" -> R.string.settings_theme
        "dock" -> R.string.label_dock
        "autostart" -> R.string.settings_start_on_boot
        "mcp" -> R.string.settings_mcp
        "ai" -> R.string.module_ai
        "lock" -> R.string.settings_app_lock
        "background" -> R.string.settings_background
        "permissions" -> R.string.settings_permissions
        "storage" -> R.string.settings_storage
        "modules" -> R.string.modules_title
        "updates" -> R.string.settings_updates
        "health" -> R.string.health_title
        "repeater" -> R.string.settings_repeater
        "module_macropads" -> R.string.module_macropads
        "module_desktop" -> R.string.module_desktop
        "module_solver" -> R.string.module_solver
        "module_cluster" -> R.string.module_cluster
        "module_ddns" -> R.string.module_ddns
        "module_domains" -> R.string.module_domains
        "module_deploys" -> R.string.module_deploys
        "module_documents" -> R.string.module_documents
        "module_databases" -> R.string.module_databases
        "module_firewall" -> R.string.module_firewall
        "module_backup" -> R.string.module_backup
        "module_wol" -> R.string.module_wol
        "module_network" -> R.string.module_network
        "module_mail" -> R.string.module_mail
        "module_camera" -> R.string.module_camera
        else -> R.string.service_web
    })

    private fun showSearchResults(container: android.widget.LinearLayout, query: String) {
        container.removeAllViews()
        if (query.isBlank()) return
        val found = OnlineSetupCore.search(query)
        if (found.isEmpty()) {
            container.addView(design.text(getString(R.string.settings_search_none),
                TypeStyle.BodyMedium, p.onSurfaceVariant), design.lp(top = Space.SM, start = Space.LG))
            return
        }
        val group = design.group(container)
        for (entry in found) {
            group.item(design.listRow(Icon.Search, searchTitle(entry.id), null) { openSetting(entry.id) }.view)
        }
    }

    private fun openSetting(id: String) {
        when (id) {
            "online" -> onlineSheet()
            "publish" -> openPublish()
            "home" -> homeSheet()
            "onboarding" -> startActivity(Intent(this, OnboardingActivity::class.java)
                .putExtra(OnboardingActivity.EXTRA_REDO, true))
            "tailscale" -> onlineSheet()
            "tunnel" -> editTunnel()
            "dns" -> editDns()
            "ssh" -> editSshPort()
            "ssh_keys" -> editKeys()
            "password" -> editPassword()
            "ai", "modules", "dock", "health" ->
                startActivity(Intent(this, ModulesActivity::class.java))
            "mcp", "lock", "repeater" -> {
                val module = when (id) { "mcp" -> "mcp"; "lock" -> "applock"; else -> "repeater" }
                val target = searchTargets[id]
                if (cfg.moduleInstalled(module) && target != null) {
                    target.requestRectangleOnScreen(android.graphics.Rect(0, 0, target.width, target.height), false)
                } else startActivity(Intent(this, ModulesActivity::class.java))
            }
            "updates" -> startActivity(Intent(this, NativeUpdateActivity::class.java))
            else -> if (id.startsWith("module_")) startActivity(Intent(this, ModulesActivity::class.java))
            else searchTargets[id]?.let { target ->
                target.requestRectangleOnScreen(android.graphics.Rect(0, 0, target.width, target.height), false)
            }
        }
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { design.snackbar(url) }
    }

    /** Public (Funnel) exposure is explicit: a destructive-style confirmation before it is applied. */
    private fun confirmFunnel(go: () -> Unit) {
        design.confirm(getString(R.string.online_funnel_confirm_title), getString(R.string.online_funnel_confirm_body),
            getString(R.string.online_funnel_confirm_action), destructive = true) { go() }
    }

    /**
     * Guided online setup in one sheet: connect Tailscale, choose how the
     * dashboard is published (Tailnet only by default; Funnel is public), and
     * see/copy the ready address with live status and explained errors.
     */
    private fun onlineSheet() {
        val s = design.sheet(getString(R.string.online_title), getString(R.string.online_sheet_body))
        var mode = OnlineSetupCore.serveMode(cfg.tailscaleServe)

        s.body.addView(design.text(getString(R.string.online_what_is), TypeStyle.BodyMedium, p.onSurfaceVariant), design.lp(top = Space.SM))
        s.body.addView(design.text(getString(R.string.online_step1), TypeStyle.TitleMedium), design.lp(top = Space.LG))
        s.body.addView(design.text(getString(R.string.online_step1_body), TypeStyle.BodyMedium, p.onSurfaceVariant), design.lp(top = Space.XS))
        val host = design.field(s.body, getString(R.string.settings_device_name), cfg.tailscaleHostname)
        val key = design.field(s.body, getString(R.string.settings_auth_key), cfg.tailscaleAuthKey, secret = true,
            supporting = OnlineUi.keySupport(design, cfg.tailscaleAuthKey))
        val connectRow = FlowLayout(this, design.dp(Space.SM), design.dp(Space.SM))
        connectRow.addView(design.button(getString(R.string.online_connect), ButtonKind.Filled, Icon.Nodes) {
            host.error(null)
            val value = host.value.trim().lowercase()
            if (!PhoneSettings.validHostname(value)) { host.error(getString(R.string.settings_hostname_error)); return@button }
            cfg.tailscaleHostname = value
            cfg.tailscaleAuthKey = key.value.trim()
            cfg.tailscaleEnabled = true
            if (ServerService.active) ServerService.restart(this) else ServerService.start(this)
            bind()
            s.snackbar(getString(R.string.online_status_waiting))
        })
        connectRow.addView(design.button(getString(R.string.online_get_key), ButtonKind.Outlined, Icon.Key) {
            openUrl(OnlineSetupCore.CONSOLE_KEYS)
        })
        s.body.addView(connectRow, design.lp(top = Space.MD))

        s.body.addView(design.text(getString(R.string.online_step2), TypeStyle.TitleMedium), design.lp(top = Space.XL))
        s.body.addView(design.text(getString(R.string.online_step2_body), TypeStyle.BodyMedium, p.onSurfaceVariant), design.lp(top = Space.XS))
        OnlineUi.serveChooser(design, s.body, mode) { mode = it }
        val publishButton = design.button(getString(R.string.online_publish), ButtonKind.Tonal, Icon.Globe) {
            val stored = OnlineSetupCore.serveMode(cfg.tailscaleServe)
            val publish: () -> Unit = {
                cfg.tailscaleServe = OnlineSetupCore.serveValue(mode)
                if (!cfg.tailscaleEnabled) cfg.tailscaleEnabled = true
                if (ServerService.active) {
                    // Apply to the running daemon; a restart also works but drops every service.
                    Thread({ runCatching { Tailscale(Paths(applicationContext), cfg).apply() } }, "tailscale-online").start()
                } else ServerService.start(this)
                bind()
                s.snackbar(getString(R.string.online_status_waiting))
            }
            if (OnlineSetupCore.needsFunnelConfirm(mode, stored)) confirmFunnel(publish) else publish()
        }
        publishButton.isEnabled = false
        s.body.addView(publishButton, design.lp(top = Space.MD))
        val publishHint = design.text(getString(R.string.online_publish_hint), TypeStyle.BodySmall, p.onSurfaceVariant)
        s.body.addView(publishHint, design.lp(top = Space.XS))

        s.body.addView(design.text(getString(R.string.online_step3), TypeStyle.TitleMedium), design.lp(top = Space.XL))
        val statusText = design.text(getString(R.string.online_status_waiting), TypeStyle.BodyMedium, p.onSurfaceVariant)
        s.body.addView(statusText, design.lp(top = Space.XS))
        val addressText = design.text("", TypeStyle.BodyLarge).apply { setTextIsSelectable(true) }
        s.body.addView(addressText, design.lp(top = Space.SM))
        val problemText = design.text("", TypeStyle.BodyMedium, p.error)
        problemText.visibility = View.GONE
        s.body.addView(problemText, design.lp(top = Space.SM))
        var readyAddress: String? = null
        var loginUrl: String? = null
        val actionRow = FlowLayout(this, design.dp(Space.SM), design.dp(Space.SM))
        val copyButton = design.button(getString(R.string.online_copy_address), ButtonKind.Tonal, Icon.Copy) {
            readyAddress?.let { design.copy(getString(R.string.online_title), it, host = s.frame) }
        }
        val loginButton = design.button(getString(R.string.online_login_link), ButtonKind.Tonal, Icon.OpenExternal) {
            loginUrl?.let { openUrl(it) }
        }
        val consoleButton = design.button(getString(R.string.online_open_console), ButtonKind.Tonal, Icon.OpenExternal) {
            openUrl(OnlineSetupCore.CONSOLE_DNS)
        }
        actionRow.addView(copyButton)
        actionRow.addView(loginButton)
        actionRow.addView(consoleButton)
        s.body.addView(actionRow, design.lp(top = Space.MD))
        copyButton.visibility = View.GONE; loginButton.visibility = View.GONE; consoleButton.visibility = View.GONE

        fun refresh() {
            if (!cfg.tailscaleEnabled) {
                statusText.text = getString(R.string.online_status_off)
                addressText.text = ""; problemText.visibility = View.GONE
                copyButton.visibility = View.GONE; loginButton.visibility = View.GONE; consoleButton.visibility = View.GONE
                publishButton.isEnabled = false; publishHint.visibility = View.VISIBLE
                return
            }
            Thread({
                val status = runCatching { Tailscale(Paths(applicationContext), cfg).status() }.getOrNull()
                ui.post {
                    if (status == null) { statusText.text = getString(R.string.online_status_waiting); return@post }
                    val state = status.optString("state")
                    val running = state == "Running"
                    val dns = status.optString("dnsName")
                    val ips = status.optJSONArray("ips")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty()
                    val addresses = OnlineSetupCore.addresses(dns, ips, OnlineSetupCore.serveMode(cfg.tailscaleServe), running)
                    readyAddress = addresses.firstOrNull()
                    loginUrl = status.optString("authUrl").ifEmpty { null }
                    publishButton.isEnabled = running
                    publishHint.visibility = if (running) View.GONE else View.VISIBLE
                    statusText.text = when {
                        running -> getString(R.string.online_status_connected, dns.ifEmpty { cfg.tailscaleHostname }, status.optInt("peersOnline"))
                        OnlineSetupCore.needsLogin(state) -> getString(R.string.online_status_login)
                        else -> getString(R.string.online_status_waiting)
                    }
                    addressText.text = addresses.joinToString("\n")
                    val error = if (status.isNull("error")) null else status.optString("error").ifEmpty { null }
                    val problem = OnlineSetupCore.problem(error)
                    problemText.text = when (problem) {
                        OnlineSetupCore.Problem.HTTPS_CERTIFICATES -> getString(R.string.online_problem_https)
                        OnlineSetupCore.Problem.FUNNEL_DISABLED -> getString(R.string.online_problem_funnel)
                        OnlineSetupCore.Problem.AUTH_KEY -> getString(R.string.online_problem_key)
                        OnlineSetupCore.Problem.NONE -> ""
                        else -> getString(R.string.online_problem_generic, error.orEmpty())
                    }
                    problemText.visibility = if (problem == OnlineSetupCore.Problem.NONE) View.GONE else View.VISIBLE
                    consoleButton.visibility = if (problem == OnlineSetupCore.Problem.HTTPS_CERTIFICATES) View.VISIBLE else View.GONE
                    copyButton.visibility = if (readyAddress != null) View.VISIBLE else View.GONE
                    loginButton.visibility = if (loginUrl != null && !running) View.VISIBLE else View.GONE
                }
            }, "tailscale-status").start()
        }
        s.body.addView(design.button(getString(R.string.online_refresh), ButtonKind.Outlined, Icon.Refresh) { refresh() },
            design.lp(top = Space.MD))
        val poll = object : Runnable {
            override fun run() { refresh(); ui.postDelayed(this, 4000) }
        }
        s.onClosed = { ui.removeCallbacks(poll); bind() }
        s.done()
        s.show()
        ui.post(poll)
    }

    // --- MCP --------------------------------------------------------------------------------

    private fun tokenSheet() {
        val s = design.sheet(getString(R.string.settings_mcp_token), getString(R.string.settings_mcp_token_sheet_body))
        val token = design.field(s.body, getString(R.string.settings_token), cfg.mcpToken, secret = true, mono = true)
        token.edit.isFocusable = false; token.edit.isLongClickable = false
        val ip = Device.localIps().firstOrNull()
        val endpoint = ip?.let { "http://$it:${cfg.dashboardPort}/mcp" }
        if (endpoint != null) {
            s.body.addView(design.text(getString(R.string.settings_endpoint), TypeStyle.LabelLarge, p.onSurfaceVariant), design.lp(top = Space.LG, start = 4))
            s.body.addView(design.text(endpoint, TypeStyle.BodyLarge).apply { setTextIsSelectable(true) }, design.lp(top = Space.XS, start = 4))
        }
        val actions = FlowLayout(this, design.dp(Space.SM), 0)
        actions.addView(design.button(getString(R.string.settings_copy_token), ButtonKind.Tonal, Icon.Copy) { design.copy(getString(R.string.settings_mcp_token), cfg.mcpToken, sensitive = true, host = s.frame) })
        if (endpoint != null) actions.addView(design.button(getString(R.string.settings_copy_endpoint), ButtonKind.Outlined, Icon.Copy) { design.copy(getString(R.string.settings_endpoint), endpoint, host = s.frame) })
        actions.addView(design.button(getString(R.string.settings_new_token), ButtonKind.DangerText, Icon.Refresh) {
            design.confirm(getString(R.string.settings_new_token_title), getString(R.string.settings_new_token_body), getString(R.string.settings_new_token), destructive = true) {
                cfg.mcpToken = McpCore.newToken()
                token.edit.setText(cfg.mcpToken)
                s.snackbar(getString(R.string.settings_new_token_made))
            }
        })
        s.body.addView(actions, design.lp(top = Space.LG))
        s.done()
        s.show()
    }

    // --- app lock ---------------------------------------------------------------------------

    private fun setPin(change: Boolean) {
        val s = design.sheet(if (change) getString(R.string.settings_change_pin) else getString(R.string.settings_set_pin), getString(R.string.settings_pin_sheet_body))
        val current = if (change) design.field(s.body, getString(R.string.settings_current_pin), "", secret = true, numeric = true) else null
        val pin = design.field(s.body, getString(R.string.settings_new_pin), "", secret = true, numeric = true)
        val again = design.field(s.body, getString(R.string.settings_confirm_pin), "", secret = true, numeric = true)
        var done = false
        s.actions(if (change) getString(R.string.settings_change_pin) else getString(R.string.settings_turn_on)) {
            listOfNotNull(current, pin, again).forEach { it.error(null) }
            val wait = AppLock.waitMs(this)
            when {
                current != null && wait > 0 -> { current.error(getString(R.string.settings_pin_wait, (wait + 999) / 1000)); false }
                current != null && !AppLock.tryPin(this, current.value) -> { current.error(getString(R.string.settings_wrong_pin)); current.edit.setText(""); false }
                !AppLockCore.validPin(pin.value) -> { pin.error(getString(R.string.settings_pin_format)); false }
                pin.value != again.value -> { again.error(getString(R.string.settings_pin_mismatch)); again.edit.setText(""); false }
                else -> {
                    AppLock.setPin(this, pin.value)
                    done = true
                    design.snackbar(if (change) getString(R.string.settings_pin_changed) else getString(R.string.settings_app_lock_on))
                    true
                }
            }
        }
        s.onClosed = { bind(); if (!done && !change) lock.set(false) }
        s.show()
    }

    private fun removePin() {
        val s = design.sheet(getString(R.string.settings_lock_off_title), getString(R.string.settings_lock_off_body))
        val pin = design.field(s.body, getString(R.string.settings_pin), "", secret = true, numeric = true)
        s.actions(getString(R.string.settings_turn_off), ButtonKind.Danger) {
            pin.error(null)
            val wait = AppLock.waitMs(this)
            when {
                wait > 0 -> { pin.error(getString(R.string.settings_pin_wait, (wait + 999) / 1000)); false }
                !AppLock.tryPin(this, pin.value) -> { pin.error(getString(R.string.settings_wrong_pin)); pin.edit.setText(""); false }
                else -> { AppLock.clearPin(this); design.snackbar(getString(R.string.settings_app_lock_off)); true }
            }
        }
        s.onClosed = { bind() }
        s.show()
    }

    // --- access -----------------------------------------------------------------------------

    private fun editPassword() = editor(getString(R.string.settings_dashboard_password), getString(R.string.settings_password_sheet_body)) { s ->
        val password = design.field(s.body, getString(R.string.settings_new_password), "", secret = true, supporting = getString(R.string.settings_password_support))
        val confirm = design.field(s.body, getString(R.string.settings_confirm_password), "", secret = true)
        val save: () -> Boolean = {
            listOf(password, confirm).forEach { it.error(null) }
            val value = password.value
            when {
                !PhoneSettings.validPassword(value) -> { password.error(getString(R.string.settings_password_error)); false }
                value != confirm.value -> { confirm.error(getString(R.string.settings_password_mismatch)); false }
                else -> { Dashboard.changePasswordFromPhone(this, value); design.snackbar(getString(R.string.settings_password_changed)); true }
            }
        }
        save
    }

    private fun editKeys() = editor(getString(R.string.settings_ssh_keys), getString(R.string.settings_ssh_keys_sheet_body)) { s ->
        val paths = Paths(this)
        val keys = design.field(s.body, getString(R.string.settings_authorized_keys), paths.authorizedKeys.takeIf { it.exists() }?.readText().orEmpty(),
            multiline = true, mono = true, hint = "ssh-ed25519 AAAA… you@laptop", supporting = getString(R.string.settings_keys_support))
        val save: () -> Boolean = save@{
            keys.error(null)
            val value = keys.value.trim()
            if (value.contains("PRIVATE KEY")) { keys.error(getString(R.string.settings_keys_private)); return@save false }
            paths.authorizedKeys.parentFile!!.mkdirs()
            val tmp = File(paths.authorizedKeys.path + ".phone.tmp")
            tmp.writeText(if (value.isEmpty()) "" else "$value\n")
            check(tmp.renameTo(paths.authorizedKeys)) { getString(R.string.settings_keys_error) }
            design.snackbar(getString(R.string.settings_keys_saved))
            true
        }
        save
    }

    override fun onDestroy() { ui.removeCallbacksAndMessages(null); super.onDestroy() }

}
