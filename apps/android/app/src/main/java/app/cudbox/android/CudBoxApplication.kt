package app.cudbox.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import app.cudbox.android.data.CudBoxApi
import app.cudbox.android.data.SecureStore
import app.cudbox.android.data.PreferenceStore
import app.cudbox.android.data.SyncStore
import app.cudbox.android.data.ThumbnailConcurrencyInterceptor
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import okhttp3.HttpUrl.Companion.toHttpUrl

class CudBoxApplication : Application(), ImageLoaderFactory {
    val api by lazy { CudBoxApi(BuildConfig.API_BASE_URL.toHttpUrl()) }
    val store by lazy { SecureStore(this) }
    val preferences by lazy { PreferenceStore(this) }
    val sync by lazy { SyncStore(this) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(TRANSFER_CHANNEL, "Передача файлов", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Прогресс загрузки и скачивания файлов CudBox"
            },
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(SYNC_CHANNEL, "Синхронизация", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Фоновое сохранение фотографий и папок CudBox"
            },
        )
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(ThumbnailConcurrencyInterceptor()) }
        .diskCache(DiskCache.Builder().directory(cacheDir.resolve("image-cache")).maxSizeBytes(128L * 1024 * 1024).build())
        .respectCacheHeaders(false)
        .crossfade(false)
        .build()

    companion object {
        const val TRANSFER_CHANNEL = "cudbox.transfers"
        const val SYNC_CHANNEL = "cudbox.sync"
    }
}
