package dev.homedroid

import org.json.JSONArray

/** Bundled release notes. No network, HTML execution or remote content. */
object ReleaseHistory {
    data class Entry(val version: String, val title: String, val notes: List<String>)

    fun parse(json: String, portuguese: Boolean): List<Entry> {
        val data = JSONArray(json)
        val seen = mutableSetOf<String>()
        val entries = (0 until data.length()).map { i ->
            val item = data.getJSONObject(i)
            val version = item.getString("version")
            require(Regex("""\d+\.\d+\.\d+(?:\.\d+)?(?:-beta)?""").matches(version))
            require(seen.add(version)) { "Duplicate release: $version" }
            val words = item.getJSONObject(if (portuguese) "pt" else "en")
            val title = words.getString("title").trim()
            val notes = words.getJSONArray("notes")
            val lines = (0 until notes.length()).map { notes.getString(it).trim() }
            require(title.isNotEmpty() && lines.isNotEmpty() && lines.all { it.isNotEmpty() })
            Entry(version, title, lines)
        }
        require(entries.isNotEmpty())
        require(entries.zipWithNext().all { (a, b) -> compareVersions(a.version, b.version) > 0 })
        return entries
    }

    private fun compareVersions(a: String, b: String): Int {
        val left = a.substringBefore('-').split('.').map { it.toInt() }
        val right = b.substringBefore('-').split('.').map { it.toInt() }
        for (i in 0 until maxOf(left.size, right.size)) {
            val result = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
            if (result != 0) return result
        }
        return ('-' !in a).compareTo('-' !in b)
    }
}
