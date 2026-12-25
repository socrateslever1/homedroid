package dev.homedroid

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Typeface

/** Local diagnostics; no automatic sharing or transmission of logs. */
class DiagnosticsActivity : MobileActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var vitals: TextView
    private lateinit var services: LinearLayout
    private var signature = ""
    private val tick = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 3000) }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Config(this).moduleInstalled("diagnostics")) { finish(); return }
        val page = design.page(title = getString(R.string.health_title), subtitle = getString(R.string.health_subtitle), back = true)
        val card = design.card()
        status = design.text("", TypeStyle.TitleLarge)
        vitals = design.text("", TypeStyle.BodyMedium, design.p.onSurfaceVariant)
        card.addView(status)
        card.addView(vitals, design.lp(top = Space.SM))
        page.addView(card)
        val cfg = Config(this)
        val options = design.group(page, getString(R.string.health_options))
        options.item(design.switchRow(Icon.Bell, getString(R.string.health_alert_channel), getString(R.string.health_alert_body), cfg.healthAlerts) { cfg.healthAlerts = it }.view)
        options.item(design.switchRow(Icon.Refresh, getString(R.string.health_recovery), getString(R.string.health_recovery_body), cfg.healthRecovery) { cfg.healthRecovery = it }.view)
        page.addView(design.header(getString(R.string.home_services), getString(R.string.health_service_hint)))
        services = design.column()
        page.addView(services)
        page.addView(design.text(getString(R.string.health_log_privacy), TypeStyle.BodySmall, design.p.onSurfaceVariant), design.lp(top = Space.SM))
        page.addView(design.button(getString(R.string.home_service_logs), icon = Icon.Logs) { logs() }, design.lp(top = Space.SM))
        refresh()
        if (savedInstanceState == null) design.enter(page)
    }
    override fun onResumeUnlocked() { handler.removeCallbacks(tick); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }

    private fun refresh() {
        val d = Device(this)
        val owner = ServerService.supervisor
        status.text = getString(if (owner != null) R.string.health_running else R.string.health_stopped)
        val warnings = DeviceWarnings.detect(d.batteryTempC, d.batteryPercent, d.charging, d.storageFreeMb, d.ramFreeMb, d.ramTotalMb)
        val battery = if (d.batteryPercent in 0..100) d.batteryPercent.toString() + "%" else "—"
        val temp = if (d.batteryTempC > 0f) d.batteryTempC.toString() + " °C" else "—"
        vitals.text = getString(R.string.health_metrics, battery, temp, d.ramFreeMb, d.ramTotalMb, d.storageFreeMb) +
            "\n" + if (warnings.isEmpty()) getString(R.string.health_no_warnings) else warnings.joinToString(" · ") { getString(ServerDiagnostics.label(it)) }
        val apps = Apps(this, Paths(this)).installed().associateBy { it.id }
        val rows = owner?.daemons.orEmpty().map { daemon ->
            val app = apps.values.firstOrNull { daemon.spec.name in it.serviceNames }
            val ready = app?.let { StoreHealth.ready(owner, it) }
            val label = when (daemon.state) {
                Supervisor.State.RUNNING -> when (ready) {
                    true -> R.string.health_responding
                    false -> R.string.health_no_response
                    null -> R.string.health_process_running
                }
                Supervisor.State.STARTING -> R.string.health_starting
                Supervisor.State.BACKOFF -> R.string.health_restarting
                Supervisor.State.STOPPED -> R.string.health_stopped
            }
            Triple(daemon, label, app?.name ?: daemon.spec.name)
        }
        val next = rows.joinToString("|") { (daemon, label, _) -> daemon.spec.name + ":" + label + ":" + daemon.restarts }
        if (signature == next && services.childCount > 0) return
        signature = next
        services.removeAllViews()
        if (rows.isEmpty()) services.addView(design.text(getString(R.string.home_no_services), TypeStyle.BodyMedium))
        for ((daemon, label, name) in rows) {
            val card = design.card()
            card.addView(design.text(name + if (name != daemon.spec.name) " · " + daemon.spec.name else "", TypeStyle.TitleSmall))
            card.addView(design.text(getString(label) + " · " + getString(R.string.health_restarts, daemon.restarts), TypeStyle.BodyMedium, design.p.onSurfaceVariant))
            card.addView(design.button(getString(R.string.logs), ButtonKind.Tonal, Icon.Logs) { showLog(daemon.spec.name) }, design.lp(top = Space.SM))
            services.addView(card)
        }
    }
    private fun logs() {
        val daemons = ServerService.supervisor?.daemons.orEmpty()
        if (daemons.isEmpty()) { design.snackbar(getString(R.string.home_no_activity)); return }
        val choices = listOf(getString(R.string.home_logs_all)) + daemons.map { it.spec.name }
        design.choose(getString(R.string.home_service_logs), choices.map { it to null }, -1, getString(R.string.home_logs_choose)) { i ->
            showLog(if (i == 0) null else choices[i])
        }
    }
    private fun showLog(name: String?) {
        val daemons = ServerService.supervisor?.daemons.orEmpty().filter { name == null || it.spec.name == name }
        val output = daemons.flatMap { d -> d.log.tail(if (name == null) 30 else 120).map { "[" + d.spec.name + "] " + it.take(2000) } }
            .joinToString("\n").takeLast(64000).ifEmpty { getString(R.string.home_no_activity) }
        val sheet = design.sheet(name ?: getString(R.string.home_service_logs), getString(R.string.health_log_privacy))
        sheet.body.addView(design.text(output, TypeStyle.BodySmall).apply {
            typeface = Typeface.MONOSPACE; setTextIsSelectable(true)
        }, design.lp(top = Space.SM))
        sheet.done(); sheet.show()
    }
}
