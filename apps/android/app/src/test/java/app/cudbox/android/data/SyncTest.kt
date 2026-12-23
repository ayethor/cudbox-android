package app.cudbox.android.data

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncTest {
    @Test fun `leaf names cannot escape their folder`() {
        assertFalse(syncLeaf("../a/b").contains('/'))
        assertFalse(syncLeaf("..\\a\\b").contains('\\'))
        assertFalse(syncLeaf("...").isBlank())
        assertTrue(syncLeaf("x".repeat(400)).length <= 180)
    }

    @Test fun `same size reuses a path and a different size gets a suffix`() {
        val remote = mapOf("Фото/a.jpg" to 10L)
        assertEquals("Фото/a.jpg", uniqueSyncPath(remote, "Фото/a.jpg", 10))
        assertEquals("Фото/a (2).jpg", uniqueSyncPath(remote, "Фото/a.jpg", 20))
        assertEquals("Фото/a (2).jpg", uniqueSyncPath(remote + ("Фото/a (2).jpg" to 20L), "Фото/a.jpg", 20))
        assertEquals("Фото/a (3).jpg", uniqueSyncPath(remote + ("Фото/a (2).jpg" to 30L), "Фото/a.jpg", 20))
    }

    @Test fun `folder paths keep their nested relative structure`() {
        assertEquals("Синхронизация/Camera/2026/IMG.jpg", folderCloudPath("Синхронизация/Camera/", "2026/IMG.jpg"))
    }

    @Test fun `photo paths stay flat in the chosen album folder`() {
        assertEquals("Фото/IMG.jpg", photoCloudPath("Фото/", 0, "IMG.jpg"))
    }

    @Test fun `sync settings survive a serialization round trip`() {
        val settings = SyncSettings(enabled = true, photos = true,
            folders = listOf(SyncFolder("content://tree/1", "Camera", "disk", "Синхронизация/Camera")))
        assertEquals(settings, AppJson.decodeFromString<SyncSettings>(AppJson.encodeToString(settings)))
    }

    @Test fun `ledger remembers which cloud path belongs to a local item`() {
        val file = File.createTempFile("cudbox-ledger", ".json").apply { delete() }
        try {
            SyncLedger(file).apply {
                put("photo:7", "Фото/IMG_7.jpg")
                save()
            }
            val reopened = SyncLedger(file)
            assertEquals("Фото/IMG_7.jpg", reopened.path("photo:7"))
            assertNull(reopened.path("photo:8"))
        } finally {
            file.delete()
        }
    }
}
