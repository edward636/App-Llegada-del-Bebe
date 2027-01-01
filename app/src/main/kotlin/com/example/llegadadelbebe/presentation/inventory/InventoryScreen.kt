package com.example.llegadadelbebe.presentation.inventory

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.llegadadelbebe.core.ui.bouncyPress
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.llegadadelbebe.core.ui.MaternalAlertKind
import com.example.llegadadelbebe.core.ui.MaternalDismissibleAlert
import com.example.llegadadelbebe.core.ui.MaternalEmptyState
import com.example.llegadadelbebe.core.ui.MaternalSpeedDialFab
import com.example.llegadadelbebe.core.ui.MaternalTopBar
import com.example.llegadadelbebe.data.repository.CloudSyncStatus
import com.example.llegadadelbebe.ui.theme.LocalMaternalColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.llegadadelbebe.core.util.BarcodeHelper
import com.example.llegadadelbebe.core.util.BarcodeScannerHelper
import com.example.llegadadelbebe.core.util.ImageCaptureHelper
import com.example.llegadadelbebe.core.util.rememberProductBitmap
import com.example.llegadadelbebe.data.remote.CatalogImageFetcher.CatalogImageCandidate
import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.usecase.ProductStageResolver
import kotlinx.coroutines.launch
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductSafetyLevel
import com.example.llegadadelbebe.domain.model.ProductStatus
import java.io.ByteArrayOutputStream
import java.io.File

private enum class InventoryPhotoMode {
    MULTI_TRAY,
    BACK_PHOTO,
    BARCODE_ONLY,
    COVER_REPLACE_CONFIRM,
    COVER_REPLACE_DETAIL,
    COVER_REPLACE_ADD,
    GALLERY_ADD_DETAIL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    viewModel: InventoryViewModel,
    googleSheetUrl: String,
    geminiApiKey: String,
    onUserChanged: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val products by viewModel.filteredProducts.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedStage by viewModel.selectedStage.collectAsStateWithLifecycle()
    val stageProductCounts by viewModel.stageProductCounts.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
    val isAnalyzingPhoto by viewModel.isAnalyzingPhoto.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    var geminiProductToConfirm by remember { mutableStateOf<BabyProduct?>(null) }
    var suggestCoverImprovement by remember { mutableStateOf(false) }
    var pendingCatalogCandidates by remember { mutableStateOf<List<CatalogImageCandidate>>(emptyList()) }
    var pendingCapturedAttachments by remember { mutableStateOf<List<ScanPhotoAttachment>>(emptyList()) }
    var pendingCoverHighResBase64 by remember { mutableStateOf("") }
    var detailCoverHighResBase64 by remember { mutableStateOf("") }
    var detailPendingGalleryPhotos by remember { mutableStateOf<List<ScanPhotoAttachment>>(emptyList()) }
    var addDialogPhotoThumb by remember { mutableStateOf("") }
    var addDialogPhotoHighRes by remember { mutableStateOf("") }
    var selectedProductForDetail by remember { mutableStateOf<BabyProduct?>(null) }
    var productForFullscreenPhoto by remember { mutableStateOf<BabyProduct?>(null) }
    var cameraErrorMessage by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var photoTargetMode by remember { mutableStateOf(InventoryPhotoMode.MULTI_TRAY) }
    var multiPhotoTray by remember { mutableStateOf<List<ScanPhotoAttachment>>(emptyList()) }
    var showMultiPhotoDialog by remember { mutableStateOf(false) }
    var pendingProductMissingInfo by remember { mutableStateOf<BabyProduct?>(null) }
    var multiPhotoAttemptCount by remember { mutableIntStateOf(1) }
    var syncFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var syncFeedbackIsError by remember { mutableStateOf(false) }

    val processInventoryUris: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            coroutineScope.launch {
                val activeMode = photoTargetMode
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
                cameraErrorMessage = ""

                if (activeMode == InventoryPhotoMode.COVER_REPLACE_ADD) {
                    val processed = ImageCaptureHelper.processUriInBackground(context, uris.first())
                    if (processed != null) {
                        addDialogPhotoThumb = processed.thumbBase64
                        addDialogPhotoHighRes = processed.highResBase64
                        syncFeedbackMessage = "✅ Foto cargada para el producto manual."
                        syncFeedbackIsError = false
                    } else {
                        cameraErrorMessage = "No se pudo procesar la imagen seleccionada."
                    }
                    return@launch
                }

                if (activeMode == InventoryPhotoMode.GALLERY_ADD_DETAIL) {
                    val added = mutableListOf<ScanPhotoAttachment>()
                    for (uri in uris.take(6)) {
                        val processed = ImageCaptureHelper.processUriInBackground(context, uri) ?: continue
                        added.add(
                            ScanPhotoAttachment(
                                highResBase64 = processed.highResBase64,
                                thumbBase64 = processed.thumbBase64,
                                role = ScanPhotoRole.FULL_PRODUCT
                            )
                        )
                    }
                    if (added.isNotEmpty()) {
                        detailPendingGalleryPhotos = detailPendingGalleryPhotos + added
                        syncFeedbackMessage = "✅ ${added.size} foto(s) real(es) añadida(s) a la galería. Toca Guardar y Cerrar para subir a Drive."
                        syncFeedbackIsError = false
                    } else {
                        cameraErrorMessage = "No se pudo procesar la imagen seleccionada para la galería."
                    }
                    return@launch
                }

                if (activeMode == InventoryPhotoMode.COVER_REPLACE_CONFIRM) {
                    val processed = ImageCaptureHelper.processUriInBackground(context, uris.first())
                    val current = geminiProductToConfirm
                    if (processed != null && current != null) {
                        pendingCoverHighResBase64 = processed.highResBase64
                        pendingCapturedAttachments = pendingCapturedAttachments + ScanPhotoAttachment(
                            highResBase64 = processed.highResBase64,
                            thumbBase64 = processed.thumbBase64,
                            role = ScanPhotoRole.FULL_PRODUCT
                        )
                        geminiProductToConfirm = current.copy(
                            photoBase64 = processed.thumbBase64,
                            rawPhotoBase64 = processed.thumbBase64,
                            photoUrl = ""
                        )
                        suggestCoverImprovement = false
                        syncFeedbackMessage = "✅ Nueva portada aplicada al producto. Revisa y guarda."
                        syncFeedbackIsError = false
                    } else {
                        cameraErrorMessage = "No se pudo procesar la imagen de portada."
                    }
                    return@launch
                }

                if (activeMode == InventoryPhotoMode.COVER_REPLACE_DETAIL) {
                    val processed = ImageCaptureHelper.processUriInBackground(context, uris.first())
                    val current = selectedProductForDetail
                    if (processed != null && current != null) {
                        detailCoverHighResBase64 = processed.highResBase64
                        detailPendingGalleryPhotos = detailPendingGalleryPhotos + ScanPhotoAttachment(
                            highResBase64 = processed.highResBase64,
                            thumbBase64 = processed.thumbBase64,
                            role = ScanPhotoRole.FULL_PRODUCT
                        )
                        selectedProductForDetail = current.copy(
                            photoBase64 = processed.thumbBase64,
                            rawPhotoBase64 = processed.thumbBase64,
                            photoUrl = ""
                        )
                        syncFeedbackMessage = "✅ Nueva portada cargada. Toca Guardar y Cerrar para sincronizar."
                        syncFeedbackIsError = false
                    } else {
                        cameraErrorMessage = "No se pudo procesar la imagen de portada."
                    }
                    return@launch
                }

                if (activeMode == InventoryPhotoMode.BARCODE_ONLY) {
                    val processed = ImageCaptureHelper.processUriInBackground(context, uris.first())
                    val barcode = processed?.let {
                        runCatching { BarcodeScannerHelper.scanBarcode(it.scaledBitmap) }.getOrNull()
                    }
                    if (processed != null) {
                        pendingCapturedAttachments = pendingCapturedAttachments + ScanPhotoAttachment(
                            highResBase64 = processed.highResBase64,
                            thumbBase64 = processed.thumbBase64,
                            detectedBarcode = barcode,
                            role = ScanPhotoRole.BARCODE
                        )
                    }
                    if (!barcode.isNullOrBlank()) {
                        val current = geminiProductToConfirm
                        if (current != null) {
                            val variant = BarcodeHelper.resolveCountryVariant(barcode, current.manufacturedIn)
                            geminiProductToConfirm = current.copy(barcode = barcode, countryVariant = variant)
                        } else {
                            viewModel.lookupBarcodeWithGemini(
                                barcode = barcode,
                                apiKey = geminiApiKey,
                                onError = { err -> cameraErrorMessage = err }
                            ) { lookedUp ->
                                if (lookedUp != null) {
                                    geminiProductToConfirm = lookedUp
                                } else if (cameraErrorMessage.isBlank()) {
                                    cameraErrorMessage = "Código leído: $barcode. Ingresa el nombre para completar la ficha."
                                }
                            }
                        }
                    } else {
                        cameraErrorMessage = "No se detectó código de barras en la imagen. Intenta enfocar más de cerca."
                    }
                    return@launch
                }

                if (activeMode == InventoryPhotoMode.BACK_PHOTO) {
                    val processed = ImageCaptureHelper.processUriInBackground(context, uris.first())
                    val current = pendingProductMissingInfo ?: geminiProductToConfirm
                    if (processed != null && current != null) {
                        val barcode = runCatching { BarcodeScannerHelper.scanBarcode(processed.scaledBitmap) }.getOrNull()
                        pendingCapturedAttachments = pendingCapturedAttachments + ScanPhotoAttachment(
                            highResBase64 = processed.highResBase64,
                            thumbBase64 = processed.thumbBase64,
                            detectedBarcode = barcode,
                            role = ScanPhotoRole.INGREDIENTS
                        )
                        viewModel.complementProductDetailsWithPhoto(
                            base64Image = processed.highResBase64,
                            existingProduct = current,
                            detectedBarcode = barcode,
                            apiKey = geminiApiKey,
                            onError = { err -> cameraErrorMessage = err }
                        ) { updated ->
                            multiPhotoAttemptCount++
                            val stillNeedsMore = updated.missingInfoPrompt.isNotBlank() ||
                                (updated.needsBackLabelIngredients() && updated.ingredients.isBlank() && multiPhotoAttemptCount < 6)
                            if (stillNeedsMore) {
                                pendingProductMissingInfo = updated
                                geminiProductToConfirm = null
                                if (cameraErrorMessage.isBlank()) {
                                    cameraErrorMessage = "Foto $multiPhotoAttemptCount analizada: Aún no se detectaron todos los ingredientes o datos. Toma otra toma de cerca de la sección 'INGREDIENTS:'."
                                }
                            } else {
                                pendingProductMissingInfo = null
                                geminiProductToConfirm = updated
                                if (cameraErrorMessage.isBlank()) {
                                    cameraErrorMessage = "✅ ¡Foto $multiPhotoAttemptCount exitosa! Datos e ingredientes extraídos correctamente."
                                }
                            }
                        }
                    }
                    return@launch
                }

                // Modo por defecto: Bandeja Multi-Foto (hasta 5 fotos combinadas para Gemini)
                val maxPhotos = 5
                val currentTray = multiPhotoTray.toMutableList()
                val remainingSlots = (maxPhotos - currentTray.size).coerceAtLeast(0)
                if (remainingSlots == 0) {
                    cameraErrorMessage = "Ya tienes $maxPhotos fotos en la bandeja. Elimina una para agregar otra."
                    showMultiPhotoDialog = true
                    return@launch
                }

                var addedAny = false
                for (uri in uris.take(remainingSlots)) {
                    val processed = ImageCaptureHelper.processUriInBackground(context, uri) ?: continue
                    val barcode = runCatching { BarcodeScannerHelper.scanBarcode(processed.scaledBitmap) }.getOrNull()
                    val alreadyHasFullCover = currentTray.any { it.role == ScanPhotoRole.FULL_PRODUCT }
                    val inferredRole = when {
                        !barcode.isNullOrBlank() && alreadyHasFullCover -> ScanPhotoRole.BARCODE
                        currentTray.isEmpty() && !barcode.isNullOrBlank() -> ScanPhotoRole.BARCODE
                        !alreadyHasFullCover -> ScanPhotoRole.FULL_PRODUCT
                        currentTray.none { it.role == ScanPhotoRole.INGREDIENTS } -> ScanPhotoRole.INGREDIENTS
                        else -> ScanPhotoRole.LABEL
                    }
                    currentTray.add(
                        ScanPhotoAttachment(
                            highResBase64 = processed.highResBase64,
                            thumbBase64 = processed.thumbBase64,
                            detectedBarcode = barcode,
                            role = inferredRole
                        )
                    )
                    addedAny = true
                }

                if (addedAny) {
                    multiPhotoTray = currentTray
                    showMultiPhotoDialog = true
                } else {
                    cameraErrorMessage = "No se pudo procesar ninguna de las fotografías seleccionadas."
                }
            }
        }
    }

    // Lanzador de Cámara HD (1280px para OCR de Gemini + miniatura 300px para portada/bandeja + escáner de código)
    val highResCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val uri = pendingCameraUri ?: runCatching { getDeterministicCameraUri(context) }.getOrNull()
        if (success && uri != null) {
            processInventoryUris(listOf(uri))
        } else if (multiPhotoTray.isNotEmpty() && photoTargetMode == InventoryPhotoMode.MULTI_TRAY) {
            showMultiPhotoDialog = true
        }
    }

    val launchCameraWithUri = {
        try {
            val uri = getDeterministicCameraUri(context)
            pendingCameraUri = uri
            highResCameraLauncher.launch(uri)
        } catch (e: Exception) {
            cameraErrorMessage = "Error al iniciar la cámara: ${e.localizedMessage}"
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            launchCameraWithUri()
        } else {
            cameraErrorMessage = "Permiso de cámara denegado. Actívalo para escanear etiquetas con Gemini."
        }
    }

    val launchCameraSafe = {
        val hasCamPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCamPerm) {
            launchCameraWithUri()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Lanzador de Galería con selección múltiple (1 o varias fotos de golpe)
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            processInventoryUris(uris)
        } else if (multiPhotoTray.isNotEmpty() && photoTargetMode == InventoryPhotoMode.MULTI_TRAY) {
            showMultiPhotoDialog = true
        }
    }

    val maternal = LocalMaternalColors.current
    val syncIcon = when (syncStatus) {
        CloudSyncStatus.ONLINE -> Icons.Rounded.CloudDone
        CloudSyncStatus.SYNCING -> Icons.Rounded.Sync
        CloudSyncStatus.OFFLINE -> Icons.Rounded.CloudOff
    }
    val syncTint = when (syncStatus) {
        CloudSyncStatus.ONLINE -> maternal.successText
        CloudSyncStatus.SYNCING -> MaterialTheme.colorScheme.primary
        CloudSyncStatus.OFFLINE -> maternal.warningText
    }
    val syncBg = when (syncStatus) {
        CloudSyncStatus.ONLINE -> maternal.successBg
        CloudSyncStatus.SYNCING -> MaterialTheme.colorScheme.primaryContainer
        CloudSyncStatus.OFFLINE -> maternal.warningBg
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            MaternalTopBar(
                title = "Inventario de Ethan",
                subtitle = activeUser,
                onBack = onBack,
                actions = {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = syncBg,
                        border = BorderStroke(1.dp, syncTint.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = syncIcon,
                                contentDescription = syncStatus.label,
                                tint = syncTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = syncStatus.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = syncTint
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            MaternalSpeedDialFab(
                onCameraClick = launchCameraSafe,
                onGalleryClick = { galleryLauncher.launch("image/*") },
                onManualClick = { showAddDialog = true }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MaternalDismissibleAlert(
                visible = !syncFeedbackMessage.isNullOrBlank(),
                message = syncFeedbackMessage ?: "",
                kind = if (syncFeedbackIsError) MaternalAlertKind.DANGER else MaternalAlertKind.SUCCESS,
                onDismiss = { syncFeedbackMessage = null }
            )

            MaternalDismissibleAlert(
                visible = cameraErrorMessage.isNotBlank(),
                message = cameraErrorMessage,
                kind = MaternalAlertKind.WARNING,
                onDismiss = { cameraErrorMessage = "" }
            )

            com.example.llegadadelbebe.core.ui.BabyTextField(
                value = searchQuery,
                onValueChange = { viewModel.updateSearchQuery(it) },
                label = "Buscar en inventario",
                placeholder = "Nombre, marca, talla, ingrediente...",
                leadingIcon = Icons.Rounded.Search,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { viewModel.selectCategory(null) },
                    label = { Text("Todos") },
                    shape = RoundedCornerShape(999.dp)
                )
                ProductCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { viewModel.selectCategory(category) },
                        label = { Text("${category.icon} ${category.displayName}") },
                        shape = RoundedCornerShape(999.dp)
                    )
                }
            }

            // Filtro por Etapas de crecimiento (incluye automáticamente artículos multi-etapa ♾️)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedStage == null,
                    onClick = { viewModel.selectStage(null) },
                    label = { Text("Todas etapas", fontSize = 11.sp, maxLines = 1) },
                    shape = RoundedCornerShape(999.dp)
                )
                BabyGrowthStage.entries.forEach { stage ->
                    val count = stageProductCounts[stage] ?: 0
                    FilterChip(
                        selected = selectedStage == stage,
                        onClick = { viewModel.selectStage(if (selectedStage == stage) null else stage) },
                        label = { Text("${stage.shortLabel} ($count)", fontSize = 11.sp, maxLines = 1) },
                        shape = RoundedCornerShape(999.dp)
                    )
                }
            }

            selectedStage?.let { activeStage ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = maternal.infoBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Etapa ${activeStage.title}: ${products.size} artículos (incluye objetos multi-etapa ♾️)",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = maternal.infoText,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (products.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    MaternalEmptyState(
                        title = "Sin artículos aquí",
                        subtitle = if (searchQuery.isNotBlank()) {
                            "No encontramos resultados para \"$searchQuery\"."
                        } else {
                            "Toca el botón + para escanear o registrar el primer artículo de Ethan Eduardo."
                        }
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = products,
                        key = { it.id },
                        contentType = { "product_tile" }
                    ) { product ->
                    ProductMosaicTile(
                        product = product,
                        onClick = { selectedProductForDetail = product },
                        onPhotoClick = {
                            if (product.hasAnyPhoto) {
                                productForFullscreenPhoto = product
                            } else {
                                selectedProductForDetail = product
                            }
                        },
                        onStatusToggle = {
                            syncFeedbackMessage = "⏳ Sincronizando estado de '${product.name}' en la base de datos..."
                            syncFeedbackIsError = false
                            viewModel.toggleProductStatus(product, googleSheetUrl) { isSuccess ->
                                if (isSuccess) {
                                    syncFeedbackMessage = "✅ Estado de '${product.name}' sincronizado en Google Sheets"
                                    syncFeedbackIsError = false
                                } else {
                                    syncFeedbackMessage = "💾 Estado de '${product.name}' actualizado en memoria local"
                                    syncFeedbackIsError = false
                                }
                            }
                        },
                        onPackageCountChange = { newCount ->
                            val units = newCount * product.effectiveUnitsPerPackage
                            syncFeedbackMessage = "⏳ Actualizando paquetes de '${product.name}' a $newCount ($units uds)..."
                            syncFeedbackIsError = false
                            viewModel.updateProductPackageCount(product, newCount, googleSheetUrl) { isSuccess ->
                                if (isSuccess) {
                                    syncFeedbackMessage = "✅ '${product.name}': $newCount paquete(s) ($units unidades) sincronizados en Google Sheets"
                                    syncFeedbackIsError = false
                                } else {
                                    syncFeedbackMessage = "💾 '${product.name}': $newCount paquete(s) guardados localmente"
                                    syncFeedbackIsError = false
                                }
                            }
                        }
                    )
                }
                }
            }
        }
    }

    // Modal de Análisis de Gemini en Progreso
    if (isAnalyzingPhoto) {
        Dialog(onDismissRequest = {}) {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text("🤖 Gemini 3.8 está analizando el producto...", fontWeight = FontWeight.Bold)
                    Text(
                        text = "Extrayendo ingredientes, riesgos dermatológicos y buscando una foto limpia de catálogo en internet... ✨",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // Diálogo Inteligente: Solicita directamente la foto del reverso si faltan ingredientes o vencimiento
    pendingProductMissingInfo?.let { missingProduct ->
        Dialog(
            onDismissRequest = {
                geminiProductToConfirm = missingProduct
                pendingProductMissingInfo = null
            }
        ) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = maternal.warningBg,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("🔍", fontSize = 28.sp)
                        }
                    }
                    Text(
                        text = "¡${missingProduct.name} Detectado!",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Foto $multiPhotoAttemptCount analizada. Para garantizar máxima exactitud médica y no suponer ingredientes ni vencimiento, Gemini necesita una foto de la parte posterior, lateral o lista de ingredientes del producto.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = maternal.warningBg),
                        border = BorderStroke(1.dp, maternal.warningText.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = missingProduct.missingInfoPrompt.ifBlank {
                                "Fotografía el reverso o lateral donde se aprecie la lista de ingredientes (en inglés INCI o español) o fecha de vencimiento."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = maternal.warningText,
                            modifier = Modifier.padding(12.dp),
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Tip especial para jabones y cosméticos con ingredientes en inglés
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = maternal.infoBg),
                        border = BorderStroke(1.dp, maternal.infoText.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "💡 En jabones, champús y lociones los ingredientes suelen estar en inglés o norma INCI (ej: 'INGREDIENTS: Aqua, Glycerin, Sodium Palmate...'). Enfoca de cerca con buena luz sobre ese bloque de texto.",
                            style = MaterialTheme.typography.bodySmall,
                            color = maternal.infoText,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledIconButton(
                            onClick = {
                                photoTargetMode = InventoryPhotoMode.BACK_PHOTO
                                launchCameraSafe()
                            },
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = maternal.warningText)
                        ) {
                            Text("📷", fontSize = 20.sp)
                        }
                        FilledTonalIconButton(
                            onClick = {
                                photoTargetMode = InventoryPhotoMode.BACK_PHOTO
                                galleryLauncher.launch("image/*")
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Text("🖼️", fontSize = 20.sp)
                        }
                    }

                    TextButton(
                        onClick = {
                            geminiProductToConfirm = missingProduct
                            pendingProductMissingInfo = null
                            photoTargetMode = InventoryPhotoMode.MULTI_TRAY
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Continuar y revisar ficha con datos actuales")
                    }
                }
            }
        }
    }

    // Bandeja Multi-Foto (hasta 5 fotos: artículo completo, ingredientes, etiqueta, código de barras)
    if (showMultiPhotoDialog && multiPhotoTray.isNotEmpty()) {
        MultiPhotoScanDialog(
            attachments = multiPhotoTray,
            maxPhotos = 5,
            onAddFromCamera = {
                showMultiPhotoDialog = false
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
                launchCameraSafe()
            },
            onAddFromGallery = {
                showMultiPhotoDialog = false
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
                galleryLauncher.launch("image/*")
            },
            onRemoveAttachment = { removeId ->
                val updated = multiPhotoTray.filterNot { it.id == removeId }
                multiPhotoTray = updated
                if (updated.isEmpty()) showMultiPhotoDialog = false
            },
            onCycleRole = { targetId ->
                multiPhotoTray = multiPhotoTray.map { item ->
                    if (item.id == targetId) item.copy(role = item.role.next()) else item
                }
            },
            onMarkAsCover = { targetId ->
                multiPhotoTray = multiPhotoTray.map { item ->
                    item.copy(
                        isPreferredCover = item.id == targetId,
                        role = if (item.id == targetId) ScanPhotoRole.FULL_PRODUCT else item.role
                    )
                }
            },
            onAnalyze = {
                val batch = multiPhotoTray
                showMultiPhotoDialog = false
                multiPhotoAttemptCount = batch.size
                viewModel.analyzeMultiplePhotosWithCarousel(
                    attachments = batch,
                    apiKey = geminiApiKey,
                    onError = { err -> cameraErrorMessage = err }
                ) { outcome ->
                    multiPhotoTray = emptyList()
                    if (outcome != null) {
                        val extracted = outcome.product
                        pendingCatalogCandidates = outcome.catalogCandidates
                        pendingCapturedAttachments = outcome.capturedAttachments
                        pendingCoverHighResBase64 = InventoryViewModel
                            .selectBestUserCover(outcome.capturedAttachments, -1)
                            ?.highResBase64
                            .orEmpty()
                        suggestCoverImprovement = outcome.needsBetterCover
                        val needsBackPhoto = extracted.missingInfoPrompt.isNotBlank() ||
                            (extracted.needsBackLabelIngredients() && extracted.ingredients.isBlank())
                        if (needsBackPhoto) {
                            pendingProductMissingInfo = extracted
                            geminiProductToConfirm = null
                        } else {
                            pendingProductMissingInfo = null
                            geminiProductToConfirm = extracted
                        }
                    } else if (cameraErrorMessage.isBlank()) {
                        cameraErrorMessage = "No se pudo extraer la información del producto. Intenta con más luz o usa registro manual."
                    }
                }
            },
            onDismiss = {
                showMultiPhotoDialog = false
                multiPhotoTray = emptyList()
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
            }
        )
    }

    // Ventana de Confirmación tras tomar la foto
    geminiProductToConfirm?.let { product ->
        val duplicateMatch = remember(product.id, product.barcode, product.name, product.brand, product.stageSize, products) {
            viewModel.findDuplicate(product)
        }
        ConfirmGeminiProductDialog(
            initialProduct = product,
            duplicateProduct = duplicateMatch,
            suggestCoverImprovement = suggestCoverImprovement,
            initialCatalogCandidates = pendingCatalogCandidates,
            originalCoverHighResBase64 = pendingCoverHighResBase64,
            capturedAttachments = pendingCapturedAttachments,
            onStylizeWithAi = { highResB64, cb ->
                viewModel.stylizeProductPhotoWithAi(highResB64, cb)
            },
            onEnrichOfficialBrand = { snapshot, cb ->
                viewModel.enrichProductWithOfficialBrand(snapshot, geminiApiKey, cb)
            },
            onMergeWithDuplicate = { existing, addedPacks, scanned ->
                val batchToUpload = pendingCapturedAttachments
                syncFeedbackMessage = "⏳ Subiendo fotos reales y sumando +$addedPacks paquete(s) a '${existing.name}'..."
                syncFeedbackIsError = false
                viewModel.mergeScannedPackagesWithDrivePhotos(
                    context = context,
                    existing = existing,
                    addedPackages = addedPacks,
                    scannedProduct = scanned,
                    capturedAttachments = batchToUpload,
                    googleSheetUrl = googleSheetUrl,
                    onStatus = { msg ->
                        syncFeedbackMessage = msg
                        syncFeedbackIsError = false
                    }
                ) { isSuccess ->
                    syncFeedbackMessage = if (isSuccess) {
                        "✅ Sumados +$addedPacks paquete(s) a '${existing.name}' con fotos reales en Drive"
                    } else {
                        "💾 Sumados +$addedPacks paquete(s) a '${existing.name}' en memoria local"
                    }
                    syncFeedbackIsError = false
                }
                geminiProductToConfirm = null
                pendingProductMissingInfo = null
                pendingCatalogCandidates = emptyList()
                pendingCapturedAttachments = emptyList()
                pendingCoverHighResBase64 = ""
                suggestCoverImprovement = false
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
            },
            onDismiss = {
                geminiProductToConfirm = null
                pendingCatalogCandidates = emptyList()
                pendingCapturedAttachments = emptyList()
                pendingCoverHighResBase64 = ""
                suggestCoverImprovement = false
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
            },
            onScanBackPhoto = { currentSnapshot ->
                geminiProductToConfirm = currentSnapshot
                pendingProductMissingInfo = currentSnapshot
                photoTargetMode = InventoryPhotoMode.BACK_PHOTO
                launchCameraSafe()
            },
            onScanBarcode = {
                photoTargetMode = InventoryPhotoMode.BARCODE_ONLY
                launchCameraSafe()
            },
            onPickCoverFromCamera = { currentSnapshot ->
                geminiProductToConfirm = currentSnapshot
                photoTargetMode = InventoryPhotoMode.COVER_REPLACE_CONFIRM
                launchCameraSafe()
            },
            onPickCoverFromGallery = { currentSnapshot ->
                geminiProductToConfirm = currentSnapshot
                photoTargetMode = InventoryPhotoMode.COVER_REPLACE_CONFIRM
                galleryLauncher.launch("image/*")
            },
            onConfirmWithMedia = { confirmed, selectedCatalogUrl, customCoverHighRes ->
                val batchToUpload = pendingCapturedAttachments
                syncFeedbackMessage = "⏳ Subiendo fotos HD a Google Drive y guardando '${confirmed.name}'..."
                syncFeedbackIsError = false
                viewModel.saveProductWithDrivePhotos(
                    context = context,
                    product = confirmed,
                    selectedCatalogUrl = selectedCatalogUrl,
                    coverHighResBase64 = customCoverHighRes,
                    capturedAttachments = batchToUpload,
                    googleSheetUrl = googleSheetUrl,
                    onStatus = { msg ->
                        syncFeedbackMessage = msg
                        syncFeedbackIsError = false
                    }
                ) { isSuccess ->
                    if (isSuccess) {
                        syncFeedbackMessage = "✅ ¡'${confirmed.name}' guardado con fotos HD en Google Drive y Sheets!"
                        syncFeedbackIsError = false
                    } else {
                        syncFeedbackMessage = "💾 ¡'${confirmed.name}' guardado en memoria local! (Se sincronizará al conectar)"
                        syncFeedbackIsError = false
                    }
                }
                geminiProductToConfirm = null
                pendingProductMissingInfo = null
                pendingCatalogCandidates = emptyList()
                pendingCapturedAttachments = emptyList()
                pendingCoverHighResBase64 = ""
                suggestCoverImprovement = false
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
            },
            onConfirm = { confirmed ->
                syncFeedbackMessage = "⏳ Guardando '${confirmed.name}' y sincronizando con Google Sheets..."
                syncFeedbackIsError = false
                viewModel.addProduct(confirmed, googleSheetUrl) { isSuccess ->
                    if (isSuccess) {
                        syncFeedbackMessage = "✅ ¡'${confirmed.name}' guardado y sincronizado con éxito en Google Sheets!"
                        syncFeedbackIsError = false
                    } else {
                        syncFeedbackMessage = "💾 ¡'${confirmed.name}' guardado en memoria local! (Se sincronizará al conectar)"
                        syncFeedbackIsError = false
                    }
                }
                geminiProductToConfirm = null
                pendingProductMissingInfo = null
                pendingCatalogCandidates = emptyList()
                pendingCapturedAttachments = emptyList()
                pendingCoverHighResBase64 = ""
                suggestCoverImprovement = false
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
            }
        )
    }

    // Ventana de Detalle Completo al tocar un producto en el Mosaico
    selectedProductForDetail?.let { product ->
        ProductDetailDialog(
            product = product,
            pendingNewGalleryPhotos = detailPendingGalleryPhotos,
            onAddGalleryPhotoCamera = {
                photoTargetMode = InventoryPhotoMode.GALLERY_ADD_DETAIL
                launchCameraSafe()
            },
            onAddGalleryPhotoGallery = {
                photoTargetMode = InventoryPhotoMode.GALLERY_ADD_DETAIL
                galleryLauncher.launch("image/*")
            },
            onRemovePendingGalleryPhoto = { removeId ->
                detailPendingGalleryPhotos = detailPendingGalleryPhotos.filterNot { it.id == removeId }
            },
            onDismiss = {
                selectedProductForDetail = null
                detailCoverHighResBase64 = ""
                detailPendingGalleryPhotos = emptyList()
                photoTargetMode = InventoryPhotoMode.MULTI_TRAY
            },
            onPickNewCoverCamera = {
                photoTargetMode = InventoryPhotoMode.COVER_REPLACE_DETAIL
                launchCameraSafe()
            },
            onPickNewCoverGallery = {
                photoTargetMode = InventoryPhotoMode.COVER_REPLACE_DETAIL
                galleryLauncher.launch("image/*")
            },
            onStylizeWithAi = { highResB64, cb ->
                viewModel.stylizeProductPhotoWithAi(highResB64, cb)
            },
            onStylizeUrlWithAi = { imgUrl, cb ->
                viewModel.stylizeProductPhotoFromUrlWithAi(context, imgUrl, cb)
            },
            onEnrichOfficialBrand = { snapshot, cb ->
                viewModel.enrichProductWithOfficialBrand(snapshot, geminiApiKey, cb)
            },
            onUpdateProductWithMedia = { updated, selectedCatalogUrl, customCoverHighRes ->
                val effectiveHighRes = customCoverHighRes.ifBlank { detailCoverHighResBase64 }
                val pendingGalleryBatch = detailPendingGalleryPhotos
                syncFeedbackMessage = "⏳ Guardando foto HD en Google Drive y actualizando '${updated.name}'..."
                syncFeedbackIsError = false
                viewModel.saveProductWithDrivePhotos(
                    context = context,
                    product = updated,
                    selectedCatalogUrl = selectedCatalogUrl,
                    coverHighResBase64 = effectiveHighRes,
                    capturedAttachments = pendingGalleryBatch,
                    googleSheetUrl = googleSheetUrl,
                    onStatus = { msg ->
                        syncFeedbackMessage = msg
                        syncFeedbackIsError = false
                    }
                ) { isSuccess ->
                    if (isSuccess) {
                        syncFeedbackMessage = "✅ ¡'${updated.name}' actualizado con fotos HD en Google Drive y Sheets!"
                        syncFeedbackIsError = false
                    } else {
                        syncFeedbackMessage = "💾 ¡'${updated.name}' actualizado localmente!"
                        syncFeedbackIsError = false
                    }
                }
                detailCoverHighResBase64 = ""
                detailPendingGalleryPhotos = emptyList()
                selectedProductForDetail = null
            },
            onUpdateProduct = { updated ->
                syncFeedbackMessage = "⏳ Sincronizando actualización de '${updated.name}' en Google Sheets..."
                syncFeedbackIsError = false
                viewModel.updateProduct(updated, googleSheetUrl) { isSuccess ->
                    if (isSuccess) {
                        syncFeedbackMessage = "✅ ¡'${updated.name}' actualizado y sincronizado en Google Sheets!"
                        syncFeedbackIsError = false
                    } else {
                        syncFeedbackMessage = "💾 ¡'${updated.name}' actualizado localmente!"
                        syncFeedbackIsError = false
                    }
                }
                detailCoverHighResBase64 = ""
                detailPendingGalleryPhotos = emptyList()
                selectedProductForDetail = null
            },
            onDeleteProduct = { productId ->
                val pName = product.name
                syncFeedbackMessage = "⏳ Eliminando '$pName' en la base de datos..."
                syncFeedbackIsError = false
                viewModel.deleteProduct(productId, googleSheetUrl)
                syncFeedbackMessage = "🗑️ '$pName' eliminado de la base de datos."
                detailCoverHighResBase64 = ""
                detailPendingGalleryPhotos = emptyList()
                selectedProductForDetail = null
            }
        )
    }

    // Diálogo de foto a pantalla completa con zoom (pinch + doble toque + galería real)
    productForFullscreenPhoto?.let { prod ->
        FullscreenZoomableImageDialog(
            title = prod.name,
            primaryPhotoBase64 = prod.photoBase64.ifBlank { prod.rawPhotoBase64 },
            secondaryPhotoBase64 = prod.rawPhotoBase64,
            primaryPhotoUrl = prod.photoUrl,
            secondaryPhotoUrl = prod.rawPhotoUrl,
            primaryLabel = "Catálogo",
            secondaryLabel = "Foto Real",
            galleryPhotos = buildProductGalleryPhotos(prod),
            onDismiss = { productForFullscreenPhoto = null }
        )
    }

    // Diálogo Manual
    if (showAddDialog) {
        AddProductDialog(
            defaultRegisteredBy = activeUser,
            externalPhotoBase64 = addDialogPhotoThumb,
            externalPhotoHighResBase64 = addDialogPhotoHighRes,
            onPickPhotoCamera = {
                photoTargetMode = InventoryPhotoMode.COVER_REPLACE_ADD
                launchCameraSafe()
            },
            onPickPhotoGallery = {
                photoTargetMode = InventoryPhotoMode.COVER_REPLACE_ADD
                galleryLauncher.launch("image/*")
            },
            onStylizeWithAi = { highResB64, cb ->
                viewModel.stylizeProductPhotoWithAi(highResB64, cb)
            },
            onDismiss = {
                showAddDialog = false
                addDialogPhotoThumb = ""
                addDialogPhotoHighRes = ""
            },
            onScanBarcode = {
                showAddDialog = false
                addDialogPhotoThumb = ""
                addDialogPhotoHighRes = ""
                photoTargetMode = InventoryPhotoMode.BARCODE_ONLY
                launchCameraSafe()
            },
            onSaveWithMedia = { newProduct, selectedCatalogUrl, customCoverHighRes ->
                val manualRealBatch = if (addDialogPhotoHighRes.isNotBlank()) {
                    listOf(
                        ScanPhotoAttachment(
                            highResBase64 = addDialogPhotoHighRes,
                            thumbBase64 = addDialogPhotoThumb,
                            role = ScanPhotoRole.FULL_PRODUCT
                        )
                    )
                } else emptyList()
                syncFeedbackMessage = "⏳ Guardando '${newProduct.name}' con foto HD en Google Drive..."
                syncFeedbackIsError = false
                viewModel.saveProductWithDrivePhotos(
                    context = context,
                    product = newProduct,
                    selectedCatalogUrl = selectedCatalogUrl,
                    coverHighResBase64 = customCoverHighRes,
                    capturedAttachments = manualRealBatch,
                    googleSheetUrl = googleSheetUrl,
                    onStatus = { msg ->
                        syncFeedbackMessage = msg
                        syncFeedbackIsError = false
                    }
                ) { isSuccess ->
                    if (isSuccess) {
                        syncFeedbackMessage = "✅ ¡'${newProduct.name}' sincronizado con foto HD en Google Drive y Sheets!"
                        syncFeedbackIsError = false
                    } else {
                        syncFeedbackMessage = "💾 ¡'${newProduct.name}' guardado localmente!"
                        syncFeedbackIsError = false
                    }
                }
                showAddDialog = false
                addDialogPhotoThumb = ""
                addDialogPhotoHighRes = ""
            },
            onSave = { newProduct ->
                syncFeedbackMessage = "⏳ Guardando '${newProduct.name}' y sincronizando con Google Sheets..."
                syncFeedbackIsError = false
                viewModel.addProduct(newProduct, googleSheetUrl) { isSuccess ->
                    if (isSuccess) {
                        syncFeedbackMessage = "✅ ¡'${newProduct.name}' sincronizado con éxito en Google Sheets!"
                        syncFeedbackIsError = false
                    } else {
                        syncFeedbackMessage = "💾 ¡'${newProduct.name}' guardado localmente!"
                        syncFeedbackIsError = false
                    }
                }
                showAddDialog = false
                addDialogPhotoThumb = ""
                addDialogPhotoHighRes = ""
            }
        )
    }
}

/**
 * Tarjeta en formato Mosaico (2 por fila) que muestra la fotografía del producto,
 * su nombre, marca, modelo, talla/etapa, estado y semáforo de seguridad.
 */
@Composable
fun ProductMosaicTile(
    product: BabyProduct,
    onClick: () -> Unit,
    onPhotoClick: () -> Unit = onClick,
    onStatusToggle: () -> Unit,
    onPackageCountChange: (Int) -> Unit = {}
) {
    val maternal = LocalMaternalColors.current
    val thumbBitmap = rememberProductBitmap(
        imageUrl = product.photoUrl,
        fallbackBase64 = product.photoBase64
    )

    val (badgeBg, badgeText) = when (product.status) {
        ProductStatus.PURCHASED -> maternal.successBg to maternal.successText
        ProductStatus.PENDING -> maternal.dangerBg to maternal.dangerText
        ProductStatus.HOSPITAL_PACKED -> maternal.infoBg to maternal.infoText
        ProductStatus.GIFTED -> maternal.momContainer to maternal.momOnContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyPress(pressedScale = 0.97f, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.5.dp)
    ) {
        val isCatalogPhoto = product.photoUrl.isNotBlank() ||
            (product.photoBase64.isNotBlank() && product.photoBase64 != product.rawPhotoBase64)
        val isVenezuelan = product.countryVariant.contains("Venezuela", ignoreCase = true)

        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Miniatura de la Foto del Producto (limpia en Claro y suave en Noche AMOLED)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
                    .background(if (thumbBitmap != null) Color.White else maternal.photoFrameBg)
                    .clickable(enabled = thumbBitmap != null || product.hasAnyPhoto) { onPhotoClick() },
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap.asImageBitmap(),
                        contentDescription = product.name,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text(text = product.category.icon, fontSize = 42.sp)
                }

                // Insignias Superiores Izquierdas: Catálogo Limpio y/o Variante Venezuela
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isCatalogPhoto) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                        ) {
                            Text(
                                text = "✨ Catálogo",
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (isVenezuelan) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFFFF9C4)
                        ) {
                            Text(
                                text = "🇻🇪",
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Insignia de Seguridad en esquina superior derecha
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                ) {
                    Text(
                        text = product.safetyLevel.badgeIcon,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        fontSize = 12.sp
                    )
                }

                // Insignia de Talla / Etapa / Multi-etapa en esquina inferior izquierda
                val isMultiStage = remember(product.id, product.category, product.stageSize, product.usefulUntilAge, product.name) {
                    ProductStageResolver.isMultiStageDurable(product)
                }
                val stageBadgeText = when {
                    product.stageSize.isNotBlank() && isMultiStage -> "${product.stageSize} • ♾️"
                    product.stageSize.isNotBlank() -> product.stageSize
                    isMultiStage -> "♾️ ${ProductStageResolver.stageRangeLabel(product)}"
                    else -> ""
                }
                if (stageBadgeText.isNotBlank()) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = if (isMultiStage && product.stageSize.isBlank()) {
                            maternal.infoText.copy(alpha = 0.88f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                        }
                    ) {
                        Text(
                            text = stageBadgeText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    }
                }

                // Insignias discretas en esquina inferior derecha: contador de fotos reales y zoom
                if (thumbBitmap != null || product.hasAnyPhoto) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (product.galleryPhotoUrls.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Black.copy(alpha = 0.58f)
                            ) {
                                Text(
                                    text = "📸 ${product.galleryPhotoUrls.size}",
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.5f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = "Ver foto grande con zoom",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(13.dp)
                            )
                        }
                    }
                }
            }

            // 2. Datos únicos del producto
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = product.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )

                val uniqueSub = listOf(product.brand, product.model)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                    .ifBlank { product.category.displayName }

                Text(
                    text = uniqueSub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold
                )

                if (product.usefulUntilAge.isNotBlank()) {
                    Text(
                        text = "👕 ${product.usefulUntilAge}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 10.sp
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = product.displayQuantityLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeBg,
                        onClick = onStatusToggle
                    ) {
                        Text(
                            text = product.status.label,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            color = badgeText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            softWrap = false,
                            maxLines = 1
                        )
                    }
                }

                // Precio de Referencia (si existe o si está sin precio)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (product.hasReferencePrice) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = maternal.successBg
                        ) {
                            Text(
                                text = "$${String.format(java.util.Locale.US, "%.2f", product.referencePriceUsd)}",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                color = maternal.successText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                    } else {
                        Text(
                            text = "Sin precio ref.",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (product.referencePriceSource.isNotBlank()) {
                        Text(
                            text = product.referencePriceSource.take(14),
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Control Rápido de Paquetes en Inventario: Stepper (-) y (+)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (product.effectiveUnitsPerPackage > 1) {
                                "${product.packageCount} pqte(s) (${product.effectiveTotalUnits} uds)"
                            } else {
                                "${product.packageCount} unidad(es)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .size(24.dp)
                                    .clickable(enabled = product.packageCount > 1) {
                                        onPackageCountChange(product.packageCount - 1)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Remove,
                                        contentDescription = "Quitar paquete",
                                        tint = if (product.packageCount > 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clickable {
                                        onPackageCountChange(product.packageCount + 1)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Sumar paquete",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "🔍 Ver riesgos e ingredientes",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun getDeterministicCameraUri(context: Context): Uri {
    return ImageCaptureHelper.createCameraTempUri(context, "capture_gemini")
}
