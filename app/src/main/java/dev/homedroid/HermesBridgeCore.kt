package dev.homedroid

import java.security.MessageDigest

/** Dedicated local inference access: never grants dashboard, MCP, or cloud credentials. */
object HermesBridgeCore {
    const val PORT = 8092
    const val URL = "http://127.0.0.1:8092/v1"
    fun authorized(remote: String, supplied: String?, expected: String): Boolean =
        remote == "127.0.0.1" && expected.isNotEmpty() && supplied != null &&
            MessageDigest.isEqual(supplied.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))
    fun models(alias: String?): List<String> = if (alias.isNullOrBlank()) emptyList() else listOf("local/$alias")
}
