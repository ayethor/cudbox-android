package app.cudbox.android.data

import org.junit.Assert.*
import org.junit.Test

class DirectoryTest {
    private fun file(path: String, size: Long = 10, project: String = "disk", name: String = "") =
        CloudFile(path, path, size, projectSlug = project, projectName = name)

    @Test fun `empty folder markers survive but never appear as user files or inflate counts`() {
        val entries = listOf(file("Пустая/.cuddrive-folder", 0), file("Старая/.cloudmi-folder", 0), file("notes.txt"))
        val root = directoryLevel(entries, "disk", "")
        assertEquals(listOf("Пустая", "Старая"), root.folders.map { it.name })
        assertEquals(listOf(0, 0), root.folders.map { it.files })
        assertEquals(listOf("notes.txt"), root.files.map { it.name })
        assertTrue(directoryLevel(entries, "disk", "Пустая/").files.isEmpty())
    }

    @Test fun `nested directories count descendants and retain direct files`() {
        val entries = listOf(file("Work/a.txt", 7), file("Work/Deep/b.txt", 11), file("Work/Deep/.cuddrive-folder", 0))
        val root = directoryLevel(entries, "disk", "")
        assertEquals(2, root.folders.single().files)
        assertEquals(18L, root.folders.single().bytes)
        val work = directoryLevel(entries, "disk", "Work/")
        assertEquals("a.txt", work.files.single().name)
        assertEquals("Work/Deep/", work.folders.single().prefix)
    }

    @Test fun `files from old projects remain reachable under project folders`() {
        val entries = listOf(file("photo.jpg", project = "legacy", name = "Архив"))
        assertEquals("Архив/", directoryLevel(entries, "disk", "").folders.single().prefix)
        assertEquals("legacy", directoryLevel(entries, "disk", "Архив/").files.single().projectSlug)
        assertEquals(UploadLocation("legacy", "Фото/"), uploadLocation(entries, "disk", "Архив/Фото/"))
    }

    @Test fun `reserved names and traversal cannot become uploaded folder names`() {
        listOf("", "..", ".", "../test", "a\\b", ".cuddrive-folder", "name\n", "a?b", "tail.").forEach {
            assertTrue(it, runCatching { validateLeaf(it, folder = true) }.isFailure)
        }
        assertEquals("Новая папка", validateLeaf(" Новая папка ", folder = true))
        assertEquals(".gitignore", validateLeaf(".gitignore"))
    }

    @Test fun `usage not disclosed by server remains absent instead of looking unused`() {
        val response = """{"user":{"id":"u","email":"u@example.com"},"workspace":{"id":"w","name":"Team","permissions":["file.read"]},"plan":{"id":"team","name":"Team"},"usage":{"storage":null}}"""
        val account = AppJson.decodeFromString<Account>(response)
        assertNull(account.usage.storage)
        assertFalse(account.workspace.can("file.write"))
        assertTrue(account.workspace.can("file.read"))
    }

    @Test fun `folder lookup index preserves legacy and native collisions without rescanning the catalogue`() {
        val entries = listOf(file("Work/a.txt"), file("photo.jpg", project = "legacy", name = "Архив"),
            file("old.txt", project = "legacy2", name = "Work"), file("note.txt", project = "plain"))
        val index = UploadLocationIndex(entries, "disk")
        listOf("", "Work/", "Work/Deep/", "Архив/", "Архив/Фото/", "plain/", "New/").forEach { prefix ->
            assertEquals(prefix, uploadLocation(entries, "disk", prefix), index.resolve(prefix))
        }
    }
}
