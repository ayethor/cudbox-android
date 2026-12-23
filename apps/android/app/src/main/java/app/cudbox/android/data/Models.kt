package app.cudbox.android.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class AuthSession(
    val token: String,
    val userId: String,
    val workspaceId: String = "",
    val generation: String = UUID.randomUUID().toString(),
) {
    override fun toString() = "AuthSession(userId=$userId, token=[redacted])"
}

@Serializable
data class User(
    val id: String,
    val email: String,
    val name: String? = null,
    val avatarUrl: String? = null,
    val emailVerifiedAt: String? = null,
    val hasPassword: Boolean = false,
    /** Sign-in methods attached to the account: google, github, discord. */
    val providers: List<String> = emptyList(),
    val createdAt: String? = null,
    val status: String? = null,
)

@Serializable
data class AuthResponse(val token: String, val user: User)

@Serializable
data class Workspace(
    val id: String,
    val name: String,
    val slug: String = "",
    val kind: String = "team",
    val role: String = "viewer",
    val permissions: List<String>? = null,
    val description: String? = null,
    val accentHue: Int? = null,
    val logoUrl: String? = null,
    val usage: StorageQuota? = null,
    val plan: Plan? = null,
    val createdAt: String? = null,
) {
    fun can(permission: String): Boolean = permissions?.contains(permission) ?: when (role) {
        "owner" -> true
        "admin" -> permission in editorPermissions || permission in setOf("member.read", "member.invite", "member.manage", "invite.link", "space.settings", "usage.read", "billing.read", "share.manage", "history.read", "trash.purge", "project.delete")
        "editor" -> permission in editorPermissions
        else -> permission in setOf("file.read", "memory.read")
    }

    companion object {
        private val editorPermissions = setOf("file.read", "file.write", "file.delete", "share.read", "share.create", "trash.read", "trash.restore", "memory.read", "memory.write", "project.create")
    }
}

@Serializable
data class WorkspaceList(val workspaces: List<Workspace>, val current: String = "")
@Serializable
data class WorkspaceResponse(val workspace: Workspace)
@Serializable
data class SpaceMember(val userId: String, val email: String? = null, val name: String? = null, val role: String,
                       val avatarUrl: String? = null, val joinedAt: String? = null)
@Serializable
data class MembersResponse(val members: List<SpaceMember> = emptyList(), val you: String, val role: String, val perms: List<String> = emptyList())
@Serializable
data class StorageAllocation(val id: String, val name: String, val grantedBytes: Long, val usedBytes: Long)
@Serializable
data class StorageBag(val totalBytes: Long, val grantedTotalBytes: Long, val grantableBytes: Long, val spaces: List<StorageAllocation> = emptyList(), val personal: StorageQuota? = null, val overAllocated: Boolean = false)
@Serializable
data class MoveResult(val moved: Int = 0, val copied: Int = 0, val skipped: List<String> = emptyList())
@Serializable
data class LoginProvider(val id: String, val label: String, val enabled: Boolean = false)
@Serializable
data class ProvidersResponse(val providers: List<LoginProvider> = emptyList())

@Serializable
data class LinkStart(val url: String = "")
data class SpaceAccess(val open: Boolean = false, val joinRole: String = "viewer", val joinCode: String? = null)

@Serializable
data class Disk(val slug: String = "disk", val name: String = "Мой диск")

@Serializable
data class Plan(
    val id: String,
    val name: String,
    val storageBytes: Long = 0,
    val maxFileBytes: Long = 0,
    val endsAt: String? = null,
)

@Serializable
data class StorageQuota(
    val usedBytes: Long = 0,
    val allowanceBytes: Long = 0,
    val percent: Double = 0.0,
)

@Serializable
data class Usage(val storage: StorageQuota? = null)

@Serializable
data class ServerCapabilities(val mail: Boolean = false)

@Serializable
data class Account(
    val user: User,
    val workspace: Workspace,
    val workspaces: List<Workspace> = emptyList(),
    val disk: Disk = Disk(),
    val plan: Plan,
    val usage: Usage = Usage(),
    val server: ServerCapabilities = ServerCapabilities(),
)

@Serializable
data class CloudFile(
    val id: String,
    val path: String,
    val sizeBytes: Long,
    val contentType: String = "application/octet-stream",
    val sha256: String = "",
    val version: Int = 1,
    val createdAt: String = "",
    val projectSlug: String = "disk",
    val projectName: String = "",
    val starredAt: String? = null,
    val deletedAt: String? = null,
    val isMedia: Boolean = false,
) {
    val name: String get() = path.substringAfterLast('/')
    val isImage: Boolean get() = contentType.startsWith("image/") && contentType != "image/svg+xml"
    val isVideo: Boolean get() = contentType.startsWith("video/")
    val isMarker: Boolean get() = name == ".cuddrive-folder" || name == ".cloudmi-folder" ||
        contentType == "application/x-cuddrive-folder" || contentType == "application/x-cloudmi-folder"

    fun displayPath(disk: String): String =
        if (projectSlug == disk) path else "${projectName.ifBlank { projectSlug }}/$path"
}

@Serializable
data class FilesPage(val files: List<CloudFile> = emptyList(), val hasMore: Boolean = false)

@Serializable
data class ProjectFilesPage(val project: String = "", val files: List<CloudFile> = emptyList())

@Serializable
data class FileResponse(val file: CloudFile, val replaced: Boolean = false)

@Serializable
data class CloudLink(
    val id: String,
    val path: String = "",
    val title: String = "",
    val name: String = "",
    val url: String,
    val active: Boolean = true,
    val downloadCount: Int = 0,
    val expiresAt: String? = null,
    val hasPassword: Boolean = false,
    val targetMissing: Boolean = false,
)

@Serializable
data class LinksResponse(val shares: List<CloudLink> = emptyList())

@Serializable
data class LinkResponse(val share: CloudLink)

@Serializable
data class TrashResponse(val files: List<CloudFile> = emptyList(), val retentionDays: Int = 0)

@Serializable
data class CatalogSnapshot(
    val userId: String,
    val workspaceId: String,
    val account: Account,
    val files: List<CloudFile>,
    val savedAt: String,
)

data class CloudFolder(val name: String, val prefix: String, val files: Int, val bytes: Long)
data class DirectoryLevel(val folders: List<CloudFolder>, val files: List<CloudFile>)
data class UploadLocation(val project: String, val prefix: String)

/** Legacy projects appear as top-level folders, but writes keep their real project. */
fun uploadLocation(all: List<CloudFile>, disk: String, prefix: String): UploadLocation {
    val top = prefix.substringBefore('/')
    if (top.isBlank() || all.any { it.projectSlug == disk && it.path.startsWith("$top/") }) return UploadLocation(disk, prefix)
    val legacy = all.firstOrNull { it.projectSlug != disk && (it.projectName.ifBlank { it.projectSlug }) == top }
    return if (legacy == null) UploadLocation(disk, prefix) else UploadLocation(legacy.projectSlug, prefix.removePrefix("$top/"))
}

/** Build once per catalogue; a recycled folder row must not scan every file. */
class UploadLocationIndex(all: List<CloudFile>, private val disk: String) {
    private val native = hashSetOf<String>()
    private val legacy = hashMapOf<String, String>()
    init {
        all.forEach { file ->
            if (file.projectSlug == disk) {
                if ('/' in file.path) native += file.path.substringBefore('/')
            } else legacy.putIfAbsent(file.projectName.ifBlank { file.projectSlug }, file.projectSlug)
        }
    }
    fun resolve(prefix: String): UploadLocation {
        val top = prefix.substringBefore('/')
        val project = if (top.isBlank() || top in native) disk else legacy[top] ?: disk
        return UploadLocation(project, if (project == disk) prefix else prefix.removePrefix("$top/"))
    }
}

fun directoryLevel(all: List<CloudFile>, disk: String, prefix: String): DirectoryLevel {
    val folders = linkedMapOf<String, CloudFolder>()
    val files = mutableListOf<CloudFile>()
    all.forEach { file ->
        val at = file.displayPath(disk)
        if (!at.startsWith(prefix)) return@forEach
        val rest = at.removePrefix(prefix)
        val slash = rest.indexOf('/')
        if (slash < 0) {
            if (!file.isMarker) files += file
        } else {
            val name = rest.substring(0, slash)
            if (name.isEmpty()) return@forEach
            val folder = folders.getOrPut(name) { CloudFolder(name, "$prefix$name/", 0, 0) }
            folders[name] = folder.copy(
                files = folder.files + if (file.isMarker) 0 else 1,
                bytes = folder.bytes + file.sizeBytes,
            )
        }
    }
    return DirectoryLevel(folders.values.sortedBy { it.name.lowercase() }, files)
}

fun validateLeaf(raw: String, folder: Boolean = false): String {
    require(raw.none(Char::isISOControl)) { "Уберите управляющие символы из названия" }
    val name = raw.trim()
    require(name.isNotEmpty()) { "Введите название" }
    require(name.length <= 120) { "Название должно быть не длиннее 120 символов" }
    require(name !in setOf(".", "..", ".cuddrive-folder", ".cloudmi-folder")) { "Это имя занято системой" }
    require(name.none { it in "/\\<>:\"|?*" || it.isISOControl() }) { "Уберите специальные символы из названия" }
    require(!name.endsWith('.')) { "Название не может заканчиваться точкой" }
    require(!folder || !name.startsWith('.')) { "Название папки не может начинаться с точки" }
    return name
}
