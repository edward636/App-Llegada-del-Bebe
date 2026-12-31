package com.example.llegadadelbebe.presentation.medications

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.llegadadelbebe.core.ui.MaternalAlertKind
import com.example.llegadadelbebe.core.ui.MaternalCard
import com.example.llegadadelbebe.core.ui.MaternalDismissibleAlert
import com.example.llegadadelbebe.core.ui.MaternalEmptyState
import com.example.llegadadelbebe.core.ui.MaternalSpeedDialFab
import com.example.llegadadelbebe.core.ui.MaternalTimeBucket
import com.example.llegadadelbebe.core.ui.MaternalTopBar
import com.example.llegadadelbebe.core.ui.classifyMedicationTimeBucket
import com.example.llegadadelbebe.ui.theme.LocalMaternalColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.llegadadelbebe.core.ui.bouncyPress
import com.example.llegadadelbebe.core.util.ConflictSeverity
import com.example.llegadadelbebe.core.util.ImageCaptureHelper
import com.example.llegadadelbebe.core.util.MedicationConflictHelper
import com.example.llegadadelbebe.domain.model.MedicationAdherenceSummary
import com.example.llegadadelbebe.domain.model.PrenatalMedication
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@Composable
fun PrenatalMedicationsScreen(
    viewModel: PrenatalMedicationsViewModel,
    geminiApiKey: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val adherence by viewModel.adherenceSummary.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzingPhoto.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val cloudSyncOk by viewModel.cloudSyncOk.collectAsStateWithLifecycle()
    val scheduleConflicts by viewModel.scheduleConflicts.collectAsStateWithLifecycle()
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()

    // Sincronización proactiva en vivo: consulta la nube al entrar y cada 20 segundos
    LaunchedEffect(Unit) {
        viewModel.refreshMedications()
        while (true) {
            kotlinx.coroutines.delay(20000)
            viewModel.syncWithCloud()
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var showEditorDialog by remember { mutableStateOf(false) }
    var selectedMedForEdit by remember { mutableStateOf<PrenatalMedication?>(null) }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var analysisErrorMessage by remember { mutableStateOf("") }
    var dismissedConflictSignature by remember { mutableStateOf("") }
    val currentConflictSignature = remember(scheduleConflicts) {
        scheduleConflicts.joinToString("|") { "${it.med1Name}_${it.med2Name}_${it.differenceMinutes}" }
    }

    val processMedicationUri: (Uri) -> Unit = { uri ->
        coroutineScope.launch {
            analysisErrorMessage = ""
            val processed = ImageCaptureHelper.processUriInBackground(context, uri)
            if (processed != null) {
                viewModel.analyzeMedicationPhoto(processed.highResBase64, geminiApiKey) { parsed ->
                    if (parsed != null) {
                        val existingId = selectedMedForEdit?.id ?: "MED_${UUID.randomUUID()}"
                        val newMed = PrenatalMedication(
                            id = existingId,
                            name = parsed.name,
                            activeIngredient = parsed.activeIngredient,
                            dose = parsed.dose,
                            frequencyHours = parsed.frequencyHours,
                            scheduleTimes = parsed.scheduleTimes,
                            foodInstructions = parsed.foodInstructions,
                            clinicalWarnings = parsed.clinicalWarnings,
                            pillsRemaining = parsed.pillsInBox,
                            totalPillsInPackage = parsed.pillsInBox,
                            notes = parsed.notes,
                            photoBase64 = ""
                        )
                        selectedMedForEdit = newMed
                        showEditorDialog = true
                    } else {
                        analysisErrorMessage = "No se pudieron extraer datos legibles de la caja. Puedes registrarla con el botón ➕."
                    }
                }
            } else {
                analysisErrorMessage = "No se pudo procesar la fotografía de la vitamina."
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingPhotoUri ?: runCatching { ImageCaptureHelper.createCameraTempUri(context, "camera_med") }.getOrNull()
        if (success && uri != null) {
            processMedicationUri(uri)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            processMedicationUri(uri)
        }
    }

    val launchCameraDirect = {
        try {
            val uri = ImageCaptureHelper.createCameraTempUri(context, "camera_med")
            pendingPhotoUri = uri
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            analysisErrorMessage = "Error al abrir la cámara: ${e.localizedMessage}"
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraDirect()
        } else {
            analysisErrorMessage = "Permiso de cámara denegado. Es necesario para escanear cajas de medicamentos."
        }
    }

    val launchCameraSafe = {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasCam) {
            launchCameraDirect()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val maternal = LocalMaternalColors.current
    val isMomActive = activeUser.contains("Mamá", ignoreCase = true)
    val groupedMedications = remember(medications) {
        medications
            .sortedBy { it.scheduleTimes.firstOrNull() ?: "08:00" }
            .groupBy { classifyMedicationTimeBucket(it.scheduleTimes.firstOrNull() ?: "08:00") }
            .toSortedMap(compareBy { it.sortOrder })
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            MaternalTopBar(
                title = "Vitaminas de Britney",
                subtitle = "Tomas sincronizadas · ${if (isMomActive) "Mamá Britney" else "Papá Edward"}",
                onBack = onBack,
                actions = {
                    Surface(
                        onClick = { viewModel.syncWithCloud(forceUpload = true) },
                        shape = CircleShape,
                        color = if (cloudSyncOk) maternal.successBg else maternal.warningBg,
                        border = BorderStroke(1.dp, if (cloudSyncOk) maternal.successBorder else maternal.warningBorder),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = if (cloudSyncOk) maternal.successText else maternal.warningText
                                )
                            } else {
                                Icon(
                                    imageVector = if (cloudSyncOk) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                    contentDescription = if (cloudSyncOk) "Sincronizado" else "Sin conexión",
                                    tint = if (cloudSyncOk) maternal.successText else maternal.warningText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdherenceHeroCard(adherence = adherence)

                // Banner Clínico de Advertencia de Horarios (100% adaptable AMOLED + cerrable con ✕)
                MaternalDismissibleAlert(
                    visible = scheduleConflicts.isNotEmpty() && dismissedConflictSignature != currentConflictSignature,
                    title = "Espaciado sugerido (${scheduleConflicts.size})",
                    message = "",
                    details = scheduleConflicts.map { it.description },
                    kind = MaternalAlertKind.WARNING,
                    onDismiss = { dismissedConflictSignature = currentConflictSignature }
                )

                if (isAnalyzing) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Gemini está leyendo la caja de la vitamina...",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                MaternalDismissibleAlert(
                    visible = analysisErrorMessage.isNotBlank(),
                    message = analysisErrorMessage,
                    kind = MaternalAlertKind.DANGER,
                    onDismiss = { analysisErrorMessage = "" }
                )

                if (medications.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        MaternalEmptyState(
                            title = "Aún no hay vitaminas",
                            subtitle = "Toca el botón + para escanear una caja con cámara o agregarla manualmente.",
                            actionLabel = "Escanear caja",
                            onAction = launchCameraSafe
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 96.dp)
                    ) {
                        groupedMedications.forEach { (bucket, bucketMeds) ->
                            item(key = "header_${bucket.name}", contentType = "time_header") {
                                val (bucketIcon, bucketColor) = when (bucket) {
                                    MaternalTimeBucket.MORNING -> Icons.Rounded.WbTwilight to maternal.warningText
                                    MaternalTimeBucket.AFTERNOON -> Icons.Rounded.WbSunny to MaterialTheme.colorScheme.primary
                                    MaternalTimeBucket.NIGHT -> Icons.Rounded.Bedtime to maternal.momAccent
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = bucketIcon,
                                        contentDescription = null,
                                        tint = bucketColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = bucket.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            items(
                                items = bucketMeds,
                                key = { it.id },
                                contentType = { "medication_card" }
                            ) { med ->
                                MedicationCard(
                                    med = med,
                                    activeUser = activeUser,
                                    onMarkTaken = { viewModel.markMedicationAsTaken(med.id) },
                                    onEdit = {
                                        selectedMedForEdit = med
                                        showEditorDialog = true
                                    },
                                    onDelete = { viewModel.deleteMedication(med.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Speed Dial FAB compacto de solo ícono (sin texto largo)
        MaternalSpeedDialFab(
            onCameraClick = launchCameraSafe,
            onGalleryClick = { galleryLauncher.launch("image/*") },
            onManualClick = {
                selectedMedForEdit = null
                showEditorDialog = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
        )
    }

    if (showEditorDialog) {
        MedicationEditorDialog(
            initial = selectedMedForEdit,
            otherMedications = medications,
            onDismiss = {
                showEditorDialog = false
                selectedMedForEdit = null
            },
            onScanCamera = {
                showEditorDialog = false
                launchCameraSafe()
            },
            onScanGallery = {
                showEditorDialog = false
                galleryLauncher.launch("image/*")
            },
            onSave = { savedMed ->
                viewModel.saveMedication(savedMed)
                showEditorDialog = false
                selectedMedForEdit = null
            }
        )
    }
}

@Composable
fun AdherenceHeroCard(adherence: MedicationAdherenceSummary) {
    val maternal = LocalMaternalColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = adherence.adherencePercent,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "adherence_progress"
    )
    var isLowStockWarningDismissed by remember(adherence.lowStockCount) { mutableStateOf(false) }

    MaternalCard(
        containerColor = if (adherence.isFullyCompletedToday) maternal.successBg else MaterialTheme.colorScheme.surface,
        borderColor = if (adherence.isFullyCompletedToday) maternal.successBorder else MaterialTheme.colorScheme.outlineVariant,
        contentPadding = 16.dp,
        verticalSpacing = 10.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (adherence.isFullyCompletedToday) maternal.successBorder.copy(alpha = 0.25f) else maternal.momContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (adherence.isFullyCompletedToday) Icons.Rounded.CheckCircle else Icons.Rounded.Medication,
                            contentDescription = null,
                            tint = if (adherence.isFullyCompletedToday) maternal.successText else maternal.momAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = if (adherence.isFullyCompletedToday) "¡Tomas de hoy completas!" else "Cuidado diario de Britney",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (adherence.isFullyCompletedToday) maternal.successText else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${adherence.takenTodayCount} de ${adherence.totalMedications} vitaminas tomadas hoy",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (adherence.isFullyCompletedToday) maternal.successText.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (adherence.isFullyCompletedToday) maternal.successBorder.copy(alpha = 0.22f) else MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = "${(animatedProgress * 100).toInt()}%",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (adherence.isFullyCompletedToday) maternal.successText else MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = if (adherence.isFullyCompletedToday) maternal.successText else MaterialTheme.colorScheme.secondary,
            trackColor = if (adherence.isFullyCompletedToday) maternal.successBorder.copy(alpha = 0.3f) else MaterialTheme.colorScheme.secondaryContainer
        )

        MaternalDismissibleAlert(
            visible = adherence.lowStockCount > 0 && !isLowStockWarningDismissed,
            message = "Hay ${adherence.lowStockCount} vitamina(s) por agotarse (quedan ≤ 5 pastillas).",
            kind = MaternalAlertKind.WARNING,
            onDismiss = { isLowStockWarningDismissed = true }
        )
    }
}

@Composable
fun MedicationCard(
    med: PrenatalMedication,
    activeUser: String,
    onMarkTaken: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val maternal = LocalMaternalColors.current
    val isTaken = med.isTakenToday
    val isMom = activeUser.contains("Mamá", ignoreCase = true)
    var isClinicalWarningDismissed by remember(med.id, med.clinicalWarnings) { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyPress(pressedScale = 0.98f, onClick = onEdit),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isTaken) maternal.successBg else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            1.dp,
            if (isTaken) maternal.successBorder else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isTaken || maternal.isDark) 0.dp else 1.5.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isTaken) maternal.successBorder.copy(alpha = 0.25f) else maternal.momContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isTaken) Icons.Rounded.CheckCircle else Icons.Rounded.Medication,
                                contentDescription = null,
                                tint = if (isTaken) maternal.successText else maternal.momAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = med.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isTaken) maternal.successText else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${med.activeIngredient.ifBlank { med.name }} · ${med.dose}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = med.scheduleTimes.joinToString(", "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Eliminar vitamina",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (med.foodInstructions.isNotBlank()) {
                Text(
                    text = med.foodInstructions,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            MaternalDismissibleAlert(
                visible = med.clinicalWarnings.isNotBlank() && !isClinicalWarningDismissed,
                message = med.clinicalWarnings,
                kind = MaternalAlertKind.DANGER,
                onDismiss = { isClinicalWarningDismissed = true }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (med.isOutOfStock) "Agotada" else "${med.pillsRemaining} pastillas (~${med.daysOfSupplyRemaining} días)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = if (med.isLowStock || med.isOutOfStock) maternal.dangerText else MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isTaken) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = maternal.successBorder.copy(alpha = 0.22f)
                    ) {
                        Text(
                            text = "Tomada ${med.lastTakenTime}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = maternal.successText
                        )
                    }
                } else {
                    Button(
                        onClick = onMarkTaken,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = if (isMom) "Ya me la tomé" else "Confirmar toma",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MedicationEditorDialog(
    initial: PrenatalMedication?,
    otherMedications: List<PrenatalMedication> = emptyList(),
    onDismiss: () -> Unit,
    onScanCamera: () -> Unit,
    onScanGallery: (() -> Unit)? = null,
    onSave: (PrenatalMedication) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var activeIngredient by remember(initial) { mutableStateOf(initial?.activeIngredient ?: "") }
    var dose by remember(initial) { mutableStateOf(initial?.dose ?: "1 tableta") }
    var frequencyHours by remember(initial) { mutableIntStateOf(initial?.frequencyHours ?: 24) }
    var timeText by remember(initial) { mutableStateOf(initial?.scheduleTimes?.firstOrNull() ?: "08:00") }
    var foodInstructions by remember(initial) { mutableStateOf(initial?.foodInstructions ?: "Con el desayuno") }
    var clinicalWarnings by remember(initial) { mutableStateOf(initial?.clinicalWarnings ?: "") }
    var pillsRemaining by remember(initial) { mutableIntStateOf(initial?.pillsRemaining ?: 30) }

    val candidateMed = remember(initial?.id, name, activeIngredient, clinicalWarnings) {
        PrenatalMedication(
            id = initial?.id ?: "candidate_med",
            name = name,
            activeIngredient = activeIngredient,
            clinicalWarnings = clinicalWarnings
        )
    }

    val activeConflicts = remember(candidateMed, timeText, otherMedications) {
        MedicationConflictHelper.evaluateCandidateConflict(candidateMed, timeText, otherMedications)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 640.dp)
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initial == null) "💊 Nueva Vitamina" else "✏️ Editar Vitamina",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.size(36.dp).bouncyPress(onClick = onScanCamera)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("📷", fontSize = 16.sp)
                            }
                        }
                        if (onScanGallery != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.size(36.dp).bouncyPress(onClick = onScanGallery)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("🖼️", fontSize = 16.sp)
                                }
                            }
                        }
                    }
                }

                com.example.llegadadelbebe.core.ui.BabyTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Nombre Comercial (ej: Ácido Fólico)",
                    leadingEmoji = "💊",
                    modifier = Modifier.fillMaxWidth()
                )

                com.example.llegadadelbebe.core.ui.BabyTextField(
                    value = activeIngredient,
                    onValueChange = { activeIngredient = it },
                    label = "Principio Activo (ej: 1 mg)",
                    leadingEmoji = "🧪",
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.llegadadelbebe.core.ui.BabyTextField(
                        value = dose,
                        onValueChange = { dose = it },
                        label = "Dosis (ej: 1 tableta)",
                        leadingEmoji = "🥄",
                        modifier = Modifier.weight(1f)
                    )
                    com.example.llegadadelbebe.core.ui.BabyTextField(
                        value = timeText,
                        onValueChange = { timeText = it },
                        label = "Hora (ej: 08:00)",
                        leadingEmoji = "⏰",
                        modifier = Modifier.weight(1f)
                    )
                }

                // Alerta interactiva de conflicto horario y farmacológico en vivo (cerrable con ✕)
                val maternalDialog = LocalMaternalColors.current
                var isDialogConflictDismissed by remember(timeText, name) { mutableStateOf(false) }
                if (activeConflicts.isNotEmpty() && !isDialogConflictDismissed) {
                    activeConflicts.forEach { conflict ->
                        val (bgColor, bdrColor, txtColor) = when (conflict.severity) {
                            ConflictSeverity.WARNING -> Triple(maternalDialog.dangerBg, maternalDialog.dangerBorder, maternalDialog.dangerText)
                            ConflictSeverity.CAUTION -> Triple(maternalDialog.warningBg, maternalDialog.warningBorder, maternalDialog.warningText)
                            ConflictSeverity.INFO -> Triple(maternalDialog.infoBg, maternalDialog.infoBorder, maternalDialog.infoText)
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = bgColor,
                            border = BorderStroke(1.dp, bdrColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = conflict.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = txtColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { isDialogConflictDismissed = true },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Text("✕", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = txtColor)
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = conflict.description,
                                    fontSize = 11.sp,
                                    color = txtColor.copy(alpha = 0.95f),
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
                }

                com.example.llegadadelbebe.core.ui.BabyTextField(
                    value = foodInstructions,
                    onValueChange = { foodInstructions = it },
                    label = "Indicación con Comidas",
                    leadingEmoji = "🍽️",
                    modifier = Modifier.fillMaxWidth()
                )

                com.example.llegadadelbebe.core.ui.BabyTextField(
                    value = clinicalWarnings,
                    onValueChange = { clinicalWarnings = it },
                    label = "Advertencia / Interacción",
                    leadingEmoji = "⚠️",
                    modifier = Modifier.fillMaxWidth()
                )

                com.example.llegadadelbebe.core.ui.BabyTextField(
                    value = pillsRemaining.toString(),
                    onValueChange = { pillsRemaining = it.toIntOrNull()?.coerceAtLeast(0) ?: 0 },
                    label = "Pastillas restantes en la caja",
                    leadingEmoji = "📦",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                onSave(
                                    (initial ?: PrenatalMedication(name = name)).copy(
                                        name = name.trim(),
                                        activeIngredient = activeIngredient.trim(),
                                        dose = dose.trim(),
                                        frequencyHours = frequencyHours,
                                        scheduleTimes = listOf(timeText.trim().ifBlank { "08:00" }),
                                        foodInstructions = foodInstructions.trim(),
                                        clinicalWarnings = clinicalWarnings.trim(),
                                        pillsRemaining = pillsRemaining,
                                        totalPillsInPackage = pillsRemaining.coerceAtLeast(initial?.totalPillsInPackage ?: 30),
                                        updatedAt = System.currentTimeMillis()
                                    )
                                )
                            }
                        },
                        modifier = Modifier.weight(1.3f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Guardar Vitamina")
                    }
                }
            }
        }
    }
}
