package dev.homedroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle

/**
 * The single Modules section: every optional extra, installable and removable
 * (data kept), in one place. The lean core (server, store, online) has no
 * entry here; installed modules open from their card. See docs/MODULES.md.
 */
class ModulesActivity : MobileActivity() {
    private lateinit var cfg: Config

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)
        val page = design.page(ModulesActivity::class.java, getString(R.string.modules_title),
            subtitle = getString(R.string.modules_body))
        val group = design.group(page)
        for (module in ModulesCore.OPTIONAL) group.item(moduleCard(module))
        if (savedInstanceState == null) design.enter(page)
    }

    private fun name(id: String): String = getString(when (id) {
        "dock" -> R.string.module_dock; "macropads" -> R.string.module_macropads
        "desktop" -> R.string.module_desktop; "repeater" -> R.string.module_repeater
        "solver" -> R.string.module_solver; "ai" -> R.string.module_ai
        "cluster" -> R.string.module_cluster; "ddns" -> R.string.module_ddns
        "domains" -> R.string.module_domains; "deploys" -> R.string.module_deploys
        "documents" -> R.string.module_documents; "databases" -> R.string.module_databases
        "firewall" -> R.string.module_firewall; "diagnostics" -> R.string.module_diagnostics
        "backup" -> R.string.module_backup; "terminal" -> R.string.module_terminal
        "wol" -> R.string.module_wol; "network" -> R.string.module_network
        "mcp" -> R.string.module_mcp; "mail" -> R.string.module_mail
        "camera" -> R.string.module_camera; else -> R.string.module_applock
    })

    private fun body(id: String): String = getString(when (id) {
        "dock" -> R.string.module_dock_body; "macropads" -> R.string.module_macropads_body
        "desktop" -> R.string.module_desktop_body; "repeater" -> R.string.module_repeater_body
        "solver" -> R.string.module_solver_body; "ai" -> R.string.module_ai_body
        "cluster" -> R.string.module_cluster_body; "ddns" -> R.string.module_ddns_body
        "domains" -> R.string.module_domains_body; "deploys" -> R.string.module_deploys_body
        "documents" -> R.string.module_documents_body; "databases" -> R.string.module_databases_body
        "firewall" -> R.string.module_firewall_body; "diagnostics" -> R.string.module_diagnostics_body
        "backup" -> R.string.module_backup_body; "terminal" -> R.string.module_terminal_body
        "wol" -> R.string.module_wol_body; "network" -> R.string.module_network_body
        "mcp" -> R.string.module_mcp_body; "mail" -> R.string.module_mail_body
        "camera" -> R.string.module_camera_body; else -> R.string.module_applock_body
    })

    private fun icon(id: String): Icon = when (id) {
        "dock" -> Icon.Dock; "macropads" -> Icon.Keypad; "desktop" -> Icon.Phone
        "repeater" -> Icon.Wifi; "solver" -> Icon.Shield; "ai" -> Icon.Sparkle
        "cluster" -> Icon.Nodes; "ddns" -> Icon.Cloud; "domains" -> Icon.Globe
        "deploys" -> Icon.Layers; "documents" -> Icon.Folder; "databases" -> Icon.Storage
        "firewall" -> Icon.Shield; "diagnostics" -> Icon.Heart; "backup" -> Icon.Download
        "terminal" -> Icon.Terminal; "wol" -> Icon.Power; "network" -> Icon.Network
        "mcp" -> Icon.Plug; "mail" -> Icon.Mail; "camera" -> Icon.Camera
        else -> Icon.Lock
    }

    private fun running(id: String): Boolean = when (id) {
        "ai" -> AiConfig(this).enabled
        "camera" -> CameraService.instance != null
        "repeater" -> cfg.repeaterEnabled
        "solver" -> cfg.solverEnabled
        "wol" -> cfg.wolEnabled
        "mcp" -> cfg.mcpEnabled
        "terminal" -> cfg.sshEnabled
        "applock" -> AppLock.enabled(this)
        else -> false
    }

    private fun moduleCard(module: ModulesCore.Module): android.view.View {
        val installed = cfg.moduleInstalled(module.id)
        val state = when (ModulesCore.state(installed, running(module.id))) {
            "running" -> getString(R.string.modules_running)
            "installed" -> getString(R.string.modules_installed)
            else -> getString(R.string.modules_not_installed)
        }
        val card = design.column()
        card.addView(design.listRow(icon(module.id), name(module.id), body(module.id),
            Trailing.None, value = state).view)
        val actions = design.row().apply {
            setPadding(design.dp(Space.MD), 0, design.dp(Space.MD), design.dp(Space.SM))
        }
        if (!installed) {
            actions.addView(design.button(getString(R.string.modules_install), ButtonKind.Filled,
                Icon.Download, compact = true) { install(module) }, design.lp(-2, -2))
        } else {
            actions.addView(design.button(getString(R.string.modules_open), ButtonKind.Tonal,
                Icon.OpenExternal, compact = true) { open(module) }, design.lp(-2, -2, end = Space.SM))
            actions.addView(design.button(getString(R.string.modules_remove), ButtonKind.Text,
                Icon.Trash, compact = true) { remove(module) }, design.lp(-2, -2))
        }
        card.addView(actions)
        return card
    }

    private fun install(module: ModulesCore.Module) {
        design.confirm(getString(R.string.module_install_title, name(module.id)),
            getString(R.string.module_install_body), getString(R.string.module_install_action)) {
            cfg.setModuleInstalled(module.id, true)
            applyChange(module.id)
        }
    }

    private fun remove(module: ModulesCore.Module) {
        design.confirm(getString(R.string.modules_remove_title, name(module.id)),
            getString(R.string.modules_remove_body), getString(R.string.modules_remove),
            destructive = true) {
            cfg.setModuleInstalled(module.id, false)
            if (module.id == "camera") CameraService.stop(this)
            applyChange(module.id)
        }
    }

    /** Server-side modules start/stop with the server; phone-only ones just redraw. */
    private fun applyChange(id: String) {
        if (id !in setOf("dock", "macropads", "diagnostics", "applock") && ServerService.running) {
            ServerService.restart(this)
        }
        recreate()
    }

    private fun open(module: ModulesCore.Module) {
        when (module.id) {
            "dock" -> DockActivity.open(this)
            "macropads" -> MacroPadActivity.open(this)
            "diagnostics" -> startActivity(Intent(this, DiagnosticsActivity::class.java))
            "applock" -> startActivity(Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_FOCUS, "lock"))
            "solver" -> DashboardActivity.open(this, "modules")
            "camera" -> openCamera()
            else -> DashboardActivity.open(this, module.tab ?: "modules")
        }
    }
    /** IPCam capture is armed on the phone itself (camera/mic permission), then managed in the panel. */
    private fun openCamera() {
        val permissions = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (CameraService.instance == null) {
            if (permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) armCamera()
            else requestPermissions(permissions, 2)
        }
        DashboardActivity.open(this, "camera")
    }

    private fun armCamera() {
        cfg.cameraEnabled = true
        try { CameraService.arm(this) } catch (e: Exception) {
            design.snackbar(getString(R.string.home_camera_error, e.message.orEmpty()), long = true)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2 && grantResults.size == 2 &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }) armCamera()
    }
}
