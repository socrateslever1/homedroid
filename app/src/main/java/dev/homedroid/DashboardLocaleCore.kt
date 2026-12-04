package dev.homedroid

import org.json.JSONObject

/** Translate only reviewed, literal UI source fragments. Never translate runtime data or DOM. */
object DashboardLocaleCore {
    fun portuguese(source: String, catalogue: String): String {
        val boundary = source.indexOf("<body>")
        require(boundary >= 0)
        val json = JSONObject(catalogue)
        require(json.getInt("schema") == 1)
        val entries = json.getJSONArray("patches")
        val patches = LinkedHashMap<String, String>()
        for (i in 0 until entries.length()) {
            val pair = entries.getJSONArray(i)
            val from = pair.getString(0)
            require(from.isNotEmpty() && !patches.containsKey(from))
            patches[from] = pair.getString(1)
        }
        val pattern = Regex(patches.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) })
        val header = source.substring(0, boundary).replace("<html lang=\"en\">", "<html lang=\"pt-BR\">")
        return header + pattern.replace(source.substring(boundary)) { patches.getValue(it.value) }
    }
}
