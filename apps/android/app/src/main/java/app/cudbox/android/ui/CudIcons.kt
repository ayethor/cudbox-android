package app.cudbox.android.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Drawn for the native app. A 24-unit board, 2-unit strokes and a common live area.
 * Navigation has explicit filled states; action icons keep a quiet outline.
 */
object CudIcons {
    private fun line(name: String, vararg paths: String): ImageVector = ImageVector.Builder("CudBox.$name", 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { addPath(PathParser().parsePathString(it).toNodes(), stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()
    private fun fill(name: String, data: String): ImageVector = ImageVector.Builder("CudBox.$name", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(PathParser().parsePathString(data).toNodes(), fill = SolidColor(Color.Black))
    }.build()

    val Home by lazy { line("overview", "M4 3.5h4.5a1 1 0 0 1 1 1V9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4.5a1 1 0 0 1 1-1ZM15.5 3.5H20a1 1 0 0 1 1 1V9a1 1 0 0 1-1 1h-4.5a1 1 0 0 1-1-1V4.5a1 1 0 0 1 1-1ZM4 14h4.5a1 1 0 0 1 1 1v4.5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V15a1 1 0 0 1 1-1ZM15.5 14H20a1 1 0 0 1 1 1v4.5a1 1 0 0 1-1 1h-4.5a1 1 0 0 1-1-1V15a1 1 0 0 1 1-1Z") }
    val HomeFilled by lazy { fill("overview.selected", "M4 2.5h4.5A2 2 0 0 1 10.5 4.5V9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V4.5a2 2 0 0 1 2-2ZM15.5 2.5H20a2 2 0 0 1 2 2V9a2 2 0 0 1-2 2h-4.5a2 2 0 0 1-2-2V4.5a2 2 0 0 1 2-2ZM4 13h4.5a2 2 0 0 1 2 2v4.5a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V15a2 2 0 0 1 2-2ZM15.5 13H20a2 2 0 0 1 2 2v4.5a2 2 0 0 1-2 2h-4.5a2 2 0 0 1-2-2V15a2 2 0 0 1 2-2Z") }
    val Folder by lazy { line("folder", "M3 8V5.5A1.5 1.5 0 0 1 4.5 4h4l2.5 3h8.5A1.5 1.5 0 0 1 21 8.5v10a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 18.5V8ZM3.5 8H20") }
    val FolderFilled by lazy { fill("folder.selected", "M4.5 3h4.4a2 2 0 0 1 1.5.7L12.4 6h7.1A2.5 2.5 0 0 1 22 8.5v10a2.5 2.5 0 0 1-2.5 2.5h-15A2.5 2.5 0 0 1 2 18.5v-13A2.5 2.5 0 0 1 4.5 3Z") }
    val PersonOutline by lazy { line("account", "M16 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM4.5 21v-2.5A4.5 4.5 0 0 1 9 14h6a4.5 4.5 0 0 1 4.5 4.5V21") }
    val PersonFilled by lazy { fill("account.selected", "M17 7A5 5 0 1 1 7 7a5 5 0 0 1 10 0ZM9 13h6a5.5 5.5 0 0 1 5.5 5.5V21a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1v-2.5A5.5 5.5 0 0 1 9 13Z") }
    val Search by lazy { line("search", "M16.5 10a6.5 6.5 0 1 1-13 0 6.5 6.5 0 0 1 13 0ZM15 15l5.5 5.5") }
    val Add by lazy { line("add", "M12 4v16M4 12h16") }
    val Close by lazy { line("close", "M6 6l12 12M18 6 6 18") }
    val Check by lazy { line("check", "m5 12 4.5 4.5L19 7") }
    val CheckCircleOutline by lazy { line("done", "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0ZM7.5 12l3 3 6-6") }
    val SelectAll by lazy { line("select.all", "M8 3H5a2 2 0 0 0-2 2v3M16 3h3a2 2 0 0 1 2 2v3M21 16v3a2 2 0 0 1-2 2h-3M8 21H5a2 2 0 0 1-2-2v-3M7 12l3 3 7-7") }
    val ArrowBack by lazy { line("back", "M20 12H4m7-7-7 7 7 7") }
    val ArrowForward by lazy { line("forward", "M4 12h16m-7-7 7 7-7 7") }
    val ChevronRight by lazy { line("chevron.right", "m9 5 7 7-7 7") }
    val KeyboardArrowDown by lazy { line("chevron.down", "m6 9 6 6 6-6") }
    val MoreHoriz by lazy { fill("more", "M13.5 5a1.5 1.5 0 1 1-3 0 1.5 1.5 0 0 1 3 0ZM13.5 12a1.5 1.5 0 1 1-3 0 1.5 1.5 0 0 1 3 0ZM13.5 19a1.5 1.5 0 1 1-3 0 1.5 1.5 0 0 1 3 0Z") }
    val GridView by lazy { line("grid", "M3.5 3.5h6v6h-6zM14.5 3.5h6v6h-6zM3.5 14.5h6v6h-6zM14.5 14.5h6v6h-6z") }
    val ViewList by lazy { line("list", "M9 5h12M9 12h12M9 19h12M3 5h1M3 12h1M3 19h1") }
    val Sort by lazy { line("sort", "M4 5h16M4 12h11M4 19h6") }
    val Refresh by lazy { line("refresh", "M20 5v5h-5M20 10a8 8 0 1 0-1.5 7") }
    val Download by lazy { line("download", "M12 3v12m-5-5 5 5 5-5M4 16v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3") }
    val UploadFile by lazy { line("upload", "M12 16V4m-5 5 5-5 5 5M4 16v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3") }
    val CloudQueue by lazy { line("cloud", "M7 19a5 5 0 0 1-.7-9.95A6 6 0 0 1 17.8 8a5.5 5.5 0 0 1-.3 11Z") }
    val CloudFilled by lazy { fill("cloud.filled", "M7 19a5 5 0 0 1-.7-9.95A6 6 0 0 1 17.8 8a5.5 5.5 0 0 1-.3 11Z") }
    val Sync by lazy { line("sync", "M4 9a8 8 0 0 1 13.7-5.7L20 5M20 3v4h-4M20 15a8 8 0 0 1-13.7 5.7L4 19M4 21v-4h4") }
    val Share by lazy { line("share", "M6.5 13.5 17 19M6.5 10.5 17 5M7 12a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0ZM22 4a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0ZM22 20a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0Z") }
    val Link by lazy { line("link", "m10 14 4-4M8.5 15.5l-1 1a3.5 3.5 0 0 1-5-5l4-4a3.5 3.5 0 0 1 5 0M15.5 8.5l1-1a3.5 3.5 0 0 1 5 5l-4 4a3.5 3.5 0 0 1-5 0") }
    val Copy by lazy { line("copy", "M9 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2ZM17 4V3a1 1 0 0 0-1-1H4a2 2 0 0 0-2 2v12a1 1 0 0 0 1 1h1") }
    val Move by lazy { line("move", "M3 7V5a1 1 0 0 1 1-1h5l3 3h8a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-6M2 11h11m-3-3 3 3-3 3") }
    val Edit by lazy { line("edit", "m4 15 11-11a2 2 0 0 1 3 0l2 2a2 2 0 0 1 0 3L9 20l-6 1 1-6ZM13 6l5 5") }
    val DeleteOutline by lazy { line("trash", "M4 6h16M9 6V3h6v3M6 6l1 14h10l1-14M10 10v6M14 10v6") }
    val Restore by lazy { line("restore", "M3 4v5h5M3 9a9 9 0 1 1 .8 8M12 7v6l4 2") }
    val StarOutline by lazy { line("star", "m12 2.5 3 6.1 6.7 1-4.8 4.7 1.1 6.7-6-3.2L6 21l1.1-6.7-4.8-4.7 6.7-1 3-6.1Z") }
    val Star by lazy { fill("star.selected", "m12 1.6 3.5 7 7.7 1.1-5.6 5.5 1.3 7.7-6.9-3.7-6.9 3.7 1.3-7.7L.8 9.7l7.7-1.1Z") }
    val Description by lazy { line("document", "M14 2.5H6a2 2 0 0 0-2 2v15a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-11l-6-6ZM14 3v6h6M8 13h8M8 17h5") }
    val Image by lazy { line("image", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2ZM3 16l5-5 5 5 3-3 5 5M17 7h.01") }
    val PhotoLibrary by lazy { line("photos", "M6 3h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1ZM5 14l5-5 5 5 3-3 3 3M1 7v14a1 1 0 0 0 1 1h14M16 7h.01") }
    val PlayArrow by lazy { fill("play", "M8 4.5a1 1 0 0 1 1.5-.8l11 7.5a1 1 0 0 1 0 1.6l-11 7.5a1 1 0 0 1-1.5-.8Z") }
    val Video by lazy { line("video", "M4 5h11a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1ZM16 10l5-3v10l-5-3") }
    val MusicNote by lazy { line("audio", "M9 18V5l11-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0ZM20 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0ZM9 9l11-2") }
    val Inventory2 by lazy { line("archive", "M3 3h18v5H3zM5 8v13h14V8M10 12h4") }
    val Settings by lazy { line("settings", "m9 3 .5 2a8 8 0 0 1 5 0L15 3l3 1.7-.6 2a8 8 0 0 1 2.5 4L22 11v3l-2.1.3a8 8 0 0 1-2.5 4l.6 2-3 1.7-.5-2a8 8 0 0 1-5 0L9 22l-3-1.7.6-2a8 8 0 0 1-2.5-4L2 14v-3l2.1-.3a8 8 0 0 1 2.5-4l-.6-2L9 3ZM15.5 12.5a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0Z") }
    val Sliders by lazy { line("sliders", "M5 3v3M5 12v9M12 3v10M12 19v2M19 3v3M19 12v9M2 6h6v6H2zM9 13h6v6H9zM16 6h6v6h-6z") }
    val LightMode by lazy { line("sun", "M16 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM12 1v2M12 21v2M1 12h2M21 12h2M4.2 4.2l1.4 1.4M18.4 18.4l1.4 1.4M4.2 19.8l1.4-1.4M18.4 5.6l1.4-1.4") }
    val DarkMode by lazy { line("moon", "M20.8 15.5A9 9 0 0 1 8.5 3.2a9 9 0 1 0 12.3 12.3Z") }
    val Users by lazy { line("people", "M13 7a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0ZM2 21v-3a4 4 0 0 1 4-4h7a4 4 0 0 1 4 4v3M17 4a3.5 3.5 0 0 1 0 7M20 14a4 4 0 0 1 2 4v3") }
    val UserPlus by lazy { line("invite", "M12 7a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0ZM2 21v-3a4 4 0 0 1 4-4h5a4 4 0 0 1 4 4v3M19 7v6M16 10h6") }
    val Workspaces by lazy { line("spaces", "M3 6h7v7H3zM14 6h7v7h-7zM8.5 17h7v4h-7zM6.5 13v4H12M17.5 13v4H12") }
    val Lock by lazy { line("lock", "M7 10V7a5 5 0 0 1 10 0v3M5 10h14a1 1 0 0 1 1 1v10H4V11a1 1 0 0 1 1-1ZM12 14v3") }
    val Mail by lazy { line("mail", "M4 5h16a1 1 0 0 1 1 1v13H3V6a1 1 0 0 1 1-1ZM3 6l9 7 9-7") }
    val Policy by lazy { line("shield", "M12 2 3 6v6c0 5 5 8 9 10 4-2 9-5 9-10V6l-9-4ZM8 12l3 3 5-6") }
    val Logout by lazy { line("logout", "M9 3H4v18h5M10 12h12m-4-4 4 4-4 4") }
    val Visibility by lazy { line("eye", "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12ZM15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z") }
    val VisibilityOff by lazy { line("eye.off", "m3 3 18 18M9 5.5a10 10 0 0 1 3-.5c6 0 10 7 10 7a16 16 0 0 1-3 3.5M5.5 7C3.3 9 2 12 2 12s4 7 10 7a11 11 0 0 0 4.5-1M9.5 10.5a3 3 0 0 0 4 4") }
    val Info by lazy { line("info", "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0ZM12 11v6M12 7v.01") }
    val ErrorOutline by lazy { line("alert", "M12 3 2 21h20L12 3ZM12 9v5M12 18v.01") }
    val Wifi by lazy { line("network", "M2 8a16 16 0 0 1 20 0M5.5 12a10 10 0 0 1 13 0M9 16a4.5 4.5 0 0 1 6 0M12 20v.01") }
    val External by lazy { line("external", "M13 3h8v8M21 3 10 14M9 5H3v16h16v-6") }
    val Bell by lazy { line("notifications", "M5 9a7 7 0 0 1 14 0v7l2 2H3l2-2V9ZM9 21h6") }

    val FolderOpen get() = Folder
    val SearchOff get() = Search
    val Cancel get() = Close
    val CloudUpload get() = UploadFile
    val CreateNewFolder get() = Folder
    val LinkOff get() = Link
    val PlayCircleOutline get() = Video
    val PictureAsPdf get() = Description
    val TableChart get() = GridView
    val Palette get() = LightMode
    val MarkEmailUnread get() = Mail
    val AlternateEmail get() = Mail
    val Shield get() = Policy
    val Layers get() = Workspaces
    val Key get() = Lock
}
