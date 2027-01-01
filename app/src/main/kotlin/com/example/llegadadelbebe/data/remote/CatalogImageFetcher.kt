package com.example.llegadadelbebe.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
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

    data class CatalogImageCandidate(
        val source: String,
        val title: String = "",
        val imageUrl: String,
        val thumbBase64: String
    )

    private val farmatodoClient = FarmatodoApiClient()

    /**
     * Busca candidatos de portada limpia EN PARALELO en múltiples tiendas y catálogos:
     * Farmatodo Venezuela -> Locatel Venezuela -> Farmatodo Colombia -> OpenBeautyFacts -> Bing Async.
     */
    suspend fun searchCatalogCandidates(
        name: String,
        brand: String = "",
        model: String = "",
        barcode: String = "",
        searchHint: String = "",
        maxTotal: Int = 8
    ): List<CatalogImageCandidate> = coroutineScope {
        val textQuery = listOf(brand.trim(), name.trim())
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .joinToString(" ")
            .trim()
        val webQuery = buildCleanQuery(name, brand, model, searchHint)
        val cleanBarcode = barcode.filter { it.isDigit() }

        val ftVeDeferred = async(Dispatchers.IO) {
            val collected = mutableListOf<Triple<String, String, String>>()
            if (cleanBarcode.length >= 8) {
                runCatching { farmatodoClient.searchProductsInIndex(FarmatodoApiClient.INDEX_VENEZUELA, cleanBarcode, 1.0, 2) }
                    .getOrDefault(emptyList())
                    .forEach { if (it.mediaImageUrl.isNotBlank()) collected.add(Triple("Farmatodo", it.name, it.mediaImageUrl)) }
            }
            if (textQuery.isNotBlank()) {
                runCatching { farmatodoClient.searchProductsInIndex(FarmatodoApiClient.INDEX_VENEZUELA, textQuery, 1.0, 3) }
                    .getOrDefault(emptyList())
                    .forEach { if (it.mediaImageUrl.isNotBlank()) collected.add(Triple("Farmatodo", it.name, it.mediaImageUrl)) }
            }
            collected
        }

        val locatelDeferred = async(Dispatchers.IO) {
            if (textQuery.isNotBlank()) {
                searchLocatelProducts(textQuery, limit = 3).map { Triple("Locatel", it.first, it.second) }
            } else emptyList()
        }

        val ftCoDeferred = async(Dispatchers.IO) {
            if (textQuery.isNotBlank()) {
                runCatching { farmatodoClient.searchProductsInIndex(FarmatodoApiClient.INDEX_COLOMBIA, textQuery, 1.0, 2) }
                    .getOrDefault(emptyList())
                    .filter { it.mediaImageUrl.isNotBlank() }
                    .map { Triple("Farmatodo CO", it.name, it.mediaImageUrl) }
            } else emptyList()
        }

        val obfDeferred = async(Dispatchers.IO) {
            val list = mutableListOf<Triple<String, String, String>>()
            if (cleanBarcode.length >= 8) {
                fetchOpenBeautyFactsByBarcode(cleanBarcode)?.let {
                    if (it.imageUrl.isNotBlank()) list.add(Triple(it.source, it.name, it.imageUrl))
                }
            }
            list
        }

        val bingDeferred = async(Dispatchers.IO) {
            if (webQuery.isNotBlank()) {
                searchCatalogImageUrls(webQuery, maxResults = 4).map { Triple("Web", name.ifBlank { brand }, it) }
            } else emptyList()
        }

        val rawCandidates = (ftVeDeferred.await() + locatelDeferred.await() + ftCoDeferred.await() + obfDeferred.await() + bingDeferred.await())
            .filter { it.third.startsWith("http") && isValidImageUrl(it.third) }
            .distinctBy { it.third }
            .take(maxTotal + 2)

        rawCandidates.map { (source, title, url) ->
            async(Dispatchers.IO) {
                val thumb = downloadAndProcessThumbnail(url, maxDimension = 320)
                if (thumb != null) CatalogImageCandidate(source = source, title = title, imageUrl = url, thumbBase64 = thumb)
                else null
            }
        }.awaitAll().filterNotNull().take(maxTotal)
    }

    /**
     * Consulta Locatel Venezuela (API pública VTEX) devolviendo pares (nombre, urlImagenHD).
     */
    suspend fun searchLocatelProducts(query: String, limit: Int = 3): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        var conn: HttpURLConnection? = null
        try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val toIndex = (limit - 1).coerceAtLeast(0)
            val url = "https://www.locatel.com.ve/api/catalog_system/pub/products/search?ft=$encoded&_from=0&_to=$toIndex"
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                val jsonStr = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { it.readText() }
                val arr = JSONArray(jsonStr)
                val out = mutableListOf<Pair<String, String>>()
                for (i in 0 until arr.length()) {
                    val prod = arr.optJSONObject(i) ?: continue
                    val pName = prod.optString("productName", "").trim()
                    val imgUrl = prod.optJSONArray("items")
                        ?.optJSONObject(0)
                        ?.optJSONArray("images")
                        ?.optJSONObject(0)
                        ?.optString("imageUrl", "")
                        ?.trim()
                        .orEmpty()
                    if (imgUrl.startsWith("http")) {
                        out.add(pName to imgUrl)
                    }
                }
                out
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Descarga una imagen de catálogo en alta resolución (hasta 1080px JPEG 85%) para guardarla en Google Drive.
     */
    suspend fun downloadHighResBase64(imageUrl: String, maxDimension: Int = 1080): String? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                setRequestProperty("User-Agent", USER_AGENT)
                instanceFollowRedirects = true
            }
            if (conn.responseCode !in 200..299) return@withContext null

            val bytes = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            var read: Int
            conn.inputStream.use { input ->
                while (input.read(buf).also { read = it } != -1) {
                    bytes.write(buf, 0, read)
                    total += read
                    if (total > 5 * 1024 * 1024) break
                }
            }
            val rawBytes = bytes.toByteArray()
            if (rawBytes.isEmpty()) return@withContext null

            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@withContext null
            val scaled = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
                val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
                val (nw, nh) = if (ratio > 1f) {
                    maxDimension to (maxDimension / ratio).toInt().coerceAtLeast(1)
                } else {
                    (maxDimension * ratio).toInt().coerceAtLeast(1) to maxDimension
                }
                Bitmap.createScaledBitmap(bitmap, nw, nh, true)
            } else bitmap

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            val result = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            result
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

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
     * Busca URLs directas de imágenes de catálogo en Bing Async Images (endpoint verificado en vivo).
     */
    fun searchCatalogImageUrls(query: String, maxResults: Int = 4): List<String> {
        val results = mutableListOf<String>()
        if (query.isBlank()) return results

        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl = "https://www.bing.com/images/async?q=$encoded&first=1&count=12&mmasync=1"
            val conn = (URL(searchUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4500
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            }

            if (conn.responseCode in 200..299) {
                val html = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { it.readText() }
                conn.disconnect()

                val murlPattern = Pattern.compile("murl&quot;:&quot;(https?://[^&]+)&quot;")
                val matcher = murlPattern.matcher(html)
                while (matcher.find() && results.size < maxResults) {
                    val rawUrl = matcher.group(1) ?: continue
                    val cleanUrl = rawUrl.replace("&amp;", "&")
                    if (isValidImageUrl(cleanUrl) && !results.contains(cleanUrl)) {
                        results.add(cleanUrl)
                    }
                }

                // Respaldo con miniaturas TSE de Bing si murl no devolvió resultados suficientes
                if (results.size < maxResults) {
                    val tsePattern = Pattern.compile("https://tse\\d\\.mm\\.bing\\.net/th/id/OIP\\.[^\"&\\s<>]+")
                    val tseMatcher = tsePattern.matcher(html)
                    while (tseMatcher.find() && results.size < maxResults) {
                        val tseUrl = tseMatcher.group(0)?.replace("&amp;", "&") ?: continue
                        if (!results.contains(tseUrl)) results.add(tseUrl)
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
        val hasImageFormat = lower.contains(".jpg") ||
            lower.contains(".jpeg") ||
            lower.contains(".png") ||
            lower.contains(".webp") ||
            lower.contains("image") ||
            lower.contains("googleusercontent.com") ||
            lower.contains("vteximg.com.br") ||
            lower.contains("mm.bing.net/th") ||
            lower.contains("openbeautyfacts.org") ||
            lower.contains("openfoodfacts.org")
        return (lower.startsWith("http://") || lower.startsWith("https://")) &&
            hasImageFormat &&
            blockedTokens.none { lower.contains(it) }
    }
}
