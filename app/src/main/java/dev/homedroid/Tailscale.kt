package dev.homedroid

import android.net.LocalSocket
import android.net.LocalSocketAddress
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Tailscale in userspace mode: joins the phone to a tailnet without root or a VPN slot.
 *
 * tailscaled forwards connections to the phone's Tailscale address to 127.0.0.1 on the same
 * port, so every module is reachable at 100.x.y.z:<port> (or <hostname>:<port> with MagicDNS).
 * DNS is the exception: an app can't listen on 53, so our tailscaled (patched, see
 * native/patches/tailscale-local-port-map.patch) sends port 53 to [DNS_PORT], where AdGuard
 * Home answers. Tailnet devices can then use the phone as their DNS server.
 * Settings are applied with `tailscale up --reset`, so the dashboard is the source of truth;
 * status is read straight from tailscaled's local API over its Unix socket.
 */
class Tailscale(private val p: Paths, private val c: Config) {
    val dir = File(p.root, "tailscale")
    private val socket = File(dir, "tailscaled.sock")
    private val authKeyFile = File(dir, "authkey")

    fun spec(): Spec {
        dir.mkdirs()
        val proxy = if (c.tailscaleProxy) listOf(
            "--socks5-server=127.0.0.1:$PROXY_PORT", "--outbound-http-proxy-listen=127.0.0.1:$PROXY_PORT",
        ) else emptyList()
        return Spec(
            "tailscaled",
            listOf(
                p.exe("tailscaled"), "--tun=userspace-networking", "--statedir=${dir.path}",
                "--socket=${socket.path}", "--port=0",
            ) + proxy,
            mapOf("TS_LOGS_DIR" to File(dir, "logs").path, "XDG_CACHE_HOME" to File(dir, "cache").path,
                "TS_LOCAL_PORT_MAP" to "53=$DNS_PORT"),
        )
    }

    /** Runs the CLI (tailscaled answers to the name "tailscale"); returns exit code and output. */
    private fun cli(args: List<String>, timeoutS: Long = 30): Pair<Int, String> {
        val proc = ProcessBuilder(listOf(File(p.bin, "tailscale").path, "--socket=${socket.path}") + args)
            .redirectErrorStream(true).apply { environment().putAll(p.env()) }.start()
        val out = StringBuilder()
        val reader = Thread { proc.inputStream.bufferedReader().forEachLine { synchronized(out) { out.appendLine(it) } } }
            .apply { isDaemon = true; start() }
        val done = proc.waitFor(timeoutS, TimeUnit.SECONDS)
        if (!done) proc.destroy()
        reader.join(1000)
        return (if (done) proc.exitValue() else -1) to synchronized(out) { out.toString().trim() }
    }

    /**
     * Applies the saved settings. Without an auth key this starts an interactive login: the
     * URL shows up in [status] for the user to open. Returns an error message, or null.
     */
    fun apply(): String? = synchronized(LOCK) {
        if (!waitForSocket()) return remember("tailscaled isn't running")
        val key = c.tailscaleAuthKey
        if (key.isNotEmpty()) {
            authKeyFile.delete()
            authKeyFile.createNewFile()
            authKeyFile.setReadable(false, false); authKeyFile.setReadable(true, true)
            authKeyFile.setWritable(false, false); authKeyFile.setWritable(true, true)
            authKeyFile.writeText(key)
        } else authKeyFile.delete()
        val args = mutableListOf("up", "--reset", "--timeout=${if (key.isEmpty()) 5 else 45}s", "--hostname=${c.tailscaleHostname}")
        if (key.isNotEmpty()) args += "--auth-key=file:${authKeyFile.path}"
        if (c.tailscaleExitNode) args += "--advertise-exit-node"
        c.tailscaleRoutes.takeIf { it.isNotEmpty() }?.let { args += "--advertise-routes=$it" }
        c.tailscaleTags.takeIf { it.isNotEmpty() }?.let { args += "--advertise-tags=$it" }
        val (rc, out) = try {
            cli(args, 60)
        } finally {
            authKeyFile.delete()
        }
        // A timeout while waiting for the user to log in is expected.
        val loginPending = "To authenticate" in out || "timeout waiting" in out
        if (rc != 0 && !loginPending) return remember(out.lines().lastOrNull { it.isNotBlank() } ?: "tailscale up failed ($rc)")
        if (state().optString("BackendState") != "Running") {
            servePending = c.tailscaleServe != "off"
            return remember(null)
        }
        servePending = false
        return remember(applyServe())
    }

    /** Publishes the dashboard over HTTPS on the tailnet (Serve) or the internet (Funnel). */
    private fun applyServe(): String? {
        if (state().optString("BackendState") != "Running") return null
        val port = c.dashboardPort.toString()
        // Revoke the private CapitalFlow listener before switching modes or reapplying settings.
        // Fail closed if a configured listener cannot be removed.
        val config = get("/localapi/v0/serve-config")?.let { runCatching { JSONObject(it) }.getOrNull() }
        for (app in PRIVATE_APPS) {
            val hasPort = config?.optJSONObject("Web")?.keys()?.asSequence()
                ?.any { it.endsWith(":${app.httpsPort}") } == true
            // Fail closed: unreadable serve-config outside tailnet mode still
            // tries to revoke each private listener instead of leaving it up.
            if (hasPort || (config == null && c.tailscaleServe != "tailnet")) {
                val (offRc, offOut) = cli(listOf("serve", "--https=${app.httpsPort}", "off"), 20)
                if (offRc != 0) return offOut.ifBlank { "Could not remove previous private HTTPS listener" }
            }
        }
        val (rc, out) = when (c.tailscaleServe) {
            "tailnet" -> { cli(listOf("funnel", "reset"), 15); cli(listOf("serve", "--bg", "--yes", port), 20) }
            "funnel" -> cli(listOf("funnel", "--bg", "--yes", port), 20)
            else -> { cli(listOf("serve", "reset"), 15); return null }
        }
        if (rc == 0) {
            // Only the explicit private HTTPS mode may publish the loopback-only
            // finance apps: CapitalFlow on 8443, SimpleCapital on 10000 (the
            // HTTPS ports Tailscale Serve allows). They stay bound to 127.0.0.1,
            // so neither is reachable from the LAN or the public internet.
            if (c.tailscaleServe == "tailnet") {
                for (app in PRIVATE_APPS) {
                    if (!File(p.root, "apps/${app.id}").isFile || c.isDisabled(app.id)) continue
                    val (appRc, appOut) = cli(listOf(
                        "serve", "--bg", "--yes", "--https=${app.httpsPort}",
                        "http://127.0.0.1:${app.localPort}"), 30)
                    if (appRc != 0) return appOut.lines().lastOrNull { it.isNotBlank() }
                        ?: "${app.id} private HTTPS failed ($appRc)"
                }
            }
            return null
        }
        // The CLI asks the admin to turn on HTTPS or Funnel for the tailnet and prints where.
        return out.lines().firstOrNull { "https://login.tailscale.com" in it }?.trim()?.let { "Needs a tailnet setting: $it" }
            ?: out.lines().lastOrNull { it.isNotBlank() } ?: "tailscale ${c.tailscaleServe} failed ($rc)"
    }

    fun logout(): String? = synchronized(LOCK) {
        servePending = false
        if (!waitForSocket(2)) return "tailscaled isn't running"
        val (rc, out) = cli(listOf("logout"), 20)
        return remember(if (rc == 0) null else out.ifEmpty { "logout failed ($rc)" })
    }

    private fun waitForSocket(seconds: Int = 20): Boolean {
        repeat(seconds * 4) {
            if (socket.exists() && get("/localapi/v0/status?peers=false") != null) return true
            Thread.sleep(250)
        }
        return false
    }

    private fun state() = get("/localapi/v0/status?peers=false")?.let(::JSONObject) ?: JSONObject()

    /** What the dashboard shows: login state, addresses, peers and the Serve address. */
    fun status(): JSONObject {
        val o = JSONObject().put("error", lastError ?: JSONObject.NULL)
        val raw = get("/localapi/v0/status") ?: return o.put("state", "Stopped")
        val s = JSONObject(raw)
        val self = s.optJSONObject("Self")
        val dns = self?.optString("DNSName").orEmpty().trimEnd('.')
        val peers = s.optJSONObject("Peer")
        val online = peers?.keys()?.asSequence()?.count { peers.getJSONObject(it).optBoolean("Online") } ?: 0
        val backendState = s.optString("BackendState")
        val justTriggeredServe = servePending && backendState == "Running"
        if (justTriggeredServe) {
            servePending = false
            Thread({ synchronized(LOCK) { remember(applyServe()) } }, "tailscale-serve").apply { isDaemon = true; start() }
        }
        o.put("state", backendState)
            .put("authUrl", s.optString("AuthURL"))
            .put("ips", s.optJSONArray("TailscaleIPs") ?: org.json.JSONArray())
            .put("dnsName", dns)
            .put("tailnet", s.optJSONObject("CurrentTailnet")?.optString("Name").orEmpty())
            .put("peers", peers?.length() ?: 0)
            .put("peersOnline", online)
            .put("version", s.optString("Version"))
        if (dns.isNotEmpty() && c.tailscaleServe != "off" && backendState == "Running" && !justTriggeredServe && lastError == null) {
            o.put("serveUrl", "https://$dns")
        }
        s.optJSONArray("Health")?.let { o.put("health", it) }
        return o
    }

    fun capitalFlowUrl(): String? = privateAppUrl(CapitalFlowUpdates.ID)

    /**
     * Advertise only a verified private HTTPS handler, never guess a URL from
     * login state. Covers the loopback-only finance apps (see [PRIVATE_APPS]).
     */
    fun privateAppUrl(id: String): String? {
        val app = PRIVATE_APPS.firstOrNull { it.id == id } ?: return null
        if (!c.tailscaleEnabled || c.tailscaleServe != "tailnet" || c.isDisabled(id)) return null
        val s = state()
        if (s.optString("BackendState") != "Running") return null
        val dns = s.optJSONObject("Self")?.optString("DNSName").orEmpty().trimEnd('.')
        if (!dns.matches(Regex("[a-zA-Z0-9.-]+\\.ts\\.net"))) return null
        val key = "$dns:${app.httpsPort}"
        val config = get("/localapi/v0/serve-config")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        if (config.optJSONObject("AllowFunnel")?.optBoolean(key) == true) return null
        val proxy = config.optJSONObject("Web")?.optJSONObject(key)?.optJSONObject("Handlers")?.optJSONObject("/")?.optString("Proxy")
        return if (proxy?.trimEnd('/') == "http://127.0.0.1:${app.localPort}") "https://$key" else null
    }

    data class PrivateApp(val id: String, val localPort: Int, val httpsPort: Int)

    /** GET on the local API over the Unix socket; null if tailscaled isn't answering. */
    private fun get(path: String): String? = try {
        LocalSocket().use { s ->
            s.connect(LocalSocketAddress(socket.path, LocalSocketAddress.Namespace.FILESYSTEM))
            s.soTimeout = 5000
            s.outputStream.write("GET $path HTTP/1.0\r\nHost: local-tailscaled.sock\r\n\r\n".toByteArray())
            val text = s.inputStream.readBytes().toString(Charsets.UTF_8)
            val status = text.substringBefore("\r\n").split(' ').getOrNull(1)
            if (status == "200") text.substringAfter("\r\n\r\n") else null
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        const val PROXY_PORT = 1055

        /** Loopback-only apps published privately over Serve in tailnet mode. */
        val PRIVATE_APPS = listOf(
            PrivateApp("capitalflow-cloud", 3005, 8443),
            PrivateApp("simplecapital", 3006, 10000),
        )
        /** Where AdGuard Home serves plain DNS; see apps.json. */
        const val DNS_PORT = 1053
        private val LOCK = Any()

        /** The last error from applying settings, until the next successful apply. */
        @Volatile
        private var lastError: String? = null

        /** True when Serve/Funnel was requested while interactive login was still pending. */
        @Volatile
        private var servePending: Boolean = false

        private fun remember(error: String?) = error.also { lastError = it }
    }
}
