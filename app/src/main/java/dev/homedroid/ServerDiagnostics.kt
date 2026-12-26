package dev.homedroid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock

/** One instance per server service; network probes use the existing StoreHealth snapshot. */
class ServerDiagnostics(private val ctx: Context) {
    private val policy = RecoveryPolicy()
    private var owner: Supervisor? = null
    private var since = 0L
    private var warnings = emptySet<DeviceWarnings.Kind>()
    private var candidate = emptySet<DeviceWarnings.Kind>()
    private var samples = 0
    private var lastDownAt: Long? = null
    private var lastDownSet = emptySet<String>()

    fun recover(supervisor: Supervisor?, installed: List<AppDef>, enqueue: (Supervisor, String) -> Unit) {
        val now = SystemClock.elapsedRealtime()
        if (owner !== supervisor) { owner = supervisor; since = now; policy.resetFailures() }
        if (supervisor == null || Jobs.running) { policy.resetFailures(); return }
        val cfg = Config(ctx)
        for (app in installed) {
            if (app.id !in RecoveryPolicy.eligible) continue
            val daemon = supervisor.daemons.firstOrNull { it.spec.name == app.id }
            val enabled = cfg.healthRecovery && !cfg.isDisabled(app.id) && app.services.isEmpty() && daemon?.state == Supervisor.State.RUNNING
            if (policy.observe(app.id, now, now - since, StoreHealth.ready(supervisor, app), enabled)) enqueue(supervisor, app.id)
        }
        notifyDown(supervisor, installed, cfg, now)
    }

    /**
     * Home-server mode: one notification when enabled services stop
     * responding, debounced by [HomeServerCore.shouldAlertDown] so a restart
     * loop cannot spam. Recovery is silent; the supervisor keeps retrying.
     */
    @Synchronized
    private fun notifyDown(supervisor: Supervisor, installed: List<AppDef>, cfg: Config, now: Long) {
        if (!cfg.homeServerMode || !cfg.healthAlerts) return
        val down = installed
            .filter { !cfg.isDisabled(it.id) && it.openable && StoreHealth.ready(supervisor, it) == false }
            .map { it.name }.toSet()
        val memory = HomeServerCore.downMemory(down, lastDownAt, lastDownSet)
        lastDownAt = memory.first; lastDownSet = memory.second
        if (!HomeServerCore.shouldAlertDown(down, now - since, now, lastDownAt, lastDownSet)) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val local = AppLocale.wrap(ctx, cfg.language)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, local.getString(R.string.health_alert_channel), NotificationManager.IMPORTANCE_DEFAULT))
        if (nm.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val body = local.getString(R.string.home_down_body, down.sorted().joinToString(", "))
        val tap = PendingIntent.getActivity(ctx, DOWN_ID, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            nm.notify(DOWN_ID, Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(local.getString(R.string.home_down_title)).setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(tap)
                .setOnlyAlertOnce(true).setAutoCancel(true).build())
            lastDownAt = now; lastDownSet = down
        } catch (_: SecurityException) { }
    }

    @Synchronized fun checkDevice() {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!Config(ctx).healthAlerts) { nm.cancel(ID); warnings = emptySet(); candidate = emptySet(); samples = 0; return }
        val d = Device(ctx)
        val next = DeviceWarnings.detect(d.batteryTempC, d.batteryPercent, d.charging, d.storageFreeMb, d.ramFreeMb, d.ramTotalMb)
        if (next != candidate) { candidate = next; samples = 1 } else samples = (samples + 1).coerceAtMost(3)
        if (samples < 3 || next == warnings) return
        if (next.isEmpty()) { nm.cancel(ID); warnings = emptySet(); return }
        if (!nm.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val local = AppLocale.wrap(ctx, Config(ctx).language)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, local.getString(R.string.health_alert_channel), NotificationManager.IMPORTANCE_DEFAULT))
        if (nm.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val body = next.joinToString(" · ") { local.getString(label(it)) }
        val tap = PendingIntent.getActivity(ctx, ID, Intent(ctx, DiagnosticsActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            nm.notify(ID, Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(local.getString(R.string.health_alert_title)).setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(tap)
                .setOnlyAlertOnce(true).setAutoCancel(true).build())
            warnings = next
        } catch (_: SecurityException) { }
    }
    @Synchronized fun close() { ctx.getSystemService(NotificationManager::class.java).cancel(ID) }
    companion object {
        private const val CHANNEL = "server_health"
        private const val ID = 903
        private const val DOWN_ID = 904
        fun label(kind: DeviceWarnings.Kind): Int = when (kind) {
            DeviceWarnings.Kind.HEAT -> R.string.health_heat
            DeviceWarnings.Kind.BATTERY -> R.string.health_battery
            DeviceWarnings.Kind.STORAGE -> R.string.health_storage
            DeviceWarnings.Kind.MEMORY -> R.string.health_memory
        }
    }
}
