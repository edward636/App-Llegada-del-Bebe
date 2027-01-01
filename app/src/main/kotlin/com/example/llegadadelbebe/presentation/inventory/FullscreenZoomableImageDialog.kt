package com.example.llegadadelbebe.presentation.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.llegadadelbebe.core.util.rememberProductBitmap
import com.example.llegadadelbebe.domain.model.BabyProduct
import java.util.Locale

data class FullscreenGalleryPhoto(
    val label: String,
    val imageUrl: String = "",
    val base64: String = ""
)

/**
 * Construye la lista deduplicada de fotos para el visor a pantalla completa:
 * 1) Portada (etiquetada "Catálogo" si difiere de la foto real o galería, sino "Portada").
 * 2) Todas las fotos reales de `galleryPhotoUrls` ("Real 1", "Real 2", ...).
 * 3) `rawPhotoUrl` / `rawPhotoBase64` como "Foto Real" solo si no está ya incluida.
 */
internal fun buildProductGalleryPhotos(product: BabyProduct): List<FullscreenGalleryPhoto> {
    val result = mutableListOf<FullscreenGalleryPhoto>()
    val seenUrls = mutableSetOf<String>()
    val seenBase64 = mutableSetOf<String>()

    val coverUrl = product.photoUrl.trim()
    val coverB64 = product.photoBase64.trim()
    val rawUrl = product.rawPhotoUrl.trim()
    val rawB64 = product.rawPhotoBase64.trim()
    val galleryUrls = product.galleryPhotoUrls.map { it.trim() }.filter { it.isNotBlank() }

    if (coverUrl.isNotBlank() || coverB64.isNotBlank()) {
        val isCatalogCover = when {
            coverUrl.isNotBlank() -> (rawUrl.isNotBlank() && coverUrl != rawUrl) ||
                (galleryUrls.isNotEmpty() && coverUrl !in galleryUrls) ||
                (rawB64.isNotBlank() && coverB64.isNotBlank() && coverB64 != rawB64)
            else -> rawB64.isNotBlank() && coverB64 != rawB64
        }
        result.add(
            FullscreenGalleryPhoto(
                label = if (isCatalogCover) "Catálogo" else "Portada",
                imageUrl = coverUrl,
                base64 = coverB64
            )
        )
        if (coverUrl.isNotBlank()) seenUrls.add(coverUrl)
        if (coverB64.isNotBlank()) seenBase64.add(coverB64)
    }

    var realCounter = 1
    for (gUrl in galleryUrls) {
        if (gUrl !in seenUrls) {
            result.add(
                FullscreenGalleryPhoto(
                    label = "Real $realCounter",
                    imageUrl = gUrl
                )
            )
            seenUrls.add(gUrl)
            realCounter++
        }
    }

    val rawAlreadyPresent = (rawUrl.isNotBlank() && rawUrl in seenUrls) ||
        (rawUrl.isBlank() && rawB64.isNotBlank() && rawB64 in seenBase64)
    if ((rawUrl.isNotBlank() || rawB64.isNotBlank()) && !rawAlreadyPresent) {
        result.add(
            FullscreenGalleryPhoto(
                label = "Foto Real",
                imageUrl = rawUrl,
                base64 = rawB64
            )
        )
    }

    return result
}

/**
 * Visor modal a pantalla completa con zoom por pellizco (pinch-to-zoom 1×–5×),
 * doble toque (alterna 1× ↔ 2.5×), paneo acotado y galería navegable entre portada y fotos reales.
 */
@Composable
fun FullscreenZoomableImageDialog(
    title: String,
    primaryPhotoBase64: String,
    secondaryPhotoBase64: String = "",
    primaryPhotoUrl: String = "",
    secondaryPhotoUrl: String = "",
    primaryLabel: String = "Catálogo",
    secondaryLabel: String = "Foto Real",
    galleryPhotos: List<FullscreenGalleryPhoto> = emptyList(),
    initialIndex: Int = 0,
    onDismiss: () -> Unit
) {
    val resolvedPhotos = remember(
        galleryPhotos,
        primaryPhotoUrl,
        primaryPhotoBase64,
        secondaryPhotoUrl,
        secondaryPhotoBase64,
        primaryLabel,
        secondaryLabel
    ) {
        if (galleryPhotos.isNotEmpty()) {
            galleryPhotos
        } else {
            val list = mutableListOf<FullscreenGalleryPhoto>()
            if (primaryPhotoUrl.isNotBlank() || primaryPhotoBase64.isNotBlank()) {
                list.add(
                    FullscreenGalleryPhoto(
                        label = primaryLabel,
                        imageUrl = primaryPhotoUrl,
                        base64 = primaryPhotoBase64
                    )
                )
            }
            val hasSecondary = (secondaryPhotoUrl.isNotBlank() && secondaryPhotoUrl != primaryPhotoUrl) ||
                (secondaryPhotoBase64.isNotBlank() && secondaryPhotoBase64 != primaryPhotoBase64)
            if (hasSecondary) {
                list.add(
                    FullscreenGalleryPhoto(
                        label = secondaryLabel,
                        imageUrl = secondaryPhotoUrl,
                        base64 = secondaryPhotoBase64
                    )
                )
            }
            list
        }
    }

    var selectedIndex by remember(resolvedPhotos, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (resolvedPhotos.size - 1).coerceAtLeast(0)))
    }

    val activePhoto = resolvedPhotos.getOrNull(selectedIndex)
    val activeUrl = activePhoto?.imageUrl.orEmpty()
    val activeBase64 = activePhoto?.base64.orEmpty()
    val bitmap = rememberProductBitmap(imageUrl = activeUrl, fallbackBase64 = activeBase64)

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(selectedIndex, activeUrl, activeBase64) {
        scale = 1f
        offset = Offset.Zero
    }

    fun clampOffset(targetScale: Float, candidate: Offset): Offset {
        if (targetScale <= 1.02f || containerSize.width == 0 || containerSize.height == 0) {
            return Offset.Zero
        }
        val maxX = ((targetScale - 1f) * containerSize.width) / 2f
        val maxY = ((targetScale - 1f) * containerSize.height) / 2f
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Lienzo interactivo de la imagen con zoom y desplazamiento
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { containerSize = it }
                    .pointerInput(selectedIndex, activeBase64, activeUrl) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                    offset = Offset.Zero
                                }
                            }
                        )
                    }
                    .pointerInput(selectedIndex, activeBase64, activeUrl) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset = if (newScale > 1.02f) {
                                clampOffset(newScale, offset + pan)
                            } else {
                                Offset.Zero
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = title,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 72.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text(
                        text = "No se pudo cargar la imagen",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // Barra superior: título, badge de zoom, botón reset y cerrar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (resolvedPhotos.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.22f)
                    ) {
                        Text(
                            text = "${selectedIndex + 1} / ${resolvedPhotos.size}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (scale > 1.05f) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f×", scale),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Surface(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.18f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reiniciar zoom",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cerrar visor",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Barra inferior: galería de miniaturas navegables, botones - / + de zoom y pista breve
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (resolvedPhotos.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        resolvedPhotos.forEachIndexed { idx, photo ->
                            val isSelected = idx == selectedIndex
                            val thumbBmp = rememberProductBitmap(
                                imageUrl = photo.imageUrl,
                                fallbackBase64 = photo.base64
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .width(56.dp)
                                    .clickable { selectedIndex = idx }
                            ) {
                                Surface(
                                    modifier = Modifier.size(52.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (thumbBmp != null) Color.White else Color.White.copy(alpha = 0.12f),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.35f)
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (thumbBmp != null) {
                                            Image(
                                                bitmap = thumbBmp.asImageBitmap(),
                                                contentDescription = photo.label,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(2.dp)
                                                    .clip(RoundedCornerShape(8.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = photo.label,
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.7f),
                                    fontSize = 9.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.16f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val next = (scale - 0.5f).coerceIn(1f, 5f)
                                    scale = next
                                    offset = clampOffset(next, offset)
                                },
                                enabled = scale > 1.05f,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = "Alejar",
                                    tint = if (scale > 1.05f) Color.White else Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = String.format(Locale.US, "%.1f×", scale),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = {
                                    val next = (scale + 0.5f).coerceIn(1f, 5f)
                                    scale = next
                                    offset = clampOffset(next, offset)
                                },
                                enabled = scale < 5f,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Acercar",
                                    tint = if (scale < 5f) Color.White else Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Pellizca o toca dos veces para hacer zoom",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp
                )
            }
        }
    }
}
