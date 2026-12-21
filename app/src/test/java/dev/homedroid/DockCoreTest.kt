package dev.homedroid

import dev.homedroid.DockCore.Tile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.abs

class DockCoreTest {
    /** The PT-BR catalogue words, as DockCopy reads them from resources on the phone. */
    private val pt = object : DockCore.Copy {
        override val locale: Locale = Locale.forLanguageTag("pt-BR")
        override fun label(t: Tile) = when (t) {
            Tile.SERVER -> "Servidor"; Tile.BATTERY -> "Bateria"; Tile.CPU -> "Processador"
            Tile.RAM -> "Memória"; Tile.STORAGE -> "Armazenamento"; Tile.NETWORK -> "Rede"
            Tile.UPTIME -> "Tempo ativo"; Tile.ADDRESS -> "Painel"; Tile.TAILSCALE -> "Tailscale"
            Tile.ALARM -> "Próximo alarme"; Tile.DATE -> "Hoje"
        }
        override fun online() = "Online"
        override fun starting() = "Iniciando"
        override fun stopped() = "Parado"
        override fun servicesRunning(running: Int, total: Int) = "$running de $total rodando"
        override fun noServicesOn() = "Nenhum serviço ligado"
        override fun attention(count: Int) = if (count == 1) "$count precisa de atenção" else "$count precisam de atenção"
        override fun serverStartingDetail() = "Subindo os serviços"
        override fun serverStoppedDetail() = "Abra o app para iniciar"
        override fun unavailable() = "Indisponível"
        override fun measuring() = "Medindo…"
        override fun batteryFull() = "Cheia"
        override fun charging() = "Carregando"
        override fun onBattery() = "Na bateria"
        override fun withTemperature(text: String, tempC: Int) = "$text · $tempC °C"
        override fun cores(count: Int) = if (count == 1) "$count núcleo" else "$count núcleos"
        override fun memoryDetail(used: String, total: String) = "$used de $total"
        override fun storageDetail(total: String) = "livres de $total"
        override fun uptimeDetail() = "desde que ligou"
        override fun offline() = "Sem conexão"
        override fun noNetwork() = "Sem conexão de rede"
        override fun port(port: Int) = "porta $port"
        override fun off() = "Desligado"
        override fun notSetUp() = "Não configurado"
        override fun connected() = "Conectado"
        override fun peersOnline(count: Int) = if (count == 1) "$count par online" else "$count pares online"
        override fun signIn() = "Entrar"
        override fun approvePhone() = "Aprove este celular"
        override fun checking() = "Verificando…"
        override fun serverStopped() = "Servidor parado"
        override fun alarmNone() = "Nenhum"
        override fun alarmNoneDetail() = "Nenhum alarme definido"
        override fun durationDays(days: Long, hours: Long) = "$days d $hours h"
        override fun durationHours(hours: Long, minutes: Long) = "$hours h $minutes min"
        override fun durationMinutes(minutes: Long) = "$minutes min"
        override fun durationHoursOnly(hours: Long) = "$hours h"
    }
    @Test fun timeIn12And24Hours() {
        assertEquals(DockCore.TimeText("07", "05", "09", ""), DockCore.time(7, 5, 9, true))
        assertEquals(DockCore.TimeText("7", "05", "09", "AM"), DockCore.time(7, 5, 9, false))
        assertEquals("12", DockCore.time(0, 0, 0, false).hours)
        assertEquals("AM", DockCore.time(0, 0, 0, false).suffix)
        assertEquals("12", DockCore.time(12, 30, 0, false).hours)
        assertEquals("PM", DockCore.time(12, 30, 0, false).suffix)
        assertEquals("11", DockCore.time(23, 59, 0, false).hours)
        assertEquals("23", DockCore.time(23, 59, 0, true).hours)
    }

    @Test fun spokenTime() {
        assertEquals("7:05 PM", DockCore.spoken(19, 5, false))
        assertEquals("19:05", DockCore.spoken(19, 5, true))
        assertEquals("0:00", DockCore.spoken(0, 0, true))
        assertEquals("10:00 PM", DockCore.clockLabel(22 * 60, false))
        assertEquals("07:30", DockCore.clockLabel(7 * 60 + 30, true))
    }

    @Test fun nightWindowWithinADay() {
        assertTrue(DockCore.inWindow(13 * 60, 12 * 60, 14 * 60))
        assertTrue(DockCore.inWindow(12 * 60, 12 * 60, 14 * 60))
        assertFalse(DockCore.inWindow(14 * 60, 12 * 60, 14 * 60)) // end is exclusive
        assertFalse(DockCore.inWindow(11 * 60, 12 * 60, 14 * 60))
    }

    @Test fun nightWindowAcrossMidnight() {
        val start = 22 * 60; val end = 7 * 60
        assertTrue(DockCore.inWindow(23 * 60, start, end))
        assertTrue(DockCore.inWindow(0, start, end))
        assertTrue(DockCore.inWindow(6 * 60 + 59, start, end))
        assertFalse(DockCore.inWindow(7 * 60, start, end))
        assertFalse(DockCore.inWindow(12 * 60, start, end))
        assertTrue(DockCore.inWindow(22 * 60, start, end))
        assertFalse(DockCore.inWindow(21 * 60 + 59, start, end))
        assertFalse(DockCore.inWindow(5, 600, 600)) // empty window
    }

    @Test fun nightModes() {
        assertTrue(DockCore.nightActive(DockCore.NIGHT_ALWAYS, 12 * 60, 22 * 60, 7 * 60))
        assertFalse(DockCore.nightActive(DockCore.NIGHT_OFF, 23 * 60, 22 * 60, 7 * 60))
        assertTrue(DockCore.nightActive(DockCore.NIGHT_AUTO, 23 * 60, 22 * 60, 7 * 60))
        assertFalse(DockCore.nightActive(DockCore.NIGHT_AUTO, 12 * 60, 22 * 60, 7 * 60))
    }

    @Test fun burnInPathStaysSmallAndMovesOneCellAtATime() {
        val amp = 10
        val seen = HashSet<Pair<Int, Int>>()
        for (m in 0L until DockCore.SHIFT_PERIOD * 2L) {
            val (x, y) = DockCore.burnInOffset(m, amp)
            assertTrue(abs(x) <= amp && abs(y) <= amp)
            val (nx, ny) = DockCore.burnInOffset(m + 1, amp)
            // Neighbouring minutes differ by at most one grid step on one axis.
            assertTrue("minute $m", abs(nx - x) + abs(ny - y) <= amp / 2 + 1)
            seen += x to y
        }
        assertEquals(25, seen.size) // every grid position is visited
        assertEquals(DockCore.burnInOffset(3, amp), DockCore.burnInOffset(3L + DockCore.SHIFT_PERIOD, amp))
        assertEquals(DockCore.burnInOffset(-1, amp), DockCore.burnInOffset(DockCore.SHIFT_PERIOD - 1L, amp))
        assertEquals(0 to 0, DockCore.burnInOffset(5, 0))
    }

    @Test fun layoutSwapSchedule() {
        val p = DockCore.SWAP_MINUTES.toLong()
        assertEquals(0L, DockCore.swapSlot(0))
        assertEquals(0L, DockCore.swapSlot(p - 1))
        assertEquals(1L, DockCore.swapSlot(p))
        assertEquals(-1L, DockCore.swapSlot(-1))
        assertFalse(DockCore.mirrored(0)); assertTrue(DockCore.mirrored(1)); assertFalse(DockCore.mirrored(2)); assertTrue(DockCore.mirrored(-1))
        assertTrue(DockCore.SWAP_MINUTES in 15..30)
        val t = listOf("a", "b", "c")
        assertEquals(t, DockCore.rotate(t, 0))
        assertEquals(listOf("b", "c", "a"), DockCore.rotate(t, 1))
        assertEquals(listOf("c", "a", "b"), DockCore.rotate(t, 5))
        assertEquals(listOf("c", "a", "b"), DockCore.rotate(t, -1))
        assertEquals(listOf("x"), DockCore.rotate(listOf("x"), 3))
        // Over a full cycle every tile visits every position.
        for (i in t.indices) assertEquals(t.toSet(), (0L until t.size).map { DockCore.rotate(t, it)[i] }.toSet())
    }

    @Test fun displayScheduleNormalAndNight() {
        val care = DockCore.Care(autoDimMinutes = 0)
        assertEquals(DockCore.Display(false, 1f, false, false, false), DockCore.display(care, 12 * 60, 0))
        val night = DockCore.display(care, 23 * 60, 0)
        assertTrue(night.night); assertTrue(night.lowLight); assertEquals(1f, night.level)
        assertTrue(DockCore.display(care, 3 * 60, 0).night) // across midnight
        assertFalse(DockCore.display(care.copy(night = DockCore.NIGHT_OFF), 23 * 60, 0).night)
    }

    @Test fun dimTextAndAutoDim() {
        val care = DockCore.Care(dimText = true, autoDimMinutes = 10, night = DockCore.NIGHT_OFF)
        assertEquals(DockCore.DIM_TEXT_LEVEL, DockCore.display(care, 12 * 60, 0).level, 0.001f)
        assertFalse(DockCore.display(care, 12 * 60, 9).lowLight)
        val dimmed = DockCore.display(care, 12 * 60, 10)
        assertEquals(DockCore.DIM_TEXT_LEVEL * DockCore.AUTO_DIM_LEVEL, dimmed.level, 0.001f)
        assertTrue(dimmed.lowLight)
        // OLED care off: neither applies.
        assertEquals(1f, DockCore.display(care.copy(enabled = false), 12 * 60, 60).level)
        assertFalse(DockCore.display(care.copy(autoDimMinutes = 0), 12 * 60, 600).lowLight)
    }

    @Test fun screenOffHours() {
        val blank = DockCore.Care(autoDimMinutes = 0, night = DockCore.NIGHT_OFF, screenOff = DockCore.SCREEN_OFF_BLANK, offStart = 60, offEnd = 6 * 60)
        assertTrue(DockCore.display(blank, 2 * 60, 5).blank)
        assertTrue(DockCore.display(blank, 2 * 60, 5).lowLight)
        assertFalse(DockCore.display(blank, 2 * 60, 0).blank) // just tapped: awake for a minute
        assertFalse(DockCore.display(blank, 7 * 60, 5).blank)
        assertFalse(DockCore.display(blank, 2 * 60, 5).mayTimeout)
        val sleep = blank.copy(screenOff = DockCore.SCREEN_OFF_SLEEP)
        assertTrue(DockCore.display(sleep, 2 * 60, 5).mayTimeout)
        assertFalse(DockCore.display(sleep, 2 * 60, 5).blank)
        assertFalse(DockCore.display(sleep, 12 * 60, 5).mayTimeout)
        val crossing = blank.copy(offStart = 23 * 60, offEnd = 5 * 60)
        assertTrue(DockCore.display(crossing, 0, 5).blank)
        assertTrue(DockCore.display(crossing, 23 * 60 + 30, 5).blank)
        assertFalse(DockCore.display(crossing, 22 * 60, 5).blank)
    }

    @Test fun tileOrderParsing() {
        assertEquals(DockCore.DEFAULT_TILES, DockCore.parseTiles(null))
        assertEquals(listOf(Tile.CPU, Tile.SERVER), DockCore.parseTiles("cpu, server,bogus,cpu"))
        assertEquals(emptyList<Tile>(), DockCore.parseTiles(""))
        assertEquals(DockCore.MAX_TILES, DockCore.parseTiles(Tile.entries.joinToString(",") { it.id }).size)
        assertEquals("cpu,server", DockCore.saveTiles(listOf(Tile.CPU, Tile.SERVER, Tile.CPU)))
        val saved = DockCore.saveTiles(DockCore.DEFAULT_TILES)
        assertEquals(DockCore.DEFAULT_TILES, DockCore.parseTiles(saved))
    }

    @Test fun movingAndTogglingTiles() {
        val t = listOf(Tile.SERVER, Tile.BATTERY, Tile.CPU)
        assertEquals(listOf(Tile.BATTERY, Tile.SERVER, Tile.CPU), DockCore.move(t, Tile.BATTERY, -1))
        assertEquals(listOf(Tile.SERVER, Tile.CPU, Tile.BATTERY), DockCore.move(t, Tile.BATTERY, 1))
        assertEquals(t, DockCore.move(t, Tile.SERVER, -1))
        assertEquals(t, DockCore.move(t, Tile.CPU, 1))
        assertEquals(t, DockCore.move(t, Tile.DATE, 1))
        assertEquals(t + Tile.DATE, DockCore.toggle(t, Tile.DATE, true))
        assertEquals(listOf(Tile.SERVER, Tile.CPU), DockCore.toggle(t, Tile.BATTERY, false))
        val full = Tile.entries.take(DockCore.MAX_TILES)
        assertEquals(full, DockCore.toggle(full, Tile.entries.last(), true)) // no room
    }

    @Test fun serverTile() {
        val s = DockCore.Snapshot(serverActive = true, serverRunning = true, servicesRunning = 4, servicesTotal = 5)
        assertEquals(DockCore.TileText("Servidor", "Online", "4 de 5 rodando", DockCore.Tone.OK), DockCore.tile(Tile.SERVER, s, pt))
        assertEquals("2 precisam de atenção", DockCore.tile(Tile.SERVER, s.copy(attention = 2), pt).detail)
        assertEquals("1 precisa de atenção", DockCore.tile(Tile.SERVER, s.copy(attention = 1), pt).detail)
        assertEquals(DockCore.Tone.WARN, DockCore.tile(Tile.SERVER, s.copy(attention = 1), pt).tone)
        assertEquals("Iniciando", DockCore.tile(Tile.SERVER, s.copy(serverRunning = false), pt).value)
        assertEquals("Parado", DockCore.tile(Tile.SERVER, DockCore.Snapshot(), pt).value)
        assertEquals("online · 4 de 5 rodando", DockCore.serverLine(s, pt))
    }

    @Test fun batteryTile() {
        val s = DockCore.Snapshot(battery = 84, charging = true, batteryTempC = 31.4f)
        val t = DockCore.tile(Tile.BATTERY, s, pt)
        assertEquals("84%", t.value)
        assertEquals("Carregando · 31 °C", t.detail)
        assertEquals(0.84f, t.progress, 0.001f)
        assertEquals(DockCore.Tone.OK, t.tone)
        assertEquals("Cheia · 31 °C", DockCore.tile(Tile.BATTERY, s.copy(battery = 100), pt).detail)
        assertEquals(DockCore.Tone.WARN, DockCore.tile(Tile.BATTERY, s.copy(battery = 10, charging = false), pt).tone)
        assertEquals(DockCore.Tone.BAD, DockCore.tile(Tile.BATTERY, s.copy(batteryTempC = 47f), pt).tone)
        assertEquals("—", DockCore.tile(Tile.BATTERY, DockCore.Snapshot(), pt).value)
    }

    @Test fun otherTiles() {
        val s = DockCore.Snapshot(cpuPercent = 12.6, cores = 8, cpuTempC = 48.2, ramFreeMb = 2048, ramTotalMb = 8192,
            storageFreeMb = 41 * 1024, storageTotalMb = 128 * 1024, rxBps = 1_258_291, txBps = 24 * 1024, uptimeS = 3 * 86400 + 4 * 3600,
            ip = "192.168.1.20", port = 8800, serverRunning = true, tailscaleEnabled = true, tailscaleState = "Running", tailscalePeersOnline = 1,
            alarmLabel = "05:30", alarmDetail = "Amanhã · em 9 h", dateValue = "sáb. 19", dateDetail = "dezembro de 2026")
        val cpu = DockCore.tile(Tile.CPU, s, pt)
        assertEquals("13%", cpu.value)
        assertEquals("8 núcleos · 48 °C", cpu.detail)
        assertEquals(0.126f, cpu.progress, 0.0001f)
        assertEquals(DockCore.Tone.WARN, DockCore.tile(Tile.CPU, s.copy(cpuPercent = 92.0), pt).tone)
        assertEquals("75%", DockCore.tile(Tile.RAM, s, pt).value)
        assertEquals("6,0 GB de 8,0 GB", DockCore.tile(Tile.RAM, s, pt).detail)
        assertEquals("41 GB", DockCore.tile(Tile.STORAGE, s, pt).value)
        assertEquals("livres de 128 GB", DockCore.tile(Tile.STORAGE, s, pt).detail)
        assertEquals("↓ 1,2 MB/s", DockCore.tile(Tile.NETWORK, s, pt).value)
        assertEquals("↑ 24 KB/s", DockCore.tile(Tile.NETWORK, s, pt).detail)
        assertEquals("3 d 4 h", DockCore.tile(Tile.UPTIME, s, pt).value)
        assertEquals("192.168.1.20", DockCore.tile(Tile.ADDRESS, s, pt).value)
        assertEquals("porta 8800", DockCore.tile(Tile.ADDRESS, s, pt).detail)
        assertEquals("Sem conexão", DockCore.tile(Tile.ADDRESS, s.copy(ip = null), pt).value)
        assertEquals("1 par online", DockCore.tile(Tile.TAILSCALE, s, pt).detail)
        assertEquals("Entrar", DockCore.tile(Tile.TAILSCALE, s.copy(tailscaleState = "NeedsLogin"), pt).value)
        assertEquals("Desligado", DockCore.tile(Tile.TAILSCALE, s.copy(tailscaleEnabled = false), pt).value)
        assertEquals("05:30", DockCore.tile(Tile.ALARM, s, pt).value)
        assertEquals("Nenhum", DockCore.tile(Tile.ALARM, s.copy(alarmLabel = null), pt).value)
        assertEquals("Nenhum alarme definido", DockCore.tile(Tile.ALARM, s.copy(alarmLabel = null), pt).detail)
        assertEquals("sáb. 19", DockCore.tile(Tile.DATE, s, pt).value)
        assertEquals("—", DockCore.tile(Tile.CPU, DockCore.Snapshot(), pt).value)
    }

    @Test fun unitFormatting() {
        assertEquals("512 MB", DockCore.size(512))
        assertEquals("1.5 GB", DockCore.size(1536))
        assertEquals("120 GB", DockCore.size(120 * 1024))
        assertEquals("2.0 TB", DockCore.size(2L * 1024 * 1024))
        assertEquals("0 B/s", DockCore.rate(0))
        assertEquals("820 B/s", DockCore.rate(820))
        assertEquals("14 KB/s", DockCore.rate(14 * 1024))
        assertEquals("12 MB/s", DockCore.rate(12L shl 20))
        assertEquals("42 min", DockCore.uptime(42 * 60, pt))
        assertEquals("5 h 12 min", DockCore.uptime(5 * 3600 + 12 * 60, pt))
    }

    @Test fun gridShapes() {
        assertEquals(0 to 0, DockCore.grid(0, true))
        assertEquals(2 to 2, DockCore.grid(3, true))
        assertEquals(2 to 3, DockCore.grid(6, true))
        assertEquals(2 to 1, DockCore.grid(2, false))
        assertEquals(2 to 2, DockCore.grid(4, false))
        assertEquals(2 to 3, DockCore.grid(5, false))
        assertEquals(2 to 3, DockCore.grid(6, false)) // two wide columns, never three squeezed ones
    }

    @Test fun palettesAreReadableOnBlack() {
        for (p in DockCore.PALETTES) assertTrue(p.name, DockCore.contrast(p.primary, 0xFF000000.toInt()) >= 7.0)
        // Night ink stays legible but dim.
        val c = DockCore.contrast(DockCore.NIGHT_INK, 0xFF000000.toInt())
        assertTrue(c in 3.0..5.0)
        assertEquals("heitor", DockCore.palette("nope").id)
        assertEquals(0xFF808080.toInt(), DockCore.blend(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0.5f))
        assertEquals(0xFF000000.toInt(), DockCore.blend(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0f))
    }
    @Test fun detailWrapsInsteadOfEllipsizing() {
        val fits = { line: String -> line.length <= 18 }
        assertEquals(listOf("Na bateria"), DockCore.wrap("Na bateria", 2, fits))
        assertEquals(listOf("Amanhã · em 9 h 10", "min"), DockCore.wrap("Amanhã · em 9 h 10 min", 2, fits))
        assertEquals(null, DockCore.wrap("uma palavraenormequenãocabe aqui", 2, fits))
        assertEquals(null, DockCore.wrap("um dois três quatro cinco seis", 2) { it.length <= 7 })
        assertEquals(emptyList<String>(), DockCore.wrap("", 2, fits))
    }

    @Test fun nightPaletteIsNavyLimeNotRed() {
        for (c in listOf(DockCore.NIGHT_INK, DockCore.NIGHT_MUTED, DockCore.NIGHT_ACCENT, DockCore.NIGHT_SECONDARY)) {
            val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
            assertTrue("night colour must not be red-dominant", r <= g || r <= b)
        }
        // Still readable on black, still dim.
        assertTrue(DockCore.contrast(DockCore.NIGHT_INK, 0xFF000000.toInt()) > 4.5)
        assertTrue(DockCore.luminance(DockCore.NIGHT_ACCENT) < 0.25)
    }
}
