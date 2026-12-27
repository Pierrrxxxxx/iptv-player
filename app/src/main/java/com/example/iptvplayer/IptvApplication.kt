package com.example.iptvplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * Menyediakan satu ImageLoader bersama (cache memori + disk) untuk logo channel.
 * Cache disk dibatasi agar tetap ringan di TV box.
 */
class IptvApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        ServerSyncManager.get(this).ensureStarted()
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("channel_logos"))
                    .maxSizeBytes(48L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .build()
}
