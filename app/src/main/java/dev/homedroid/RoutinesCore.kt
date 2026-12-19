package dev.homedroid

import org.json.JSONObject
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.URL
import java.nio.charset.Charset
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

/** When a routine runs: daily or on weekdays at a time, or every few hours. */
class Schedule(val type: String, val time: LocalTime, val hours: Int) {
    /** The first run strictly after [after]. */
    fun next(after: ZonedDateTime): ZonedDateTime {
        if (type == "interval") return after.plusHours(hours.toLong()).withSecond(0).withNano(0)
        var t = after.toLocalDate().atTime(time).atZone(after.zone)
        while (!t.isAfter(after) || type == "weekdays" && t.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) {
            t = t.toLocalDate().plusDays(1).atTime(time).atZone(after.zone)
        }
        return t
    }

    fun toJson(): JSONObject = JSONObject().put("type", type).put("time", "%02d:%02d".format(time.hour, time.minute)).put("hours", hours)

    companion object {
        fun from(o: JSONObject): Schedule {
            val type = o.optString("type", "daily")
            require(type in setOf("daily", "weekdays", "interval")) { "Pick when it runs" }
            val m = Regex("([01]?\\d|2[0-3]):([0-5]\\d)").matchEntire(o.optString("time", "07:00"))
            require(m != null) { "Enter a time like 07:00" }
            val hours = o.optInt("hours", 3)
            require(type != "interval" || hours in 1..24) { "Run every 1 to 24 hours" }
            return Schedule(type, LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()), hours)
        }
    }
}

/** An item from an RSS or Atom feed. */
class FeedItem(val title: String, val link: String, val summary: String, val date: String)

/** Readers for what routines collect, kept free of Android so they can be tested. */
object RoutineText {
    /** Items of an RSS 2.0 or Atom feed, newest first as the feed lists them; empty if it isn't one. */
    fun feed(xml: ByteArray, limit: Int = 12): List<FeedItem> {
        val doc = try {
            val f = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
                // No DOCTYPEs: no external entities, no entity expansion bombs.
                try { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
            }
            if (String(xml, 0, minOf(xml.size, 2048), Charsets.ISO_8859_1).contains("<!DOCTYPE", ignoreCase = true)) return emptyList()
            f.newDocumentBuilder().parse(xml.inputStream())
        } catch (_: Exception) { return emptyList() }
        fun Element.text(tag: String) = getElementsByTagName(tag).let { if (it.length > 0) it.item(0).textContent.orEmpty().trim() else "" }
        val items = doc.getElementsByTagName("item").takeIf { it.length > 0 } ?: doc.getElementsByTagName("entry")
        return (0 until minOf(items.length, limit)).map { i ->
            val e = items.item(i) as Element
            val link = e.text("link").ifEmpty {
                (e.getElementsByTagName("link").item(0) as? Element)?.getAttribute("href").orEmpty()
            }
            FeedItem(
                clean(e.text("title")), link,
                clean(html(e.text("description").ifEmpty { e.text("summary").ifEmpty { e.text("content") } })).take(400),
                e.text("pubDate").ifEmpty { e.text("updated").ifEmpty { e.text("published") } },
            )
        }
    }

    private val ENTITIES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "#39" to "'",
        "mdash" to "—", "ndash" to "–", "hellip" to "…", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“")

    /** The readable text of an HTML page or fragment: main content if marked, no scripts or menus. */
    fun html(s: String): String {
        var h = s
        Regex("(?is)<(article|main)\\b[^>]*>(.*?)</\\1>").find(h)?.let { h = it.groupValues[2] }
        h = h.replace(Regex("(?is)<(script|style|noscript|svg|nav|header|footer|form|aside|template)\\b.*?</\\1>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")
            .replace(Regex("(?i)<(br|/p|/div|/li|/h[1-6]|/tr)\\b[^>]*>"), "\n")
            .replace(Regex("<[^>]*>"), " ")
        h = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z]+);").replace(h) { m ->
            val e = m.groupValues[1]
            when {
                e.startsWith("#x") -> e.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
                e.startsWith("#") -> e.substring(1).toIntOrNull()?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) } ?: m.value
                else -> ENTITIES[e] ?: m.value
            }
        }
        return h.lines().map { it.replace(Regex("[ \\t\\u00a0]+"), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }

    fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim()

    /** The page's title, if it has one. */
    fun title(html: String) = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.get(1)?.let { clean(html(it)) }.orEmpty()

    private val WEATHER = mapOf(0 to "clear sky", 1 to "mainly clear", 2 to "partly cloudy", 3 to "overcast", 45 to "fog", 48 to "freezing fog",
        51 to "light drizzle", 53 to "drizzle", 55 to "heavy drizzle", 56 to "freezing drizzle", 57 to "freezing drizzle",
        61 to "light rain", 63 to "rain", 65 to "heavy rain", 66 to "freezing rain", 67 to "freezing rain", 71 to "light snow", 73 to "snow",
        75 to "heavy snow", 77 to "snow grains", 80 to "rain showers", 81 to "rain showers", 82 to "violent rain showers", 85 to "snow showers",
        86 to "heavy snow showers", 95 to "thunderstorm", 96 to "thunderstorm with hail", 99 to "thunderstorm with heavy hail")

    /** An Open-Meteo forecast as one paragraph. */
    fun weather(place: String, o: JSONObject): String {
        val now = o.optJSONObject("current") ?: JSONObject()
        val day = o.optJSONObject("daily") ?: JSONObject()
        fun first(k: String) = day.optJSONArray(k)?.opt(0)
        val code = now.optInt("weather_code", -1)
        return buildString {
            append("Weather in $place now: ${WEATHER[code] ?: "unknown conditions"}, ${now.optDouble("temperature_2m")} °C, wind ${now.optDouble("wind_speed_10m")} km/h. ")
            append("Today: ${WEATHER[(first("weather_code") as? Number)?.toInt() ?: -1] ?: "mixed"}, ")
            append("${first("temperature_2m_min")} to ${first("temperature_2m_max")} °C, ")
            append("chance of rain ${first("precipitation_probability_max")}%.")
        }
    }

    // --- email --------------------------------------------------------------------------------

    /** Decodes RFC 2047 encoded words (=?UTF-8?B?…?=) in a header value. */
    fun header(value: String): String = Regex("=\\?([^?]+)\\?([bBqQ])\\?([^?]*)\\?=(\\s+(?==\\?))?").replace(value) { m ->
        val cs = charset(m.groupValues[1])
        val data = m.groupValues[3]
        try {
            if (m.groupValues[2].equals("B", true)) String(Base64.getMimeDecoder().decode(data), cs)
            else String(qp(data.replace('_', ' ').toByteArray(Charsets.ISO_8859_1)), cs)
        } catch (_: Exception) { m.value }
    }.let(::clean)

    fun charset(name: String?): Charset = try { Charset.forName(name?.trim('"', ' ') ?: "UTF-8") } catch (_: Exception) { Charsets.UTF_8 }

    /** Quoted-printable bytes to bytes; lenient about broken escapes. */
    fun qp(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < b.size) {
            val c = b[i].toInt() and 0xff
            if (c == '='.code && i + 1 < b.size && (b[i + 1].toInt() == '\r'.code || b[i + 1].toInt() == '\n'.code)) {
                i += if (b[i + 1].toInt() == '\r'.code && i + 2 < b.size && b[i + 2].toInt() == '\n'.code) 3 else 2
                continue
            }
            if (c == '='.code && i + 2 < b.size) {
                val hex = String(b, i + 1, 2, Charsets.ISO_8859_1).toIntOrNull(16)
                if (hex != null) { out.write(hex); i += 3; continue }
            }
            out.write(c); i++
        }
        return out.toByteArray()
    }

    /** Header fields of a raw header block, unfolded, names lowercased. */
    fun headers(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var last: String? = null
        for (line in raw.split("\r\n", "\n")) {
            if (line.isEmpty()) continue
            if (line[0] == ' ' || line[0] == '\t') { last?.let { out[it] = out[it] + " " + line.trim() }; continue }
            val i = line.indexOf(':')
            if (i <= 0) continue
            last = line.substring(0, i).trim().lowercase()
            out[last] = line.substring(i + 1).trim()
        }
        return out
    }

    private fun param(contentType: String, name: String) =
        Regex("(?i)\\b$name\\s*=\\s*(\"([^\"]*)\"|([^;\\s]+))").find(contentType)?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }

    /**
     * Readable text of a message body (possibly cut short) given its Content-Type and
     * Content-Transfer-Encoding: the first text/plain part, else text/html as text.
     */
    fun body(raw: ByteArray, contentType: String, encoding: String, depth: Int = 0): String {
        val type = contentType.substringBefore(';').trim().lowercase().ifEmpty { "text/plain" }
        if (type.startsWith("multipart/") && depth < 4) {
            val boundary = param(contentType, "boundary") ?: return ""
            val text = String(raw, Charsets.ISO_8859_1)
            val parts = text.split("--$boundary").drop(1).filterNot { it.startsWith("--") }
            val decoded = parts.mapNotNull { p ->
                val split = Regex("\r?\n\r?\n").find(p) ?: return@mapNotNull null
                val h = headers(p.substring(0, split.range.first))
                val ct = h["content-type"] ?: "text/plain"
                if (h["content-disposition"]?.startsWith("attachment", true) == true) return@mapNotNull null
                ct to body(p.substring(split.range.last + 1).toByteArray(Charsets.ISO_8859_1), ct, h["content-transfer-encoding"].orEmpty(), depth + 1)
            }
            return (decoded.firstOrNull { it.first.startsWith("text/plain", true) && it.second.isNotBlank() }
                ?: decoded.firstOrNull { it.second.isNotBlank() })?.second.orEmpty()
        }
        if (!type.startsWith("text/")) return ""
        val bytes = when (encoding.trim().lowercase()) {
            "base64" -> try { Base64.getMimeDecoder().decode(String(raw, Charsets.ISO_8859_1).replace(Regex("[^A-Za-z0-9+/=]"), "").let { it.substring(0, it.length / 4 * 4) }) } catch (_: Exception) { ByteArray(0) }
            "quoted-printable" -> qp(raw)
            else -> raw
        }
        val s = String(bytes, charset(param(contentType, "charset")))
        return if (type == "text/html") html(s) else s.lines().filterNot { it.startsWith(">") }.joinToString("\n").trim()
    }

    /** One IMAP response: its text with each {n} literal left as the marker, and the literals' bytes in order. */
    class ImapResponse(val text: String, val literals: List<ByteArray>)

    /** Reads one IMAP response, however many lines its literals span; null at the end of the stream. */
    fun imapResponse(input: InputStream, max: Int = 1 shl 20): ImapResponse? {
        val text = StringBuilder()
        val literals = mutableListOf<ByteArray>()
        var size = 0
        while (true) {
            val line = ByteArrayOutputStream()
            while (true) {
                val c = input.read()
                if (c < 0) return if (text.isEmpty() && line.size() == 0) null else ImapResponse(text.append(line.toString("ISO-8859-1")).toString(), literals)
                if (c == '\n'.code) break
                line.write(c)
                if (++size > max) throw IOException("IMAP response too large")
            }
            val l = line.toString("ISO-8859-1").removeSuffix("\r")
            text.append(l)
            val m = Regex("\\{(\\d{1,9})}$").find(l) ?: return ImapResponse(text.toString(), literals)
            val n = m.groupValues[1].toInt()
            size += n
            if (size > max) throw IOException("IMAP response too large")
            val buf = ByteArray(n)
            var read = 0
            while (read < n) { val k = input.read(buf, read, n - read); if (k < 0) throw IOException("IMAP literal cut off"); read += k }
            literals += buf
        }
    }

    /** Quotes a string for an IMAP command. */
    fun imapQuote(s: String): String {
        require(s.none { it == '\r' || it == '\n' || it == '\u0000' }) { "invalid characters" }
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
}

/**
 * The guard on the web/RSS sources a routine reads: only public http/https addresses, checked
 * after the name is resolved and again at every redirect, so a feed cannot point the phone at
 * itself or at the home network (SSRF) directly, through DNS, or through a redirect.
 *
 * Blocked, as not globally reachable: IPv4 0.0.0.0/8, 10/8, 100.64/10 (carrier NAT space,
 * where provider equipment often lives), 127/8, 169.254/16, 172.16/12, 192.0.0.0/24,
 * 192.0.2/24, 192.88.99/24, 192.168/16, 198.18/15, 198.51.100/24, 203.0.113/24 and 224/4
 * (multicast, reserved, broadcast); IPv6 ::/128, ::1/128, 64:ff9b:1::/48 (local-use NAT64),
 * 100::/64, 2001:db8::/32, 2001:20::/28, fc00::/7, fe80::/10, fec0::/10 and ff00::/8.
 * IPv4 embedded in IPv6 (mapped ::ffff:a.b.c.d, compatible ::a.b.c.d, NAT64 64:ff9b::/96 and
 * 6to4 2002::/16) is judged by the IPv4 rules, so a DNS64 network's synthetic public addresses
 * still work while an embedded private one is refused.
 *
 * Known limit: the name is resolved here and again by the connection, so a name whose answer
 * changes between the two (DNS rebinding) is not fully pinned. Pinning would mean connecting
 * to the checked address while keeping TLS name verification, which HttpURLConnection cannot
 * do; the check still stops fixed private targets and redirect-to-LAN, the realistic feed risks.
 */
object WebSources {
    const val MAX_REDIRECTS = 5
    private val REDIRECTS = setOf(301, 302, 303, 307, 308)

    /** One HTTP answer as the transport saw it; [body] is only read for a 2xx answer. */
    class Response(val status: Int, val location: String?, val body: ByteArray)

    /** Whether a raw 4- or 16-byte address is outside the public internet (see the list above). */
    fun blockedAddress(address: ByteArray): Boolean = when (address.size) {
        4 -> blockedV4(address)
        16 -> blockedV6(address)
        else -> true // an address shape we do not understand is not read
    }

    private fun blockedV4(a: ByteArray): Boolean {
        val x = a.map { it.toInt() and 0xff }
        return when {
            x[0] == 0 || x[0] == 10 || x[0] == 127 -> true
            x[0] == 100 && x[1] in 64..127 -> true // 100.64/10 carrier-grade NAT
            x[0] == 169 && x[1] == 254 -> true
            x[0] == 172 && x[1] in 16..31 -> true
            x[0] == 192 && x[1] == 0 && (x[2] == 0 || x[2] == 2) -> true
            x[0] == 192 && x[1] == 88 && x[2] == 99 -> true
            x[0] == 192 && x[1] == 168 -> true
            x[0] == 198 && (x[1] in 18..19 || x[1] == 51 && x[2] == 100) -> true
            x[0] == 203 && x[1] == 0 && x[2] == 113 -> true
            x[0] >= 224 -> true
            else -> false
        }
    }

    private fun blockedV6(a: ByteArray): Boolean {
        val x = a.map { it.toInt() and 0xff }
        fun embedded(from: Int) = blockedV4(a.copyOfRange(from, from + 4))
        return when {
            // ::a.b.c.d (covers :: and ::1: their embedded form is in 0.0.0.0/8) and ::ffff:a.b.c.d
            x.take(12).all { it == 0 } -> embedded(12)
            x.take(10).all { it == 0 } && x[10] == 0xff && x[11] == 0xff -> embedded(12)
            // NAT64: the well-known 64:ff9b::/96 embeds the IPv4 address; anything else under
            // 64:ff9b::/32 (including local-use 64:ff9b:1::/48) is translation space, not a feed.
            x[0] == 0x00 && x[1] == 0x64 && x[2] == 0xff && x[3] == 0x9b ->
                if (x.subList(4, 12).all { it == 0 }) embedded(12) else true
            x[0] == 0x20 && x[1] == 0x02 -> embedded(2) // 6to4
            x[0] == 0x01 && x.subList(1, 8).all { it == 0 } -> true // 100::/64 discard-only
            x[0] == 0x20 && x[1] == 0x01 && x[2] == 0x0d && x[3] == 0xb8 -> true // documentation
            x[0] == 0x20 && x[1] == 0x01 && x[2] == 0 && x[3] and 0xf0 == 0x20 -> true // ORCHIDv2
            x[0] and 0xfe == 0xfc -> true // fc00::/7 unique local
            x[0] == 0xfe && x[1] and 0xc0 == 0x80 -> true // fe80::/10 link local
            x[0] == 0xfe && x[1] and 0xc0 == 0xc0 -> true // fec0::/10 site local (deprecated)
            x[0] == 0xff -> true // multicast
            else -> false
        }
    }

    private fun isLocalhost(host: String): Boolean {
        val h = host.lowercase().removeSuffix(".")
        return h == "localhost" || h.endsWith(".localhost")
    }

    /**
     * The address a literal-IP [host] names, or null when [host] is a name to resolve. Numeric
     * forms are parsed the inet_aton way (decimal, octal and hex parts, 1–4 parts: "127.1",
     * "0177.0.0.1", "0x7f000001" are all loopback), the most permissive reading any resolver on
     * the phone might use, so no spelling of a private address slips past as a "name". A numeric
     * host that does not parse is refused instead of being handed to DNS.
     */
    fun literalAddress(host: String): ByteArray? {
        val h = host.removeSurrounding("[", "]").removeSuffix(".")
        if (h.contains(':')) {
            if (h.contains('%')) throw IOException(blockedMessage(host)) // a zone id names a local interface
            return try { InetAddress.getByName(h).address }
                catch (_: Exception) { throw IOException("not a valid address: $host") }
        }
        val parts = h.split('.')
        if (parts.none { it.isNotEmpty() } ||
            !parts.all { it.matches(Regex("0[xX][0-9a-fA-F]+|[0-9]+")) }) return null
        if (parts.size > 4) throw IOException("not a valid address: $host")
        val values = parts.map { part ->
            val v = try {
                when {
                    part.startsWith("0x", true) -> part.substring(2).toLong(16)
                    part.length > 1 && part.startsWith("0") -> part.toLong(8)
                    else -> part.toLong(10)
                }
            } catch (_: NumberFormatException) { throw IOException("not a valid address: $host") }
            v
        }
        // inet_aton: all but the last part are single bytes; the last fills the rest.
        val lastLimit = 1L shl (8 * (5 - values.size))
        if (values.dropLast(1).any { it > 255 } || values.last() >= lastLimit)
            throw IOException("not a valid address: $host")
        var address = values.last()
        values.dropLast(1).forEachIndexed { i, v -> address = address or (v shl (24 - 8 * i)) }
        return ByteArray(4) { (address shr (24 - 8 * it)).toByte() }
    }

    private fun blockedMessage(host: String) =
        "$host is on this phone or the local network; routines only read public web addresses"

    /**
     * Validates [url] for reading: http/https, no user name, and every address [resolve] returns
     * for its host public — one private answer refuses the whole name, so a name cannot answer
     * public here and private to the connection by round-robin. Returns the parsed URL.
     */
    fun check(url: String, resolve: (String) -> List<ByteArray>): URL {
        val parsed = try { URL(url) } catch (_: Exception) { throw IOException("not a web address: $url") }
        if (parsed.protocol != "http" && parsed.protocol != "https") throw IOException("only web addresses")
        if (parsed.userInfo != null) throw IOException("web addresses with a user name are not read")
        val host = parsed.host?.takeIf { it.isNotEmpty() } ?: throw IOException("only web addresses")
        if (isLocalhost(host)) throw IOException(blockedMessage(host))
        val addresses = literalAddress(host)?.let { listOf(it) } ?: resolve(host)
        if (addresses.isEmpty()) throw IOException("could not look up $host")
        if (addresses.any(::blockedAddress)) throw IOException(blockedMessage(host))
        return parsed
    }

    /**
     * Whether [url]'s host is already known to be local without asking DNS (localhost or a
     * literal private address), for refusing a source when it is saved rather than when it runs.
     * Names are judged at fetch time by [check], when their addresses are known.
     */
    fun blockedLiteral(url: String): Boolean = try {
        val host = URL(url).host.orEmpty()
        isLocalhost(host) || literalAddress(host)?.let(::blockedAddress) == true
    } catch (_: Exception) { true }

    /**
     * GETs [url] through [transport], following redirects by hand: automatic following is off in
     * the transport, each hop (relative ones included) is validated by [check] before it is
     * requested, and more than [maxRedirects] hops is refused. A non-2xx answer that is not a
     * redirect fails as "HTTP <status>", as the old direct read did.
     */
    fun fetch(
        url: String,
        resolve: (String) -> List<ByteArray>,
        transport: (URL) -> Response,
        maxRedirects: Int = MAX_REDIRECTS,
    ): ByteArray {
        var current = check(url, resolve)
        var redirects = 0
        while (true) {
            val response = transport(current)
            val location = response.location?.takeIf { it.isNotBlank() }
            if (response.status in REDIRECTS && location != null) {
                if (++redirects > maxRedirects) throw IOException("too many redirects")
                current = check(URL(current, location).toString(), resolve)
                continue
            }
            if (response.status !in 200..299) throw IOException("HTTP ${response.status}")
            return response.body
        }
    }
}
