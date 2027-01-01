package com.example.llegadadelbebe.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.regex.Pattern

/**
 * Servicio inteligente para búsqueda y obtención de imágenes de catálogo limpias (fondo blanco, estilo e-commerce)
 * desde internet para productos de bebé, sustituyendo la foto casera tomada con la cámara.
 */
object CatalogImageFetcher {

    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    private const val MAX_BASE64_LENGTH = 24_000

    /**
     * Resultado estructurado de búsqueda por código de barras en OpenBeautyFacts / OpenFoodFacts.
     */
    data class BarcodeCatalogLookup(
        val barcode: String,
        val name: String,
        val brand: String = "",
        val ingredients: String = "",
        val quantityLabel: String = "",
        val imageUrl: String = "",
        val source: String = "OpenBeautyFacts"
    )

    /**
     * Busca en la web una imagen de catálogo limpia para el producto y devuelve su miniatura en Base64.
     * Si falla o no encuentra resultados, retorna null para usar la foto de la cámara como respaldo.
     */
    suspend fun fetchCleanCatalogThumbnail(
        name: String,
        brand: String = "",
        model: String = "",
        category: String = "",
        searchHint: String = ""
    ): String? = withContext(Dispatchers.IO) {
        val query = buildCleanQuery(name, brand, model, searchHint)
        if (query.isBlank()) return@withContext null

        val imageUrls = searchCatalogImageUrls(query, maxResults = 4)
        for (imgUrl in imageUrls) {
            val thumb = downloadAndProcessThumbnail(imgUrl, maxDimension = 300)
            if (thumb != null) {
                return@withContext thumb
            }
        }

        // Respaldo secundario: Si no encontró con Bing, intentar con Open Beauty Facts
        if (brand.isNotBlank() || name.isNotBlank()) {
            val obfUrl = searchOpenBeautyFacts(brand.ifBlank { name })
            if (obfUrl != null && isValidImageUrl(obfUrl)) {
                val thumb = downloadAndProcessThumbnail(obfUrl, maxDimension = 300)
                if (thumb != null) return@withContext thumb
            }
        }

        null
    }

    /**
     * Consulta OpenBeautyFacts (y OpenFoodFacts como respaldo) por código de barras exacto (EAN-13 / UPC).
     * Retorna datos reales verificables incluso si Gemini no responde o tarda.
     */
    suspend fun fetchOpenBeautyFactsByBarcode(barcode: String): BarcodeCatalogLookup? = withContext(Dispatchers.IO) {
        val cleanBarcode = barcode.filter { it.isDigit() }
        if (cleanBarcode.length < 8) return@withContext null

        val sources = listOf(
            "OpenBeautyFacts" to "https://world.openbeautyfacts.org/api/v2/product/$cleanBarcode.json",
            "OpenFoodFacts" to "https://world.openfoodfacts.org/api/v2/product/$cleanBarcode.json"
        )

        for ((sourceName, endpoint) in sources) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 3500
                    readTimeout = 3500
                    setRequestProperty("User-Agent", "LlegadaDelBebe/1.7.1 (family-app)")
                }
                if (conn.responseCode == 200) {
                    val jsonStr = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { it.readText() }
                    val root = JSONObject(jsonStr)
                    if (root.optInt("status", 0) == 1) {
                        val prod = root.optJSONObject("product") ?: continue
                        val prodName = prod.optString("product_name_es")
                            .ifBlank { prod.optString("product_name") }
                            .ifBlank { prod.optString("generic_name_es") }
                            .trim()
                        val prodBrand = prod.optString("brands", "").trim()
                        val ingredients = prod.optString("ingredients_text_es")
                            .ifBlank { prod.optString("ingredients_text") }
                            .trim()
                        val quantity = prod.optString("quantity", "").trim()
                        val imgUrl = prod.optString("image_front_small_url")
                            .ifBlank { prod.optString("image_front_url") }
                            .ifBlank { prod.optString("image_url") }
                            .trim()
                        if (prodName.isNotBlank() || prodBrand.isNotBlank()) {
                            return@withContext BarcodeCatalogLookup(
                                barcode = cleanBarcode,
                                name = prodName.ifBlank { prodBrand },
                                brand = prodBrand,
                                ingredients = ingredients,
                                quantityLabel = quantity,
                                imageUrl = imgUrl,
                                source = sourceName
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // Continuar al siguiente origen
            } finally {
                conn?.disconnect()
            }
        }
        null
    }

    /**
     * Devuelve una lista de miniaturas en Base64 (hasta [limit]) para que el usuario pueda elegir
     * manualmente entre varias opciones de catálogo limpias.
     */
    suspend fun searchMultipleThumbnails(
        query: String,
        limit: Int = 4
    ): List<String> = withContext(Dispatchers.IO) {
        val results = mutableListOf<String>()
        val urls = searchCatalogImageUrls(query, maxResults = 12)
        for (url in urls) {
            val thumb = downloadAndProcessThumbnail(url, maxDimension = 300)
            if (thumb != null) {
                results.add(thumb)
                if (results.size >= limit) break
            }
        }
        results
    }

    /**
     * Construye una consulta de búsqueda refinada orientada a encontrar fotos oficiales de catálogo con fondo blanco.
     * Evita duplicar la marca cuando el nombre ya la contiene.
     */
    fun buildCleanQuery(name: String, brand: String, model: String, searchHint: String = ""): String {
        val cleanHint = searchHint.trim()
        if (cleanHint.isNotBlank()) return cleanHint

        val tokens = mutableListOf<String>()
        val cleanBrand = brand.trim()
        val cleanName = name.trim()
        val cleanModel = model.trim()

        if (cleanBrand.isNotBlank() && !cleanName.contains(cleanBrand, ignoreCase = true)) {
            tokens.add(cleanBrand)
        }
        if (cleanName.isNotBlank()) {
            tokens.add(cleanName)
        }
        if (cleanModel.isNotBlank() && !cleanName.contains(cleanModel, ignoreCase = true)) {
            tokens.add(cleanModel)
        }

        val raw = tokens.joinToString(" ").trim()
        return if (raw.isNotBlank()) "$raw producto empaque original" else ""
    }

    /**
     * Busca URLs directas de imágenes de catálogo en Bing Images.
     */
    fun searchCatalogImageUrls(query: String, maxResults: Int = 3): List<String> {
        val results = mutableListOf<String>()
        if (query.isBlank()) return results

        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl = "https://www.bing.com/images/search?q=$encoded&form=HDRSC2&first=1"
            val conn = (URL(searchUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                setRequestProperty("Accept-Language", "es-ES,es;q.9,en;q.8")
            }

            if (conn.responseCode in 200..299) {
                val html = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { it.readText() }
                conn.disconnect()

                val pattern = Pattern.compile("murl&quot;:&quot;(https?://[^&]+)&quot;")
                val matcher = pattern.matcher(html)
                while (matcher.find() && results.size < maxResults) {
                    val rawUrl = matcher.group(1) ?: continue
                    val cleanUrl = rawUrl.replace("&amp;", "&")
                    // Filtrar dominios problemáticos o extensiones no imagen
                    if (isValidImageUrl(cleanUrl) && !results.contains(cleanUrl)) {
                        results.add(cleanUrl)
                    }
                }
            } else {
                conn.disconnect()
            }
        } catch (_: Exception) {
            // Ignorar fallos de red en búsqueda
        }

        return results
    }

    /**
     * Busca en Open Beauty Facts como fuente alternativa de cosméticos y productos de cuidado para bebés.
     */
    fun searchOpenBeautyFacts(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://world.openbeautyfacts.org/cgi/search.pl?search_terms=$encoded&search_simple=1&action=process&json=1"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", "LlegadaDelBebe/1.7.1")
            }
            if (conn.responseCode == 200) {
                val jsonStr = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { it.readText() }
                conn.disconnect()
                val json = JSONObject(jsonStr)
                val products = json.optJSONArray("products")
                if (products != null && products.length() > 0) {
                    val first = products.getJSONObject(0)
                    val imgUrl = first.optString("image_front_small_url", first.optString("image_url", ""))
                    if (imgUrl.isNotBlank()) return imgUrl
                }
            } else {
                conn.disconnect()
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Descarga la imagen desde [imageUrl], la redimensiona y devuelve la cadena Base64 JPEG.
     */
    fun downloadAndProcessThumbnail(imageUrl: String, maxDimension: Int = 300): String? {
        return try {
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", USER_AGENT)
                instanceFollowRedirects = true
            }

            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }

            val input = conn.inputStream
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var totalRead = 0
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                bytes.write(buffer, 0, read)
                totalRead += read
                if (totalRead > 4 * 1024 * 1024) { // Límite de seguridad 4MB
                    break
                }
            }
            input.close()
            conn.disconnect()

            val rawBytes = bytes.toByteArray()
            if (rawBytes.isEmpty()) return null

            // Decodificar con BitmapFactory
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null

            // Escalar manteniendo proporción
            val width = bitmap.width
            val height = bitmap.height
            val scaledBitmap = if (width > maxDimension || height > maxDimension) {
                val ratio = width.toFloat() / height.toFloat()
                val (newW, newH) = if (ratio > 1f) {
                    maxDimension to (maxDimension / ratio).toInt().coerceAtLeast(1)
                } else {
                    (maxDimension * ratio).toInt().coerceAtLeast(1) to maxDimension
                }
                Bitmap.createScaledBitmap(bitmap, newW, newH, true)
            } else {
                bitmap
            }

            // Comprimir adaptativamente a JPEG asegurando Base64 < 24,000 caracteres (seguro para Google Sheets)
            var currentBitmap = scaledBitmap
            var quality = 75
            var base64Result: String
            while (true) {
                val outStream = ByteArrayOutputStream()
                currentBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outStream)
                base64Result = Base64.encodeToString(outStream.toByteArray(), Base64.NO_WRAP)
                if (base64Result.length <= MAX_BASE64_LENGTH || (quality <= 42 && currentBitmap.width <= 180 && currentBitmap.height <= 180)) {
                    break
                }
                if (quality > 45) {
                    quality -= 12
                } else {
                    val nextW = (currentBitmap.width * 0.78f).toInt().coerceAtLeast(120)
                    val nextH = (currentBitmap.height * 0.78f).toInt().coerceAtLeast(120)
                    val shrunk = Bitmap.createScaledBitmap(currentBitmap, nextW, nextH, true)
                    if (currentBitmap !== bitmap && currentBitmap !== scaledBitmap) {
                        currentBitmap.recycle()
                    }
                    currentBitmap = shrunk
                }
            }

            if (currentBitmap !== bitmap && currentBitmap !== scaledBitmap) {
                currentBitmap.recycle()
            }
            if (scaledBitmap !== bitmap) {
                scaledBitmap.recycle()
            }
            bitmap.recycle()

            base64Result
        } catch (_: Exception) {
            null
        }
    }

    internal fun isValidImageUrl(url: String): Boolean {
        val lower = url.lowercase()
        val blockedTokens = listOf("barcode", "codebar", "ean13", "ean-13", "upc-", "qrcode", "qr-code")
        val hasImageFormat = lower.contains(".jpg") || lower.contains(".jpeg") || lower.contains(".png") || lower.contains(".webp") || lower.contains("image")
        return (lower.startsWith("http://") || lower.startsWith("https://")) &&
            hasImageFormat &&
            blockedTokens.none { lower.contains(it) }
    }
}
