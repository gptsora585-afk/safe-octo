package com.example.data

import android.content.Context
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import java.io.File

/**
 * Singleton Coil ImageLoader tuned for 60/120fps scrolling of private vault photos & videos:
 * - VideoFrameDecoder registered for on-demand video frame thumbnails
 * - Memory cache strictly capped at 25% of available heap
 * - App-private disk cache enabled under cacheDir for fast warm grid renders
 * - Lazily initialized only when the Vault is unlocked to keep Calculator cold start instant
 */
object VaultImageLoader {

    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        return instance ?: synchronized(this) {
            instance ?: buildLoader(context.applicationContext).also { instance = it }
        }
    }

    private fun buildLoader(appContext: Context): ImageLoader {
        return ImageLoader.Builder(appContext)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appContext.cacheDir, "vault_thumb_cache"))
                    .maxSizePercent(0.02)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(120)
            .build()
    }
}
