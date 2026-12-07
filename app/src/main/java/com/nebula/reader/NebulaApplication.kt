package com.nebula.reader

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

class NebulaApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.getApps(this).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setApiKey(NebulaConfig.FIREBASE_API_KEY)
                .setApplicationId(NebulaConfig.FIREBASE_APP_ID)
                .setProjectId(NebulaConfig.FIREBASE_PROJECT_ID)
                .setStorageBucket(NebulaConfig.FIREBASE_STORAGE_BUCKET)
                .setGcmSenderId(NebulaConfig.FIREBASE_MESSAGING_SENDER_ID)
                .build()
            FirebaseApp.initializeApp(this, options)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .respectCacheHeaders(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("nebula_image_cache"))
                    .maxSizeBytes(30L * 1024L * 1024L)
                    .build()
            }
            .crossfade(150)
            .build()
    }
}
