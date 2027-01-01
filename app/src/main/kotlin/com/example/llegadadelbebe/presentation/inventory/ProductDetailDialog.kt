package com.example.llegadadelbebe.presentation.inventory

import com.example.llegadadelbebe.core.ui.FormattedMarkdownText
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.llegadadelbebe.core.storage.LocalPreferences
import com.example.llegadadelbebe.core.util.StudioEnhancedPhoto
import com.example.llegadadelbebe.core.util.rememberProductBitmap
import com.example.llegadadelbebe.data.remote.CatalogImageFetcher.CatalogImageCandidate
import com.example.llegadadelbebe.data.remote.FarmatodoApiClient
import com.example.llegadadelbebe.domain.model.FarmatodoProductBenchmark
import java.util.Locale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.llegadadelbebe.data.remote.CatalogImageFetcher
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ProductSafetyLevel
import com.example.llegadadelbebe.domain.model.ProductStatus
import kotlinx.coroutines.launch

/**
 * Vista de detalle completa de un producto al tocar su tarjeta en el mosaico.
 * Muestra su fotografía, marca, modelo, semáforo de seguridad, riesgos/alérgenos,
 * ingredientes, origen, vencimiento y consejos pediátricos de Gemini 3.8.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductDetailDialog(
    product: BabyProduct,
    onDismiss: () -> Unit,
    pendingNewGalleryPhotos: List<ScanPhotoAttachment> = emptyList(),
    onAddGalleryPhotoCamera: (() -> Unit)? = null,
    onAddGalleryPhotoGallery: (() -> Unit)? = null,
    onRemovePendingGalleryPhoto: ((String) -> Unit)? = null,
    onPickNewCoverCamera: (() -> Unit)? = null,
    onPickNewCoverGallery: (() -> Unit)? = null,
    onStylizeWithAi: ((String, (Result<StudioEnhancedPhoto>) -> Unit) -> Unit)? = null,
    onStylizeUrlWithAi: ((String, (Result<StudioEnhancedPhoto>) -> Unit) -> Unit)? = null,
    onEnrichOfficialBrand: ((BabyProduct, (BabyProduct, List<CatalogImageCandidate>, String) -> Unit) -> Unit)? = null,
    onUpdateProductWithMedia: ((BabyProduct, String, String) -> Unit)? = null,
    onUpdateProduct: (BabyProduct) -> Unit,
    onDeleteProduct: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val bcvRate = remember { LocalPreferences(context).getLastBcvRate().coerceAtLeast(1.0) }

    val effectiveUnits = remember(product.id) { product.effectiveUnitsPerPackage }
    var packageCount by remember(product.id) { mutableIntStateOf(product.packageCount.coerceAtLeast(1)) }
    var status by remember(product.id) { mutableStateOf(product.status) }
    var confirmDelete by remember { mutableStateOf(false) }

    var referencePriceUsd by remember(product.id, product.referencePriceUsd) {
        mutableStateOf(product.referencePriceUsd)
    }
    var referencePriceSource by remember(product.id, product.referencePriceSource) {
        mutableStateOf(product.referencePriceSource)
    }
    var priceInputUsd by remember(product.id, product.referencePriceUsd) {
        mutableStateOf(product.referencePriceUsd?.let { String.format(Locale.US, "%.2f", it) } ?: "")
    }
    var priceInputVes by remember(product.id, product.referencePriceUsd) {
        mutableStateOf(product.referencePriceUsd?.let { String.format(Locale.US, "%.2f", it * bcvRate) } ?: "")
    }
    var isSearchingFarmatodo by remember { mutableStateOf(false) }
    var farmatodoMatch by remember { mutableStateOf<FarmatodoProductBenchmark?>(null) }
    var farmatodoSearchMessage by remember { mutableStateOf("") }

    var currentPhotoBase64 by remember(product.id, product.photoBase64) { mutableStateOf(product.photoBase64) }
    var currentPhotoUrl by remember(product.id, product.photoUrl) { mutableStateOf(product.photoUrl) }
    var currentGalleryUrls by remember(product.id, product.galleryPhotoUrls) { mutableStateOf(product.galleryPhotoUrls) }
    var customCoverHighResBase64 by remember(product.id) { mutableStateOf("") }
    var isStylizingWithAi by remember { mutableStateOf(false) }
    var isEnrichingOfficial by remember { mutableStateOf(false) }
    var enrichedProductState by remember(product.id) { mutableStateOf(product) }
    var stylizeStatus by remember { mutableStateOf<String?>(null) }
    var isShowingRawPhoto by remember { mutableStateOf(false) }
    val rawPhotoBase64 = product.rawPhotoBase64
    val rawPhotoUrl = product.rawPhotoUrl

    var isSearchingCatalogImage by remember { mutableStateOf(false) }
    var searchCandidates by remember { mutableStateOf<List<CatalogImageCandidate>>(emptyList()) }
    var showCandidatesRow by remember { mutableStateOf(false) }
    var showFullscreenPhoto by remember { mutableStateOf(false) }
    var fullscreenInitialIndex by remember { mutableIntStateOf(0) }

    val activeUrlToDisplay = if (isShowingRawPhoto && rawPhotoUrl.isNotBlank()) rawPhotoUrl else currentPhotoUrl
    val activePhotoToDisplay = if (isShowingRawPhoto && rawPhotoBase64.isNotBlank()) rawPhotoBase64 else currentPhotoBase64
    val decodedBitmap = rememberProductBitmap(
        imageUrl = activeUrlToDisplay,
        fallbackBase64 = activePhotoToDisplay
    )

    val detailGalleryPhotos = remember(
        currentPhotoUrl,
        currentPhotoBase64,
        currentGalleryUrls,
        pendingNewGalleryPhotos,
        rawPhotoUrl,
        rawPhotoBase64
    ) {
        val list = mutableListOf<FullscreenGalleryPhoto>()
        val seenUrls = mutableSetOf<String>()
        val seenB64 = mutableSetOf<String>()

        if (currentPhotoUrl.isNotBlank() || currentPhotoBase64.isNotBlank()) {
            val isCat = currentPhotoUrl.isNotBlank() && (
                (rawPhotoUrl.isNotBlank() && currentPhotoUrl != rawPhotoUrl) ||
                    (currentGalleryUrls.isNotEmpty() && currentPhotoUrl !in currentGalleryUrls)
                ) || (currentPhotoBase64.isNotBlank() && currentPhotoBase64 != rawPhotoBase64)
            list.add(
                FullscreenGalleryPhoto(
                    label = if (isCat) "Catálogo" else "Portada",
                    imageUrl = currentPhotoUrl,
                    base64 = currentPhotoBase64
                )
            )
            if (currentPhotoUrl.isNotBlank()) seenUrls.add(currentPhotoUrl)
            if (currentPhotoBase64.isNotBlank()) seenB64.add(currentPhotoBase64)
        }
        currentGalleryUrls.forEachIndexed { idx, gUrl ->
            if (gUrl.isNotBlank() && gUrl !in seenUrls) {
                list.add(FullscreenGalleryPhoto(label = "Real ${idx + 1}", imageUrl = gUrl))
                seenUrls.add(gUrl)
            }
        }
        pendingNewGalleryPhotos.forEachIndexed { idx, att ->
            val b64 = att.highResBase64.ifBlank { att.thumbBase64 }
            if (b64.isNotBlank() && b64 !in seenB64) {
                list.add(FullscreenGalleryPhoto(label = "Nueva ${idx + 1}", base64 = b64))
                seenB64.add(b64)
            }
        }
        val rawAlready = (rawPhotoUrl.isNotBlank() && rawPhotoUrl in seenUrls) ||
            (rawPhotoUrl.isBlank() && rawPhotoBase64.isNotBlank() && rawPhotoBase64 in seenB64)
        if ((rawPhotoUrl.isNotBlank() || rawPhotoBase64.isNotBlank()) && !rawAlready) {
            list.add(FullscreenGalleryPhoto(label = "Foto Real", imageUrl = rawPhotoUrl, base64 = rawPhotoBase64))
        }
        list
    }

    val isCatalogActive = currentPhotoUrl.isNotBlank() || (currentPhotoBase64.isNotBlank() && currentPhotoBase64 != rawPhotoBase64)

    val safetyColor = when (product.safetyLevel) {
        ProductSafetyLevel.SAFE -> Color(0xFF2E7D32)
        ProductSafetyLevel.CAUTION -> Color(0xFFEF6C00)
        ProductSafetyLevel.WARNING -> Color(0xFFC62828)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Encabezado Visual / Fotografía del Producto (Estilo Catálogo E-Commerce)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            RoundedCornerShape(18.dp)
                        )
                        .clickable(enabled = decodedBitmap != null || detailGalleryPhotos.isNotEmpty()) {
                            fullscreenInitialIndex = 0
                            showFullscreenPhoto = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (decodedBitmap != null) {
                        Image(
                            bitmap = decodedBitmap.asImageBitmap(),
                            contentDescription = product.name,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = product.category.icon, fontSize = 54.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = product.category.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Insignia Superior Izquierda: Catálogo vs Cámara
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isCatalogActive && !isShowingRawPhoto) MaterialTheme.colorScheme.primary else Color(0xFF546E7A)
                    ) {
                        Text(
                            text = if (isCatalogActive && !isShowingRawPhoto) "✨ Foto Catálogo Limpio" else "📷 Foto Tomada",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }

                    // Insignia flotante de Seguridad Pediátrica
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = safetyColor
                    ) {
                        Text(
                            text = "${product.safetyLevel.badgeIcon} ${product.safetyLevel.label}",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    if (decodedBitmap != null) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = Color.Black.copy(alpha = 0.55f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = "Ver foto grande con zoom",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }

                if (showFullscreenPhoto && detailGalleryPhotos.isNotEmpty()) {
                    FullscreenZoomableImageDialog(
                        title = product.name,
                        primaryPhotoBase64 = currentPhotoBase64.ifBlank { rawPhotoBase64 },
                        secondaryPhotoBase64 = rawPhotoBase64,
                        primaryPhotoUrl = currentPhotoUrl,
                        secondaryPhotoUrl = rawPhotoUrl,
                        primaryLabel = "Catálogo",
                        secondaryLabel = "Cámara",
                        galleryPhotos = detailGalleryPhotos,
                        initialIndex = fullscreenInitialIndex,
                        onDismiss = { showFullscreenPhoto = false }
                    )
                }

                // Galería editable de fotos reales (siempre visible para ver o añadir fotos reales)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "📸 Galería de fotos reales (${currentGalleryUrls.size + pendingNewGalleryPhotos.size})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (onAddGalleryPhotoCamera != null) {
                                    OutlinedButton(
                                        onClick = onAddGalleryPhotoCamera,
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("+ 📷", fontSize = 11.sp)
                                    }
                                }
                                if (onAddGalleryPhotoGallery != null) {
                                    OutlinedButton(
                                        onClick = onAddGalleryPhotoGallery,
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("+ 🖼️", fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        if (currentGalleryUrls.isEmpty() && pendingNewGalleryPhotos.isEmpty()) {
                            Text(
                                text = "Sin fotos reales aún. Si el color del catálogo varía, agrega aquí las fotos reales del producto.",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                currentGalleryUrls.forEach { gUrl ->
                                    val gBmp = rememberProductBitmap(imageUrl = gUrl, fallbackBase64 = "")
                                    val isCurrentCover = currentPhotoUrl == gUrl
                                    val gIdx = detailGalleryPhotos.indexOfFirst { it.imageUrl == gUrl }.coerceAtLeast(0)
                                    Surface(
                                        modifier = Modifier.width(78.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.White,
                                        border = BorderStroke(
                                            if (isCurrentCover) 2.dp else 1.dp,
                                            if (isCurrentCover) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Column {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(62.dp)
                                                    .clickable {
                                                        fullscreenInitialIndex = gIdx
                                                        showFullscreenPhoto = true
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (gBmp != null) {
                                                    Image(
                                                        bitmap = gBmp.asImageBitmap(),
                                                        contentDescription = "Foto real",
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(2.dp),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                } else {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                }
                                                Surface(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(2.dp)
                                                        .size(18.dp)
                                                        .clickable {
                                                            currentGalleryUrls = currentGalleryUrls.filterNot { it == gUrl }
                                                        },
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = Color.Black.copy(alpha = 0.6f)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text("✕", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        currentPhotoUrl = gUrl
                                                        currentPhotoBase64 = ""
                                                        customCoverHighResBase64 = ""
                                                        isShowingRawPhoto = false
                                                    },
                                                color = if (isCurrentCover) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                            ) {
                                                Text(
                                                    text = if (isCurrentCover) "✓ Portada" else "Portada",
                                                    modifier = Modifier.padding(vertical = 2.dp),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isCurrentCover) Color.White else MaterialTheme.colorScheme.primary,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                pendingNewGalleryPhotos.forEach { att ->
                                    val attBmp = remember(att.thumbBase64) { decodeBase64ToBitmap(att.thumbBase64) }
                                    val isCurrentCover = currentPhotoUrl.isBlank() && currentPhotoBase64 == att.thumbBase64
                                    val attFullB64 = att.highResBase64.ifBlank { att.thumbBase64 }
                                    val pIdx = detailGalleryPhotos.indexOfFirst { it.base64 == attFullB64 }.coerceAtLeast(0)
                                    Surface(
                                        modifier = Modifier.width(78.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.White,
                                        border = BorderStroke(
                                            if (isCurrentCover) 2.dp else 1.dp,
                                            if (isCurrentCover) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                                        )
                                    ) {
                                        Column {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(62.dp)
                                                    .clickable {
                                                        fullscreenInitialIndex = pIdx
                                                        showFullscreenPhoto = true
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (attBmp != null) {
                                                    Image(
                                                        bitmap = attBmp.asImageBitmap(),
                                                        contentDescription = "Foto nueva",
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(2.dp),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                }
                                                Surface(
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .padding(2.dp),
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = MaterialTheme.colorScheme.tertiary
                                                ) {
                                                    Text(
                                                        text = "Nueva",
                                                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                                                        fontSize = 8.sp,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                if (onRemovePendingGalleryPhoto != null) {
                                                    Surface(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(2.dp)
                                                            .size(18.dp)
                                                            .clickable { onRemovePendingGalleryPhoto(att.id) },
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = Color.Black.copy(alpha = 0.6f)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Text("✕", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            }
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        currentPhotoBase64 = att.thumbBase64
                                                        currentPhotoUrl = ""
                                                        customCoverHighResBase64 = att.highResBase64.ifBlank { att.thumbBase64 }
                                                        isShowingRawPhoto = false
                                                    },
                                                color = if (isCurrentCover) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                            ) {
                                                Text(
                                                    text = if (isCurrentCover) "✓ Portada" else "Portada",
                                                    modifier = Modifier.padding(vertical = 2.dp),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isCurrentCover) Color.White else MaterialTheme.colorScheme.primary,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!stylizeStatus.isNullOrBlank()) {
                    Text(
                        text = stylizeStatus ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Selector de Imagen y Botón de Búsqueda de Catálogo (Farmatodo + Locatel + Web) / Reemplazo de portada
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if ((rawPhotoUrl.isNotBlank() && currentPhotoUrl != rawPhotoUrl) ||
                        (rawPhotoBase64.isNotBlank() && currentPhotoBase64.isNotBlank() && currentPhotoBase64 != rawPhotoBase64)
                    ) {
                        FilterChip(
                            selected = !isShowingRawPhoto,
                            onClick = { isShowingRawPhoto = false },
                            label = { Text("✨ Catálogo", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = isShowingRawPhoto,
                            onClick = { isShowingRawPhoto = true },
                            label = { Text("📷 Cámara", fontSize = 11.sp) }
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (!isSearchingCatalogImage) {
                                isSearchingCatalogImage = true
                                coroutineScope.launch {
                                    val found = CatalogImageFetcher.searchCatalogCandidates(
                                        name = product.name,
                                        brand = product.brand,
                                        model = product.model,
                                        barcode = product.barcode,
                                        maxTotal = 12
                                    )
                                    searchCandidates = found
                                    showCandidatesRow = found.isNotEmpty()
                                    isSearchingCatalogImage = false
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        if (isSearchingCatalogImage) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text("🔍 Buscar catálogo", fontSize = 11.sp)
                    }

                    if (onEnrichOfficialBrand != null) {
                        OutlinedButton(
                            onClick = {
                                if (!isEnrichingOfficial) {
                                    isEnrichingOfficial = true
                                    stylizeStatus = "🌐 Buscando en Google y página oficial de la marca..."
                                    onEnrichOfficialBrand(enrichedProductState) { enriched, foundCandidates, statusMsg ->
                                        isEnrichingOfficial = false
                                        enrichedProductState = enriched
                                        if (foundCandidates.isNotEmpty()) {
                                            searchCandidates = (foundCandidates + searchCandidates).distinctBy { it.imageUrl }
                                            showCandidatesRow = true
                                        }
                                        stylizeStatus = statusMsg
                                    }
                                }
                            },
                            enabled = !isEnrichingOfficial,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            if (isEnrichingOfficial) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text("🌐 Ficha oficial", fontSize = 11.sp)
                        }
                    }

                    val sourceForAiB64 = pendingNewGalleryPhotos.firstOrNull()?.highResBase64?.takeIf { it.isNotBlank() }
                        ?: rawPhotoBase64.ifBlank { currentPhotoBase64 }
                    val sourceForAiUrl = currentGalleryUrls.firstOrNull().orEmpty()
                        .ifBlank { rawPhotoUrl.ifBlank { currentPhotoUrl } }
                    val canStylize = (onStylizeWithAi != null && sourceForAiB64.isNotBlank()) ||
                        (onStylizeUrlWithAi != null && sourceForAiUrl.isNotBlank())
                    if (canStylize) {
                        Button(
                            onClick = {
                                if (!isStylizingWithAi) {
                                    isStylizingWithAi = true
                                    stylizeStatus = "🪄 Quitando fondo con IA..."
                                    val handleResult: (Result<StudioEnhancedPhoto>) -> Unit = { res ->
                                        isStylizingWithAi = false
                                        if (res.isSuccess) {
                                            val enhanced = res.getOrThrow()
                                            currentPhotoBase64 = enhanced.thumbBase64
                                            currentPhotoUrl = ""
                                            customCoverHighResBase64 = enhanced.highResBase64
                                            isShowingRawPhoto = false
                                            stylizeStatus = "✨ Fondo eliminado — toca Guardar y Cerrar para subir a Drive"
                                        } else {
                                            stylizeStatus = res.exceptionOrNull()?.message ?: "No se pudo estilizar la foto."
                                        }
                                    }
                                    if (onStylizeWithAi != null && sourceForAiB64.isNotBlank()) {
                                        onStylizeWithAi(sourceForAiB64, handleResult)
                                    } else if (onStylizeUrlWithAi != null && sourceForAiUrl.isNotBlank()) {
                                        onStylizeUrlWithAi(sourceForAiUrl, handleResult)
                                    }
                                }
                            },
                            enabled = !isStylizingWithAi,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("🪄 Quitar fondo IA", fontSize = 11.sp)
                        }
                    }

                    if (onPickNewCoverCamera != null) {
                        OutlinedButton(
                            onClick = onPickNewCoverCamera,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("📷 Portada", fontSize = 11.sp)
                        }
                    }

                    if (onPickNewCoverGallery != null) {
                        OutlinedButton(
                            onClick = onPickNewCoverGallery,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("🖼️ Galería", fontSize = 11.sp)
                        }
                    }
                }

                // Galería de candidatos multi-tienda encontrados si se buscó
                if (showCandidatesRow && searchCandidates.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Toca para aplicar portada de catálogo (Farmatodo + Locatel + Web):",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                searchCandidates.forEach { candidate ->
                                    val bmp = remember(candidate.thumbBase64) { decodeBase64ToBitmap(candidate.thumbBase64) }
                                    val isSelected = currentPhotoUrl == candidate.imageUrl || currentPhotoBase64 == candidate.thumbBase64
                                    if (bmp != null) {
                                        Surface(
                                            modifier = Modifier
                                                .width(82.dp)
                                                .clickable {
                                                    currentPhotoBase64 = candidate.thumbBase64
                                                    currentPhotoUrl = candidate.imageUrl
                                                    customCoverHighResBase64 = ""
                                                    isShowingRawPhoto = false
                                                    showCandidatesRow = false
                                                },
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color.White,
                                            border = BorderStroke(
                                                if (isSelected) 2.dp else 1.dp,
                                                if (isSelected) MaterialTheme.colorScheme.primary else Color.LightGray
                                            )
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(66.dp)
                                                        .padding(4.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Image(
                                                        bitmap = bmp.asImageBitmap(),
                                                        contentDescription = candidate.title,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        contentScale = ContentScale.Fit
                                                    )
                                                }
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                                                ) {
                                                    Text(
                                                        text = candidate.source,
                                                        modifier = Modifier.padding(2.dp),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Nombre, Marca, Modelo y Talla que lo hacen único
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = product.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    val uniqueIdentity = listOf(
                        product.brand.takeIf { it.isNotBlank() }?.let { "Marca: $it" },
                        product.model.takeIf { it.isNotBlank() }?.let { "Modelo: $it" },
                        product.stageSize.takeIf { it.isNotBlank() }?.let { "Talla/Etapa: $it" }
                    ).filterNotNull().joinToString(" • ")

                    if (uniqueIdentity.isNotBlank()) {
                        Text(
                            text = uniqueIdentity,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    val originAndExp = listOf(
                        product.manufacturedIn.takeIf { it.isNotBlank() }?.let { "🏭 Origen: $it" },
                        product.expirationDate.takeIf { it.isNotBlank() && it != "N/A" }?.let { "📅 Vence: $it" },
                        product.registeredBy.takeIf { it.isNotBlank() }?.let { "👤 Por: $it" }
                    ).filterNotNull().joinToString(" • ")

                    if (originAndExp.isNotBlank()) {
                        Text(
                            text = originAndExp,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Código de Barra y Variante Regional
                    if (product.barcode.isNotBlank() || product.countryVariant.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                        ) {
                            Text(
                                text = "🏷️ " + listOf(product.barcode.takeIf { it.isNotBlank() }, product.countryVariant.takeIf { it.isNotBlank() }).filterNotNull().joinToString(" • "),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    // Ropita: Edad Útil Estimada
                    if (product.usefulUntilAge.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                        ) {
                            Text(
                                text = "👕 Edad Útil: ${product.usefulUntilAge}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }

                    // Cantidad en Paquetes y Unidades
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    ) {
                        Text(
                            text = "📦 Cantidad: ${product.displayQuantityLabel}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // 3. Riesgos, Alérgenos y Advertencias (Gemini 3.8)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = safetyColor.copy(alpha = 0.12f)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "⚠️ Riesgos, Alérgenos y Precauciones (Gemini 3.8)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = safetyColor
                        )
                        Text(
                            text = product.risksAndWarnings.ifBlank {
                                "Sin riesgos dermatológicos ni alertas especiales reportadas para recién nacidos."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // 4. Ingredientes y Composición
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "🌿 Ingredientes / Composición Material",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = product.ingredients.ifBlank {
                                "No especificados en la etiqueta registrada."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // 5. Opinión y Recomendación de Uso (Gemini 3.8)
                if (product.geminiOpinion.isNotBlank() || product.notes.isNotBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "💡 Recomendación Pediátrica e Información Relevante",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (product.geminiOpinion.isNotBlank()) {
                                FormattedMarkdownText(
                                    text = product.geminiOpinion,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (product.notes.isNotBlank()) {
                                Text(
                                    text = "📝 Nota familiar: ${product.notes}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // 6. Control de Paquetes en Inventario (Suma Rápida y Conteo Exacto)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "📦 Cantidad de Paquetes en Inventario",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (effectiveUnits > 1) {
                                "Cada paquete contiene $effectiveUnits unidades"
                            } else {
                                "Artículo individual / por unidad"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Button(
                                onClick = { if (packageCount > 1) packageCount-- },
                                enabled = packageCount > 1,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("-", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "$packageCount paquete${if (packageCount > 1) "s" else ""}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Button(
                                onClick = { packageCount++ },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("+", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (effectiveUnits > 1) {
                            val calculatedUnits = packageCount * effectiveUnits
                            Text(
                                text = "Total en inventario: $packageCount paquete(s) × $effectiveUnits uds = $calculatedUnits unidades",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // 7. Estado del Producto
                Text(
                    text = "Estado en el Inventario:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProductStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st.label, fontSize = 12.sp) }
                        )
                    }
                }

                // 8. Precio de Referencia (Opcional - Nunca Inventado)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🏷️ Precio de Referencia",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (referencePriceUsd != null && referencePriceUsd!! > 0.0) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFE8F5E9)
                                ) {
                                    Text(
                                        text = "$${String.format(Locale.US, "%.2f", referencePriceUsd)} USD",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        color = Color(0xFF2E7D32),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            } else {
                                Text(
                                    text = "Sin precio (en blanco)",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (referencePriceSource.isNotBlank()) {
                            Text(
                                text = "Fuente: $referencePriceSource",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            com.example.llegadadelbebe.core.ui.BabyTextField(
                                value = priceInputUsd,
                                onValueChange = { input ->
                                    priceInputUsd = input
                                    val parsed = input.toDoubleOrNull()
                                    if (parsed != null && parsed > 0.0) {
                                        referencePriceUsd = parsed
                                        if (referencePriceSource.isBlank() || referencePriceSource == "Sin precio") {
                                            referencePriceSource = "Cargado por usuario"
                                        }
                                        priceInputVes = String.format(Locale.US, "%.2f", parsed * bcvRate)
                                    } else if (input.isBlank()) {
                                        referencePriceUsd = null
                                        referencePriceSource = ""
                                        priceInputVes = ""
                                    }
                                },
                                label = "Precio USD ($)",
                                placeholder = "Ej: 24.50",
                                prefixText = "$",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )

                            com.example.llegadadelbebe.core.ui.BabyTextField(
                                value = priceInputVes,
                                onValueChange = { input ->
                                    priceInputVes = input
                                    val parsed = input.toDoubleOrNull()
                                    if (parsed != null && parsed > 0.0) {
                                        val usd = parsed / bcvRate
                                        referencePriceUsd = usd
                                        if (referencePriceSource.isBlank() || referencePriceSource == "Sin precio") {
                                            referencePriceSource = "Cargado por usuario"
                                        }
                                        priceInputUsd = String.format(Locale.US, "%.2f", usd)
                                    } else if (input.isBlank()) {
                                        referencePriceUsd = null
                                        referencePriceSource = ""
                                        priceInputUsd = ""
                                    }
                                },
                                label = "Precio Bs (BCV)",
                                placeholder = "Ej: 2150",
                                prefixText = "Bs",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    isSearchingFarmatodo = true
                                    farmatodoSearchMessage = "Buscando en Farmatodo Venezuela..."
                                    coroutineScope.launch {
                                        val benchmark = FarmatodoApiClient().lookupBenchmark(
                                            barcode = product.barcode,
                                            productName = product.name,
                                            brand = product.brand,
                                            bcvRate = bcvRate
                                        )
                                        isSearchingFarmatodo = false
                                        if (benchmark != null) {
                                            farmatodoMatch = benchmark
                                            farmatodoSearchMessage = ""
                                        } else {
                                            farmatodoSearchMessage = "No se halló en Farmatodo con ese nombre/código."
                                        }
                                    }
                                },
                                enabled = !isSearchingFarmatodo,
                                modifier = Modifier.weight(1.2f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                if (isSearchingFarmatodo) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text("🔍 Buscar en Farmatodo", fontSize = 11.sp)
                            }

                            if (referencePriceUsd != null) {
                                OutlinedButton(
                                    onClick = {
                                        referencePriceUsd = null
                                        referencePriceSource = ""
                                        priceInputUsd = ""
                                        priceInputVes = ""
                                        farmatodoMatch = null
                                        farmatodoSearchMessage = ""
                                    },
                                    modifier = Modifier.weight(0.8f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Quitar", fontSize = 11.sp)
                                }
                            }
                        }

                        if (farmatodoSearchMessage.isNotBlank()) {
                            Text(
                                text = farmatodoSearchMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        farmatodoMatch?.let { match ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "💊 Farmatodo: ${match.name}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Precio oficial: $${String.format(Locale.US, "%.2f", match.effectivePriceUsd)} USD (Bs. ${String.format(Locale.US, "%.2f", match.effectivePriceVes)})",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Button(
                                        onClick = {
                                            val price = match.effectivePriceUsd
                                            referencePriceUsd = price
                                            referencePriceSource = "Farmatodo Oficial"
                                            priceInputUsd = String.format(Locale.US, "%.2f", price)
                                            priceInputVes = String.format(Locale.US, "%.2f", price * bcvRate)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth().height(36.dp)
                                    ) {
                                        Text("Usar este precio de Farmatodo", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // 9. Botones de Acción (Eliminar y Guardar)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (confirmDelete) {
                                onDeleteProduct(product.id)
                            } else {
                                confirmDelete = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color(0xFFC62828)
                        )
                    ) {
                        Text(if (confirmDelete) "⚠️ Confirmar Borrar" else "🗑️ Eliminar")
                    }

                    Button(
                        onClick = {
                            val totalUnits = packageCount * effectiveUnits
                            val updatedProd = enrichedProductState.copy(
                                packageCount = packageCount,
                                unitsPerPackage = effectiveUnits,
                                quantityCurrent = totalUnits,
                                quantityTarget = totalUnits,
                                status = status,
                                photoBase64 = currentPhotoBase64,
                                photoUrl = currentPhotoUrl,
                                galleryPhotoUrls = currentGalleryUrls,
                                referencePriceUsd = referencePriceUsd,
                                referencePriceSource = referencePriceSource,
                                updatedAt = System.currentTimeMillis()
                            )
                            if (onUpdateProductWithMedia != null) {
                                onUpdateProductWithMedia(updatedProd, currentPhotoUrl, customCoverHighResBase64)
                            } else {
                                onUpdateProduct(updatedProd)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Guardar y Cerrar")
                    }
                }
            }
        }
    }
}

fun decodeBase64ToBitmap(base64Str: String): android.graphics.Bitmap? {
    return com.example.llegadadelbebe.core.ui.ImageBitmapCache.decodeBase64ToBitmap(base64Str)
}
