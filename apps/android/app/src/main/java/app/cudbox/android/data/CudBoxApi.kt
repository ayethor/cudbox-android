package app.cudbox.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

val AppJson = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

class ApiFailure(val status: Int, val code: String, message: String) : IOException(message)

class CudBoxApi(
    val baseUrl: HttpUrl,
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build(),
    allowLocalHttpForTests: Boolean = false,
) {
    init {
        require(baseUrl.isHttps || (allowLocalHttpForTests && baseUrl.host in setOf("localhost", "127.0.0.1", "::1"))) {
            "CudBox requires HTTPS"
        }
        require(baseUrl.username.isEmpty() && baseUrl.password.isEmpty() && baseUrl.query == null && baseUrl.fragment == null)
    }

    fun url(vararg segments: String): HttpUrl = baseUrl.newBuilder().apply {
        segments.forEach { addPathSegment(it) }
    }.build()

    fun fileUrl(project: String, path: String): HttpUrl {
        val parts = path.split('/')
        require(parts.isNotEmpty() && parts.none { it.isBlank() || it == "." || it == ".." || '\\' in it || it.any(Char::isISOControl) }) {
            "Некорректный путь файла"
        }
        return url("v1", "projects", project, "files", *parts.toTypedArray())
    }

    fun request(url: HttpUrl, session: AuthSession? = null): Request.Builder {
        require(url.scheme == baseUrl.scheme && url.host == baseUrl.host && url.port == baseUrl.port) {
            "Credentials must stay on the CudBox API origin"
        }
        return Request.Builder().url(url).header("Accept", "application/json").apply {
            if (session != null) {
                header("Authorization", "Bearer ${session.token}")
                if (session.workspaceId.isNotBlank()) header("x-cudbox-workspace", session.workspaceId)
            }
        }
    }

    suspend fun login(email: String, password: String, register: Boolean): AuthResponse = json(
        request(url("v1", "auth", if (register) "register" else "login")).post(body {
            put("email", email.trim()); put("password", password)
        }).build(),
    )

    suspend fun account(session: AuthSession): Account = json(request(url("v1", "me"), session).build())

    suspend fun providers(): List<LoginProvider> = json<ProvidersResponse>(request(url("v1", "auth", "providers")).build()).providers

    suspend fun spaces(session: AuthSession): List<Workspace> = json<WorkspaceList>(request(url("v1", "workspaces"), session).build()).workspaces

    suspend fun createSpace(session: AuthSession, name: String, description: String, accentHue: Int? = null): Workspace = json<WorkspaceResponse>(
        request(url("v1", "workspaces"), session).post(body {
            put("name", name.trim()); put("description", description.trim())
            if (accentHue != null) put("accentHue", accentHue)
        }).build(),
    ).workspace

    suspend fun joinSpace(session: AuthSession, code: String): Workspace = json<WorkspaceResponse>(
        request(url("v1", "workspaces", "join"), session).post(body { put("code", code.trim()) }).build(),
    ).workspace

    suspend fun updateSpace(session: AuthSession, name: String, description: String, accentHue: Int? = null) {
        execute(request(url("v1", "workspaces", "current"), session).patch(body {
            put("name", name.trim()); put("description", description.trim())
            // null is meaningful here: it returns the space to its derived colour.
            put("accentHue", accentHue?.let(::JsonPrimitive) ?: kotlinx.serialization.json.JsonNull)
        }).build()).close()
    }

    suspend fun members(session: AuthSession): MembersResponse = json(request(url("v1", "workspaces", "current", "members"), session).build())

    suspend fun inviteMember(session: AuthSession, email: String, role: String) {
        require(role in setOf("viewer", "editor", "admin"))
        execute(request(url("v1", "workspaces", "current", "members"), session).post(body { put("email", email.trim()); put("role", role) }).build()).close()
    }

    suspend fun changeMember(session: AuthSession, userId: String, role: String) {
        require(role in setOf("viewer", "editor", "admin"))
        execute(request(url("v1", "workspaces", "current", "members", userId), session).patch(body { put("role", role) }).build()).close()
    }

    suspend fun removeMember(session: AuthSession, userId: String) {
        execute(request(url("v1", "workspaces", "current", "members", userId), session).delete().build()).close()
    }

    suspend fun transferOwnership(session: AuthSession, userId: String) {
        execute(request(url("v1", "workspaces", "current", "owner"), session).post(body { put("userId", userId) }).build()).close()
    }

    suspend fun storageBag(session: AuthSession): StorageBag = json(request(url("v1", "workspaces", "storage"), session).build())

    suspend fun allocateStorage(session: AuthSession, workspaceId: String, bytes: Long) {
        require(bytes >= 0)
        execute(request(url("v1", "workspaces", workspaceId, "storage"), session).put(body { put("bytes", bytes) }).build()).close()
    }

    suspend fun spaceAccess(session: AuthSession): SpaceAccess = json(request(url("v1", "workspaces", "current", "access"), session).build())

    suspend fun setSpaceAccess(session: AuthSession, open: Boolean): SpaceAccess = json(
        request(url("v1", "workspaces", "current", "access"), session).put(body { put("open", open); put("role", "viewer") }).build(),
    )

    suspend fun changePassword(session: AuthSession, current: String, next: String) {
        execute(request(url("v1", "me", "password"), session).post(body { put("current", current); put("next", next) }).build()).close()
    }

    suspend fun relocate(session: AuthSession, paths: List<String>, into: String, copy: Boolean): MoveResult = json(
        request(url("v1", "folders", if (copy) "copy-files" else "move-files"), session).post(body {
            put("paths", buildJsonArray { paths.forEach { add(it) } }); put("into", into)
        }).build(),
    )

    suspend fun renameFolder(session: AuthSession, prefix: String, name: String) {
        execute(request(url("v1", "folders", "rename"), session).post(body { put("prefix", prefix); put("name", validateLeaf(name, true)) }).build()).close()
    }

    suspend fun moveFolder(session: AuthSession, prefix: String, into: String, copy: Boolean) {
        execute(request(url("v1", "folders", if (copy) "copy" else "move"), session).post(body { put("prefix", prefix); put("into", into) }).build()).close()
    }

    suspend fun deleteFolder(session: AuthSession, prefix: String) {
        execute(request(url("v1", "folders").newBuilder().addQueryParameter("prefix", prefix).build(), session).delete().build()).close()
    }

    suspend fun files(session: AuthSession, offset: Int): FilesPage = json(
        request(url("v1", "files").newBuilder()
            .addQueryParameter("limit", "500").addQueryParameter("offset", offset.toString()).build(), session).build(),
    )

    /** Lists one project subtree; sync only pays for the folders it actually watches. */
    suspend fun listFiles(session: AuthSession, project: String, prefix: String, offset: Int, limit: Int = 500): ProjectFilesPage = json(
        request(url("v1", "projects", project, "files").newBuilder()
            .addQueryParameter("prefix", prefix)
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString()).build(), session).build(),
    )

    suspend fun links(session: AuthSession): LinksResponse = json(request(url("v1", "shares"), session).build())
    suspend fun trash(session: AuthSession): TrashResponse = json(request(url("v1", "trash"), session).build())

    suspend fun star(session: AuthSession, file: CloudFile) {
        execute(request(url("v1", "files", file.id, "star"), session)
            .patch(body { put("starred", file.starredAt == null) }).build()).close()
    }

    suspend fun rename(session: AuthSession, file: CloudFile, name: String) {
        require(file.projectSlug == "disk") { "Переименование файлов старых проектов доступно в веб-версии" }
        execute(request(url("v1", "folders", "rename-file"), session)
            .post(body { put("path", file.path); put("name", validateLeaf(name)) }).build()).close()
    }

    suspend fun createFolder(session: AuthSession, project: String, prefix: String, name: String) {
        execute(request(fileUrl(project, "$prefix${validateLeaf(name, folder = true)}/.cuddrive-folder"), session)
            .put(ByteArray(0).toRequestBody("application/x-cuddrive-folder".toMediaType())).build()).close()
    }

    suspend fun delete(session: AuthSession, file: CloudFile) {
        execute(request(fileUrl(file.projectSlug, file.path), session).delete().build()).close()
    }

    suspend fun restore(session: AuthSession, file: CloudFile) {
        execute(request(url("v1", "trash", "restore"), session)
            .post(body { put("fileId", file.id) }).build()).close()
    }

    suspend fun share(session: AuthSession, file: CloudFile): CloudLink = json<LinkResponse>(
        request(url("v1", "shares"), session).post(body {
            put("projectSlug", file.projectSlug); put("path", file.path)
            put("title", file.name); put("days", 7)
        }).build(),
    ).share

    suspend fun revokeLink(session: AuthSession, link: CloudLink) {
        execute(request(url("v1", "shares", link.id), session).delete().build()).close()
    }

    suspend fun verifyEmail(session: AuthSession) {
        execute(request(url("v1", "auth", "verify", "request"), session).post(emptyBody()).build()).close()
    }

    suspend fun forgotPassword(email: String) {
        execute(request(url("v1", "auth", "password", "forgot"))
            .post(body { put("email", email.trim()) }).build()).close()
    }

    suspend fun renameProfile(session: AuthSession, name: String) {
        execute(request(url("v1", "me"), session).patch(body { put("name", name.trim().take(80)) }).build()).close()
    }

    suspend fun unlinkIdentity(session: AuthSession, provider: String) {
        require(provider in setOf("google", "github", "discord")) { "Неизвестный способ входа" }
        execute(request(url("v1", "me", "identities", provider), session).delete().build()).close()
    }

    /** Returns the one-time browser address that attaches a provider to this account. */
    suspend fun linkIdentity(session: AuthSession, provider: String): String {
        require(provider in setOf("google", "github", "discord")) { "Неизвестный способ входа" }
        return json<LinkStart>(request(url("v1", "auth", provider, "link"), session).post(emptyBody()).build()).url
    }

    suspend fun logout(session: AuthSession) {
        execute(request(url("v1", "auth", "logout"), session).post(emptyBody()).build()).close()
    }

    suspend fun upload(session: AuthSession, project: String, path: String, body: RequestBody): FileResponse =
        json(request(fileUrl(project, path), session).put(body).build())

    suspend fun download(session: AuthSession, project: String, path: String): Response =
        execute(request(fileUrl(project, path), session).header("Accept", "*/*").build())

    private suspend inline fun <reified T> json(request: Request): T = withContext(Dispatchers.IO) {
        execute(request).use { response ->
            val text = response.body?.string() ?: throw ApiFailure(response.code, "empty_response", "Сервер вернул пустой ответ")
            try { AppJson.decodeFromString<T>(text) }
            catch (_: kotlinx.serialization.SerializationException) {
                throw ApiFailure(response.code, "invalid_response", "Не удалось прочитать ответ сервера. Обновите приложение и повторите.")
            }
        }
    }

    private suspend fun execute(request: Request): Response {
        val response = client.newCall(request).await()
        if (response.isSuccessful) return response
        response.use {
            val raw = withContext(Dispatchers.IO) { response.body?.string().orEmpty().take(16_384) }
            val error = runCatching { AppJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            throw ApiFailure(response.code, error?.get("error")?.jsonPrimitive?.contentOrNull ?: "request_failed",
                error?.get("message")?.jsonPrimitive?.contentOrNull ?: "Сервер не выполнил запрос (HTTP ${response.code})")
        }
    }

    private fun body(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): RequestBody =
        AppJson.encodeToString(buildJsonObject(block)).toRequestBody("application/json; charset=utf-8".toMediaType())

    private fun emptyBody(): RequestBody = "{}".toRequestBody("application/json".toMediaType())
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) continuation.resumeWithException(e)
        }
        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response) { _, value, _ -> value.close() }
        }
    })
}

fun failureMessage(error: Throwable): String = when {
    error is ApiFailure && error.status == 401 -> "Сессия закончилась. Войдите снова."
    error is ApiFailure && error.status == 403 -> "Недостаточно прав для этого действия"
    error is ApiFailure && error.status == 413 -> "Файл превышает доступный размер загрузки"
    error is ApiFailure && error.status == 429 -> "Слишком много запросов. Подождите немного и повторите."
    error is ApiFailure && error.message == "invalid email or password" -> "Проверьте почту и пароль"
    error is ApiFailure && error.message?.contains("account with this email", ignoreCase = true) == true -> "Аккаунт с такой почтой уже существует"
    error is ApiFailure && error.status >= 500 -> "Сервер временно недоступен. Повторите позже."
    error is ApiFailure -> error.message ?: "Не удалось выполнить действие"
    error is java.net.UnknownHostException || error is java.net.ConnectException -> "Нет связи с CudBox. Проверьте интернет."
    error is java.net.SocketTimeoutException -> "Сервер отвечает дольше обычного. Повторите попытку."
    error is IOException -> "Не удалось передать данные. Проверьте соединение и повторите."
    error is IllegalArgumentException -> error.message ?: "Проверьте введённые данные"
    else -> "Не удалось выполнить действие. Повторите попытку."
}
