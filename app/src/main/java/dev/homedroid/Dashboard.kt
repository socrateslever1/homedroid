package dev.homedroid

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest

/**
 * The web dashboard: a single-page UI (assets/dashboard.html) plus a JSON API to manage
 * modules, apps and deployments. Runs inside [ServerService], beside the supervisor, so
 * restarting services doesn't take it down.
 *
 * Auth: log in with the dashboard password (shown in the app) for a session cookie, or send
 * it as "Authorization: Bearer <password>" from scripts.
 */
class Dashboard(private val ctx: Context) {
    private val cfg = Config(ctx)
    private val paths = Paths(ctx)
    private val apps = Apps(ctx, paths)
    private val deploys = Deploys(ctx, paths)
    private val deployApi = DeployApi(ctx, paths)
    private val alpine = Alpine(ctx, paths)
    private val files = FileBrowser(ctx, paths)
    private val ssh = SshAdmin(paths, alpine)
    private val auth = AuthSecurity(cfg.dashboardAuth, persist = { cfg.dashboardAuth = it })
    // Room for live views and downloads forwarded to other phones, which hold a thread each.
    private val http = Http(cfg.dashboardPort, threads = 32, handler = ::handle)
    private val cluster = Cluster(ctx) { r, peer -> route(r, peer) }
    private val network = NetworkTools(ctx, paths)
    private val ai = Ai(ctx)
    private val solver = Solver(ctx, cfg)
    private val wol = WakeOnLan(ctx, cfg)
    private val mail = Mail(cfg, apps, alpine)
    private val repeater = WifiRepeater.get(ctx)
    private val routines = Routines(ctx, ai)
    private val databases = Databases(paths, files, apps, deploys, alpine)
    private val mcp = Mcp(ctx, cfg, files, ai) { route(it) }
    private val firewall: Firewall = Firewall(ctx) { domains.apply() }
    private val domains: Domains = Domains(ctx, paths, deploys, apps) { firewall.rules }
    private val ddns = Ddns(ctx)
    private val uiPrefs = UiPrefs(java.io.File(paths.root, "ui-prefs.json"))

    fun start() {
        http.start()
        phoneInstance = this
        // Optional modules only run when installed (docs/MODULES.md); the
        // lean core is the server, the store and putting it online.
        if (cfg.moduleInstalled("ai")) { ai.start(); routines.start() }
        if (cfg.moduleInstalled("solver")) solver.start()
        domains.start() // applies (or clears) custom sites/firewall web rules per module state
        if (cfg.moduleInstalled("ddns")) ddns.start()
        if (cfg.moduleInstalled("repeater")) repeater.resume()
        if (cfg.moduleInstalled("cluster")) try {
            cluster.start()
        } catch (e: java.io.IOException) {
            Jobs.line("cluster port could not open: ${e.message}")
        }
    }

    /** 409 when [id] is an optional module that is not installed; null when it may run. */
    private fun moduleGate(id: String?): Response? =
        if (id != null && !cfg.moduleInstalled(id))
            Response.error(409, "Install the $id module first (Modules section); its data is kept meanwhile")
        else null

    fun stop() {
        if (phoneInstance === this) phoneInstance = null
        routines.stop()
        repeater.suspend()
        ddns.stop()
        ai.stop()
        solver.stop()
        network.stop()
        databases.close()
        cluster.stop()
        DesktopLink.closeIfInitialized()
        http.stop()
    }

    private fun handle(r: Request): Response {
        // Loopback (the phone itself) is never blocked; see FirewallCore.allows.
        if (cfg.moduleInstalled("firewall") && !firewall.allows(r)) return Response.error(403, "This address is blocked by the dashboard firewall")
        if (r.method == "GET" && (r.path == "/" || r.path == "/index.html")) return page(r)
        if (r.method == "GET" && r.path == "/favicon.svg") {
            val svg = ctx.assets.open("favicon.svg").use { it.readBytes() }
            return Response(200, svg, "image/svg+xml", mapOf("Cache-Control" to "max-age=86400"))
        }
        if (r.method == "GET" && r.path.startsWith("/vendor/")) return vendor(r)
        if (r.method == "GET" && r.path.startsWith("/guides/")) return guideImage(r.path.removePrefix("/guides/"))
        if (r.path.startsWith("/desktop/v1/")) return moduleGate("desktop") ?: DesktopLink.get(ctx).handle(r)
        // MCP clients use their own token, not a dashboard session.
        if (r.path == "/mcp" || r.path.startsWith("/mcp/")) return moduleGate("mcp") ?: mcp.handle(r)
        // Deploy hooks for CI: authenticated by their own token or signature, not a session.
        if (r.path.startsWith("/hooks/")) return moduleGate("deploys") ?: deployApi.hook(r)
        if (!r.path.startsWith("/api/")) return Response.error(404, "not found")
        val terminal = r.path == "/api/terminal" || r.path.startsWith("/api/nodes/") && r.path.endsWith("/terminal")
        if (!AuthSecurity.browserAllowed(r.method, r.headers, terminal)) {
            return Response.error(403, "Use the dashboard from its own address")
        }
        if (r.path == "/api/login" && r.method == "POST") return login(r)
        authorized(r)?.let { return it }
        val seg = r.path.removePrefix("/api/").split('/')
        if (seg[0] == "nodes" && seg.size >= 3) return moduleGate("cluster") ?: cluster.proxy(r, seg[1], seg.drop(2)) { sessionValid(r) }
        if (seg[0] == "cluster") return moduleGate("cluster") ?: clusterRoute(r, seg.drop(1))
        return route(r)
    }

    /** Still logged in: rechecked while a forwarded terminal is open. */
    private fun sessionValid(r: Request) = synchronized(auth) {
        auth.session(r.cookie(COOKIE)) || AuthSecurity.bearer(r.headers)?.let(::passwordMatches) == true
    }

    private fun clusterRoute(r: Request, seg: List<String>): Response {
        val body = if (r.method == "POST") r.json() else JSONObject()
        return when {
            r.method == "GET" && seg.isEmpty() -> Response.json(cluster.json())
            r.method != "POST" -> Response.error(404, "No such cluster endpoint")
            seg == listOf("discover") -> { cluster.discovery.discover(); Response.ok() }
            seg == listOf("pair") -> {
                val target = body.optString("address").trim()
                // "host", "host:port" or "[v6]:port"
                val m = Regex("""^\[?([0-9A-Za-z.:%-]+?)]?(?::(\d{1,5}))?$""").matchEntire(target)
                    ?: return Response.error(400, "Enter the other phone's address, like 192.168.1.20")
                cluster.pair(m.groupValues[1], m.groupValues[2].toIntOrNull() ?: ClusterState.PORT)
            }
            seg == listOf("pair", "cancel") -> { cluster.cancelPairing(); Response.ok() }
            seg.size == 3 && seg[0] == "requests" && seg[2] in setOf("approve", "reject") ->
                if (if (seg[2] == "approve") cluster.approve(seg[1]) else cluster.reject(seg[1])) Response.ok()
                else Response.error(404, "That request expired; ask again from the other phone")
            seg.size == 3 && seg[0] == "members" && seg[2] == "remove" ->
                if (cluster.remove(seg[1])) Response.ok() else Response.error(404, "No such phone in the cluster")
            seg == listOf("leave") -> { cluster.leave(); Response.ok() }
            seg == listOf("name") -> {
                val name = Peer.cleanName(body.optString("name"))
                if (name.isEmpty()) return Response.error(400, "Enter a name")
                cluster.state.rename(name)
                Response.ok()
            }
            else -> Response.error(404, "No such cluster endpoint")
        }
    }

    /**
     * The single-page UI, gzipped once and revalidated by ETag: it only changes when the app
     * is updated, so browsers usually get a 304 instead of the page.
     */
    private fun page(r: Request): Response {
        val language = LocaleCore.effective(cfg.language, java.util.Locale.getDefault())
        val pt = language == LocaleCore.PORTUGUESE_BRAZIL
        val etag = "\"${ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime}-$language\""
        val headers = SECURITY_HEADERS + mapOf("ETag" to etag, "Cache-Control" to "no-cache", "Vary" to "Accept-Encoding")
        if (r.headers["if-none-match"] == etag) return Response(304, ByteArray(0), "text/html; charset=utf-8", headers)
        val gzip = r.headers["accept-encoding"].orEmpty().contains("gzip")
        return Response(
            200, if (pt) { if (gzip) pagePtGzip else pagePtRaw } else { if (gzip) pageGzip else pageRaw }, "text/html; charset=utf-8",
            if (gzip) headers + ("Content-Encoding" to "gzip") else headers,
        )
    }

    /** Third-party files (xterm.js), gzipped once; the page asks for them with a version, so cache them long. */
    private val vendorCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    private fun vendor(r: Request): Response {
        val name = r.path.removePrefix("/vendor/")
        if (name !in VENDOR) return Response.error(404, "not found")
        val gz = vendorCache.getOrPut(name) {
            java.io.ByteArrayOutputStream().also { out ->
                java.util.zip.GZIPOutputStream(out).use { z -> ctx.assets.open("vendor/$name").use { it.copyTo(z) } }
            }.toByteArray()
        }
        val type = when { name.endsWith(".woff2") -> "font/woff2"; name.endsWith(".css") -> "text/css"; else -> "text/javascript" }
        val headers = mapOf("Cache-Control" to "max-age=2592000, immutable", "Vary" to "Accept-Encoding")
        return if (r.headers["accept-encoding"].orEmpty().contains("gzip")) Response(200, gz, type, headers + ("Content-Encoding" to "gzip"))
        else Response(200, ctx.assets.open("vendor/$name").use { it.readBytes() }, type, headers)
    }

    /** Screenshots for the setup guides; they change only with the app. */
    private fun guideImage(name: String): Response {
        if (!Regex("[a-z0-9-]+\\.png").matches(name)) return Response.error(404, "not found")
        val bytes = try {
            ctx.assets.open("guides/$name").use { it.readBytes() }
        } catch (_: java.io.IOException) {
            return Response.error(404, "not found")
        }
        return Response(200, bytes, "image/png", mapOf("Cache-Control" to "max-age=86400"))
    }

    private val pageRaw by lazy { ctx.assets.open("dashboard.html").use { it.readBytes() } }
    private val pagePtRaw by lazy {
        val catalogue = ctx.assets.open("dashboard-pt-BR.json").bufferedReader().use { it.readText() }
        DashboardLocaleCore.portuguese(pageRaw.toString(Charsets.UTF_8), catalogue).toByteArray(Charsets.UTF_8)
    }
    private val pagePtGzip by lazy {
        java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(pagePtRaw) } }.toByteArray()
    }
    private val pageGzip by lazy {
        java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(pageRaw) } }.toByteArray()
    }

    /** The API itself; [peer] is set when another phone in the cluster sent the request. */
    private fun route(r: Request, peer: Peer? = null): Response {
        if (r.path.startsWith("/api/desktop/")) return moduleGate("desktop") ?: DesktopLink.get(ctx).api(r)
        if (r.path == "/api/macropads" || r.path.startsWith("/api/macropads/")) return moduleGate("macropads") ?: MacroPads.get(ctx).api(r)
        val seg = r.path.removePrefix("/api/").split('/')
        // Module APIs are closed until the module is installed in the Modules
        // section; core (overview, modules/store, files, settings, online) stays open.
        if (seg.firstOrNull() != "modules") moduleGate(ModulesCore.moduleForApi(seg))?.let { return it }
        return when {
            r.method == "POST" && seg == listOf("logout") -> {
                auth.logout(r.cookie(COOKIE))
                Response.json(JSONObject().put("ok", true), headers = mapOf("Set-Cookie" to "$COOKIE=; Max-Age=0; Path=/; HttpOnly; SameSite=Strict"))
            }
            seg.firstOrNull() == "camera" -> cameraRoute(r, seg.drop(1))
            seg.firstOrNull() == "ai" && seg.getOrNull(1) in setOf("routines", "briefs", "speak") -> routines.handle(r, seg.drop(1))
            seg.firstOrNull() == "ai" -> ai.handle(r, seg.drop(1))
            seg.firstOrNull() == "wol" -> wol.handle(r, seg.drop(1))
            seg.firstOrNull() == "mail" -> mail.handle(r, seg.drop(1))
            seg.firstOrNull() == "repeater" -> repeater.handle(r, seg.drop(1))
            seg.firstOrNull() == "mcp" -> mcp.api(r, seg.drop(1), peer != null)
            seg.firstOrNull() == "network" -> network.handle(r, seg.drop(1))
            seg.firstOrNull() == "ddns" -> ddns.handle(r, seg.drop(1))
            seg == listOf("domains", "publish") -> publishRoute(r)
            seg.firstOrNull() == "domains" -> domains.handle(r, seg.drop(1))
            seg.firstOrNull() == "firewall" -> firewall.handle(r, seg.drop(1))
            seg.firstOrNull() == "ui" && seg.getOrNull(1) == "prefs" -> uiPrefs.handle(r, seg.drop(2))
            r.method == "GET" && seg == listOf("status") -> Response.json(status())
            // Everything the overview shows, in one request instead of four.
            r.method == "GET" && seg == listOf("overview") -> Response.json(
                JSONObject().put("status", status()).put("modules", modules()).put("deploys", if (cfg.moduleInstalled("deploys")) deploysJson() else jsonArray(emptyList())).put("services", servicesJson())
            )
            r.method == "GET" && seg == listOf("settings") -> Response.json(settings())
            r.method == "POST" && seg == listOf("settings") -> saveSettings(r)
            r.method == "GET" && seg == listOf("modules") -> {
                if (r.query["check"] == "1") AppUpdates.maybeCheckAsync(ctx, force = false)
                Response.json(modules())
            }
            r.method == "POST" && seg == listOf("modules", "check-updates") -> checkModuleUpdates()
            r.method == "POST" && seg == listOf("modules", "update-all") -> updateAllModules(r)
            r.method == "GET" && seg.size == 3 && seg[0] == "modules" && seg[2] == "export" -> exportApp(seg[1], r, peer)
            r.method == "POST" && seg.size == 3 && seg[0] in setOf("modules", "deploys") && seg[2] == "move" -> startMove(seg[0], seg[1], r)
            seg[0] == "deploys" && seg.size >= 3 && seg[2] in DeployApi.ACTIONS -> deployApi.handle(r, seg[1], seg[2], seg.drop(3), peer)
            r.method == "GET" && seg.size == 3 && seg[0] == "deploys" && seg[2] == "config" -> {
                // The full config includes secrets (env, repo token): only for a phone taking it over.
                if (peer == null) return Response.error(403, "Only other phones in the cluster can read this")
                deploys.get(seg[1])?.let { Response.json(it.toStored()) } ?: Response.error(404, "no deployment ${seg[1]}")
            }
            r.method == "POST" && seg.size == 3 && seg[0] == "modules" -> moduleAction(seg[1], seg[2], r)
            r.method == "GET" && seg.size == 3 && seg[0] == "services" && seg[2] == "logs" -> logs(seg[1])
            r.method == "POST" && seg.size == 3 && seg[0] == "services" && seg[2] == "restart" -> restart(seg[1])
            r.method == "POST" && seg == listOf("server", "restart") -> {
                ServerService.restart(ctx)
                Response.ok()
            }
            r.method == "GET" && seg == listOf("job") -> Response.json(job())
            r.method == "GET" && seg == listOf("services") -> Response.json(servicesJson())
            r.method == "GET" && seg == listOf("deploys") -> Response.json(deploysJson())
            r.method == "POST" && seg == listOf("deploys") -> createDeploy(r)
            r.method == "POST" && seg.size == 3 && seg[0] == "deploys" -> deployAction(seg[1], seg[2])
            r.method == "DELETE" && seg.size == 2 && seg[0] == "deploys" -> deleteDeploy(seg[1])
            seg.firstOrNull() == "db" -> databases.handle(r, seg.drop(1).filter { it.isNotEmpty() })
            seg.firstOrNull() == "docs" -> databases.handleDocs(r, seg.drop(1).filter { it.isNotEmpty() })
            seg[0] == "files" -> files.handle(r, seg.drop(1).filter { it.isNotEmpty() })
            r.method == "GET" && seg == listOf("terminal") ->
                if (peer != null) Terminal.open(r, ServerService.running, fromPeer = true) { cluster.state.byFingerprint(r.peer) != null }
                else Terminal.open(r, ServerService.running) { sessionValid(r) }
            seg[0] == "ssh" -> ssh.handle(r, seg.drop(1))
            seg[0] == "tailscale" -> tailscaleRoute(r, seg.drop(1))
            r.method == "GET" && seg == listOf("update") -> Response.json(Updater.json(ctx, r.query["refresh"] == "1"))
            r.method == "POST" && seg == listOf("update", "install") ->
                Updater.installLatest(ctx)?.let { Response.error(409, it) } ?: Response.ok()
            r.method == "POST" && seg == listOf("update", "upload") ->
                Updater.installUpload(ctx, r)?.let { Response.error(409, it) }
                    ?: Updater.error?.let { Response.error(400, it) } ?: Response.ok()
            else -> Response.error(404, "no such endpoint")
        }
    }

    // --- auth ---------------------------------------------------------------------------

    private fun login(r: Request): Response = synchronized(auth) {
        val password = r.json().optString("password")
        val result = auth.password(r.client) { passwordMatches(password) }
        if (result.accepted) newSession(r) else authError(result)
    }

    private fun newSession(r: Request): Response {
        val token = auth.newSession()
        return Response.json(
            JSONObject().put("ok", true),
            headers = mapOf("Set-Cookie" to "$COOKIE=$token; Max-Age=${AuthSecurity.SESSION_MS / 1000}; Path=/; HttpOnly; SameSite=Strict" +
                if (AuthSecurity.secureCookie(r.headers)) "; Secure" else ""),
        )
    }

    private fun authorized(r: Request): Response? = synchronized(auth) {
        if (auth.session(r.cookie(COOKIE))) return null
        val bearer = AuthSecurity.bearer(r.headers) ?: return Response.error(401, "log in first")
        val result = auth.password(r.client) { passwordMatches(bearer) }
        if (result.accepted) null else authError(result)
    }

    private fun authError(result: AuthSecurity.Result, status: Int = 401): Response = if (result.retrySeconds > 0) {
        Response.json(JSONObject().put("error", "Too many password attempts. Try again in ${result.retrySeconds} seconds.")
            .put("retryAfter", result.retrySeconds), 429, mapOf("Retry-After" to result.retrySeconds.toString()))
    } else Response.error(status, "Incorrect password")

    private fun passwordMatches(given: String) = cfg.dashboardPassword.let { pw ->
        pw.isNotEmpty() && MessageDigest.isEqual(given.toByteArray(), pw.toByteArray())
    }

    // --- views --------------------------------------------------------------------------

    private fun status(): JSONObject {
        val d = Device(ctx)
        return JSONObject()
            .put("model", d.model)
            .put("android", d.android)
            .put("battery", d.batteryPercent)
            .put("batteryTemp", d.batteryTempC.toDouble())
            .put("charging", d.charging)
            .put("hot", d.hot)
            .put("ramFreeMb", d.ramFreeMb)
            .put("ramTotalMb", d.ramTotalMb)
            .put("storageFreeMb", d.storageFreeMb)
            .put("storageTotalMb", d.storageTotalMb)
            .put("ips", jsonArray(d.ips))
            .put("uptime", d.uptimeS)
            .put("running", ServerService.running)
            .put("version", ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName)
            .put("metrics", Metrics.sample(ctx))
            .put("node", JSONObject().put("id", cluster.state.id).put("name", cluster.name))
    }

    private fun servicesJson() = jsonArray(
        ServerService.supervisor?.daemons.orEmpty().map { d ->
            JSONObject().put("name", d.spec.name).put("state", d.state.name.lowercase()).put("restarts", d.restarts)
        }
    )

    private fun deploysJson() = jsonArray(deploys.all().map { it.toJson(daemon(it.service), deploys.state(it, alpine)) })

    private fun daemon(name: String) = ServerService.supervisor?.daemons?.firstOrNull { it.spec.name == name }

    private fun serviceJson(o: JSONObject, name: String): JSONObject {
        val d = daemon(name) ?: return o.put("state", "stopped")
        return o.put("state", d.state.name.lowercase()).put("restarts", d.restarts)
    }

    /** Aggregate state of an app's processes: the least healthy one wins. */
    private fun appState(o: JSONObject, a: AppDef): JSONObject {
        val ds = a.serviceNames.map(::daemon)
        if (ds.any { it == null }) return o.put("state", "stopped")
        val order = listOf("running", "starting", "stopped", "backoff")
        val worst = ds.filterNotNull().maxByOrNull { order.indexOf(it.state.name.lowercase()) }!!
        return o.put("state", worst.state.name.lowercase()).put("restarts", ds.sumOf { it!!.restarts })
    }

    /** Every module the user can add or remove: built-ins and catalog apps. */
    private fun modules(): JSONObject {
        val core = jsonArray(CORE.filter { it.id in setOf("web", "tailscale") }.map { m ->
            serviceJson(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.name)
                    .put("description", m.description)
                    .put("port", if (m.id == "ssh") cfg.sshPort else m.port)
                    .put("kind", "core")
                    .put("installed", true)
                    .put("enabled", coreEnabled(m.id))
                    .apply { if (m.id == "tailscale") put("tailscale", tailscaleJson()) },
                m.service,
            )
        })
        val storeArch = runCatching { Oci.archFor(paths.libDir) }.getOrNull()
        val storeFree = paths.root.usableSpace / (1024L * 1024L)
        val catalog = jsonArray(apps.catalog.map { a ->
            val installed = apps.isInstalled(a)
            val o = JSONObject()
                .put("id", a.id)
                .put("name", a.name)
                .put("description", a.description)
                .put("port", a.port)
                .put("openable", a.openable)
                .put("size", a.size)
                .put("kind", "app")
                .put("installed", installed)
                .put("enabled", !cfg.isDisabled(a.id))
                .put("storageLabel", a.storageLabel ?: JSONObject.NULL)
                .put("storageDir", cfg.storageDir(a) ?: JSONObject.NULL)
                .put("sharedWith", jsonArray(apps.sharing(a).map { it.name }))
            val check = StoreCore.check(storeArch, a.arches, a.size, storeFree)
            o.put("installAllowed", installed || check.block == null)
                .put("installBlock", if (installed) JSONObject.NULL else check.message(false) ?: JSONObject.NULL)
                .put("suggestedFreeMiB", check.suggestedMiB)
                .put("responding", StoreHealth.ready(ServerService.supervisor, a) ?: JSONObject.NULL)
                .put("needsSetup", installed && StoreHealth.needsSetup(a, alpine))
                .put("freeSoftware", true)
                .put("sourceUrl", StoreCore.sources[a.id] ?: JSONObject.NULL)
            StoreCore.entry(a.id)?.let { o.put("categoryPtBr", it.category).put("descriptionPtBr", it.pt).put("setupPtBr", it.setup) }
            if (installed && Tailscale.PRIVATE_APPS.any { it.id == a.id }) {
                o.put("remoteUrl", tailscale.privateAppUrl(a.id) ?: JSONObject.NULL)
            }
            if (installed) {
                AppUpdates.statusFor(ctx, apps, alpine, a)?.let { o.put("update", it.toJson()) }
            }
            a.serviceNames.mapNotNull(::daemon).lastOrNull()?.let { d ->
                a.noticePattern?.let { p ->
                    d.log.tail(400).asReversed().firstNotNullOfOrNull { l -> p.find(l) }?.let { m ->
                        o.put("notice", a.noticeText.orEmpty().replace("$1", m.groupValues.getOrElse(1) { "" }))
                    }
                }
            }
            if (installed) StoreHealth.initialLogin(a, alpine, true)?.let { o.put("notice", it) }
            o.put("services", jsonArray(a.serviceNames))
            appState(o, a)
        })
        val optional = jsonArray(ModulesCore.OPTIONAL.map { m -> optionalJson(m) })
        // Typical memory and CPU use, shown on each module card.
        val resources = ModuleResources.all(ctx)
        for (list in listOf(core, optional, catalog)) for (i in 0 until list.length()) {
            val m = list.getJSONObject(i)
            resources[m.getString("id")]?.let { m.put("resources", it.json()) }
        }
        return JSONObject().put("core", core).put("optional", optional).put("apps", catalog).put("job", job())
            .put("updateChecking", AppUpdates.checking)
    }

    /** One optional module for the single Modules section (phone app mirrors this list). */
    private fun optionalJson(m: ModulesCore.Module): JSONObject {
        val (name, namePt, desc, descPt) = OPTIONAL_META.getValue(m.id)
        val installed = cfg.moduleInstalled(m.id)
        val enabled = when (m.id) {
            "ai" -> ai.cfg.enabled
            "camera" -> cfg.cameraEnabled
            "wol" -> cfg.wolEnabled
            "solver" -> cfg.solverEnabled
            "repeater" -> cfg.repeaterEnabled
            "mcp" -> cfg.mcpEnabled
            "terminal" -> cfg.sshEnabled
            "domains" -> (cfg.tunnelToken.isNotEmpty() && !cfg.isDisabled("tunnel")) || QuickTunnel.enabled
            "network" -> network.module().optBoolean("enabled")
            "applock" -> AppLock.enabled(ctx)
            else -> installed
        }
        val running = when (m.id) {
            "ai" -> ai.running
            "camera" -> CameraService.instance != null
            "solver" -> solver.running
            "repeater" -> repeater.json().optString("state") == "running"
            "terminal" -> cfg.sshEnabled && daemon("sshd") != null
            "domains" -> daemon("cloudflared") != null || daemon(PublishCore.QUICK_SERVICE) != null
            "deploys" -> deploys.all().any { daemon(Deploys.serviceName(it.id)) != null }
            else -> false
        }
        val o = JSONObject()
            .put("id", m.id).put("name", name).put("namePtBr", namePt)
            .put("description", desc).put("descriptionPtBr", descPt)
            .put("port", when (m.id) { "ai" -> AiCore.PORT; "repeater" -> RepeaterCore.HTTP_PORT; "terminal" -> cfg.sshPort; else -> 0 })
            .put("kind", "optional").put("optional", true)
            .put("installed", installed).put("enabled", enabled)
            .put("state", ModulesCore.state(installed, running))
            .put("tab", m.tab ?: JSONObject.NULL)
        if (m.id == "solver") o.put("notice", solver.lastError?.let { "The last check failed: $it" } ?: JSONObject.NULL)
        if (m.id == "network") network.module().let { o.put("notice", it.opt("notice") ?: JSONObject.NULL) }
        return o
    }

    /** Starts/stops a module's runtime after install/remove; data is never touched. */
    private fun applyModule(id: String, installed: Boolean) {
        when (id) {
            "ai" -> if (installed) { ai.start(); routines.start() } else { routines.stop(); ai.stop() }
            "solver" -> if (installed) solver.start() else solver.stop()
            "repeater" -> if (installed) repeater.resume() else repeater.suspend()
            "ddns" -> if (installed) ddns.start() else ddns.stop()
            "cluster" -> if (installed) runCatching { cluster.start() } else cluster.stop()
            "camera" -> if (!installed) CameraService.stop(ctx)
            "desktop" -> if (!installed) DesktopLink.closeIfInitialized()
            "domains", "firewall" -> {
                if (id == "domains" && !installed) QuickTunnel.disable()
                Thread({ runCatching { domains.apply() } }, "domains-apply")
                    .apply { isDaemon = true; start() }
            }
        }
        // Daemon-backed modules (AI model, deploys, SSH listen, tunnel) follow the supervisor.
        if (id in setOf("ai", "deploys", "terminal", "domains") && ServerService.running) {
            ServerService.restart(ctx)
        }
    }

    private fun job() = JSONObject()
        .put("title", Jobs.title ?: JSONObject.NULL)
        .put("running", Jobs.running)
        .put("error", Jobs.error ?: JSONObject.NULL)
        .put("phase", Jobs.phase?.name?.lowercase() ?: JSONObject.NULL)
        .put("fraction", Jobs.fraction?.toDouble() ?: JSONObject.NULL)
        .put("startedAt", Jobs.startedAtMs)
        .put("log", jsonArray(Jobs.log.tail(200)))

    private fun logs(name: String): Response {
        if (name == "solver") return moduleGate("solver") ?: Response.json(JSONObject().put("name", name).put("lines", jsonArray(solver.log.tail(200))))
        val d = daemon(name) ?: return Response.error(404, "$name is not running")
        return Response.json(JSONObject().put("name", name).put("lines", jsonArray(d.log.tail(200))))
    }

    // --- actions ------------------------------------------------------------------------

    private fun restart(name: String): Response {
        moduleGate(when (name) { "sshd" -> "terminal"; "cloudflared", PublishCore.QUICK_SERVICE -> "domains"; else -> null })?.let { return it }
        val d = daemon(name) ?: return Response.error(404, "$name is not running")
        d.restart()
        return Response.ok()
    }

    private fun checkModuleUpdates(): Response {
        if (Jobs.running) return Response.error(409, "another install is running")
        AppUpdates.maybeCheckAsync(ctx, force = true)
        return Response.json(modules())
    }

    private fun updateAllModules(r: Request): Response {
        if (Jobs.running) return Response.error(409, "another install is running")
        val requested = r.json().optJSONArray("ids")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotEmpty() } }.toSet()
        }?.takeIf { it.isNotEmpty() }
        val ids = AppUpdatesCore.selectUpdateAllIds(
            AppUpdates.eligibleApps(ctx, apps, alpine).map { it.id },
            requested,
        )
        if (ids.isEmpty()) return Response.error(409, "No apps have updates available")
        ServerService.updateAll(ctx, ids)
        return Response.json(JSONObject().put("ok", true).put("ids", jsonArray(ids)))
    }

    private fun moduleAction(id: String, action: String, r: Request): Response {
        if (ModulesCore.isOptional(id) && action in setOf("install", "remove")) {
            val install = action == "install"
            cfg.setModuleInstalled(id, install)
            applyModule(id, install)
            return Response.ok()
        }
        if (ModulesCore.isOptional(id)) moduleGate(id)?.let { return it }
        if (id == "terminal" || id == "domains") {
            if (action !in setOf("enable", "disable")) return Response.error(400, "This module can only be turned on or off")
            setCoreEnabled(if (id == "terminal") "ssh" else "tunnel", action == "enable", r)?.let { return it }
            ServerService.restart(ctx)
            return Response.ok()
        }
        if (id == "network") {
            if (action !in setOf("enable", "disable")) return Response.error(400, "Network tools can only be turned on or off")
            return network.enable(action == "enable")
        }
        if (id == "camera") {
            if (action !in setOf("enable", "disable")) return Response.error(400, "IPCam can only be enabled or disabled")
            cfg.cameraEnabled = action == "enable"
            if (!cfg.cameraEnabled) CameraService.stop(ctx)
            return Response.ok()
        }
        if (id == "wol") {
            if (action !in setOf("enable", "disable")) return Response.error(400, "Wake on LAN can only be turned on or off")
            cfg.wolEnabled = action == "enable"
            return Response.ok()
        }
        if (id == "repeater") {
            if (action !in setOf("enable", "disable")) return Response.error(400, "The Wi-Fi repeater can only be turned on or off")
            return repeater.setEnabled(action == "enable")?.let { Response.error(409, it) } ?: Response.ok()
        }
        if (id == "solver") {
            if (action !in setOf("enable", "disable")) return Response.error(400, "The Cloudflare solver can only be turned on or off")
            cfg.solverEnabled = action == "enable"
            if (cfg.solverEnabled) solver.start() else solver.stop()
            return Response.ok()
        }
        if (id == "ai") {
            if (action !in setOf("enable", "disable")) return Response.error(400, "AI can only be turned on or off")
            ai.cfg.enabled = action == "enable"
            if (ai.cfg.enabled) ai.start() else ai.stop()
            // Starts or stops the on-phone model with the other services.
            ServerService.restart(ctx)
            return Response.ok()
        }
        CORE.firstOrNull { it.id == id }?.let { m ->
            when (action) {
                "enable", "disable" -> setCoreEnabled(m.id, action == "enable", r)?.let { return it }
                else -> return Response.error(400, "built-in modules can only be enabled or disabled")
            }
            ServerService.restart(ctx)
            return Response.ok()
        }
        val app = apps.catalog.firstOrNull { it.id == id } ?: return Response.error(404, "no module $id")
        if (Jobs.running && action in setOf("install", "update", "remove", "clear")) return Response.error(409, "another install is running")
        when (action) {
            "install" -> {
                if (apps.isInstalled(app)) return Response.ok()
                val arch = runCatching { Oci.archFor(paths.libDir) }.getOrNull()
                val check = StoreCore.check(arch, app.arches, app.size, paths.root.usableSpace / (1024L * 1024L))
                check.message(false)?.let { return Response.error(409, it) }
                ServerService.install(ctx, app)
            }
            "update" -> {
                if (!apps.isInstalled(app)) return Response.error(409, "${app.name} isn't installed")
                ServerService.update(ctx, app)
            }
            "remove" -> r.json().let {
                val library = it.optBoolean("deleteLibrary")
                if (library && !LibraryDeleteCore.confirmed(it.optString(LibraryDeleteCore.FIELD))) return Response.error(400, LibraryDeleteCore.REFUSED)
                ServerService.uninstall(ctx, app, it.optBoolean("deleteData") || library, library)
            }
            "clear" -> {
                if (!apps.isInstalled(app)) return Response.error(409, "${app.name} isn't installed")
                val body = r.json()
                val library = body.optBoolean("deleteLibrary")
                if (library && !LibraryDeleteCore.confirmed(body.optString(LibraryDeleteCore.FIELD))) return Response.error(400, LibraryDeleteCore.REFUSED)
                ServerService.clearData(ctx, app, library)
            }
            "enable", "disable" -> {
                cfg.setDisabled(app.id, action == "disable")
                ServerService.restart(ctx)
            }
            else -> return Response.error(400, "unknown action $action")
        }
        return Response.ok()
    }

    // --- moving apps between phones ----------------------------------------------------------

    /**
     * An app's data for the phone taking it over (see [ServerService.move]); ?size=1 only
     * measures it. The app must be off, so its database isn't copied mid-write.
     */
    private fun exportApp(id: String, r: Request, peer: Peer?): Response {
        moduleGate("backup")?.let { return it }
        if (peer == null) return Response.error(403, "Only other phones in the cluster can copy an app's data")
        val app = apps.catalog.firstOrNull { it.id == id } ?: return Response.error(404, "no module $id")
        if (!apps.isInstalled(app)) return Response.error(409, "${app.name} isn't installed on ${cluster.name}")
        val library = r.query["library"] == "1"
        val roots = apps.archiveRoots(app, cfg, alpine, library)
        if (r.query["size"] == "1") {
            val lib = roots.firstOrNull { it.name == "library" }
            return Response.json(JSONObject()
                .put("bytes", AppArchive.size(roots.filter { it !== lib }))
                .put("libraryBytes", lib?.let { AppArchive.size(listOf(it)) } ?: 0)
                .put("sharedWith", jsonArray(apps.sharing(app).map { it.name })))
        }
        if (!cfg.isDisabled(app.id) || app.serviceNames.any { daemon(it) != null }) {
            return Response.error(409, "Turn ${app.name} off on ${cluster.name} first")
        }
        return Response(200, ByteArray(0), "application/octet-stream", stream = { AppArchive.write(roots, it) })
    }

    /** Takes over app or deployment [id] from another phone; runs as a job on this phone. */
    private fun startMove(kind: String, id: String, r: Request): Response {
        moduleGate("backup")?.let { return it }
        moduleGate("cluster")?.let { return it }
        val body = r.json()
        val from = cluster.state.peer(body.optString("from")) ?: return Response.error(404, "Pick a phone in the cluster to move it from")
        if (Jobs.running) return Response.error(409, "Another job is running on ${cluster.name}; wait for it to finish")
        if (kind == "modules") {
            val app = apps.catalog.firstOrNull { it.id == id } ?: return Response.error(404, "no module $id")
            val arch = Oci.archFor(paths.libDir)
            if (app.arches.isNotEmpty() && arch !in app.arches) return Response.error(409, "${app.name} isn't available for ${cluster.name}'s CPU ($arch)")
        } else {
            if (!Regex("[a-z0-9-]{1,64}").matches(id)) return Response.error(400, "invalid deployment")
            if (deploys.get(id) != null) return Response.error(409, "${cluster.name} already has a deployment called $id")
        }
        ServerService.move(ctx, if (kind == "modules") "app" else "deploy", id, from.id, body.optBoolean("library"), body.optBoolean("removeSource"))
        return Response.ok()
    }

    private fun coreEnabled(id: String) = when (id) {
        "ssh" -> cfg.sshEnabled
        "web" -> cfg.webEnabled
        "tunnel" -> cfg.tunnelToken.isNotEmpty() && !cfg.isDisabled("tunnel")
        "tailscale" -> cfg.tailscaleEnabled
        else -> false
    }

    /** Returns an error response, or null on success. */
    private fun setCoreEnabled(id: String, on: Boolean, r: Request): Response? {
        when (id) {
            "ssh" -> cfg.sshEnabled = on
            "web" -> cfg.webEnabled = on
            "tunnel" -> {
                val token = r.json().optString("token").trim()
                if (token.isNotEmpty()) cfg.tunnelToken = token
                if (on && cfg.tunnelToken.isEmpty()) return Response.error(400, "a tunnel token is needed")
                cfg.setDisabled("tunnel", !on)
            }
            "tailscale" -> {
                if (on) saveTailscale(r.json())?.let { return it }
                cfg.tailscaleEnabled = on
            }
        }
        return null
    }

    // --- Tailscale ----------------------------------------------------------------------

    private val tailscale get() = Tailscale(paths, cfg)

    private fun tailscaleJson() = JSONObject()
        .put("enabled", cfg.tailscaleEnabled)
        .put("hostname", cfg.tailscaleHostname)
        .put("hasAuthKey", cfg.tailscaleAuthKey.isNotEmpty())
        .put("exitNode", cfg.tailscaleExitNode)
        .put("routes", cfg.tailscaleRoutes)
        .put("tags", cfg.tailscaleTags)
        .put("serve", cfg.tailscaleServe)
        .put("proxy", cfg.tailscaleProxy)
        .put("proxyPort", Tailscale.PROXY_PORT)
        .put("status", if (cfg.tailscaleEnabled) tailscale.status() else JSONObject().put("state", "Stopped"))

    private fun tailscaleRoute(r: Request, seg: List<String>): Response {
        if (r.method == "GET" && seg.isEmpty()) return Response.json(tailscaleJson())
        if (r.method != "POST") return Response.error(404, "No such Tailscale endpoint")
        if (!cfg.tailscaleEnabled || daemon("tailscaled") == null) return Response.error(409, "Turn on the Tailscale module first")
        when (seg) {
            emptyList<String>() -> {
                val proxy = cfg.tailscaleProxy
                saveTailscale(r.json())?.let { return it }
                // The proxy is a tailscaled flag, so it needs a new process (which then applies
                // everything); the rest is applied to the running one with `tailscale up`.
                if (proxy != cfg.tailscaleProxy) ServerService.restart(ctx) else background { tailscale.apply() }
                // Never fail silently when publishing before login: say plainly
                // that the choice was saved and takes effect after connecting.
                val state = tailscale.status().optString("state")
                if (cfg.tailscaleServe != "off" && state != "Running") {
                    return Response.json(JSONObject().put("ok", true).put("pending", true)
                        .put("state", state)
                        .put("message", "Publication saved. It takes effect as soon as Tailscale connects."))
                }
            }
            listOf("login") -> background { tailscale.apply() }
            listOf("logout") -> tailscale.logout()?.let { return Response.error(500, it) }
            else -> return Response.error(404, "No such Tailscale endpoint")
        }
        return Response.ok()
    }

    private fun background(block: () -> Unit) = Thread(block, "tailscale-up").apply { isDaemon = true; start() }

    /** Validates and saves Tailscale settings present in [body]; returns an error, or null. */
    private fun saveTailscale(body: JSONObject): Response? {
        val host = body.optString("hostname", cfg.tailscaleHostname).trim().lowercase()
        if (!Regex("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?").matches(host)) {
            return Response.error(400, "Use letters, digits and dashes for the device name")
        }
        val cidr = Regex("[0-9a-fA-F:.]+/[0-9]{1,3}")
        val routes = body.optString("routes", cfg.tailscaleRoutes).split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        routes.firstOrNull { !cidr.matches(it) }?.let { return Response.error(400, "$it isn't a subnet like 192.168.1.0/24") }
        val tagPattern = Regex("tag:[a-zA-Z][a-zA-Z0-9-]{0,62}")
        val tags = body.optString("tags", cfg.tailscaleTags).split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            .map { if (it.startsWith("tag:")) it else "tag:$it" }
        if (tags.size > 16 || tags.any { !tagPattern.matches(it) }) {
            return Response.error(400, "Use up to 16 Tailscale tags like tag:server")
        }
        val serve = body.optString("serve", cfg.tailscaleServe)
        if (serve !in setOf("off", "tailnet", "funnel")) return Response.error(400, "Unknown Serve mode")
        cfg.tailscaleHostname = host
        cfg.tailscaleRoutes = routes.joinToString(",")
        cfg.tailscaleTags = tags.joinToString(",")
        cfg.tailscaleServe = serve
        if (body.has("exitNode")) cfg.tailscaleExitNode = body.optBoolean("exitNode")
        if (body.has("proxy")) cfg.tailscaleProxy = body.optBoolean("proxy")
        // An empty key keeps the saved one; "clearAuthKey" forgets it.
        body.optString("authKey").trim().takeIf { it.isNotEmpty() }?.let { cfg.tailscaleAuthKey = it }
        if (body.optBoolean("clearAuthKey")) cfg.tailscaleAuthKey = ""
        return null
    }

    // --- guided publish + quick tunnel ------------------------------------------------------
    // One place to publish a folder, a store service, a deployment or a port:
    // at home, to the user's Tailscale devices, at a temporary public
    // trycloudflare.com address (no account or token; it changes on every
    // restart and never republishes itself after a reboot), or at a domain.

    private fun publishJson(): JSONObject {
        val daemon = daemon(PublishCore.QUICK_SERVICE)
        val running = daemon?.state == Supervisor.State.RUNNING
        val url = if (running) PublishCore.latestQuickUrl(daemon.log.tail(200)) else null
        val ts = if (cfg.tailscaleEnabled) tailscale.status() else JSONObject().put("state", "Stopped")
        val folders = mutableListOf("")
        paths.www.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.map { it.name }?.sorted()?.let { folders += it }
        return JSONObject()
            .put("quick", JSONObject()
                .put("enabled", QuickTunnel.enabled)
                .put("state", when {
                    !QuickTunnel.enabled -> "off"
                    daemon == null -> "starting"
                    else -> daemon.state.name.lowercase()
                })
                .put("url", url ?: JSONObject.NULL)
                .put("target", QuickTunnel.target ?: JSONObject.NULL)
                .put("remembered", Publish.remembered(cfg) ?: JSONObject.NULL))
            .put("lanIp", Device.localIps().firstOrNull() ?: JSONObject.NULL)
            .put("tailscale", JSONObject()
                .put("enabled", cfg.tailscaleEnabled)
                .put("state", ts.optString("state"))
                .put("dnsName", ts.optString("dnsName"))
                .put("ips", ts.optJSONArray("ips") ?: org.json.JSONArray()))
            .put("apps", jsonArray(apps.installed().map { a ->
                JSONObject().put("id", a.id).put("name", a.name).put("port", a.port)
                    .put("enabled", !cfg.isDisabled(a.id))
            }))
            .put("deploys", jsonArray(deploys.all().map { d ->
                JSONObject().put("id", d.id).put("name", d.name).put("port", d.port)
            }))
            .put("folders", jsonArray(folders))
            .put("domains", domains.hosts())
            .put("namedTunnel", cfg.tunnelToken.isNotEmpty() && !cfg.isDisabled("tunnel"))
    }

    @Synchronized
    private fun publishRoute(r: Request): Response {
        if (r.method == "GET") return Response.json(publishJson())
        if (r.method != "POST") return Response.error(404, "No such publish endpoint")
        val body = r.json()
        if (body.optString("action") == "quick-off") {
            QuickTunnel.disable()
            Thread({ runCatching { domains.apply() } }, "domains-apply").apply { isDaemon = true; start() }
            if (ServerService.running) ServerService.restart(ctx)
            return Response.json(publishJson().put("reach", "quick").put("address", JSONObject.NULL))
        }
        val reach = PublishCore.reach(body.optString("reach"))
            ?: return Response.error(400, "Choose who can reach it: home, tailscale, quick or domain")
        val target = PublishCore.target(body.optJSONObject("target"), Publish.reserved(cfg))
            .getOrElse { return Response.error(400, it.message ?: "Choose what to publish") }
        // The target must exist now, so the address handed out actually answers.
        when (target.optString("type")) {
            "app" -> {
                val app = apps.catalog.firstOrNull { it.id == target.optString("id") }
                    ?: return Response.error(400, "Unknown app")
                if (!apps.isInstalled(app)) return Response.error(409, "${app.name} is not installed yet")
                if (cfg.isDisabled(app.id)) return Response.error(409, "${app.name} is turned off; turn it on in Modules first")
            }
            "deploy" -> if (deploys.get(target.optString("id")) == null)
                return Response.error(409, "That deployment no longer exists")
            "static" -> {
                val dir = java.io.File(paths.www, target.optString("path"))
                val root = paths.www.canonicalFile
                if (dir.canonicalFile.path != root.path && !dir.canonicalFile.path.startsWith(root.path + java.io.File.separator) || !dir.isDirectory)
                    return Response.error(409, "That folder is not in ~/www yet")
            }
        }
        val port = PublishCore.resolvePort(target, Publish.appPorts(apps), Publish.deployPorts(deploys), cfg.webPort)
            ?: return Response.error(409, "That target has no local port")
        val ts = if (cfg.tailscaleEnabled) tailscale.status() else JSONObject()
        val tsRunning = ts.optString("state") == "Running"
        fun result(address: String?, needs: String? = null) = Response.json(publishJson()
            .put("reach", PublishCore.reachValue(reach))
            .put("address", address ?: JSONObject.NULL)
            .put("needs", needs ?: JSONObject.NULL))
        return when (reach) {
            PublishCore.Reach.HOME -> result(PublishCore.address(reach, target, port,
                Device.localIps().firstOrNull(), null, null, null, null),
                if (Device.localIps().isEmpty()) "wifi" else null)
            PublishCore.Reach.TAILSCALE -> result(
                if (tsRunning) PublishCore.address(reach, target, port, null,
                    ts.optString("dnsName"), ts.optJSONArray("ips")?.optString(0), null, null) else null,
                if (tsRunning) null else "tailscale")
            PublishCore.Reach.QUICK -> {
                // Public and unauthenticated by design; the UI confirms first.
                // Web hosting fronts it, so turn it on as part of the one tap.
                val previous = QuickTunnel.target
                QuickTunnel.enable(target)
                cfg.quickTunnelTarget = target.toString()
                cfg.webEnabled = true
                val error = domains.apply()
                if (error != null) {
                    if (previous == null) QuickTunnel.disable() else QuickTunnel.enable(previous)
                    domains.apply()
                    return Response.error(409, "Caddy rejected the publish config: $error")
                }
                if (ServerService.running) ServerService.restart(ctx) else ServerService.start(ctx)
                result(null, "starting")
            }
            PublishCore.Reach.DOMAIN -> {
                val host = DomainsCore.host(body.optString("host"))
                    ?: return Response.error(400, "Enter a domain name like blog.example.com")
                val webWasOn = cfg.webEnabled
                cfg.webEnabled = true
                val saved = domains.publishDomain(host, target)
                if (saved.status !in 200..299) {
                    cfg.webEnabled = webWasOn
                    return saved
                }
                // Web hosting serves the domain: when this publish turned it
                // on, start Caddy now instead of waiting for a later restart.
                if (!webWasOn) {
                    if (ServerService.running) ServerService.restart(ctx) else ServerService.start(ctx)
                }
                result(PublishCore.address(reach, target, port, null, null, null, null, host),
                    if (cfg.tunnelToken.isEmpty()) "named-tunnel" else null)
            }
        }
    }

    /** Home-server mode state for Settings (phone app mirrors this). */
    private fun homeServerJson(): JSONObject {
        val pm = ctx.getSystemService(android.os.PowerManager::class.java)
        val battery = pm.isIgnoringBatteryOptimizations(ctx.packageName)
        val switches = cfg.homeSwitches
        return JSONObject()
            .put("mode", cfg.homeServerMode)
            .put("batteryUnrestricted", battery)
            .put("autostart", switches.autostart)
            .put("healthAlerts", switches.healthAlerts)
            .put("healthRecovery", switches.healthRecovery)
            .put("ready", HomeServerCore.ready(cfg.homeServerMode, battery, switches))
            .put("charging", Device(ctx).charging)
    }

    private fun settings() = JSONObject().put("autostart", cfg.autostart).put("cameraEnabled", cfg.cameraEnabled).put("wolEnabled", cfg.wolEnabled)
        .put("dashboardPort", cfg.dashboardPort).put("sshPort", cfg.sshPort).put("webPort", cfg.webPort)
        .put("appsDns", cfg.appsDns).put("homeServer", homeServerJson())

    private fun saveSettings(r: Request): Response = synchronized(auth) {
        val body = r.json()
        val password = body.optString("password")
        if (password.isNotEmpty()) {
            val result = auth.password(r.client) { passwordMatches(body.optString("currentPassword")) }
            if (!result.accepted) return authError(result, 403)
            if (password.length !in 12..128 || password.any { it.isISOControl() }) {
                return Response.error(400, "Use 12–128 characters without control characters")
            }
        }
        if (body.has("autostart") && body.opt("autostart") !is Boolean) return Response.error(400, "Invalid startup preference")
        if (body.has("autostart")) cfg.autostart = body.getBoolean("autostart")
        if (body.has("homeServer")) {
            if (body.opt("homeServer") !is Boolean) return Response.error(400, "Invalid home server preference")
            val on = body.getBoolean("homeServer")
            if (on && !cfg.homeServerMode) {
                cfg.homeServerPrior = cfg.homeSwitches
                cfg.homeSwitches = HomeServerCore.enable(cfg.homeSwitches)
                cfg.homeServerMode = true
            } else if (!on && cfg.homeServerMode) {
                cfg.homeSwitches = HomeServerCore.disable(cfg.homeSwitches, cfg.homeServerPrior)
                cfg.homeServerPrior = null
                cfg.homeServerMode = false
            }
        }
        if (body.has("appsDns")) {
            val dns = DnsConfig.parseCustom(body.optString("appsDns"))
                ?: return Response.error(400, "Enter up to three IP addresses, like 1.1.1.1, 9.9.9.9")
            cfg.appsDns = dns.joinToString(", ")
            Thread({ runCatching { Alpine(ctx, paths).refresh() } }, "dns").start()
        }
        if (body.has("sshPort")) {
            moduleGate("terminal")?.let { return it }
            val port = body.optInt("sshPort", -1)
            if (!Config.validPort(port)) return Response.error(400, "Choose a port between 1024 and 65535 that ServerDroid doesn't use")
            if (port != cfg.sshPort) {
                if (!portFree(port) || deploys.usesPort(port)) return Response.error(409, "Another app on the phone is already using port $port")
                cfg.sshPort = port
                if (cfg.sshEnabled) ServerService.restart(ctx)
            }
        }
        if (password.isNotEmpty()) {
            synchronized(auth) {
                cfg.dashboardPassword = password
                auth.revokeSessions()
                return newSession(r)
            }
        }
        return Response.ok()
    }

    private fun portFree(port: Int) = try {
        java.net.ServerSocket(port).close()
        true
    } catch (_: java.io.IOException) {
        false
    }

    private fun cameraRoute(r: Request, seg: List<String>): Response {
        if (!cfg.cameraEnabled) return Response.error(409, "Enable the IPCam module first")
        val service = CameraService.instance
        val dir = CameraService.directory(ctx)
        if (r.method == "GET" && seg.isEmpty()) {
            val state = service?.request("status")?.let {
                if (it.status == 200) JSONObject(String(it.body)) else null
            } ?: JSONObject().put("armed", false)
            state.put("cameras", jsonArray(CameraService.cameras(ctx)))
            val preferences = CameraPreferences(ctx)
            state.put("storage", JSONObject().put("quotaMb", preferences.quotaMb)
                .put("usedBytes", CaptureStore(dir) { preferences.quotaMb * 1024L * 1024 }.used()))
            state.put("files", jsonArray(dir.listFiles().orEmpty()
                .filter { it.isFile && it.extension in setOf("jpg", "mp4", "wav") }
                .sortedByDescending { it.name }.take(100).map {
                    JSONObject().put("name", it.name).put("bytes", it.length())
                }))
            return Response.json(state)
        }
        if (r.method == "GET" && seg == listOf("audio")) {
            return service?.let { Response.json(it.audio(r.query["after"]?.toLongOrNull() ?: 0)) }
                ?: Response.error(409, "Enable IPCam access in the phone app")
        }
        if (r.method == "GET" && seg.size == 2 && seg[0] == "files") {
            val name = seg[1]
            if (!Regex("[0-9]+-[0-9a-f-]+\\.(jpg|mp4|wav)").matches(name)) return Response.error(404, "No such capture")
            val file = java.io.File(dir, name)
            if (!file.isFile) return Response.error(404, "No such capture")
            return files.download(r, file)
        }
        if (r.method == "GET" && seg == listOf("live", "frame")) {
            val live = service ?: return Response.error(409, "Enable IPCam access in the phone app")
            val (seq, jpeg) = live.nextFrame(r.query["after"]?.toLongOrNull() ?: -1) ?: return Response(204, byteArrayOf())
            return Response(200, jpeg, "image/jpeg", mapOf("X-Frame" to seq.toString(), "Cache-Control" to "no-store"))
        }
        if (r.method == "POST" && seg == listOf("settings") && service == null) {
            return try {
                val body = r.json()
                val id = body.getString("id")
                require(id in ctx.getSystemService(android.hardware.camera2.CameraManager::class.java).cameraIdList) { "Unknown camera" }
                CameraPreferences(ctx).save(id, body)
                Response.json(JSONObject().put("saved", true))
            } catch (e: Exception) { Response.error(400, e.message ?: "Invalid camera settings") }
        }
        if (r.method == "POST" && seg == listOf("storage") && service == null) {
            return try {
                val preferences = CameraPreferences(ctx)
                val quota = r.json().getInt("quotaMb")
                require(quota in 128..102400) { "Storage must be between 128 and 102400 MB" }
                val store = CaptureStore(dir) { preferences.quotaMb * 1024L * 1024 }
                check(store.activeBytes() <= quota * 1024L * 1024) { "Incomplete captures occupy more than the requested quota" }
                preferences.quotaMb = quota
                check(store.reserve(0)) { "Could not free enough capture storage" }
                Response.json(JSONObject().put("saved", true))
            } catch (e: Exception) { Response.error(400, e.message ?: "Invalid storage settings") }
        }
        if (r.method == "POST" && seg.joinToString("/") in setOf("photo", "record", "stop", "torch", "live/start", "live/stop", "microphone/start", "microphone/stop", "announce", "settings", "storage", "monitor/start", "monitor/stop")) {
            return service?.request(seg.joinToString("/"), r.json())
                ?: Response.error(409, "Enable IPCam camera and microphone access in the phone app first")
        }
        return Response.error(404, "No such IPCam endpoint")
    }

    private fun createDeploy(r: Request): Response {
        val d = try {
            deploys.create(r.json())
        } catch (e: IllegalArgumentException) {
            return Response.error(400, e.message ?: "invalid deployment")
        }
        // An uploaded project deploys once its archive arrives.
        if (d.source == "git") ServerService.deploy(ctx, d.id)
        // The hook secrets are shown this once; only the token's hash is kept.
        return Response.json(d.toJson(null).put("token", deploys.issueToken(d.id)).put("webhookSecret", d.webhookSecret))
    }

    private fun deployAction(id: String, action: String): Response {
        deploys.get(id) ?: return Response.error(404, "no deployment $id")
        when (action) {
            "redeploy" -> ServerService.deploy(ctx, id)
            "restart" -> return restart(Deploys.serviceName(id))
            else -> return Response.error(400, "unknown action $action")
        }
        return Response.ok()
    }

    private fun deleteDeploy(id: String): Response {
        deploys.get(id) ?: return Response.error(404, "no deployment $id")
        ServerService.undeploy(ctx, id)
        return Response.ok()
    }

    private class Core(val id: String, val name: String, val description: String, val port: Int, val service: String)

    companion object {
        @Volatile private var phoneInstance: Dashboard? = null

        /** Issue a normal session only after our own HTTP listener has started. */
        fun sessionForPhone(): String? {
            val live = phoneInstance ?: return null
            return synchronized(live.auth) {
                if (phoneInstance !== live) null else {
                    val token = live.auth.newSession()
                    "$COOKIE=$token; Max-Age=${AuthSecurity.SESSION_MS / 1000}; Path=/; HttpOnly; SameSite=Strict"
                }
            }
        }

        /** The private, non-exported phone settings screen is already trusted. */
        fun changePasswordFromPhone(ctx: Context, password: String) {
            require(PhoneSettings.validPassword(password)) { "Use 12–128 characters without control characters" }
            val live = phoneInstance
            if (live != null) synchronized(live.auth) {
                live.cfg.dashboardPassword = password
                live.auth.revokeSessions()
            } else {
                val config = Config(ctx)
                config.dashboardPassword = password
                AuthSecurity(config.dashboardAuth, persist = { config.dashboardAuth = it }).revokeSessions()
            }
        }

        private const val COOKIE = "homedroid_session"
        private val VENDOR = setOf("xterm.js", "xterm.css", "addon-fit.js", "JetBrainsMono-Regular.woff2")

        private val SECURITY_HEADERS = mapOf(
            "Content-Security-Policy" to "default-src 'self'; img-src 'self' blob:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; object-src 'none'; frame-src http: https:; base-uri 'none'; frame-ancestors 'none'; form-action 'self'",
            "X-Frame-Options" to "DENY",
            "Referrer-Policy" to "no-referrer",
        )


        /** id -> (name EN, name PT-BR, description EN, description PT-BR) for optional modules. */
        private val OPTIONAL_META = mapOf(
            "dock" to listOf("Dock", "Dock", "Bedside clock, screen saver and charging display.", "Relógio de cabeceira, proteção de tela e tela ao carregar."),
            "macropads" to listOf("MacroPads", "MacroPads", "Button decks to control your PC, with an editor.", "Decks de botões para controlar o PC, com editor."),
            "desktop" to listOf("Desktop & webcam", "Desktop e webcam", "Pair the PC companion and use this phone as a webcam.", "Pareie o companion do PC e use o celular como webcam."),
            "repeater" to listOf("Wi-Fi repeater", "Repetidor Wi-Fi", "Share this phone's internet over its own Wi-Fi network.", "Compartilhe a internet do celular pela própria rede Wi-Fi."),
            "solver" to listOf("Cloudflare solver", "Solver Prowlarr", "Passes Cloudflare checks for Prowlarr on this phone.", "Passa checagens Cloudflare para o Prowlarr neste celular."),
            "ai" to listOf("AI, Hermes & routines", "IA, Hermes e rotinas", "Local models, chat, the Hermes agent and scheduled routines.", "Modelos locais, chat, agente Hermes e rotinas agendadas."),
            "cluster" to listOf("Cluster", "Cluster", "Pair several phones and manage them as one server.", "Pareie vários celulares e gerencie como um servidor só."),
            "ddns" to listOf("Dynamic DNS", "DNS dinâmico", "Keep a hostname pointing at this phone when the IP changes.", "Mantenha um nome apontando para o celular quando o IP mudar."),
            "domains" to listOf("Domains & tunnel", "Domínios e túnel", "Publish a site, custom domains, Cloudflare Tunnel (named or temporary) and request logs.", "Publicar um site, domínios próprios, túnel Cloudflare (nomeado ou temporário) e registros de acesso."),
            "deploys" to listOf("Deployments", "Deploys", "Host your projects from Git or an uploaded archive.", "Hospede seus projetos do Git ou de um arquivo enviado."),
            "documents" to listOf("Documents", "Documentos", "A built-in JSON document store for scripts and apps.", "Banco de documentos JSON embutido para scripts e apps."),
            "databases" to listOf("Databases", "Bancos de dados", "Browse SQLite databases and run SQL queries.", "Explore bancos SQLite e rode consultas SQL."),
            "firewall" to listOf("Firewall", "Firewall", "Allow and deny rules for the dashboard and sites.", "Regras de permitir e bloquear para painel e sites."),
            "diagnostics" to listOf("Diagnostics", "Diagnósticos", "Health checks and fixes for this phone and server.", "Checagens de saúde e correções do celular e do servidor."),
            "backup" to listOf("Backup & move", "Backup e mover", "Export apps and their data, or move them to another phone.", "Exporte apps e dados, ou mova para outro celular."),
            "terminal" to listOf("Terminal & SSH", "Terminal e SSH", "Shell, SSH and SFTP admin access to this phone.", "Terminal, SSH e SFTP de administração neste celular."),
            "wol" to listOf("Wake on LAN", "Wake on LAN", "Wake computers at home from anywhere.", "Ligue computadores de casa de qualquer lugar."),
            "network" to listOf("Network tools", "Ferramentas de rede", "Speed tests and device discovery on your network.", "Teste de velocidade e descoberta de aparelhos na rede."),
            "mcp" to listOf("MCP server", "Servidor MCP", "Let AI assistants look after this phone via MCP.", "Deixe assistentes de IA cuidarem do celular via MCP."),
            "mail" to listOf("Mail setup", "Configurar e-mail", "Set up and check the mail service from the store.", "Configure e confira o serviço de e-mail da loja."),
            "camera" to listOf("IPCam", "IPCam", "Camera, microphone and motion monitoring from the panel.", "Câmera, microfone e movimento pelo painel."),
            "applock" to listOf("App lock", "Bloqueio do app", "PIN and biometric lock for the ServerDroid app.", "Bloqueio do app ServerDroid com PIN e biometria."),
        )

        private val CORE = listOf(
            Core("ssh", "SSH & SFTP", "Shell and file transfer, public-key login only.", Config.DEFAULT_SSH_PORT, "sshd"),
            Core("web", "Web hosting", "Caddy web server for ~/www and deployed sites.", 8080, "caddy"),
            Core("tunnel", "Cloudflare Tunnel", "Publishes services on the internet, no port forwarding.", 0, "cloudflared"),
            Core("tailscale", "Tailscale", "Private access from your own devices, anywhere. No VPN slot or root needed.", 0, "tailscaled"),
        )
    }
}
