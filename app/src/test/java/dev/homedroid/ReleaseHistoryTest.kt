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
        assertNotEquals(pt.first().title, en.first().title)
        assertTrue(pt.all { it.notes.isNotEmpty() })
    }
    @Test fun rejectsDuplicateAndUnsortedVersions() {
        val a = """{"version":"0.9.7-beta","pt":{"title":"A","notes":["a"]}}"""
        val b = """{"version":"0.9.9.1-beta","pt":{"title":"B","notes":["b"]}}"""
        assertThrows(IllegalArgumentException::class.java) { ReleaseHistory.parse("[$a,$a]", true) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseHistory.parse("[$a,$b]", true) }
    }
}
