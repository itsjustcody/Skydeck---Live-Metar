package com.example.data.network

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.MapLayerMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Collections
import java.util.concurrent.TimeUnit

object MapTileCache {
    private val cache = LruCache<String, ImageBitmap>(180)
    private val failedKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val inFlightKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    fun tileKey(mode: MapLayerMode, z: Int, x: Int, y: Int): String = "${mode.id}/$z/$x/$y"

    fun getCached(mode: MapLayerMode, z: Int, x: Int, y: Int): ImageBitmap? {
        return cache.get(tileKey(mode, z, x, y))
    }

    fun isFailed(mode: MapLayerMode, z: Int, x: Int, y: Int): Boolean {
        return failedKeys.contains(tileKey(mode, z, x, y))
    }

    fun clearFailures() {
        failedKeys.clear()
    }

    suspend fun fetchTile(mode: MapLayerMode, z: Int, x: Int, y: Int): ImageBitmap? {
        if (mode == MapLayerMode.DIAGRAM) return null
        val key = tileKey(mode, z, x, y)
        cache.get(key)?.let { return it }
        if (failedKeys.contains(key)) return null
        if (!inFlightKeys.add(key)) return null

        return try {
            withContext(Dispatchers.IO) {
                val url = when (mode) {
                    MapLayerMode.SATELLITE ->
                        "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
                    MapLayerMode.DARK -> {
                        val sub = listOf("a", "b", "c", "d")[(x + y) and 3]
                        "https://$sub.basemaps.cartocdn.com/dark_all/$z/$x/$y.png"
                    }
                    MapLayerMode.DIAGRAM -> return@withContext null
                }

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "SkyDeckAndroid/2.0 (Aviation Weather App)")
                    .header("Accept", "image/png,image/jpeg,image/*")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        failedKeys.add(key)
                        return@withContext null
                    }
                    val bytes = response.body?.bytes()
                    if (bytes == null || bytes.isEmpty()) {
                        failedKeys.add(key)
                        return@withContext null
                    }
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bitmap != null) {
                        val imageBitmap = bitmap.asImageBitmap()
                        cache.put(key, imageBitmap)
                        imageBitmap
                    } else {
                        failedKeys.add(key)
                        null
                    }
                }
            }
        } catch (_: Exception) {
            failedKeys.add(key)
            null
        } finally {
            inFlightKeys.remove(key)
        }
    }
}
