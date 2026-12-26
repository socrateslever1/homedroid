package dev.homedroid

import android.content.Context
import org.json.JSONObject

/**
 * Live quick-tunnel state. Deliberately in memory only: the target is
 * remembered in [Config] to prefill the guided flow, but a reboot, an app
 * update or stopping the server never republishes a site on its own with a
 * fresh public address nobody has seen. Turning it on is always one
 * explicit tap, and the address changes on every restart.
 */
object QuickTunnel {
    @Volatile var target: JSONObject? = null
        private set

    val enabled: Boolean get() = target != null

    @Synchronized fun enable(target: JSONObject) { this.target = target }
    @Synchronized fun disable() { target = null }
}

/** Shared publish-target plumbing for Services, Domains and the dashboard API. */
object Publish {
    /** Ports this phone must never publish, including its live service ports. */
    fun reserved(cfg: Config): Set<Int> = PublishCore.reservedPorts(
        listOf(cfg.sshPort, Terminal.port(cfg.sshPort), AiCore.PORT, AiCore.LOCAL_PORT,
            Tailscale.PROXY_PORT, Tailscale.DNS_PORT, ClusterState.PORT)
    )

    fun appPorts(apps: Apps): Map<String, Int> = apps.catalog.associate { it.id to it.port }

    fun deployPorts(deploys: Deploys): Map<String, Int> = deploys.all().associate { it.id to it.port }

    /** The upstream Caddy should front for [target], or why it cannot. */
    fun upstream(target: JSONObject, paths: Paths, apps: Apps, deploys: Deploys): Upstream =
        when (target.optString("type")) {
            "app" -> apps.catalog.firstOrNull { it.id == target.optString("id") }
                ?.let { Upstream.Proxy(it.port) } ?: Upstream.Missing("Unknown app")
            "deploy" -> deploys.get(target.optString("id"))
                ?.let { Upstream.Proxy(it.port) } ?: Upstream.Missing("The deployment no longer exists")
            "static" -> Upstream.Static(java.io.File(paths.www, target.optString("path")).path)
            "port" -> Upstream.Proxy(target.optInt("port"))
            else -> Upstream.Missing("No target")
        }

    /** The remembered target, validated again; null when absent or no longer valid. */
    fun remembered(cfg: Config): JSONObject? = try {
        cfg.quickTunnelTarget.takeIf { it.isNotBlank() }
            ?.let { PublishCore.target(JSONObject(it), reserved(cfg)).getOrNull() }
    } catch (_: Exception) { null }

    fun contextTarget(ctx: Context, paths: Paths): JSONObject? =
        QuickTunnel.target?.takeIf { Config(ctx).moduleInstalled("domains") }
}
