package dev.homedroid

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ReleaseHistoryTest {
    @Test fun parsesBothLanguagesAndMaintainsOrder() {
        val file = listOf(File("src/main/assets/release-history.json"), File("app/src/main/assets/release-history.json")).first(File::isFile)
        val pt = ReleaseHistory.parse(file.readText(), true)
        val en = ReleaseHistory.parse(file.readText(), false)
        assertEquals(pt.map { it.version }, en.map { it.version })
        assertTrue(pt.size >= 3)
        // Product and edition names are locale-independent; release descriptions are not.
        assertTrue(pt.all { it.title.isNotBlank() && it.notes.isNotEmpty() })
        assertTrue(en.all { it.title.isNotBlank() && it.notes.isNotEmpty() })
        assertTrue(pt.zip(en).any { (p, e) -> p.notes != e.notes })
        assertEquals("ServerDroid — Heitor 1.0", pt.first { it.version == "1.0.0" }.title)
        assertEquals("ServerDroid — Heitor 1.0", en.first { it.version == "1.0.0" }.title)
        assertNotEquals(pt.first { it.version == "1.0.0" }.notes, en.first { it.version == "1.0.0" }.notes)
    }
    @Test fun rejectsDuplicateAndUnsortedVersions() {
        val a = """{"version":"0.9.7-beta","pt":{"title":"A","notes":["a"]}}"""
        val b = """{"version":"0.9.9.1-beta","pt":{"title":"B","notes":["b"]}}"""
        assertThrows(IllegalArgumentException::class.java) { ReleaseHistory.parse("[$a,$a]", true) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseHistory.parse("[$a,$b]", true) }
    }
}
