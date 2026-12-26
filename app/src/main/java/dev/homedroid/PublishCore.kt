package dev.homedroid

import org.json.JSONObject

/**
 * Pure logic for the guided "publish a site" flow and the Cloudflare Quick
 * Tunnel: reach choices, reserved ports, target resolution, ready-to-copy
 * addresses and reading the temporary address out of cloudflared's log.
 * No Android imports, so JVM tests cover it.
 *
 * A quick tunnel never points at a service port directly: cloudflared talks
 * to a dedicated loopback listener in Caddy ([QUICK_LISTENER_PORT]), so the
 * web firewall and the access log apply to public visitors exactly as they
 * do to a named domain, and the dashboard is never reachable through it.
 */
object PublishCore {
    /** Loopback-only Caddy listener that fronts the quick tunnel. */
    const val QUICK_LISTENER_PORT = 18080
    const val QUICK_SERVICE = "cloudflared-quick"

    enum class Reach { HOME, TAILSCALE, QUICK, DOMAIN }

    fun reach(value: String?): Reach? = when (value?.trim()?.lowercase()) {
        "home" -> Reach.HOME
        "tailscale" -> Reach.TAILSCALE
        "quick" -> Reach.QUICK
        "domain" -> Reach.DOMAIN
        else -> null
    }

    fun reachValue(reach: Reach): String = reach.name.lowercase()

    /** Public reaches need an explicit warning/confirmation in the UI. */
    fun isPublic(reach: Reach): Boolean = reach == Reach.QUICK || reach == Reach.DOMAIN

    /**
     * Ports a published target may never use: ServerDroid's own (dashboard,
     * cluster, web hosting, Caddy admin, the quick listener itself) plus the
     * caller's live ones (SSH, terminal, AI, Tailscale proxy). The first
     * three match [DomainsCore.target] so both flows refuse the same ports.
     */
    fun reservedPorts(extra: Collection<Int> = emptyList()): Set<Int> =
        setOf(8080, 8800, 8801, 2019, QUICK_LISTENER_PORT) + extra.filter { it in 1..65535 }

    /**
     * A publish target, validated like a domain target (same shapes:
     * app/deploy/static/port) with the reserved-port rule on top. A static
     * folder is fine: Caddy serves it, it is not a port the user typed.
     */
    fun target(o: JSONObject?, reserved: Set<Int>): Result<JSONObject> {
        val t = DomainsCore.target(o).getOrElse { return Result.failure(it) }
        if (t.optString("type") == "port" && t.optInt("port") in reserved) {
            return Result.failure(IllegalArgumentException(
                "Port ${t.optInt("port")} is one of ServerDroid's own; pick the service's own port"))
        }
        return Result.success(t)
    }

    /**
     * The local port a target answers on, or null when it is gone/unknown.
     * Static folders answer through Caddy's web port ([webPort]); everything
     * else is the service's own port from the catalog/deployment data, never
     * a per-app branch.
     */
    fun resolvePort(
        target: JSONObject?,
        appPorts: Map<String, Int>,
        deployPorts: Map<String, Int>,
        webPort: Int = 8080,
    ): Int? {
        if (target == null) return null
        return when (target.optString("type")) {
            "app" -> appPorts[target.optString("id")]?.takeIf { it in 1..65535 }
            "deploy" -> deployPorts[target.optString("id")]?.takeIf { it in 1..65535 }
            "static" -> webPort
            "port" -> target.optInt("port").takeIf { it in 1..65535 }
            else -> null
        }
    }

    /** Path suffix for a static folder target; empty for everything else. */
    fun pathSuffix(target: JSONObject?): String {
        if (target?.optString("type") != "static") return ""
        val path = target.optString("path").trim('/')
        return if (path.isEmpty()) "/" else "/$path/"
    }

    /**
     * The ready-to-copy address for [reach], or null when that reach is not
     * available yet (no LAN address, Tailscale not connected, quick tunnel
     * still starting, no domain chosen). Never invents an address: every
     * part must have been reported by the phone, Tailscale or cloudflared.
     */
    fun address(
        reach: Reach,
        target: JSONObject?,
        port: Int?,
        lanIp: String?,
        tailscaleDns: String?,
        tailscaleIp: String?,
        quickUrl: String?,
        domainHost: String?,
    ): String? {
        val suffix = pathSuffix(target)
        return when (reach) {
            Reach.HOME -> {
                val ip = lanIp?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                val p = port ?: return null
                "http://$ip:$p$suffix"
            }
            Reach.TAILSCALE -> {
                val host = tailscaleDns?.trim()?.trimEnd('.')?.takeIf { it.endsWith(".ts.net") }
                    ?: tailscaleIp?.trim()?.takeIf { it.startsWith("100.") }
                    ?: return null
                val p = port ?: return null
                "http://$host:$p$suffix"
            }
            // The quick address already fronts this exact target through the
            // Caddy listener, so no port or folder path is appended.
            Reach.QUICK -> quickUrl?.takeIf { parseQuickUrl(it) == it }
            // A named domain serves the folder itself as its document root
            // (Domains.resolve), so the address is the domain root, like QUICK.
            Reach.DOMAIN -> DomainsCore.host(domainHost.orEmpty())?.let {
                "https://$it" + if (suffix.isEmpty()) "" else "/"
            }
        }
    }

    private val QUICK_URL = Regex("""https://[a-z0-9]+(?:-[a-z0-9]+)+\.trycloudflare\.com(?![a-z0-9.-])""")

    /**
     * The temporary address in one cloudflared log line, or null. Quick
     * tunnel names always contain a hyphen (words-words), which keeps
     * api.trycloudflare.com and documentation links out; the lookahead keeps
     * lookalike hosts (…trycloudflare.com.attacker.io) out.
     */
    fun parseQuickUrl(line: String): String? =
        QUICK_URL.find(line.take(2000))?.value

    /** The newest temporary address in [lines] (a restart appends a new one). */
    fun latestQuickUrl(lines: List<String>): String? =
        lines.asReversed().firstNotNullOfOrNull { parseQuickUrl(it) }

    /**
     * cloudflared argv for a quick tunnel to the Caddy listener. Fixed argv,
     * no shell, no token: anyone with the address reaches the target until
     * it is turned off, and the address changes on every restart.
     */
    fun quickCommand(exe: String): List<String> = listOf(
        exe, "tunnel", "--no-autoupdate", "--url", "http://127.0.0.1:$QUICK_LISTENER_PORT",
    )
}
