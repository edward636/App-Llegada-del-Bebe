package com.example.llegadadelbebe.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Caché de imágenes de producto en 2 niveles (RAM LruCache + archivos JPEG en disco)
 * para cargar fotos HD desde Google Drive / catálogos online instantáneamente y con soporte offline.
 */
object ProductPhotoCache {

    private const val CACHE_DIR_NAME = "product_photos"
    private const val MAX_MEMORY_BYTES = 16 * 1024 * 1024 // 16 MB

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun cacheKey(imageUrl: String, fallbackBase64: String): String {
        return when {
            imageUrl.isNotBlank() -> "url:$imageUrl"
            fallbackBase64.isNotBlank() -> "b64:${fallbackBase64.hashCode()}_${fallbackBase64.length}"
            else -> ""
        }
    }

    private fun diskFileForUrl(context: Context, imageUrl: String): File {
        val dir = File(context.filesDir, CACHE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(imageUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(dir, "$digest.jpg")
    }

    fun getFromMemory(imageUrl: String, fallbackBase64: String = ""): Bitmap? {
        val key = cacheKey(imageUrl, fallbackBase64)
        if (key.isBlank()) return null
        return memoryCache.get(key)?.takeUnless { it.isRecycled }
    }

    /**
     * Guarda en disco y RAM una imagen recién subida a Drive para que se vea al instante sin re-descargar.
     */
    fun preCacheBase64(context: Context, imageUrl: String, base64Data: String) {
        if (imageUrl.isBlank() || base64Data.isBlank()) return
        runCatching {
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            preCacheBytes(context, imageUrl, bytes)
        }
    }

    fun preCacheBytes(context: Context, imageUrl: String, jpegBytes: ByteArray) {
        if (imageUrl.isBlank() || jpegBytes.isEmpty()) return
        runCatching {
            val file = diskFileForUrl(context, imageUrl)
            file.writeBytes(jpegBytes)
            val bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            if (bmp != null) {
                memoryCache.put("url:$imageUrl", bmp)
            }
        }
    }

    /**
     * Resuelve el Bitmap desde RAM -> disco -> red (Google Drive / Farmatodo / Locatel) -> Base64 de respaldo.
     */
    suspend fun loadBitmap(
        context: Context,
        imageUrl: String,
        fallbackBase64: String = ""
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cleanUrl = imageUrl.trim()
        val key = cacheKey(cleanUrl, fallbackBase64)
        if (key.isBlank()) return@withContext null

        // 1. Caché RAM
        memoryCache.get(key)?.takeUnless { it.isRecycled }?.let { return@withContext it }

        // 2. Caché disco + descarga HTTP si hay URL
        if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            val diskFile = runCatching { diskFileForUrl(context, cleanUrl) }.getOrNull()
            if (diskFile != null && diskFile.exists() && diskFile.length() > 0L) {
                val diskBmp = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
                if (diskBmp != null) {
                    memoryCache.put(key, diskBmp)
                    return@withContext diskBmp
                }
            }

            val downloadedBytes = downloadImageBytesFollowingRedirects(cleanUrl)
            if (downloadedBytes != null && downloadedBytes.isNotEmpty()) {
                val bmp = runCatching {
                    BitmapFactory.decodeByteArray(downloadedBytes, 0, downloadedBytes.size)
                }.getOrNull()
                if (bmp != null) {
                    runCatching { diskFile?.writeBytes(downloadedBytes) }
                    memoryCache.put(key, bmp)
                    return@withContext bmp
                }
            }
        }

        // 3. Fallback Base64 local (retrocompatibilidad con productos sin URL aún)
        if (fallbackBase64.isNotBlank()) {
            val b64Bmp = runCatching {
                val bytes = Base64.decode(fallbackBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
            if (b64Bmp != null) {
                memoryCache.put(key, b64Bmp)
                return@withContext b64Bmp
            }
        }

        null
    }

    private fun downloadImageBytesFollowingRedirects(startUrl: String): ByteArray? {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects < 5) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL(currentUrl)
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 10000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android) LlegadaDeEthan/1.9.0")
                }
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location")
                    if (!loc.isNullOrBlank()) {
                        currentUrl = URL(url, loc).toString()
                        redirects++
                        continue
                    }
                    return null
                }
                if (code !in 200..299) return null

                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                var read: Int
                conn.inputStream.use { input ->
                    while (input.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                        total += read
                        if (total > 6 * 1024 * 1024) break // Tope 6 MB por seguridad
                    }
                }
                return out.toByteArray()
            } catch (_: Exception) {
                return null
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }
}

/**
 * Helper Compose que carga la imagen del producto desde Google Drive / caché disco / fallback Base64.
 */
@Composable
fun rememberProductBitmap(
    imageUrl: String,
    fallbackBase64: String = ""
): Bitmap? {
    val context = LocalContext.current
    val initial = ProductPhotoCache.getFromMemory(imageUrl, fallbackBase64)
    val state by produceState(initialValue = initial, imageUrl, fallbackBase64) {
        value = ProductPhotoCache.loadBitmap(context, imageUrl, fallbackBase64)
    }
    return state
}
