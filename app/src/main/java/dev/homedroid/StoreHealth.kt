package dev.homedroid

import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

/** Bounded local checks. HTTP availability does not prove account setup or full functional health. */
object StoreHealth {
    private data class Snapshot(val owner: java.lang.ref.WeakReference<Supervisor>, val ready: Map<String, Boolean>)
    @Volatile private var snapshot: Snapshot? = null

    fun ready(owner: Supervisor?, app: AppDef): Boolean? =
        snapshot?.takeIf { owner != null && it.owner.get() === owner }?.ready?.get(app.id)

    fun needsSetup(app: AppDef, alpine: Alpine): Boolean =
        StoreCore.requiresMailSetup(app.id, java.io.File(alpine.root, "var/lib/stalwart/setup/bootstrap.json").isFile)

    fun listening(port: Int): Boolean = runCatching {
        Socket(Proxy.NO_PROXY).use { it.connect(InetSocketAddress("127.0.0.1", port), 250) }
        true
    }.getOrDefault(false)

    fun probe(owner: Supervisor?, app: AppDef): Boolean {
        if (owner == null || app.port !in 1..65535) return false
        val daemons = owner.daemons.associateBy { it.spec.name }
        if (app.serviceNames.any { daemons[it]?.state != Supervisor.State.RUNNING }) return false
        return runCatching {
            val conn = URL("http://127.0.0.1:" + app.port + StoreCore.healthPath(app.id)).openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                conn.connectTimeout = 700
                conn.readTimeout = 700
                conn.instanceFollowRedirects = false
                if (app.id == "aria2") {
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    val request = """{"jsonrpc":"2.0","id":"health","method":"aria2.getVersion","params":[]}""".toByteArray(Charsets.UTF_8)
                    conn.setFixedLengthStreamingMode(request.size)
                    conn.outputStream.use { it.write(request) }
                    // An authenticated RPC endpoint may reject this unauthenticated request.
                    val code = conn.responseCode
                    code == 401 || code == 403 || StoreCore.healthyHttp(app.id, code)
                } else {
                    conn.requestMethod = "GET"
                    StoreCore.healthyHttp(app.id, conn.responseCode)
                }
            } finally { conn.disconnect() }
        }.getOrDefault(false)
    }

    fun refresh(owner: Supervisor?, installed: List<AppDef>) {
        if (owner == null) { snapshot = null; return }
        val result = installed.associate { it.id to probe(owner, it) }
        if (ServerService.supervisor === owner) snapshot = Snapshot(java.lang.ref.WeakReference(owner), result)
    }
}
