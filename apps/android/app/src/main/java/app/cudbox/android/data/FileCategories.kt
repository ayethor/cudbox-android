package app.cudbox.android.data

import app.cudbox.android.FileFilter

/** Shared by the overview counts, category results and selection scope. */
fun CloudFile.matches(filter: FileFilter): Boolean = !isMarker && when (filter) {
    FileFilter.All -> true
    FileFilter.Starred -> starredAt != null
    FileFilter.Images -> isImage
    FileFilter.Videos -> isVideo
    FileFilter.Audio -> contentType.startsWith("audio/")
    FileFilter.Archives -> name.substringAfterLast('.').lowercase() in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
    FileFilter.Documents -> contentType.startsWith("text/") || contentType.contains("pdf") || name.substringAfterLast('.').lowercase() in
        setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "odt", "ods", "rtf", "epub")
}
