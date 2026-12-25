package dev.homedroid

import java.io.File

/**
 * CapitalFlow identity and one legacy config migration. Updates run through
 * the common signed driver ([SignedWebUpdates]) like SimpleCapital: the
 * catalog entry declares the capitalflow-cloud-stable channel, its legacy
 * signing domain/bundle name and the production endpoint, so existing
 * installs keep updating from the same signed channel without downgrades.
 */
object CapitalFlowUpdates {
    const val ID = "capitalflow-cloud"

    /** Accept the proxy Host header but keep Caddy bound exclusively to loopback. */
    fun migrateLocalConfig(alpine: Alpine) {
        val root = File(alpine.root, "opt/capitalflow-cloud").canonicalFile
        val config = File(root, "current/Caddyfile").canonicalFile
        if (!config.path.startsWith(root.path + File.separator) || !config.isFile) return
        val old = config.readText()
        val updated = old.replace("http://127.0.0.1:3005 {", "http://:3005 {")
        if (old == updated || !updated.contains("bind 127.0.0.1")) return
        val atomic = android.util.AtomicFile(config)
        val stream = atomic.startWrite()
        try {
            stream.write(updated.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
    }
}
