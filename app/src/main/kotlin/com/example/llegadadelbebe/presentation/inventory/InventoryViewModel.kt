package com.example.llegadadelbebe.presentation.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.llegadadelbebe.core.util.BarcodeHelper
import com.example.llegadadelbebe.data.remote.CatalogImageFetcher
import com.example.llegadadelbebe.data.remote.FarmatodoApiClient
import com.example.llegadadelbebe.data.remote.GeminiClient
import com.example.llegadadelbebe.data.remote.GeminiImagePart
import com.example.llegadadelbebe.data.repository.BabyInventoryRepository
import com.example.llegadadelbebe.data.repository.CloudSyncStatus
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Rol que cumple cada fotografía adjunta en el escaneo multi-foto de inventario.
 */
enum class ScanPhotoRole(val label: String, val shortLabel: String) {
    FULL_PRODUCT("Artículo completo (Portada)", "Portada"),
    INGREDIENTS("Ingredientes / Reverso", "Ingredientes"),
    LABEL("Etiqueta / Talla / Venc.", "Etiqueta"),
    BARCODE("Código de barras", "Código");

    fun next(): ScanPhotoRole {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

/**
 * Fotografía adjuntada por el usuario antes de enviarse en lote a Gemini multimodal.
 */
data class ScanPhotoAttachment(
    val id: String = UUID.randomUUID().toString(),
    val highResBase64: String,
    val thumbBase64: String,
    val detectedBarcode: String? = null,
    val role: ScanPhotoRole = ScanPhotoRole.FULL_PRODUCT,
    val isPreferredCover: Boolean = false
)

class InventoryViewModel(
    private val repository: BabyInventoryRepository,
    private val geminiClient: GeminiClient = GeminiClient(),
    private val farmatodoApiClient: FarmatodoApiClient = FarmatodoApiClient()
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow<ProductCategory?>(null)
    val selectedCategory: StateFlow<ProductCategory?> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeUser = MutableStateFlow("Papá (Edward)")
    val activeUser: StateFlow<String> = _activeUser.asStateFlow()

    private val _isAnalyzingPhoto = MutableStateFlow(false)
    val isAnalyzingPhoto: StateFlow<Boolean> = _isAnalyzingPhoto.asStateFlow()

    val filteredProducts: StateFlow<List<BabyProduct>> = combine(
        repository.products,
        _selectedCategory,
        _searchQuery
    ) { products, category, query ->
        products.filter { product ->
            val matchesCategory = category == null || product.category == category
            val matchesQuery = query.isBlank() ||
                    product.name.contains(query, ignoreCase = true) ||
                    product.brand.contains(query, ignoreCase = true) ||
                    product.model.contains(query, ignoreCase = true) ||
                    product.ingredients.contains(query, ignoreCase = true) ||
                    product.risksAndWarnings.contains(query, ignoreCase = true) ||
                    product.manufacturedIn.contains(query, ignoreCase = true)
            matchesCategory && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val syncStatus: StateFlow<CloudSyncStatus> = repository.syncStatus

    fun selectCategory(category: ProductCategory?) {
        _selectedCategory.value = category
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setActiveUser(user: String) {
        _activeUser.value = user
    }

    fun toggleActiveUser() {
        _activeUser.value = if (_activeUser.value.contains("Papá")) "Mamá (Britney)" else "Papá (Edward)"
    }

    fun addProduct(product: BabyProduct, googleSheetUrl: String?, onSyncComplete: ((Boolean) -> Unit)? = null) {
        repository.saveProduct(product.copy(registeredBy = _activeUser.value), googleSheetUrl, onSyncComplete)
    }

    fun updateProduct(product: BabyProduct, googleSheetUrl: String?, onSyncComplete: ((Boolean) -> Unit)? = null) {
        repository.saveProduct(product.copy(updatedAt = System.currentTimeMillis()), googleSheetUrl, onSyncComplete)
    }

    /**
     * Actualiza el conteo de paquetes de un producto existente y recalcula automáticamente
     * las unidades totales (paquetes * unidades por paquete) para sincronizarlo inmediatamente.
     */
    fun updateProductPackageCount(
        product: BabyProduct,
        newPackageCount: Int,
        googleSheetUrl: String?,
        onSyncComplete: ((Boolean) -> Unit)? = null
    ) {
        val safePacks = newPackageCount.coerceAtLeast(1)
        val unitsPerPack = product.effectiveUnitsPerPackage
        val newTotalUnits = safePacks * unitsPerPack
        val updated = product.copy(
            packageCount = safePacks,
            unitsPerPackage = unitsPerPack,
            quantityCurrent = newTotalUnits,
            quantityTarget = newTotalUnits,
            updatedAt = System.currentTimeMillis()
        )
        repository.saveProduct(updated, googleSheetUrl, onSyncComplete)
    }

    fun toggleProductStatus(product: BabyProduct, googleSheetUrl: String?, onSyncComplete: ((Boolean) -> Unit)? = null) {
        val nextStatus = when (product.status) {
            ProductStatus.PENDING -> ProductStatus.PURCHASED
            ProductStatus.PURCHASED -> ProductStatus.HOSPITAL_PACKED
            ProductStatus.HOSPITAL_PACKED -> ProductStatus.GIFTED
            ProductStatus.GIFTED -> ProductStatus.PENDING
        }
        repository.saveProduct(product.copy(status = nextStatus, updatedAt = System.currentTimeMillis()), googleSheetUrl, onSyncComplete)
    }

    fun deleteProduct(productId: String, googleSheetUrl: String? = null) {
        repository.deleteProduct(productId, googleSheetUrl)
    }

    /**
     * Busca si el producto escaneado ya existe en el inventario (por código de barras exacto
     * o coincidencia normalizada de marca + nombre + talla).
     */
    fun findDuplicate(candidate: BabyProduct): BabyProduct? {
        return findExistingDuplicate(candidate, repository.products.value)
    }

    /**
     * Suma paquetes nuevos a un producto ya existente evitando duplicar filas en Sheets.
     */
    fun mergeScannedPackages(
        existing: BabyProduct,
        addedPackages: Int,
        scannedProduct: BabyProduct,
        googleSheetUrl: String?,
        onSyncComplete: ((Boolean) -> Unit)? = null
    ) {
        val safeAdded = addedPackages.coerceAtLeast(1)
        val unitsPerPack = existing.effectiveUnitsPerPackage.coerceAtLeast(scannedProduct.effectiveUnitsPerPackage)
        val newPackageCount = existing.packageCount.coerceAtLeast(1) + safeAdded
        val newTotal = newPackageCount * unitsPerPack
        val merged = existing.copy(
            packageCount = newPackageCount,
            unitsPerPackage = unitsPerPack,
            quantityCurrent = newTotal,
            quantityTarget = maxOf(existing.quantityTarget, newTotal),
            barcode = existing.barcode.ifBlank { scannedProduct.barcode },
            ingredients = existing.ingredients.ifBlank { scannedProduct.ingredients },
            expirationDate = existing.expirationDate.ifBlank { scannedProduct.expirationDate },
            referencePriceUsd = existing.referencePriceUsd ?: scannedProduct.referencePriceUsd,
            referencePriceSource = existing.referencePriceSource.ifBlank { scannedProduct.referencePriceSource },
            updatedAt = System.currentTimeMillis()
        )
        repository.saveProduct(merged, googleSheetUrl, onSyncComplete)
    }

    fun analyzePhoto(
        base64Image: String,
        thumbnailBase64: String = "",
        detectedBarcode: String? = null,
        apiKey: String,
        onError: (String) -> Unit = {},
        onComplete: (BabyProduct?) -> Unit
    ) {
        val singleAttachment = ScanPhotoAttachment(
            highResBase64 = base64Image,
            thumbBase64 = thumbnailBase64,
            detectedBarcode = detectedBarcode,
            role = if (!detectedBarcode.isNullOrBlank()) ScanPhotoRole.BARCODE else ScanPhotoRole.FULL_PRODUCT
        )
        analyzeMultiplePhotos(
            attachments = listOf(singleAttachment),
            apiKey = apiKey,
            onError = onError,
            onComplete = { product, _ -> onComplete(product) }
        )
    }

    /**
     * Analiza de 1 a 5 fotografías en conjunto con Gemini multimodal y prioriza como portada:
     * 1) Foto oficial de Farmatodo Venezuela
     * 2) Foto oficial de OpenBeautyFacts / OpenFoodFacts
     * 3) Búsqueda de catálogo filtrada (sin imágenes de códigos de barras)
     * 4) Foto del artículo completo elegida por usuario o Gemini (nunca código de barras si hay otra).
     */
    fun analyzeMultiplePhotos(
        attachments: List<ScanPhotoAttachment>,
        apiKey: String,
        onError: (String) -> Unit = {},
        onComplete: (BabyProduct?, Boolean) -> Unit
    ) {
        if (attachments.isEmpty()) {
            onError("Agrega al menos una fotografía para analizar.")
            onComplete(null, false)
            return
        }

        viewModelScope.launch {
            _isAnalyzingPhoto.value = true
            val cleanBarcode = attachments
                .firstNotNullOfOrNull { it.detectedBarcode?.trim()?.takeIf { c -> c.isNotBlank() } }
                .orEmpty()

            val imageParts = attachments.map {
                GeminiImagePart(
                    base64 = it.highResBase64,
                    roleLabel = it.role.label
                )
            }
            val initialFallbackThumb = selectBestUserCover(attachments, -1)?.thumbBase64.orEmpty()

            // Ejecutar en paralelo Gemini multi-foto + búsqueda por código de barras (Farmatodo + OpenBeautyFacts)
            val geminiDeferred = async {
                geminiClient.extractProductFromImages(
                    images = imageParts,
                    fallbackThumbnailBase64 = initialFallbackThumb,
                    apiKey = apiKey,
                    detectedBarcode = cleanBarcode
                )
            }
            val farmatodoDeferred = async {
                if (cleanBarcode.length >= 8) {
                    runCatching { farmatodoApiClient.searchProducts(cleanBarcode, bcvRate = 1.0, limit = 1).firstOrNull() }.getOrNull()
                } else null
            }
            val obfDeferred = async {
                if (cleanBarcode.length >= 8) {
                    runCatching { CatalogImageFetcher.fetchOpenBeautyFactsByBarcode(cleanBarcode) }.getOrNull()
                } else null
            }

            val result = geminiDeferred.await()
            var farmatodoHit = farmatodoDeferred.await()
            val obfHit = obfDeferred.await()

            if (result.isSuccess) {
                val multiResult = result.getOrThrow()
                var extracted = multiResult.product.copy(registeredBy = _activeUser.value)
                val finalBarcode = cleanBarcode.ifBlank { extracted.barcode }
                val resolvedVariant = BarcodeHelper.resolveCountryVariant(finalBarcode, extracted.manufacturedIn)
                extracted = extracted.copy(
                    barcode = finalBarcode,
                    countryVariant = resolvedVariant,
                    ingredients = extracted.ingredients.ifBlank { obfHit?.ingredients.orEmpty() },
                    brand = extracted.brand.ifBlank { farmatodoHit?.brand.orEmpty().ifBlank { obfHit?.brand.orEmpty() } }
                )

                // Si no hubo hit por barcode en Farmatodo, intentar por nombre + marca para obtener portada oficial limpia
                if (farmatodoHit == null && (extracted.name.isNotBlank() || extracted.brand.isNotBlank())) {
                    farmatodoHit = runCatching {
                        farmatodoApiClient.lookupBenchmark(
                            barcode = finalBarcode,
                            productName = extracted.name,
                            brand = extracted.brand,
                            bcvRate = 1.0
                        )
                    }.getOrNull()
                }

                // Orden estricto de portada: Farmatodo -> OpenBeautyFacts -> Bing filtrado
                val catalogThumb = farmatodoHit?.mediaImageUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    CatalogImageFetcher.downloadAndProcessThumbnail(url, maxDimension = 300)
                } ?: obfHit?.imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    CatalogImageFetcher.downloadAndProcessThumbnail(url, maxDimension = 300)
                } ?: CatalogImageFetcher.fetchCleanCatalogThumbnail(
                    name = extracted.name,
                    brand = extracted.brand,
                    model = extracted.model,
                    category = extracted.category.displayName,
                    searchHint = multiResult.catalogSearchQuery
                )

                val bestUserCover = selectBestUserCover(attachments, multiResult.bestCoverPhotoIndex)?.thumbBase64.orEmpty()
                extracted = extracted.copy(
                    photoBase64 = catalogThumb ?: bestUserCover,
                    rawPhotoBase64 = bestUserCover
                )

                val needsBetterCover = catalogThumb == null &&
                    (multiResult.onlyBarcodeOrLabel || attachments.all { it.role == ScanPhotoRole.BARCODE })

                _isAnalyzingPhoto.value = false
                onComplete(extracted, needsBetterCover)
            } else {
                val errMsg = result.exceptionOrNull()?.message
                    ?: "No se pudo conectar con Gemini para analizar las fotos."
                // Fallback híbrido: si Gemini falló pero tenemos código de barras encontrado en Farmatodo/OpenBeautyFacts, prellenar ficha
                if (farmatodoHit != null || obfHit != null) {
                    val fallbackName = farmatodoHit?.name?.ifBlank { obfHit?.name.orEmpty() } ?: obfHit?.name.orEmpty()
                    val fallbackBrand = farmatodoHit?.brand?.ifBlank { obfHit?.brand.orEmpty() } ?: obfHit?.brand.orEmpty()
                    val fallbackImgUrl = farmatodoHit?.mediaImageUrl?.ifBlank { obfHit?.imageUrl.orEmpty() } ?: obfHit?.imageUrl.orEmpty()
                    val fallbackThumb = if (fallbackImgUrl.isNotBlank()) {
                        CatalogImageFetcher.downloadAndProcessThumbnail(fallbackImgUrl, maxDimension = 300)
                    } else null
                    val sourceLabel = listOfNotNull(
                        farmatodoHit?.let { "Farmatodo" },
                        obfHit?.source
                    ).joinToString(" + ")
                    val fallbackProduct = BabyProduct(
                        id = UUID.randomUUID().toString(),
                        name = fallbackName.ifBlank { "Producto escaneado" },
                        brand = fallbackBrand,
                        model = obfHit?.quantityLabel.orEmpty(),
                        category = ProductCategory.WIPES_HYGIENE,
                        stageSize = "",
                        packageCount = 1,
                        unitsPerPackage = 1,
                        quantityCurrent = 1,
                        quantityTarget = 1,
                        status = ProductStatus.PURCHASED,
                        ingredients = obfHit?.ingredients.orEmpty(),
                        photoBase64 = fallbackThumb ?: initialFallbackThumb,
                        rawPhotoBase64 = initialFallbackThumb,
                        barcode = cleanBarcode,
                        countryVariant = BarcodeHelper.resolveCountryVariant(cleanBarcode, ""),
                        registeredBy = _activeUser.value,
                        geminiOpinion = "Prellenado automáticamente desde $sourceLabel porque Gemini no estuvo disponible."
                    )
                    _isAnalyzingPhoto.value = false
                    onError("Gemini no respondió ($errMsg). Se prellenó con $sourceLabel.")
                    onComplete(fallbackProduct, fallbackThumb == null && attachments.all { it.role == ScanPhotoRole.BARCODE })
                } else {
                    _isAnalyzingPhoto.value = false
                    onError(errMsg)
                    onComplete(null, false)
                }
            }
        }
    }

    /**
     * Busca portadas oficiales combinando Farmatodo Venezuela primero y luego Bing Images filtrado.
     */
    fun searchCatalogThumbnailsWithFarmatodo(
        query: String,
        barcode: String = "",
        limit: Int = 5,
        onResult: (List<String>) -> Unit
    ) {
        viewModelScope.launch {
            val collected = mutableListOf<String>()
            val ftHit = runCatching {
                farmatodoApiClient.lookupBenchmark(
                    barcode = barcode,
                    productName = query,
                    brand = "",
                    bcvRate = 1.0
                )
            }.getOrNull()
            if (!ftHit?.mediaImageUrl.isNullOrBlank()) {
                CatalogImageFetcher.downloadAndProcessThumbnail(ftHit.mediaImageUrl, maxDimension = 300)?.let {
                    collected.add(it)
                }
            }
            val webThumbs = CatalogImageFetcher.searchMultipleThumbnails(query, limit = (limit - collected.size).coerceAtLeast(1))
            webThumbs.forEach { if (it !in collected) collected.add(it) }
            onResult(collected)
        }
    }

    /**
     * Toma una segunda foto (reverso / tabla de ingredientes) y la fusiona en el producto existente.
     */
    fun complementProductDetailsWithPhoto(
        base64Image: String,
        existingProduct: BabyProduct,
        detectedBarcode: String? = null,
        apiKey: String,
        onError: (String) -> Unit = {},
        onComplete: (BabyProduct) -> Unit
    ) {
        viewModelScope.launch {
            _isAnalyzingPhoto.value = true
            val result = geminiClient.extractAdditionalDetailsFromImage(
                base64Image = base64Image,
                existingProduct = existingProduct,
                apiKey = apiKey
            )
            _isAnalyzingPhoto.value = false
            if (result.isSuccess) {
                var updated = result.getOrNull() ?: existingProduct
                val finalBarcode = if (!detectedBarcode.isNullOrBlank()) detectedBarcode else updated.barcode
                val resolvedVariant = BarcodeHelper.resolveCountryVariant(finalBarcode, updated.manufacturedIn)
                updated = updated.copy(
                    barcode = finalBarcode,
                    countryVariant = resolvedVariant
                )
                onComplete(updated)
            } else {
                onError(result.exceptionOrNull()?.message ?: "No se pudo analizar la foto adicional con Gemini.")
                onComplete(existingProduct)
            }
        }
    }

    /**
     * Busca información de un producto directamente a partir de su código de barras escaneado.
     */
    fun lookupBarcodeWithGemini(
        barcode: String,
        apiKey: String,
        onError: (String) -> Unit = {},
        onResult: (BabyProduct?) -> Unit
    ) {
        viewModelScope.launch {
            _isAnalyzingPhoto.value = true
            val cleanBarcode = barcode.trim()
            val obfDeferred = async {
                runCatching { CatalogImageFetcher.fetchOpenBeautyFactsByBarcode(cleanBarcode) }.getOrNull()
            }
            val farmatodoDeferred = async {
                runCatching { farmatodoApiClient.searchProducts(cleanBarcode, bcvRate = 1.0, limit = 1).firstOrNull() }.getOrNull()
            }
            val result = geminiClient.lookupProductByBarcode(cleanBarcode, apiKey)
            val obfHit = obfDeferred.await()
            val farmatodoHit = farmatodoDeferred.await()

            if (result.isSuccess) {
                var product = result.getOrNull()?.copy(registeredBy = _activeUser.value)
                if (product != null) {
                    val catalogThumb = CatalogImageFetcher.fetchCleanCatalogThumbnail(
                        name = product.name,
                        brand = product.brand,
                        model = product.model,
                        category = product.category.displayName
                    ) ?: farmatodoHit?.mediaImageUrl?.takeIf { it.isNotBlank() }?.let {
                        CatalogImageFetcher.downloadAndProcessThumbnail(it, maxDimension = 300)
                    }
                    if (catalogThumb != null) {
                        product = product.copy(photoBase64 = catalogThumb)
                    }
                    product = product.copy(
                        ingredients = product.ingredients.ifBlank { obfHit?.ingredients.orEmpty() }
                    )
                }
                _isAnalyzingPhoto.value = false
                onResult(product)
            } else {
                val errMsg = result.exceptionOrNull()?.message ?: "Error buscando el código con Gemini."
                if (farmatodoHit != null || obfHit != null) {
                    val fallbackProduct = BabyProduct(
                        id = UUID.randomUUID().toString(),
                        name = farmatodoHit?.name?.ifBlank { obfHit?.name.orEmpty() } ?: obfHit?.name.orEmpty().ifBlank { "Producto escaneado" },
                        brand = farmatodoHit?.brand?.ifBlank { obfHit?.brand.orEmpty() } ?: obfHit?.brand.orEmpty(),
                        model = obfHit?.quantityLabel.orEmpty(),
                        category = ProductCategory.WIPES_HYGIENE,
                        barcode = cleanBarcode,
                        ingredients = obfHit?.ingredients.orEmpty(),
                        countryVariant = BarcodeHelper.resolveCountryVariant(cleanBarcode, ""),
                        registeredBy = _activeUser.value,
                        geminiOpinion = "Prellenado desde catálogo público porque Gemini no respondió."
                    )
                    _isAnalyzingPhoto.value = false
                    onError("Gemini no respondió ($errMsg). Se prellenó desde catálogo público.")
                    onResult(fallbackProduct)
                } else {
                    _isAnalyzingPhoto.value = false
                    onError(errMsg)
                    onResult(null)
                }
            }
        }
    }

    companion object {
        /**
         * Elige la mejor foto del usuario para portada evitando seleccionar un código de barras
         * siempre que exista una foto del artículo completo o de etiqueta frontal.
         */
        fun selectBestUserCover(
            attachments: List<ScanPhotoAttachment>,
            geminiBestIndex: Int = -1
        ): ScanPhotoAttachment? {
            if (attachments.isEmpty()) return null
            val hasNonBarcode = attachments.any { it.role != ScanPhotoRole.BARCODE }
            val preferred = attachments.firstOrNull {
                it.isPreferredCover && (!hasNonBarcode || it.role != ScanPhotoRole.BARCODE)
            }
            if (preferred != null) return preferred

            if (geminiBestIndex in attachments.indices && attachments[geminiBestIndex].role != ScanPhotoRole.BARCODE) {
                return attachments[geminiBestIndex]
            }

            return attachments.firstOrNull { it.role == ScanPhotoRole.FULL_PRODUCT }
                ?: attachments.firstOrNull { it.role != ScanPhotoRole.BARCODE }
                ?: attachments.firstOrNull()
        }

        /**
         * Detecta un duplicado existente comparando primero código de barras exacto
         * y luego coincidencia normalizada de marca + nombre + talla.
         */
        fun findExistingDuplicate(
            candidate: BabyProduct,
            existing: List<BabyProduct>
        ): BabyProduct? {
            val cleanBarcode = candidate.barcode.filter { it.isDigit() }
            if (cleanBarcode.length >= 8) {
                val byBarcode = existing.firstOrNull {
                    val otherCode = it.barcode.filter { ch -> ch.isDigit() }
                    otherCode == cleanBarcode && it.id != candidate.id
                }
                if (byBarcode != null) return byBarcode
            }

            fun normalize(text: String): String = text.lowercase()
                .replace(Regex("[áàä]"), "a")
                .replace(Regex("[éèë]"), "e")
                .replace(Regex("[íìï]"), "i")
                .replace(Regex("[óòö]"), "o")
                .replace(Regex("[úùü]"), "u")
                .replace("ñ", "n")
                .replace(Regex("[^a-z0-9 ]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            val candName = normalize(candidate.name)
            if (candName.length < 4) return null
            val candBrand = normalize(candidate.brand)
            val candSize = normalize(candidate.stageSize)

            return existing.firstOrNull { other ->
                if (other.id == candidate.id) return@firstOrNull false
                val otherName = normalize(other.name)
                val otherBrand = normalize(other.brand)
                val otherSize = normalize(other.stageSize)
                val sameName = otherName == candName
                val sameBrand = candBrand.isBlank() || otherBrand.isBlank() || otherBrand == candBrand
                val sameSize = candSize == otherSize
                sameName && sameBrand && sameSize
            }
        }
    }

    fun searchCatalogImage(
        name: String,
        brand: String,
        model: String,
        category: String = "",
        onResult: (String?) -> Unit
    ) {
        viewModelScope.launch {
            val thumb = CatalogImageFetcher.fetchCleanCatalogThumbnail(name, brand, model, category)
            onResult(thumb)
        }
    }

    fun searchMultipleCatalogImages(
        query: String,
        limit: Int = 4,
        onResult: (List<String>) -> Unit
    ) {
        viewModelScope.launch {
            val list = CatalogImageFetcher.searchMultipleThumbnails(query, limit)
            onResult(list)
        }
    }
}
