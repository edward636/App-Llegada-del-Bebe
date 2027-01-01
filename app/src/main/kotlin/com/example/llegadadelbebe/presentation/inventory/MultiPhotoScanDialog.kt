package com.example.llegadadelbebe.presentation.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.llegadadelbebe.ui.theme.LocalMaternalColors

/**
 * Bandeja multi-foto para enviar hasta 5 imágenes del mismo producto a Gemini
 * (artículo completo/portada, ingredientes, etiqueta y código de barras).
 */
@Composable
fun MultiPhotoScanDialog(
    attachments: List<ScanPhotoAttachment>,
    maxPhotos: Int = 5,
    onAddFromCamera: () -> Unit,
    onAddFromGallery: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onCycleRole: (String) -> Unit,
    onMarkAsCover: (String) -> Unit,
    onAnalyze: () -> Unit,
    onDismiss: () -> Unit
) {
    val maternal = LocalMaternalColors.current
    val detectedBarcode = attachments.firstNotNullOfOrNull { it.detectedBarcode?.takeIf { c -> c.isNotBlank() } }
    val allBarcodeOrLabel = attachments.isNotEmpty() &&
        attachments.all { it.role == ScanPhotoRole.BARCODE || it.role == ScanPhotoRole.LABEL }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 6.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "📸 Escaneo Multi-Foto con IA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Agrega hasta $maxPhotos fotos (artículo completo, ingredientes, etiqueta y código de barras) para máximo contexto.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${attachments.size}/$maxPhotos",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                if (!detectedBarcode.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = maternal.successBg,
                        border = BorderStroke(1.dp, maternal.successBorder)
                    ) {
                        Text(
                            text = "📊 Código detectado automáticamente: $detectedBarcode",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = maternal.successText
                        )
                    }
                }

                // Bandeja horizontal de miniaturas
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    attachments.forEach { item ->
                        val bmp = remember(item.thumbBase64) { decodeBase64ToBitmap(item.thumbBase64) }
                        val isStarred = item.isPreferredCover ||
                            (attachments.none { it.isPreferredCover } && item == InventoryViewModel.selectBestUserCover(attachments, -1))

                        Surface(
                            modifier = Modifier
                                .width(124.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                width = if (isStarred) 2.dp else 1.dp,
                                color = if (isStarred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = item.role.label,
                                            modifier = Modifier.fillMaxSize().padding(4.dp),
                                            contentScale = ContentScale.Fit
                                        )
                                    }

                                    // Botón estrella (marcar como portada)
                                    Surface(
                                        onClick = { onMarkAsCover(item.id) },
                                        shape = CircleShape,
                                        color = if (isStarred) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                            .size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                                contentDescription = "Marcar como portada",
                                                tint = Color.White,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }

                                    // Botón eliminar
                                    Surface(
                                        onClick = { onRemoveAttachment(item.id) },
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.6f),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Quitar foto",
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }

                                // Chip para rotar el rol de la foto (Portada -> Ingredientes -> Etiqueta -> Código)
                                Surface(
                                    onClick = { onCycleRole(item.id) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = when (item.role) {
                                        ScanPhotoRole.FULL_PRODUCT -> MaterialTheme.colorScheme.primaryContainer
                                        ScanPhotoRole.INGREDIENTS -> maternal.infoBg
                                        ScanPhotoRole.LABEL -> maternal.warningBg
                                        ScanPhotoRole.BARCODE -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${item.role.shortLabel} ↻",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = when (item.role) {
                                            ScanPhotoRole.FULL_PRODUCT -> MaterialTheme.colorScheme.onPrimaryContainer
                                            ScanPhotoRole.INGREDIENTS -> maternal.infoText
                                            ScanPhotoRole.LABEL -> maternal.warningText
                                            ScanPhotoRole.BARCODE -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (allBarcodeOrLabel) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = maternal.warningBg,
                        border = BorderStroke(1.dp, maternal.warningBorder)
                    ) {
                        Text(
                            text = "💡 Tip: agrega una foto del artículo completo para usarla de portada (o Gemini buscará la portada oficial en Farmatodo/catálogo).",
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = maternal.warningText,
                            lineHeight = 16.sp
                        )
                    }
                }

                Text(
                    text = "Toca ★ para elegir la portada o toca la etiqueta bajo cada foto para cambiar su tipo.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Botones para agregar más fotos (deshabilitados al llegar al máximo)
                val canAddMore = attachments.size < maxPhotos
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onAddFromCamera,
                        enabled = canAddMore,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tomar otra", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = onAddFromGallery,
                        enabled = canAddMore,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Collections, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Galería", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Acciones finales
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(0.8f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = onAnalyze,
                        enabled = attachments.isNotEmpty(),
                        modifier = Modifier.weight(1.4f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (attachments.size == 1) "Analizar 1 foto" else "Analizar ${attachments.size} fotos",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
