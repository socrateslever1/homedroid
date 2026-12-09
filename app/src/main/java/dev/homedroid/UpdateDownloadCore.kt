package dev.homedroid

import java.io.File
import java.security.MessageDigest
import java.util.Locale

/** Pure validation for update assets; no Android or network dependencies. */
object UpdateDownloadCore {
    const val MAX_BYTES = 512L * 1024 * 1024

    fun digestValue(raw: String): String? =
        raw.lowercase(Locale.ROOT).takeIf { it.matches(Regex("sha256:[a-f0-9]{64}")) }?.removePrefix("sha256:")

    fun validSize(size: Long): Boolean = size in 1L..MAX_BYTES

    fun verify(file: File, size: Long, expected: String): Boolean {
        if (!validSize(size) || !expected.matches(Regex("[a-f0-9]{64}")) ||
            !file.isFile || file.length() != size) return false
        val md = MessageDigest.getInstance("SHA-256")
        var read = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                read += n
                if (read > size) return false
                md.update(buffer, 0, n)
            }
        }
        val hash = md.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
        return read == size && hash == expected
    }
}
