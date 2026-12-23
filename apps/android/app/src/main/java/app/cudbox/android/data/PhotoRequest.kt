package app.cudbox.android.data

import android.content.Context
import coil.intercept.Interceptor
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.ImageResult
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Cache source bytes once; keep decoded row, grid and full-screen sizes apart. */
internal fun photoSourceKey(file: CloudFile, session: AuthSession): String =
    "${session.generation}:${session.workspaceId}:${file.projectSlug}:${file.id}:${file.version}"

internal fun photoMemoryKey(file: CloudFile, session: AuthSession, size: Int): String =
    "${photoSourceKey(file, session)}:$size"

internal const val THUMBNAIL_REQUEST = "cudbox.thumbnail"

/** `size` samples the decoded bitmap; the API still returns original file bytes. */
internal fun photoRequest(context: Context, api: CudBoxApi, file: CloudFile, session: AuthSession,
                         size: Int, thumbnail: Boolean, scrolling: Boolean): ImageRequest =
    ImageRequest.Builder(context).data(api.fileUrl(file.projectSlug, file.path).toString())
        .addHeader("Authorization", "Bearer ${session.token}")
        .addHeader("x-cudbox-workspace", session.workspaceId)
        .memoryCacheKey(photoMemoryKey(file, session, size))
        .diskCacheKey(photoSourceKey(file, session))
        .diskCachePolicy(CachePolicy.ENABLED)
        // During a gesture keep showing memory/disk hits. Cache misses retry
        // when scrolling stops, without downloading originals during a fling.
        .networkCachePolicy(if (thumbnail && scrolling) CachePolicy.DISABLED else CachePolicy.ENABLED)
        .setParameter(THUMBNAIL_REQUEST, thumbnail, memoryCacheKey = null)
        .crossfade(false).size(size).build()

/** Bound downloads AND decodes, including suspended requests, rather than threads. */
internal class ThumbnailConcurrencyInterceptor : Interceptor {
    private val permits = Semaphore(3)
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
        if (chain.request.parameters.value<Boolean>(THUMBNAIL_REQUEST) == true) {
            permits.withPermit { chain.proceed(chain.request) }
        } else chain.proceed(chain.request)
}
