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

    fun initialLogin(app: AppDef, alpine: Alpine, pt: Boolean): String? {
        val relative = StoreCore.credentialFile(app.id) ?: return null
        return runCatching {
            val file = java.io.File(alpine.root, relative)
            if (!file.isFile || file.length() !in 1..64) return null
            val password = file.readText().trim()
            if (!password.matches(Regex("[0-9a-f]{32}"))) return null
            if (pt) "Conta inicial: admin / $password (se ainda não foi alterada)."
            else "Initial login: admin / $password (if not changed)."
        }.getOrNull()
    }

    fun listening(port: Int): Boolean = runCatching {
        Socket(Proxy.NO_PROXY).use { it.connect(InetSocketAddress("127.0.0.1", port), 250) }
        true
    }.getOrDefault(false)

    fun probe(owner: Supervisor?, app: AppDef): Boolean {
        if (owner == null) return false
        val daemons = owner.daemons.associateBy { it.spec.name }
        if (app.serviceNames.any { daemons[it]?.state != Supervisor.State.RUNNING }) return false
        // Some catalog entries install a CLI or background helper rather than an HTTP service.
        // Their running supervisor process is the health signal; probing a made-up port would
        // leave a successful installation stuck in "checking" forever.
        if (!app.openable) return true
        if (app.port !in 1..65535) return false
        if (app.id == "mosquitto") return mqttResponds(app.port)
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

    // MQTT 3.1.1 CONNECT without credentials must receive a rejection, not anonymous access.
    private fun mqttResponds(port: Int): Boolean = runCatching {
        Socket(Proxy.NO_PROXY).use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 700)
            socket.soTimeout = 700
            val packet = byteArrayOf(0x10, 0x0f, 0, 4, 77, 81, 84, 84, 4, 2, 0, 10, 0, 3, 104, 100, 114)
            socket.getOutputStream().apply { write(packet); flush() }
            val input = java.io.DataInputStream(socket.getInputStream())
            input.readUnsignedByte() == 0x20 && input.readUnsignedByte() == 2 &&
                input.readUnsignedByte() == 0 && input.readUnsignedByte() in 4..5
        }
    }.getOrDefault(false)

    fun refresh(owner: Supervisor?, installed: List<AppDef>) {
        if (owner == null) { snapshot = null; return }
        val result = installed.associate { it.id to probe(owner, it) }
        if (ServerService.supervisor === owner) snapshot = Snapshot(java.lang.ref.WeakReference(owner), result)
    }
}
