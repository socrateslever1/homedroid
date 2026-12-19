package dev.homedroid

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class RoutinesCoreTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private fun at(s: String) = ZonedDateTime.of(java.time.LocalDateTime.parse(s), zone)

    @Test fun dailyAndWeekdaySchedules() {
        val daily = Schedule("daily", LocalTime.of(7, 0), 0)
        assertEquals(at("2026-10-02T07:00"), daily.next(at("2026-10-01T07:00")))   // exactly at the time: the next day
        assertEquals(at("2026-10-01T07:00"), daily.next(at("2026-10-01T06:59")))
        val weekdays = Schedule("weekdays", LocalTime.of(7, 0), 0)
        // Friday 2 October 2026, after 7: the next weekday is Monday.
        assertEquals(at("2026-10-05T07:00"), weekdays.next(at("2026-10-02T08:00")))
        assertEquals(at("2026-10-05T07:00"), weekdays.next(at("2026-10-03T06:00")))
        assertEquals(at("2026-10-01T11:30"), Schedule("interval", LocalTime.MIDNIGHT, 3).next(at("2026-10-01T08:30:42")))
    }

    @Test fun schedulesAreValidated() {
        assertEquals("07:05", Schedule.from(JSONObject().put("type", "daily").put("time", "7:05")).toJson().getString("time"))
        for (bad in listOf(JSONObject().put("type", "hourly"), JSONObject().put("time", "25:00"), JSONObject().put("type", "interval").put("hours", 0))) {
            assertThrows(IllegalArgumentException::class.java) { Schedule.from(bad) }
        }
    }

    @Test fun rssAndAtomFeedsAreRead() {
        val rss = """<?xml version="1.0"?><rss><channel><title>News</title>
            <item><title>Rain &amp; wind</title><link>https://n.example/1</link><description>&lt;p&gt;Storm &lt;b&gt;coming&lt;/b&gt;&lt;/p&gt;</description><pubDate>Thu, 01 Oct 2026</pubDate></item>
            <item><title>Second</title><link>https://n.example/2</link></item></channel></rss>"""
        val items = RoutineText.feed(rss.toByteArray())
        assertEquals(2, items.size)
        assertEquals("Rain & wind", items[0].title)
        assertEquals("Storm coming", items[0].summary)
        val atom = """<feed xmlns="http://www.w3.org/2005/Atom"><entry><title>Hello</title><link href="https://a.example/x"/><summary>Short</summary><updated>2026-10-01</updated></entry></feed>"""
        val a = RoutineText.feed(atom.toByteArray())
        assertEquals("https://a.example/x", a.single().link)
        assertEquals("Short", a.single().summary)
    }

    @Test fun feedsWithDoctypesOrGarbageGiveNothing() {
        val xxe = """<?xml version="1.0"?><!DOCTYPE r [<!ENTITY x SYSTEM "file:///etc/passwd">]><rss><channel><item><title>&x;</title></item></channel></rss>"""
        assertTrue(RoutineText.feed(xxe.toByteArray()).isEmpty())
        assertTrue(RoutineText.feed("<html><body>not a feed".toByteArray()).isEmpty())
    }

    @Test fun pagesBecomeReadableText() {
        val html = """<html><head><title>My &amp; Page</title><style>p{}</style><script>alert(1)</script></head>
            <body><nav>Menu</nav><article><h1>Big news</h1><p>First&nbsp;line.</p><p>Caf&#233; &#x2764;</p></article><footer>©</footer></body></html>"""
        assertEquals("My & Page", RoutineText.title(html))
        assertEquals("Big news\nFirst line.\nCafé ❤", RoutineText.html(html))
    }

    @Test fun mailHeadersAndBodiesDecode() {
        assertEquals("Grüße from Ana", RoutineText.header("=?UTF-8?B?R3LDvMOfZQ==?= =?utf-8?Q?_from_Ana?="))
        assertEquals("Plain", RoutineText.header("Plain"))
        val h = RoutineText.headers("From: Ana <a@x>\r\nSubject: Long\r\n subject\r\nContent-Type: multipart/alternative;\r\n boundary=\"b1\"\r\n")
        assertEquals("Long subject", h["subject"])
        val body = "--b1\r\nContent-Type: text/html\r\n\r\n<p>html</p>\r\n--b1\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\nCaf=C3=A9 at 9=\r\n am\r\n> quoted reply\r\n--b1--\r\n"
        assertEquals("Café at 9 am", RoutineText.body(body.toByteArray(), h["content-type"]!!, ""))
        val b64 = java.util.Base64.getMimeEncoder().encodeToString("Hello there".toByteArray())
        assertEquals("Hello there", RoutineText.body(b64.toByteArray(), "text/plain", "base64"))
        // A body cut off mid-way by the 8 KB fetch still decodes what arrived.
        assertEquals("Hello th", RoutineText.body(b64.dropLast(4).toByteArray(), "text/plain", "base64").take(8))
        assertEquals("only html", RoutineText.body("<b>only</b> html".toByteArray(), "text/html", ""))
    }

    @Test fun imapLiteralsAreSeparatedFromTheText() {
        val wire = "* 3 FETCH (BODY[HEADER.FIELDS (FROM)] {11}\r\nFrom: a@x\r\n BODY[TEXT]<0> {5}\r\nhello)\r\nh4 OK done\r\n"
        val input = wire.toByteArray().inputStream()
        val r = RoutineText.imapResponse(input)!!
        assertTrue(r.text.startsWith("* 3 FETCH"))
        assertEquals(listOf("From: a@x\r\n", "hello"), r.literals.map { String(it) })
        assertEquals("h4 OK done", RoutineText.imapResponse(input)!!.text)
        assertNull(RoutineText.imapResponse(input))
    }

    @Test fun imapQuotingRefusesLineBreaks() {
        assertEquals("\"a\\\"b\\\\c\"", RoutineText.imapQuote("a\"b\\c"))
        assertThrows(IllegalArgumentException::class.java) { RoutineText.imapQuote("pw\r\nh9 DELETE INBOX") }
    }

    @Test fun weatherReadsAsASentence() {
        val o = JSONObject("""{"current":{"temperature_2m":24.5,"weather_code":61,"wind_speed_10m":12.0},
            "daily":{"weather_code":[63],"temperature_2m_min":[22.1],"temperature_2m_max":[29.8],"precipitation_probability_max":[80]}}""")
        val s = RoutineText.weather("Dhaka", o)
        assertTrue(s, s.contains("light rain") && s.contains("22.1 to 29.8") && s.contains("80%"))
    }

    // --- web/RSS source guard ---------------------------------------------------------------

    private fun ip(vararg parts: Int) = ByteArray(parts.size) { parts[it].toByte() }
    private val publicIp = ip(93, 184, 216, 34)

    @Test fun publicSourcesAreRead() {
        val resolve = { _: String -> listOf(publicIp) }
        assertEquals("example.com", WebSources.check("https://example.com/feed", resolve).host)
        val body = WebSources.fetch("https://example.com/feed", resolve,
            transport = { WebSources.Response(200, null, "feed".toByteArray()) })
        assertEquals("feed", String(body))
        // Public literal addresses need no lookup.
        val noLookup = { _: String -> throw AssertionError("literal address resolved") }
        WebSources.check("http://8.8.8.8/feed", noLookup)
        WebSources.check("http://[2606:4700:4700::1111]/feed", noLookup)
    }

    @Test fun privateLoopbackAndLocalAddressesAreBlocked() {
        for (address in listOf(
            ip(127, 0, 0, 1), ip(10, 0, 0, 5), ip(172, 16, 0, 1), ip(172, 31, 255, 1),
            ip(192, 168, 1, 1), ip(169, 254, 169, 254), ip(100, 64, 0, 1), ip(0, 0, 0, 0),
            ip(198, 18, 0, 1), ip(224, 0, 0, 1), ip(255, 255, 255, 255),
        )) assertTrue(address.joinToString("."), WebSources.blockedAddress(address))
        for (address in listOf(publicIp, ip(8, 8, 8, 8), ip(172, 32, 0, 1), ip(100, 128, 0, 1)))
            assertFalse(address.joinToString("."), WebSources.blockedAddress(address))
        // IPv6: loopback, unique local, link local, and IPv4-mapped/NAT64/6to4 embeddings.
        assertTrue(WebSources.blockedAddress(ByteArray(16).also { it[15] = 1 })) // ::1
        assertTrue(WebSources.blockedAddress(ByteArray(16))) // ::
        assertTrue(WebSources.blockedAddress(ip(0xfd, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertTrue(WebSources.blockedAddress(ip(0xfe, 0x80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        val mapped = ByteArray(16).also { it[10] = 0xff.toByte(); it[11] = 0xff.toByte() }
        assertTrue(WebSources.blockedAddress(mapped.copyOf().also { ip(127, 0, 0, 1).copyInto(it, 12) }))
        assertFalse(WebSources.blockedAddress(mapped.copyOf().also { ip(8, 8, 8, 8).copyInto(it, 12) }))
        val nat64 = ip(0, 0x64, 0xff, 0x9b, 0, 0, 0, 0, 0, 0, 0, 0, 169, 254, 169, 254)
        assertTrue(WebSources.blockedAddress(nat64))
        assertFalse(WebSources.blockedAddress(nat64.copyOf().also { publicIp.copyInto(it, 12) }))
    }

    @Test fun namesAreJudgedByEveryAddressTheyResolveTo() {
        assertThrows(java.io.IOException::class.java) {
            WebSources.check("https://feed.example/rss") { listOf(ip(192, 168, 0, 10)) }
        }
        // One private answer among public ones refuses the name.
        assertThrows(java.io.IOException::class.java) {
            WebSources.check("https://feed.example/rss") { listOf(publicIp, ip(127, 0, 0, 1)) }
        }
        assertThrows(java.io.IOException::class.java) {
            WebSources.check("https://feed.example/rss") { emptyList() }
        }
        // localhost is refused without asking DNS at all.
        assertThrows(java.io.IOException::class.java) {
            WebSources.check("http://localhost:8090/feed") { throw AssertionError("localhost resolved") }
        }
        assertThrows(java.io.IOException::class.java) {
            WebSources.check("http://printer.localhost./feed") { listOf(publicIp) }
        }
    }

    @Test fun literalSpellingsOfLocalAddressesAreBlocked() {
        val noLookup = { _: String -> throw AssertionError("literal address resolved") }
        for (url in listOf(
            "http://127.0.0.1/feed", "http://127.1/feed", "http://0177.0.0.1/feed",
            "http://0x7f000001/feed", "http://2130706433/feed", "http://0.0.0.0/feed",
            "http://[::1]/feed", "http://[fe80::1]/feed", "http://[::ffff:127.0.0.1]/feed",
            "http://192.168.1.1/feed", "http://100.64.1.1/feed",
        )) assertThrows(url, java.io.IOException::class.java) { WebSources.check(url, noLookup) }
        assertThrows(java.io.IOException::class.java) { WebSources.check("ftp://example.com/feed") { listOf(publicIp) } }
        assertThrows(java.io.IOException::class.java) { WebSources.check("https://user@example.com/feed") { listOf(publicIp) } }
        // The same judgement at save time, without DNS.
        assertTrue(WebSources.blockedLiteral("http://192.168.1.1/feed"))
        assertTrue(WebSources.blockedLiteral("http://localhost/feed"))
        assertFalse(WebSources.blockedLiteral("https://example.com/feed"))
        assertFalse(WebSources.blockedLiteral("http://8.8.8.8/feed"))
    }

    @Test fun redirectsAreValidatedHopByHop() {
        val resolve = { _: String -> listOf(publicIp) }
        // A redirect to a local address is refused and never requested.
        var requested = mutableListOf<String>()
        assertThrows(java.io.IOException::class.java) {
            WebSources.fetch("https://example.com/feed", resolve, transport = { url ->
                requested += url.toString()
                WebSources.Response(302, "http://169.254.169.254/latest/meta-data/", ByteArray(0))
            })
        }
        assertEquals(listOf("https://example.com/feed"), requested)
        // A redirect to a name that resolves privately is refused too.
        assertThrows(java.io.IOException::class.java) {
            WebSources.fetch("https://example.com/feed",
                resolve = { host -> if (host == "example.com") listOf(publicIp) else listOf(ip(10, 0, 0, 1)) },
                transport = { WebSources.Response(301, "https://inside.example/feed", ByteArray(0)) })
        }
        // Relative redirects to public addresses are followed.
        val body = WebSources.fetch("https://example.com/old", resolve, transport = { url ->
            if (url.path == "/old") WebSources.Response(302, "/new", ByteArray(0))
            else WebSources.Response(200, null, "ok".toByteArray())
        })
        assertEquals("ok", String(body))
        // A redirect to another scheme is refused.
        assertThrows(java.io.IOException::class.java) {
            WebSources.fetch("https://example.com/feed", resolve,
                transport = { WebSources.Response(302, "file:///etc/passwd", ByteArray(0)) })
        }
    }

    @Test fun redirectChainsStopAtFiveHops() {
        val resolve = { _: String -> listOf(publicIp) }
        var hops = 0
        val body = WebSources.fetch("https://example.com/0", resolve, transport = {
            if (++hops <= WebSources.MAX_REDIRECTS) WebSources.Response(302, "/$hops", ByteArray(0))
            else WebSources.Response(200, null, "done".toByteArray())
        })
        assertEquals("done", String(body))
        var endless = 0
        val e = assertThrows(java.io.IOException::class.java) {
            WebSources.fetch("https://example.com/0", resolve, transport = {
                endless++
                WebSources.Response(302, "/next", ByteArray(0))
            })
        }
        assertTrue(e.message!!, e.message!!.contains("too many redirects"))
        assertEquals(WebSources.MAX_REDIRECTS + 1, endless)
        // A non-2xx answer that is not a redirect keeps the old error shape.
        val notFound = assertThrows(java.io.IOException::class.java) {
            WebSources.fetch("https://example.com/feed", resolve,
                transport = { WebSources.Response(404, null, ByteArray(0)) })
        }
        assertEquals("HTTP 404", notFound.message)
    }
}
