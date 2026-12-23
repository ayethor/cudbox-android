package app.cudbox.android.data

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class CudBoxApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: CudBoxApi
    private val session = AuthSession("secret-test-token", "user-1", "workspace-1")

    @Before fun setup() {
        server = MockWebServer().apply { start() }
        api = CudBoxApi(server.url("/"), allowLocalHttpForTests = true)
    }
    @After fun teardown() { server.shutdown() }

    @Test fun `login posts credentials and decodes the existing API shape`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"token":"test-jwt","user":{"id":"u","email":"person@example.com"},"extra":true}"""))
        val response = api.login(" person@example.com ", "password123", false)
        val recorded = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/v1/auth/login", recorded.path)
        assertEquals("POST", recorded.method)
        assertNull(recorded.getHeader("Authorization"))
        val body = AppJson.parseToJsonElement(recorded.body.readUtf8()).toString()
        assertTrue(body.contains("person@example.com"))
        assertTrue(body.contains("password123"))
        assertEquals("test-jwt", response.token)
    }

    @Test fun `account decodes linked providers and password state`() = runBlocking {
        server.enqueue(MockResponse().setBody("""
            {"user":{"id":"u","email":"person@example.com","name":"Александр","hasPassword":true,
             "emailVerifiedAt":"2026-12-01T12:00:00Z","providers":["google","github"]},
             "workspace":{"id":"w","name":"Личное пространство","kind":"personal","role":"owner"},
             "plan":{"id":"free","name":"Free"},"disk":{"slug":"disk"}}
        """.trimIndent()))
        val account = api.account(session)
        assertEquals(listOf("google", "github"), account.user.providers)
        assertTrue(account.user.hasPassword)
        assertEquals("2026-12-01T12:00:00Z", account.user.emailVerifiedAt)
    }

    @Test fun `provider link returns the one-time browser address`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"url":"https://api.cudbox.example/v1/auth/google/link?ticket=abc"}"""))
        val url = api.linkIdentity(session, "google")
        assertEquals("https://api.cudbox.example/v1/auth/google/link?ticket=abc", url)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/v1/auth/google/link", request.path)
        assertEquals("POST", request.method)
        assertEquals("secret-test-token", request.getHeader("Authorization")?.removePrefix("Bearer "))
    }

    @Test fun `unlinking a provider uses the identity route`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"identities":[]}"""))
        api.unlinkIdentity(session, "github")
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/v1/me/identities/github", request.path)
        assertEquals("DELETE", request.method)
    }

    @Test fun `file paths preserve unicode percent spaces hash and query characters`() = runBlocking {
        server.enqueue(MockResponse().setBody("bytes"))
        api.download(session, "disk", "Документы/20% #? .txt").close()
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("secret-test-token", request.getHeader("Authorization")?.removePrefix("Bearer "))
        assertEquals("workspace-1", request.getHeader("x-cudbox-workspace"))
        assertEquals(listOf("v1", "projects", "disk", "files", "Документы", "20% #? .txt"), request.requestUrl!!.pathSegments)
        assertNull(request.requestUrl!!.query)
    }

    @Test fun `credentials cannot be sent to an unrelated origin`() {
        val failure = runCatching { api.request("https://example.org/v1/me".toHttpUrl(), session) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test fun `redirects never carry credentials to a provider or unexpected host`() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/stolen")))
            val error = runCatching { api.download(session, "disk", "notes.txt") }.exceptionOrNull()
            assertTrue(error is ApiFailure)
            assertEquals(302, (error as ApiFailure).status)
            assertEquals(0, other.requestCount)
        } finally { other.shutdown() }
    }

    @Test fun `expired authentication remains an explicit failure instead of an empty catalogue`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized","message":"session has been revoked"}"""))
        val error = runCatching { api.files(session, 0) }.exceptionOrNull() as ApiFailure
        assertEquals(401, error.status)
        assertEquals("unauthorized", error.code)
    }

    @Test fun `file pagination uses explicit offsets without losing server hasMore`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"files":[{"id":"f","path":"a.txt","sizeBytes":12,"projectSlug":"old","unknown":1}],"hasMore":true}"""))
        val page = api.files(session, 500)
        assertTrue(page.hasMore)
        assertEquals("old", page.files.single().projectSlug)
        val url = server.takeRequest(2, TimeUnit.SECONDS)!!.requestUrl!!
        assertEquals("500", url.queryParameter("limit"))
        assertEquals("500", url.queryParameter("offset"))
    }

    @Test fun `malformed server response reports protocol error`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>proxy failure</html>"))
        val error = runCatching { api.files(session, 0) }.exceptionOrNull() as ApiFailure
        assertEquals("invalid_response", error.code)
    }

    @Test fun `cleartext is rejected outside an explicitly allowed loopback test server`() {
        assertTrue(runCatching { CudBoxApi("http://example.org/".toHttpUrl(), allowLocalHttpForTests = true) }.isFailure)
        assertTrue(runCatching { CudBoxApi("http://localhost/".toHttpUrl()) }.isFailure)
    }

    @Test fun `traversal segments and control characters are refused before a request`() {
        listOf("../a", "a/../b", "a/./b", "/a", "a//b", "a\\b", "a\u0000b").forEach { path ->
            assertTrue(path, runCatching { api.fileUrl("disk", path) }.isFailure)
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun `session string representation redacts token`() {
        assertFalse(session.toString().contains(session.token))
    }

    @Test fun `move preserves unicode paths and workspace scope`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"moved":1,"skipped":[]}"""))
        assertEquals(1, api.relocate(session, listOf("Отчёты/20% #.pdf"), "Архив/", false).moved)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/v1/folders/move-files", request.path)
        assertEquals("workspace-1", request.getHeader("x-cudbox-workspace"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("Отчёты/20% #.pdf"))
        assertTrue(body.contains("Архив/"))
    }

    @Test fun `space creation and storage allocation use existing production routes`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"workspace":{"id":"team","name":"Работа","role":"owner","kind":"team"}}"""))
        assertEquals("team", api.createSpace(session, " Работа ", "Документы").id)
        val create = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/v1/workspaces", create.path)
        assertTrue(create.body.readUtf8().contains("Работа"))
        server.enqueue(MockResponse().setBody("{}"))
        api.allocateStorage(session, "team", 8_589_934_592)
        val allocate = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("PUT", allocate.method)
        assertEquals("/v1/workspaces/team/storage", allocate.path)
        assertTrue(allocate.body.readUtf8().contains("8589934592"))
    }

    @Test fun `administrator cannot transfer ownership without explicit permission`() {
        val admin = Workspace("w", "Team", role = "admin")
        assertTrue(admin.can("member.manage"))
        assertFalse(admin.can("space.transfer"))
        assertFalse(admin.can("space.close"))
        assertFalse(admin.copy(permissions = emptyList()).can("file.read"))
    }
}
