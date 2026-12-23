package app.cudbox.android.data

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.request.CachePolicy
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalCoilApi::class)
class PhotoRequestTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val session = AuthSession("private-token", "u", "space", "generation")
    private val file = CloudFile("f", "Фото/Горы.jpg", 2_000_000, "image/jpeg")
    private val api = CudBoxApi("https://api.example.test/".toHttpUrl())

    // Coil enters Main before dispatching its interceptors. runTest drives this
    // scheduler so requests can resume without blocking Robolectric's main loop.
    @Before fun useCoroutineMain() { Dispatchers.setMain(StandardTestDispatcher()) }
    @After fun restoreCoroutineMain() { Dispatchers.resetMain() }

    @Test fun `fling reads cached images without network and retries when settled`() {
        val resting = photoRequest(context, api, file, session, 128, thumbnail = true, scrolling = false)
        val moving = photoRequest(context, api, file, session, 128, thumbnail = true, scrolling = true)
        assertEquals(CachePolicy.ENABLED, resting.networkCachePolicy)
        assertEquals(CachePolicy.DISABLED, moving.networkCachePolicy)
        assertEquals(CachePolicy.ENABLED, moving.diskCachePolicy)
        assertEquals(CachePolicy.ENABLED, moving.memoryCachePolicy)
        assertEquals(resting.memoryCacheKey, moving.memoryCacheKey)
        assertEquals(resting.diskCacheKey, moving.diskCacheKey)
        assertEquals("Bearer private-token", moving.headers["Authorization"])
        assertEquals("space", moving.headers["x-cudbox-workspace"])
        assertEquals(CachePolicy.ENABLED,
            photoRequest(context, api, file, session, 1600, thumbnail = false, scrolling = true).networkCachePolicy)
    }

    @Test fun `rows grid and preview share source bytes but isolate session workspace project and version`() {
        val row = photoRequest(context, api, file, session, 128, true, false)
        val grid = photoRequest(context, api, file, session, 420, true, false)
        val full = photoRequest(context, api, file, session, 1600, false, false)
        assertEquals(row.diskCacheKey, grid.diskCacheKey)
        assertEquals(row.diskCacheKey, full.diskCacheKey)
        assertNotEquals(row.memoryCacheKey, grid.memoryCacheKey)
        assertNotEquals(grid.memoryCacheKey, full.memoryCacheKey)
        listOf(session.copy(generation = "other"), session.copy(workspaceId = "other")).forEach {
            assertNotEquals(row.diskCacheKey, photoSourceKey(file, it))
        }
        assertNotEquals(row.diskCacheKey, photoSourceKey(file.copy(projectSlug = "legacy"), session))
        assertNotEquals(row.diskCacheKey, photoSourceKey(file.copy(version = 2), session))
    }

    @Test fun `scrolling cache misses never reach HTTP and cached source serves another thumbnail size`() = runTest(timeout = 30.seconds) {
        val directory = context.cacheDir.resolve("photo-requests")
        val diskCache = DiskCache.Builder().directory(directory).maxSizeBytes(1024 * 1024).build()
        val loader = ImageLoader.Builder(context).diskCache(diskCache).respectCacheHeaders(false)
            .components { add(ThumbnailConcurrencyInterceptor()) }.build()
        try {
            MockWebServer().use { server ->
                server.start()
                val bytes = ByteArrayOutputStream().use { output ->
                    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.BLUE)
                        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                        output.toByteArray()
                    } finally { bitmap.recycle() }
                }
                repeat(2) { server.enqueue(MockResponse().setHeader("Content-Type", "image/png").setBody(Buffer().write(bytes))) }
                val localApi = CudBoxApi(server.url("/"), allowLocalHttpForTests = true)
                assertTrue(loader.execute(photoRequest(context, localApi, file, session, 128, true, true)) is ErrorResult)
                assertEquals(0, server.requestCount)

                val settled = loader.execute(photoRequest(context, localApi, file, session, 128, true, false))
                assertTrue(settled is SuccessResult)
                assertEquals(DataSource.NETWORK, (settled as SuccessResult).dataSource)
                val request = server.takeRequest(2, TimeUnit.SECONDS)!!
                assertEquals("Bearer private-token", request.getHeader("Authorization"))
                assertEquals("space", request.getHeader("x-cudbox-workspace"))

                loader.memoryCache?.clear()
                val cachedGrid = loader.execute(photoRequest(context, localApi, file, session, 420, true, true))
                assertTrue(cachedGrid is SuccessResult)
                assertEquals(DataSource.DISK, (cachedGrid as SuccessResult).dataSource)
                assertTrue(loader.execute(photoRequest(context, localApi, file.copy(version = 2), session, 128, true, true)) is ErrorResult)
                assertEquals(1, server.requestCount)
            }
        } finally {
            loader.shutdown()
            diskCache.clear()
        }
    }

    @Test fun `thumbnail concurrency is bounded across suspension cancellation and full size previews`() = runTest {
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val entered = AtomicInteger()
        val saturated = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val loader = ImageLoader.Builder(context).interceptorDispatcher(StandardTestDispatcher(testScheduler))
            .components {
                add(ThumbnailConcurrencyInterceptor())
                add(Interceptor { chain ->
                    val thumbnail = chain.request.parameters.value<Boolean>(THUMBNAIL_REQUEST) == true
                    if (thumbnail) {
                        val count = active.incrementAndGet()
                        peak.updateAndGet { maxOf(it, count) }
                        if (entered.incrementAndGet() == 3) saturated.complete(Unit)
                        try { release.await() } finally { active.decrementAndGet() }
                    }
                    SuccessResult(ColorDrawable(Color.BLUE), chain.request, DataSource.MEMORY)
                })
            }.build()
        try {
            withTimeout(10_000) {
                val requests = (0..7).map { index -> async {
                    loader.execute(ImageRequest.Builder(context).data(index).size(128)
                        .setParameter(THUMBNAIL_REQUEST, true, memoryCacheKey = null).build())
                } }
                saturated.await()
                assertEquals(3, active.get())
                // A full-screen open must not queue behind background thumbnails.
                val full = async { loader.execute(ImageRequest.Builder(context).data("preview").size(1600).build()) }
                assertTrue(withTimeout(2_000) { full.await() } is SuccessResult)
                requests.last().cancelAndJoin()
                requests.first().cancelAndJoin()
                release.complete(Unit)
                requests.filterNot { it.isCancelled }.awaitAll()
                assertEquals(3, peak.get())
                assertEquals(0, active.get())
            }
        } finally { loader.shutdown() }
    }
}
