package dev.homedroid

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublishCoreTest {
    private val reserved = PublishCore.reservedPorts(listOf(8022, 18022, 8090, 1055))

    @Test fun reachNamesRoundTrip() {
        for (r in PublishCore.Reach.entries) {
            assertEquals(r, PublishCore.reach(PublishCore.reachValue(r)))
        }
        assertNull(PublishCore.reach("internet"))
        assertNull(PublishCore.reach(null))
        assertTrue(PublishCore.isPublic(PublishCore.Reach.QUICK))
        assertTrue(PublishCore.isPublic(PublishCore.Reach.DOMAIN))
        assertFalse(PublishCore.isPublic(PublishCore.Reach.HOME))
        assertFalse(PublishCore.isPublic(PublishCore.Reach.TAILSCALE))
    }

    @Test fun reservedPortsMatchDomainsAndOwnServices() {
        // Parity with DomainsCore.target: the same three ports are refused.
        for (port in listOf(8080, 8800, 8801)) {
            assertTrue(DomainsCore.target(JSONObject().put("type", "port").put("port", port)).isFailure)
            assertTrue(PublishCore.target(JSONObject().put("type", "port").put("port", port), reserved).isFailure)
        }
        for (port in listOf(2019, PublishCore.QUICK_LISTENER_PORT, 8022, 18022, 8090, 1055, 0, -1, 65536)) {
            assertTrue("port $port", PublishCore.target(
                JSONObject().put("type", "port").put("port", port), reserved).isFailure)
        }
        assertTrue(PublishCore.target(JSONObject().put("type", "port").put("port", 3000), reserved).isSuccess)
    }

    @Test fun targetsValidateLikeDomains() {
        assertTrue(PublishCore.target(JSONObject().put("type", "static").put("path", "../etc"), reserved).isFailure)
        assertTrue(PublishCore.target(JSONObject().put("type", "static").put("path", "blog"), reserved).isSuccess)
        assertTrue(PublishCore.target(JSONObject().put("type", "app").put("id", "n8n"), reserved).isSuccess)
        assertTrue(PublishCore.target(null, reserved).isFailure)
    }

    @Test fun resolvePortUsesCatalogData() {
        val apps = mapOf("n8n" to 5678)
        val deploys = mapOf("blog" to 3100)
        assertEquals(5678, PublishCore.resolvePort(JSONObject("""{"type":"app","id":"n8n"}"""), apps, deploys))
        assertEquals(3100, PublishCore.resolvePort(JSONObject("""{"type":"deploy","id":"blog"}"""), apps, deploys))
        assertEquals(8080, PublishCore.resolvePort(JSONObject("""{"type":"static","path":"blog"}"""), apps, deploys))
        assertEquals(3000, PublishCore.resolvePort(JSONObject("""{"type":"port","port":3000}"""), apps, deploys))
        assertNull(PublishCore.resolvePort(JSONObject("""{"type":"app","id":"gone"}"""), apps, deploys))
        assertNull(PublishCore.resolvePort(null, apps, deploys))
    }

    @Test fun addressesNeverInvented() {
        val app = JSONObject("""{"type":"app","id":"n8n"}""")
        val folder = JSONObject("""{"type":"static","path":"blog"}""")
        assertEquals("http://192.168.1.20:5678",
            PublishCore.address(PublishCore.Reach.HOME, app, 5678, "192.168.1.20", null, null, null, null))
        assertEquals("http://192.168.1.20:8080/blog/",
            PublishCore.address(PublishCore.Reach.HOME, folder, 8080, "192.168.1.20", null, null, null, null))
        assertNull(PublishCore.address(PublishCore.Reach.HOME, app, 5678, null, null, null, null, null))
        assertEquals("http://serverdroid.tail.ts.net:5678",
            PublishCore.address(PublishCore.Reach.TAILSCALE, app, 5678, null, "serverdroid.tail.ts.net.", "100.64.0.2", null, null))
        assertEquals("http://100.64.0.2:5678",
            PublishCore.address(PublishCore.Reach.TAILSCALE, app, 5678, null, null, "100.64.0.2", null, null))
        assertNull(PublishCore.address(PublishCore.Reach.TAILSCALE, app, 5678, null, "not-a-tailnet", "192.168.1.2", null, null))
        assertEquals("https://calm-river-42.trycloudflare.com",
            PublishCore.address(PublishCore.Reach.QUICK, folder, 8080, null, null, null,
                "https://calm-river-42.trycloudflare.com", null))
        assertNull(PublishCore.address(PublishCore.Reach.QUICK, app, 5678, null, null, null, null, null))
        assertEquals("https://blog.example.com/blog/",
            PublishCore.address(PublishCore.Reach.DOMAIN, folder, 8080, null, null, null, null, "Blog.Example.com"))
        assertNull(PublishCore.address(PublishCore.Reach.DOMAIN, app, 5678, null, null, null, null, "not a host"))
    }

    @Test fun quickUrlParsingRejectsLookalikes() {
        assertEquals("https://calm-river-42.trycloudflare.com",
            PublishCore.parseQuickUrl("INF |  https://calm-river-42.trycloudflare.com  |"))
        assertNull(PublishCore.parseQuickUrl("failed to request quick Tunnel: Post https://api.trycloudflare.com/tunnel"))
        assertNull(PublishCore.parseQuickUrl("https://evil-name.trycloudflare.com.attacker.io/"))
        assertNull(PublishCore.parseQuickUrl("https://trycloudflare.com"))
        assertNull(PublishCore.parseQuickUrl("see https://developers.cloudflare.com/cloudflare-one/"))
        assertEquals("https://new-name-1.trycloudflare.com",
            PublishCore.latestQuickUrl(listOf(
                "https://old-name-1.trycloudflare.com",
                "restarting",
                "https://new-name-1.trycloudflare.com",
            )))
        assertNull(PublishCore.latestQuickUrl(emptyList()))
    }

    @Test fun quickCommandIsTokenlessAndLoopback() {
        val cmd = PublishCore.quickCommand("/lib/libcloudflared.so")
        assertEquals(listOf("/lib/libcloudflared.so", "tunnel", "--no-autoupdate", "--url",
            "http://127.0.0.1:${PublishCore.QUICK_LISTENER_PORT}"), cmd)
        assertFalse(cmd.any { "token" in it.lowercase() })
    }
}
