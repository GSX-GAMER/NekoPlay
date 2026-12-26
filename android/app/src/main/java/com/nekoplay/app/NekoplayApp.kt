package com.nekoplay.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nekoplay.app.discord.DiscordPlaybackObserver
import com.nekoplay.app.service.LyricsSurfaceCoordinator
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

/**
 * Nekoplay Android Application entry point (v3.0 Memory-Optimized).
 *
 * Configures a single memory-capped Coil [ImageLoader] (10% heap cap, 40 MB disk cache,
 * RGB_565 bitmaps cutting cover-art RAM by 50%, shared [OkHttpClient] connection pool).
 */
@HiltAndroidApp
class NekoplayApp : Application(), ImageLoaderFactory {

    @Inject
    lateinit var discordPlaybackObserver: DiscordPlaybackObserver

    @Inject
    lateinit var lyricsSurfaceCoordinator: LyricsSurfaceCoordinator

    @Inject
    lateinit var okHttpClient: OkHttpClient

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        discordPlaybackObserver.start()
        lyricsSurfaceCoordinator.start()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { okHttpClient }
            .allowRgb565(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.10)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(40L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                getString(R.string.playback_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.playback_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "nekoplay_playback"
    }
}
