package app.cudbox.android.data

import app.cudbox.android.*
import org.junit.Assert.*
import org.junit.Test

class FileCategoriesTest {
    @Test fun `documents include office files but exclude images and folder markers`() {
        assertTrue(CloudFile("d", "Смета.xlsx", 12).matches(FileFilter.Documents))
        assertTrue(CloudFile("p", "Отчёт.pdf", 12, "application/pdf").matches(FileFilter.Documents))
        assertFalse(CloudFile("i", "Фото.jpg", 12, "image/jpeg").matches(FileFilter.Documents))
        assertFalse(CloudFile("m", "Папка/.cuddrive-folder", 0).matches(FileFilter.All))
    }

    @Test fun `media archives and starred categories do not mix unrelated types`() {
        val video = CloudFile("v", "Видео.mp4", 12, "video/mp4")
        assertTrue(video.matches(FileFilter.Videos)); assertFalse(video.matches(FileFilter.Images))
        assertTrue(CloudFile("a", "Песня.mp3", 12, "audio/mpeg").matches(FileFilter.Audio))
        assertTrue(CloudFile("z", "Архив.TAR.GZ", 12).matches(FileFilter.Archives))
        assertTrue(video.copy(starredAt = "2026-12-04").matches(FileFilter.Starred))
        assertFalse(video.matches(FileFilter.Starred))
    }

    @Test fun `upload from overview does not inherit a previously visited folder`() {
        val state = AppState(prefix = "Работа/", tab = AppTab.Overview)
        assertEquals(UploadLocation("disk", ""), currentUploadLocation(state, "disk"))
        assertEquals(UploadLocation("disk", "Работа/"), currentUploadLocation(state.copy(tab = AppTab.Files), "disk"))
        assertEquals(UploadLocation("disk", ""), currentUploadLocation(state.copy(tab = AppTab.Files, searchOpen = true), "disk"))
    }
}
