package com.example.llegadadelbebe.presentation.inventory

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.llegadadelbebe.core.util.BarcodeHelper
import com.example.llegadadelbebe.core.util.CatalogStudioEnhancer
import com.example.llegadadelbebe.core.util.ProductPhotoCache
import com.example.llegadadelbebe.core.util.StudioEnhancedPhoto
import com.example.llegadadelbebe.data.remote.CatalogImageFetcher
import com.example.llegadadelbebe.data.remote.CatalogImageFetcher.CatalogImageCandidate
import com.example.llegadadelbebe.data.remote.FarmatodoApiClient
import com.example.llegadadelbebe.data.remote.GeminiClient
import com.example.llegadadelbebe.data.remote.GeminiImagePart
import com.example.llegadadelbebe.data.remote.DrivePhotoUploadResult
import com.example.llegadadelbebe.data.remote.GoogleSheetsService
import com.example.llegadadelbebe.data.repository.BabyInventoryRepository
import com.example.llegadadelbebe.data.repository.CloudSyncStatus
import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductStatus
import com.example.llegadadelbebe.domain.usecase.ProductStageResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

/**
 * Resultado completo del escaneo multi-foto: ficha extraída + carrusel multi-tienda + lote original para Drive.
 */
data class MultiPhotoScanOutcome(
    val product: BabyProduct,
    val catalogCandidates: List<CatalogImageCandidate>,
    val needsBetterCover: Boolean,
    val capturedAttachments: List<ScanPhotoAttachment>
)

class InventoryViewModel(
    private val repository: BabyInventoryRepository,
    private val geminiClient: GeminiClient = GeminiClient(),
    private val farmatodoApiClient: FarmatodoApiClient = FarmatodoApiClient(),
    private val sheetsService: GoogleSheetsService = GoogleSheetsService()
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow<ProductCategory?>(null)
    val selectedCategory: StateFlow<ProductCategory?> = _selectedCategory.asStateFlow()

    private val _selectedStage = MutableStateFlow<BabyGrowthStage?>(null)
    val selectedStage: StateFlow<BabyGrowthStage?> = _selectedStage.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeUser = MutableStateFlow("Papá (Edward)")
    val activeUser: StateFlow<String> = _activeUser.asStateFlow()

    private val _isAnalyzingPhoto = MutableStateFlow(false)
    val isAnalyzingPhoto: StateFlow<Boolean> = _isAnalyzingPhoto.asStateFlow()

    val stageProductCounts: StateFlow<Map<BabyGrowthStage, Int>> = combine(
        repository.products,
        _selectedCategory
    ) { products, _ ->
        BabyGrowthStage.entries.associateWith { stage ->
            products.count { stage in ProductStageResolver.resolveApplicableStages(it) }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap()
    )

    val filteredProducts: StateFlow<List<BabyProduct>> = combine(
        repository.products,
        _selectedCategory,
        _selectedStage,
        _searchQuery
    ) { products, category, stage, query ->
        products.filter { product ->
            val matchesCategory = category == null || product.category == category
            val matchesStage = stage == null || stage in ProductStageResolver.resolveApplicableStages(product)
            val matchesQuery = query.isBlank() ||
                    product.name.contains(query, ignoreCase = true) ||
                    product.brand.contains(query, ignoreCase = true) ||
                    product.model.contains(query, ignoreCase = true) ||
                    product.ingredients.contains(query, ignoreCase = true) ||
                    product.risksAndWarnings.contains(query, ignoreCase = true) ||
                    product.manufacturedIn.contains(query, ignoreCase = true)
            matchesCategory && matchesStage && matchesQuery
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

    fun selectStage(stage: BabyGrowthStage?) {
        _selectedStage.value = stage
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
     * Analiza de 1 a 5 fotografías en conjunto con Gemini multimodal y consulta en paralelo
     * un carrusel de portadas limpias en Farmatodo VE, Locatel VE, Farmatodo CO, OpenBeautyFacts y Web.
     */
    fun analyzeMultiplePhotosWithCarousel(
        attachments: List<ScanPhotoAttachment>,
        apiKey: String,
        onError: (String) -> Unit = {},
        onComplete: (MultiPhotoScanOutcome?) -> Unit
    ) {
        if (attachments.isEmpty()) {
            onError("Agrega al menos una fotografía para analizar.")
            onComplete(null)
            return
        }

        viewModelScope.launch {
            _isAnalyzingPhoto.value = true
            val cleanBarcode = attachments
                .firstNotNullOfOrNull { it.detectedBarcode?.trim()?.takeIf { c -> c.isNotBlank() } }
                .orEmpty()

            val imageParts = attachments.map {
                GeminiImagePart(base64 = it.highResBase64, roleLabel = it.role.label)
            }
            val initialFallbackThumb = selectBestUserCover(attachments, -1)?.thumbBase64.orEmpty()

            val geminiDeferred = async {
                geminiClient.extractProductFromImages(
                    images = imageParts,
                    fallbackThumbnailBase64 = initialFallbackThumb,
                    apiKey = apiKey,
                    detectedBarcode = cleanBarcode
                )
            }
            val obfDeferred = async {
                if (cleanBarcode.length >= 8) {
                    runCatching { CatalogImageFetcher.fetchOpenBeautyFactsByBarcode(cleanBarcode) }.getOrNull()
                } else null
            }

            val result = geminiDeferred.await()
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
                    brand = extracted.brand.ifBlank { obfHit?.brand.orEmpty() }
                )

                // En paralelo (máx 8 s): buscar ficha oficial de la marca vía Google Search Grounding
                val officialLookup = if (apiKey.isNotBlank()) {
                    withTimeoutOrNull(8000L) {
                        runCatching {
                            geminiClient.enrichProductFromOfficialBrandWeb(
                                name = extracted.name,
                                brand = extracted.brand,
                                model = extracted.model,
                                barcode = finalBarcode,
                                category = extracted.category.displayName,
                                apiKey = apiKey
                            ).getOrNull()
                        }.getOrNull()
                    }
                } else null

                if (officialLookup != null) {
                    val domainNote = officialLookup.officialSourceDomain
                        .takeIf { it.isNotBlank() }
                        ?.let { "🌐 Fuente oficial: $it" }
                        .orEmpty()
                    val updatedNotes = if (domainNote.isNotBlank() && !extracted.notes.contains(domainNote)) {
                        listOf(extracted.notes, domainNote).filter { it.isNotBlank() }.joinToString("\n")
                    } else extracted.notes
                    extracted = extracted.copy(
                        model = extracted.model.ifBlank { officialLookup.verifiedModel },
                        ingredients = extracted.ingredients.ifBlank { officialLookup.exactIngredientsOrMaterials },
                        usefulUntilAge = extracted.usefulUntilAge.ifBlank { officialLookup.exactAgeOrWeightRange },
                        risksAndWarnings = extracted.risksAndWarnings.ifBlank { officialLookup.exactSafetyNotes },
                        notes = updatedNotes
                    )
                }

                val extraPages = officialLookup?.candidatePageUrls?.map {
                    (officialLookup.officialSourceDomain.ifBlank { "Oficial" }) to it
                }.orEmpty()
                val extraImgs = officialLookup?.candidateImageUrls?.map {
                    (officialLookup.officialSourceDomain.ifBlank { "⭐ Oficial" }) to it
                }.orEmpty()

                // Carrusel multi-tienda ampliado + páginas oficiales (Google Grounding, Farmatodo VE/CO, Locatel, UPCitemdb, OBF, Bing Async)
                val candidates = CatalogImageFetcher.searchCatalogCandidates(
                    name = extracted.name,
                    brand = extracted.brand,
                    model = extracted.model,
                    barcode = finalBarcode,
                    searchHint = multiResult.catalogSearchQuery,
                    extraPageUrls = extraPages,
                    extraImageUrls = extraImgs,
                    maxTotal = 12
                )

                val bestUserCover = selectBestUserCover(attachments, multiResult.bestCoverPhotoIndex)?.thumbBase64.orEmpty()
                val topCandidate = candidates.firstOrNull()
                extracted = extracted.copy(
                    photoBase64 = topCandidate?.thumbBase64 ?: bestUserCover,
                    photoUrl = topCandidate?.imageUrl.orEmpty(),
                    rawPhotoBase64 = bestUserCover
                )

                val needsBetterCover = candidates.isEmpty() &&
                    (multiResult.onlyBarcodeOrLabel || attachments.all { it.role == ScanPhotoRole.BARCODE })

                _isAnalyzingPhoto.value = false
                onComplete(
                    MultiPhotoScanOutcome(
                        product = extracted,
                        catalogCandidates = candidates,
                        needsBetterCover = needsBetterCover,
                        capturedAttachments = attachments
                    )
                )
            } else {
                val errMsg = result.exceptionOrNull()?.message
                    ?: "No se pudo conectar con Gemini para analizar las fotos."
                val fallbackCandidates = if (cleanBarcode.length >= 8) {
                    CatalogImageFetcher.searchCatalogCandidates(
                        name = obfHit?.name.orEmpty(),
                        brand = obfHit?.brand.orEmpty(),
                        barcode = cleanBarcode,
                        maxTotal = 6
                    )
                } else emptyList()

                if (fallbackCandidates.isNotEmpty() || obfHit != null) {
                    val topCand = fallbackCandidates.firstOrNull()
                    val fallbackProduct = BabyProduct(
                        id = UUID.randomUUID().toString(),
                        name = topCand?.title?.ifBlank { obfHit?.name.orEmpty() } ?: obfHit?.name.orEmpty().ifBlank { "Producto escaneado" },
                        brand = obfHit?.brand.orEmpty(),
                        model = obfHit?.quantityLabel.orEmpty(),
                        category = ProductCategory.WIPES_HYGIENE,
                        ingredients = obfHit?.ingredients.orEmpty(),
                        photoBase64 = topCand?.thumbBase64 ?: initialFallbackThumb,
                        photoUrl = topCand?.imageUrl.orEmpty(),
                        rawPhotoBase64 = initialFallbackThumb,
                        barcode = cleanBarcode,
                        countryVariant = BarcodeHelper.resolveCountryVariant(cleanBarcode, ""),
                        registeredBy = _activeUser.value,
                        geminiOpinion = "Prellenado desde catálogo público porque Gemini no respondió."
                    )
                    _isAnalyzingPhoto.value = false
                    onError("Gemini no respondió ($errMsg). Se prellenó desde catálogo.")
                    onComplete(
                        MultiPhotoScanOutcome(
                            product = fallbackProduct,
                            catalogCandidates = fallbackCandidates,
                            needsBetterCover = fallbackCandidates.isEmpty() && attachments.all { it.role == ScanPhotoRole.BARCODE },
                            capturedAttachments = attachments
                        )
                    )
                } else {
                    _isAnalyzingPhoto.value = false
                    onError(errMsg)
                    onComplete(null)
                }
            }
        }
    }

    /**
     * Busca la ficha oficial del fabricante en Google y páginas oficiales de la marca,
     * extrae especificaciones verificadas sin sobreescribir datos ya completos y
     * amplía el carrusel de imágenes de catálogo (hasta 12 candidatos).
     */
    fun enrichProductWithOfficialBrand(
        product: BabyProduct,
        apiKey: String,
        onComplete: (BabyProduct, List<CatalogImageCandidate>, String) -> Unit
    ) {
        viewModelScope.launch {
            val lookupRes = if (apiKey.isNotBlank()) {
                geminiClient.enrichProductFromOfficialBrandWeb(
                    name = product.name,
                    brand = product.brand,
                    model = product.model,
                    barcode = product.barcode,
                    category = product.category.displayName,
                    apiKey = apiKey
                )
            } else {
                Result.failure(IllegalArgumentException("Sin clave Gemini configurada"))
            }

            val lookup = lookupRes.getOrNull()
            val extraPages = lookup?.candidatePageUrls?.map {
                (lookup.officialSourceDomain.ifBlank { "Oficial" }) to it
            }.orEmpty()
            val extraImgs = lookup?.candidateImageUrls?.map {
                (lookup.officialSourceDomain.ifBlank { "⭐ Oficial" }) to it
            }.orEmpty()

            val searchName = lookup?.verifiedName?.ifBlank { product.name } ?: product.name
            val searchBrand = lookup?.verifiedBrand?.ifBlank { product.brand } ?: product.brand
            val searchModel = lookup?.verifiedModel?.ifBlank { product.model } ?: product.model

            val candidates = CatalogImageFetcher.searchCatalogCandidates(
                name = searchName,
                brand = searchBrand,
                model = searchModel,
                barcode = product.barcode,
                extraPageUrls = extraPages,
                extraImageUrls = extraImgs,
                maxTotal = 12
            )

            val enrichedProduct = if (lookup != null) {
                val sourceTag = lookup.officialSourceDomain.ifBlank {
                    lookup.officialPageUrl.take(40)
                }
                val newNotes = if (sourceTag.isNotBlank() && !product.notes.contains(sourceTag)) {
                    listOf(product.notes, "🌐 Fuente oficial: $sourceTag")
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                } else product.notes
                val newOpinion = if (lookup.exactSummary.isNotBlank() && !product.geminiOpinion.contains(lookup.exactSummary.take(20))) {
                    listOf(product.geminiOpinion, "🌐 Dato oficial: ${lookup.exactSummary}")
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                } else product.geminiOpinion

                product.copy(
                    brand = product.brand.ifBlank { lookup.verifiedBrand },
                    model = product.model.ifBlank { lookup.verifiedModel },
                    ingredients = product.ingredients.ifBlank { lookup.exactIngredientsOrMaterials },
                    usefulUntilAge = product.usefulUntilAge.ifBlank { lookup.exactAgeOrWeightRange },
                    risksAndWarnings = product.risksAndWarnings.ifBlank { lookup.exactSafetyNotes },
                    notes = newNotes,
                    geminiOpinion = newOpinion
                )
            } else product

            val statusMsg = when {
                lookup != null && lookup.officialSourceDomain.isNotBlank() ->
                    "✅ Ficha oficial encontrada en ${lookup.officialSourceDomain} (${candidates.size} imágenes)"
                candidates.isNotEmpty() ->
                    "🌐 Se encontraron ${candidates.size} imágenes en Google, Farmatodo, Locatel y tiendas online"
                else ->
                    "No se encontraron imágenes adicionales ni ficha oficial para este producto."
            }
            onComplete(enrichedProduct, candidates, statusMsg)
        }
    }

    /**
     * Sube una foto a Google Drive con 1 reintento automático tras 800 ms para tolerar cortes momentáneos.
     */
    private suspend fun uploadPhotoWithRetry(
        webAppUrl: String,
        base64Data: String,
        fileName: String,
        folderType: String
    ): Result<DrivePhotoUploadResult> {
        val firstAttempt = sheetsService.uploadPhotoToDrive(
            webAppUrl = webAppUrl,
            base64Data = base64Data,
            fileName = fileName,
            folderType = folderType
        )
        if (firstAttempt.isSuccess) return firstAttempt
        delay(800)
        return sheetsService.uploadPhotoToDrive(
            webAppUrl = webAppUrl,
            base64Data = base64Data,
            fileName = fileName,
            folderType = folderType
        )
    }

    /**
     * Sube la portada HD y todas las fotos reales del lote (en orden secuencial exacto y con reintento)
     * a Google Drive compartido ('Fotos_Inventario_Ethan') y luego guarda el producto con URLs ligeras en Sheets.
     */
    fun saveProductWithDrivePhotos(
        context: Context,
        product: BabyProduct,
        selectedCatalogUrl: String,
        coverHighResBase64: String,
        capturedAttachments: List<ScanPhotoAttachment>,
        googleSheetUrl: String,
        onStatus: (String) -> Unit = {},
        onSyncComplete: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            onStatus("☁️ Subiendo fotos HD a Google Drive...")
            var finalCoverUrl = product.photoUrl
            var finalRawUrl = product.rawPhotoUrl
            val finalGalleryUrls = product.galleryPhotoUrls.toMutableList()

            val targetSheetUrl = googleSheetUrl.trim()
            if (targetSheetUrl.isNotBlank()) {
                // 1. Subir portada a 01_Portadas_Catalogo (foto estilizada IA / cámara HD / o descarga HD del carrusel)
                val coverB64ToUpload = withContext(Dispatchers.IO) {
                    when {
                        coverHighResBase64.isNotBlank() -> coverHighResBase64
                        selectedCatalogUrl.startsWith("http") && !selectedCatalogUrl.contains("lh3.googleusercontent.com/d/") -> {
                            CatalogImageFetcher.downloadHighResBase64(selectedCatalogUrl, maxDimension = 1080).orEmpty()
                        }
                        else -> ""
                    }
                }

                if (coverB64ToUpload.isNotBlank()) {
                    val uploadRes = uploadPhotoWithRetry(
                        webAppUrl = targetSheetUrl,
                        base64Data = coverB64ToUpload,
                        fileName = "cover_${product.id}_${System.currentTimeMillis()}.jpg",
                        folderType = "cover"
                    )
                    if (uploadRes.isSuccess) {
                        finalCoverUrl = uploadRes.getOrThrow().imageUrl
                        withContext(Dispatchers.IO) {
                            ProductPhotoCache.preCacheBase64(context, finalCoverUrl, coverB64ToUpload)
                        }
                    } else if (selectedCatalogUrl.startsWith("http")) {
                        finalCoverUrl = selectedCatalogUrl
                    }
                } else if (selectedCatalogUrl.startsWith("http")) {
                    finalCoverUrl = selectedCatalogUrl
                }

                // 2. Subir todas las fotos reales en orden secuencial a 02_Fotos_Tomadas_Originales
                if (capturedAttachments.isNotEmpty()) {
                    val uploadedOriginals = mutableListOf<Pair<ScanPhotoAttachment, String>>()
                    capturedAttachments.forEachIndexed { idx, att ->
                        onStatus("☁️ Subiendo foto real ${idx + 1}/${capturedAttachments.size} a Google Drive...")
                        val b64 = att.highResBase64.ifBlank { att.thumbBase64 }
                        val res = uploadPhotoWithRetry(
                            webAppUrl = targetSheetUrl,
                            base64Data = b64,
                            fileName = "orig_${product.id}_${System.currentTimeMillis()}_${idx + 1}_${att.role.name.lowercase()}.jpg",
                            folderType = "original"
                        )
                        val driveUrl = res.getOrNull()?.imageUrl.orEmpty()
                        if (driveUrl.isNotBlank()) {
                            withContext(Dispatchers.IO) {
                                ProductPhotoCache.preCacheBase64(context, driveUrl, b64)
                            }
                            uploadedOriginals.add(att to driveUrl)
                        }
                    }

                    val validUrls = uploadedOriginals.map { it.second }
                    if (validUrls.isNotEmpty()) {
                        validUrls.forEach { if (it !in finalGalleryUrls) finalGalleryUrls.add(it) }
                        val bestAtt = selectBestUserCover(capturedAttachments, -1)
                        val matchingBestUrl = uploadedOriginals.firstOrNull { it.first.id == bestAtt?.id }?.second
                        if (finalRawUrl.isBlank()) {
                            finalRawUrl = matchingBestUrl ?: validUrls.first()
                        }
                    }
                }
            }

            val updatedProduct = product.copy(
                photoUrl = finalCoverUrl,
                rawPhotoUrl = finalRawUrl,
                galleryPhotoUrls = finalGalleryUrls.distinct(),
                registeredBy = product.registeredBy.ifBlank { _activeUser.value },
                updatedAt = System.currentTimeMillis()
            )
            repository.saveProduct(updatedProduct, targetSheetUrl, onSyncComplete)
        }
    }

    /**
     * Fusiona paquetes de un producto duplicado subiendo además las fotos reales nuevas
     * del lote a Google Drive para conservarlas en la galería del producto existente.
     */
    fun mergeScannedPackagesWithDrivePhotos(
        context: Context,
        existing: BabyProduct,
        addedPackages: Int,
        scannedProduct: BabyProduct,
        capturedAttachments: List<ScanPhotoAttachment>,
        googleSheetUrl: String,
        onStatus: (String) -> Unit = {},
        onSyncComplete: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val targetSheetUrl = googleSheetUrl.trim()
            val mergedGalleryUrls = existing.galleryPhotoUrls.toMutableList()
            var finalRawUrl = existing.rawPhotoUrl

            if (targetSheetUrl.isNotBlank() && capturedAttachments.isNotEmpty()) {
                val uploadedUrls = mutableListOf<Pair<ScanPhotoAttachment, String>>()
                capturedAttachments.forEachIndexed { idx, att ->
                    onStatus("☁️ Subiendo foto real ${idx + 1}/${capturedAttachments.size} a Google Drive...")
                    val b64 = att.highResBase64.ifBlank { att.thumbBase64 }
                    val res = uploadPhotoWithRetry(
                        webAppUrl = targetSheetUrl,
                        base64Data = b64,
                        fileName = "orig_${existing.id}_${System.currentTimeMillis()}_${idx + 1}_${att.role.name.lowercase()}.jpg",
                        folderType = "original"
                    )
                    val driveUrl = res.getOrNull()?.imageUrl.orEmpty()
                    if (driveUrl.isNotBlank()) {
                        withContext(Dispatchers.IO) {
                            ProductPhotoCache.preCacheBase64(context, driveUrl, b64)
                        }
                        uploadedUrls.add(att to driveUrl)
                    }
                }
                uploadedUrls.forEach { (_, url) ->
                    if (url !in mergedGalleryUrls) mergedGalleryUrls.add(url)
                }
                if (finalRawUrl.isBlank() && uploadedUrls.isNotEmpty()) {
                    val bestAtt = selectBestUserCover(capturedAttachments, -1)
                    finalRawUrl = uploadedUrls.firstOrNull { it.first.id == bestAtt?.id }?.second
                        ?: uploadedUrls.first().second
                }
            }

            val updatedExisting = existing.copy(
                rawPhotoUrl = finalRawUrl,
                galleryPhotoUrls = mergedGalleryUrls.distinct()
            )
            mergeScannedPackages(updatedExisting, addedPackages, scannedProduct, targetSheetUrl, onSyncComplete)
        }
    }

    /**
     * Estiliza una fotografía alojada en Google Drive (URL) como imagen de catálogo borrando el fondo.
     * No recicla el Bitmap devuelto por ProductPhotoCache porque permanece en su caché LRU.
     */
    fun stylizeProductPhotoFromUrlWithAi(
        context: Context,
        imageUrl: String,
        onResult: (Result<StudioEnhancedPhoto>) -> Unit
    ) {
        viewModelScope.launch {
            val bitmap = ProductPhotoCache.loadBitmap(context, imageUrl)
            if (bitmap == null) {
                onResult(Result.failure(IllegalArgumentException("No se pudo descargar la foto desde Drive para estilizar.")))
                return@launch
            }
            val result = CatalogStudioEnhancer.stylizeAsCatalogPhoto(bitmap)
            onResult(result)
        }
    }

    /**
     * Estiliza la fotografía real del producto como imagen de catálogo borrando el fondo
     * mediante Google ML Kit Subject Segmentation (100% en el dispositivo, gratis y offline).
     */
    fun stylizeProductPhotoWithAi(
        highResBase64: String,
        onResult: (Result<StudioEnhancedPhoto>) -> Unit
    ) {
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.Default) {
                runCatching {
                    val bytes = Base64.decode(highResBase64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
            if (bitmap == null) {
                onResult(Result.failure(IllegalArgumentException("No se pudo leer la foto para estilizar.")))
                return@launch
            }
            val result = CatalogStudioEnhancer.stylizeAsCatalogPhoto(bitmap)
            bitmap.recycle()
            onResult(result)
        }
    }

    fun analyzeMultiplePhotos(
        attachments: List<ScanPhotoAttachment>,
        apiKey: String,
        onError: (String) -> Unit = {},
        onComplete: (BabyProduct?, Boolean) -> Unit
    ) {
        analyzeMultiplePhotosWithCarousel(
            attachments = attachments,
            apiKey = apiKey,
            onError = onError,
            onComplete = { outcome -> onComplete(outcome?.product, outcome?.needsBetterCover ?: false) }
        )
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
