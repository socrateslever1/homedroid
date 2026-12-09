package dev.homedroid

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class UpdateDownloadCoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test fun digestAndSizeValidation() {
        assertEquals(abc, UpdateDownloadCore.digestValue("sha256:" + abc.uppercase()))
        assertNull(UpdateDownloadCore.digestValue(abc))
        assertNull(UpdateDownloadCore.digestValue("sha256:123"))
        assertFalse(UpdateDownloadCore.validSize(0))
        assertFalse(UpdateDownloadCore.validSize(UpdateDownloadCore.MAX_BYTES + 1))
        assertTrue(UpdateDownloadCore.validSize(UpdateDownloadCore.MAX_BYTES))
    }

    @Test fun rejectsTruncatedAlteredAndOversizedUpdates() {
        val file = temporary.newFile("update.apk")
        file.writeText("abc")
        assertTrue(UpdateDownloadCore.verify(file, 3, abc))
        assertFalse(UpdateDownloadCore.verify(file, 4, abc))
        assertFalse(UpdateDownloadCore.verify(file, 3, "a".repeat(64)))
        file.writeText("abd")
        assertFalse(UpdateDownloadCore.verify(file, 3, abc))
        file.delete()
        assertFalse(UpdateDownloadCore.verify(file, 3, abc))
    }
}
