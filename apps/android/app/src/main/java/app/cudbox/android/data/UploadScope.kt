package app.cudbox.android.data

import app.cudbox.android.AppState
import app.cudbox.android.AppTab

/** Overview and category uploads go to the disk, regardless of the last folder visited. */
fun currentUploadLocation(state: AppState, disk: String): UploadLocation =
    uploadLocation(state.files, disk, if (state.tab == AppTab.Files && !state.searchOpen) state.prefix else "")
