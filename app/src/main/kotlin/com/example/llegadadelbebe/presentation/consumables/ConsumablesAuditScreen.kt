package com.example.llegadadelbebe.presentation.consumables

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.example.llegadadelbebe.core.ui.MaternalTopBar
import com.example.llegadadelbebe.ui.theme.LocalMaternalColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.llegadadelbebe.R
import com.example.llegadadelbebe.core.ui.FormattedMarkdownText
import com.example.llegadadelbebe.core.storage.LocalPreferences
import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ChecklistCoverageStatus
import com.example.llegadadelbebe.domain.model.ConsumableCategoryAudit
import com.example.llegadadelbebe.domain.model.ConsumablesAuditSummary
import com.example.llegadadelbebe.domain.model.DiaperSizeBreakdown
import com.example.llegadadelbebe.domain.model.GeneralConsumablesSummary
import com.example.llegadadelbebe.domain.model.GrowthChecklistItem
import com.example.llegadadelbebe.domain.model.GrowthStageSummary
import com.example.llegadadelbebe.domain.model.HospitalBagCheckItem
import com.example.llegadadelbebe.domain.model.HospitalBagSection
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductStatus
import com.example.llegadadelbebe.domain.model.StageGeminiVerdict
import com.example.llegadadelbebe.domain.model.StageReadinessStatus
import com.example.llegadadelbebe.domain.model.StockStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsumablesAuditScreen(
    viewModel: ConsumablesAuditViewModel,
    apiKey: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val localPreferences = remember { LocalPreferences(context) }
    val summary by viewModel.auditSummary.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val advice by viewModel.geminiAdvice.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingAdvice.collectAsStateWithLifecycle()
    val checkedHospitalBagItemIds by viewModel.checkedBagIds.collectAsStateWithLifecycle()
    val growthStages by viewModel.growthStages.collectAsStateWithLifecycle()
    val stageVerdicts by viewModel.stageVerdicts.collectAsStateWithLifecycle()
    val evaluatingStage by viewModel.evaluatingStage.collectAsStateWithLifecycle()
    val stageEvalError by viewModel.stageEvalError.collectAsStateWithLifecycle()

    // 0 = Plan por Etapas, 1 = En casa, 2 = Maleta clínica, 3 = Más adelante
    var selectedSection by remember { mutableIntStateOf(0) }
    var selectedStageIndex by remember { mutableIntStateOf(0) }

    val ownedProducts = remember(products) {
        products.filter { it.status != ProductStatus.PENDING }
    }
    val missingOrIncompleteProducts = remember(products) {
        products.filter { it.status == ProductStatus.PENDING }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            MaternalTopBar(
                title = "Preparativos y Maleta",
                subtitle = "En casa, clínica y próximas etapas",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // =========================================================================
            // 1. TARJETA CONSOLIDADA: "GENERALIZAR TODO" (Paquetes y Unidades de Pañales y Toallas)
            // =========================================================================
            summary.generalSummary?.let { general ->
                GeneralConsumablesSummaryCard(general = general)
            }

            // =========================================================================
            // 2. SELECTOR DE LAS 4 SECCIONES PRINCIPALES
            // =========================================================================
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Organización de la llegada de Ethan Eduardo:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedSection == 0,
                        onClick = { selectedSection = 0 },
                        label = { Text("Plan por etapas", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                        shape = RoundedCornerShape(999.dp)
                    )
                    FilterChip(
                        selected = selectedSection == 1,
                        onClick = { selectedSection = 1 },
                        label = { Text("En casa", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                        shape = RoundedCornerShape(999.dp)
                    )
                    FilterChip(
                        selected = selectedSection == 2,
                        onClick = { selectedSection = 2 },
                        label = { Text("Maleta clínica", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                        shape = RoundedCornerShape(999.dp)
                    )
                    FilterChip(
                        selected = selectedSection == 3,
                        onClick = { selectedSection = 3 },
                        label = { Text("Más adelante", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                        shape = RoundedCornerShape(999.dp)
                    )
                }
            }

            // =========================================================================
            // 3. CONTENIDO SEGÚN LA SECCIÓN SELECCIONADA
            // =========================================================================
            when (selectedSection) {
                0 -> {
                    // SECCIÓN 0: CHECKLIST PROGRESIVO POR ETAPAS (0–1M, 1–3M, 3–6M, 6–9M, 9–12M) + CUIDADOS CLÍNICOS
                    GrowthStageChecklistSection(
                        stages = growthStages,
                        selectedStageIndex = selectedStageIndex,
                        stageVerdicts = stageVerdicts,
                        evaluatingStage = evaluatingStage,
                        stageEvalError = stageEvalError,
                        onSelectStage = { selectedStageIndex = it },
                        onEvaluateStage = { stage -> viewModel.evaluateStageWithGemini(stage, apiKey) },
                        onToggleCareItem = { viewModel.toggleCareChecklistItem(it) }
                    )
                }

                1 -> {
                    // SECCIÓN 1: LLEGADA DEL BEBÉ (PREPARACIÓN PARA EL HOGAR / SEMANAS INICIALES)
                    HomeArrivalSection(
                        summary = summary,
                        ownedProducts = ownedProducts,
                        missingProducts = missingOrIncompleteProducts
                    )
                }

                2 -> {
                    // SECCIÓN 2: EL BOLSITO PARA EL DÍA DEL PARTO (MALETA CLÍNICA / CHECKLIST)
                    HospitalBagSectionView(
                        sections = summary.hospitalBagSections,
                        checkedItemIds = checkedHospitalBagItemIds,
                        inventoryMatchedItemIds = summary.inventoryMatchedBagItemIds,
                        onToggleItem = { itemId ->
                            viewModel.toggleBagItem(itemId)
                        }
                    )
                }

                3 -> {
                    // SECCIÓN 3: PARA DESPUÉS DEL NACIMIENTO (ETAPAS POSTERIORES & RESERVA)
                    PostBirthSection(
                        summary = summary,
                        products = products
                    )
                }
            }

            // =========================================================================
            // 4. ASESORÍA FAMILIAR CON GEMINI IA (CUMPLIMIENTO EDUCATIVO)
            // =========================================================================
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "✨ Asesoría Familiar con Gemini IA",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (advice.isNotBlank()) {
                        FormattedMarkdownText(
                            text = advice,
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 20.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    } else {
                        Text(
                            text = "Analiza tu inventario actual, el plan por etapas (0–1M a 9–12M) y los cuidados básicos del primer mes para sugerir qué priorizar sin comprar de más.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Button(
                        onClick = { viewModel.requestGeminiAdvice(apiKey) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isLoading,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (advice.isBlank()) "Generar Guía de Prioridades con IA" else "Actualizar Guía con IA")
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Guía informativa familiar — confirma siempre indicaciones médicas con el pediatra u obstetra de Ethan Eduardo.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        lineHeight = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * SECCIÓN 0: PLAN PROGRESIVO POR ETAPAS (0–1M, 1–3M, 3–6M, 6–9M, 9–12M)
 * Cruza el inventario real contra los mínimos recomendados e incluye cuidados clínicos mínimos.
 */
@Composable
fun GrowthStageChecklistSection(
    stages: List<GrowthStageSummary>,
    selectedStageIndex: Int,
    stageVerdicts: Map<BabyGrowthStage, StageGeminiVerdict> = emptyMap(),
    evaluatingStage: BabyGrowthStage? = null,
    stageEvalError: String? = null,
    onSelectStage: (Int) -> Unit,
    onEvaluateStage: (BabyGrowthStage) -> Unit = {},
    onToggleCareItem: (String) -> Unit
) {
    if (stages.isEmpty()) return
    val maternal = LocalMaternalColors.current
    val safeIndex = selectedStageIndex.coerceIn(0, stages.lastIndex)
    val activeStage = stages[safeIndex]

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Chips de etapas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            stages.forEachIndexed { idx, summary ->
                val isSelected = idx == safeIndex
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectStage(idx) },
                    label = {
                        Text(
                            text = "${summary.stage.shortLabel} (${summary.coveredCount}/${summary.totalCount})",
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    shape = RoundedCornerShape(999.dp)
                )
            }
        }

        // Tarjeta resumen de la etapa seleccionada
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.5.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeStage.stage.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = activeStage.stage.ageRange,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (activeStage.progressPercent >= 1f) maternal.successBg else MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${activeStage.coveredCount}/${activeStage.totalCount} (${(activeStage.progressPercent * 100).toInt()}%)",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (activeStage.progressPercent >= 1f) maternal.successText else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { activeStage.progressPercent },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = if (activeStage.progressPercent >= 1f) maternal.successText else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Pañales: ${activeStage.stage.diaperSizesHint}",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Ropa: ${activeStage.stage.clothingSizeHint}",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Objetos multi-etapa reutilizables que aplican a esta etapa
        if (activeStage.carriedOverDurableNames.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = maternal.infoBg,
                border = BorderStroke(1.dp, maternal.infoText.copy(alpha = 0.25f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "♾️ Objetos multi-etapa que ya te sirven aquí (${activeStage.carriedOverDurableNames.size}):",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = maternal.infoText
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activeStage.carriedOverDurableNames.forEach { durableName ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Text(
                                    text = durableName,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontSize = 10.sp,
                                    color = maternal.infoText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Alertas automáticas de posible exceso
        if (activeStage.excessWarnings.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = maternal.warningBg,
                border = BorderStroke(1.dp, maternal.warningBorder)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "📦 Posibles excesos detectados en ${activeStage.stage.shortLabel}:",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = maternal.warningText
                    )
                    activeStage.excessWarnings.forEach { warn ->
                        Text(
                            text = "• $warn",
                            style = MaterialTheme.typography.labelSmall,
                            color = maternal.warningText,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        // Tarjeta de Evaluación Inteligente por Etapa con Gemini
        val activeVerdict = stageVerdicts[activeStage.stage]
        val isEvaluatingThisStage = evaluatingStage == activeStage.stage
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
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
                        text = "🤖 Evaluación Gemini — Etapa ${activeStage.stage.shortLabel}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    if (isEvaluatingThisStage) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }

                if (activeVerdict != null) {
                    val (pillBg, pillFg) = when (activeVerdict.status) {
                        StageReadinessStatus.COMPLETE -> maternal.successBg to maternal.successText
                        StageReadinessStatus.DEFICIENT -> maternal.dangerBg to maternal.dangerText
                        StageReadinessStatus.OVERSTOCKED -> maternal.warningBg to maternal.warningText
                        StageReadinessStatus.MIXED -> maternal.infoBg to maternal.infoText
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillBg
                    ) {
                        Text(
                            text = "${activeVerdict.status.emoji} ${activeVerdict.status.label}",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = pillFg
                        )
                    }
                    Text(
                        text = activeVerdict.headline,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (activeVerdict.coveredWell.isNotEmpty()) {
                        Text(
                            text = "✅ Bien cubierto:\n" + activeVerdict.coveredWell.joinToString("\n") { "• $it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = maternal.successText,
                            lineHeight = 16.sp
                        )
                    }
                    if (activeVerdict.missingOrDeficient.isNotEmpty()) {
                        Text(
                            text = "⚠️ Deficiente / Falta:\n" + activeVerdict.missingOrDeficient.joinToString("\n") { "• $it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = maternal.dangerText,
                            lineHeight = 16.sp
                        )
                    }
                    if (activeVerdict.excessOrRedundant.isNotEmpty()) {
                        Text(
                            text = "📦 Cosas de más:\n" + activeVerdict.excessOrRedundant.joinToString("\n") { "• $it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = maternal.warningText,
                            lineHeight = 16.sp
                        )
                    }
                    if (activeVerdict.multiStageCarriedOver.isNotEmpty()) {
                        Text(
                            text = "♾️ Multi-etapa aprovechados:\n" + activeVerdict.multiStageCarriedOver.joinToString("\n") { "• $it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = maternal.infoText,
                            lineHeight = 16.sp
                        )
                    }
                    if (activeVerdict.actionAdvice.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = "💡 Plan de acción: ${activeVerdict.actionAdvice}",
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 18.sp
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Gemini analiza si estás completo, deficiente o si tienes cosas de más para ${activeStage.stage.title}, considerando tus objetos multi-etapa reutilizables.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!stageEvalError.isNullOrBlank()) {
                    Text(
                        text = stageEvalError,
                        style = MaterialTheme.typography.labelSmall,
                        color = maternal.dangerText
                    )
                }

                Button(
                    onClick = { onEvaluateStage(activeStage.stage) },
                    enabled = !isEvaluatingThisStage,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        if (activeVerdict == null) {
                            "Evaluar etapa ${activeStage.stage.shortLabel} con Gemini"
                        } else {
                            "Re-evaluar etapa ${activeStage.stage.shortLabel}"
                        },
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Lista de esenciales de inventario vs mínimo recomendado
        Text(
            text = "Esenciales de inventario (real vs. mínimo)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        activeStage.inventoryItems.forEach { item ->
            GrowthChecklistItemCard(
                item = item,
                onToggleCheck = { onToggleCareItem(item.id) }
            )
        }

        // Lista de cuidados clínicos mínimos de la etapa
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Cuidados clínicos mínimos de la etapa",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        activeStage.clinicalCareItems.forEach { item ->
            GrowthChecklistItemCard(
                item = item,
                onToggleCheck = { onToggleCareItem(item.id) },
                isClinicalCard = true
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = maternal.infoBg,
            border = BorderStroke(1.dp, maternal.infoText.copy(alpha = 0.25f))
        ) {
            Text(
                text = "ℹ️ Lista informativa de puericultura familiar. Cualquier duda sobre cordón umbilical, fiebre, alimentación o vacunas confírmala siempre con el pediatra de Ethan Eduardo.",
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.labelSmall,
                color = maternal.infoText,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun GrowthChecklistItemCard(
    item: GrowthChecklistItem,
    onToggleCheck: () -> Unit,
    isClinicalCard: Boolean = false
) {
    val maternal = LocalMaternalColors.current
    var expanded by remember(item.id) { mutableStateOf(item.id == "care_umbilical") }

    val (badgeBg, badgeFg, badgeText) = when (item.status) {
        ChecklistCoverageStatus.COVERED -> Triple(maternal.successBg, maternal.successText, "Listo")
        ChecklistCoverageStatus.PARTIAL -> Triple(maternal.warningBg, maternal.warningText, "Parcial (${item.currentInInventory}/${item.minimumTarget})")
        ChecklistCoverageStatus.MISSING -> Triple(maternal.dangerBg, maternal.dangerText, if (isClinicalCard) "Pendiente" else "Falta")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (item.clinicalGuidance.isNotBlank()) expanded = !expanded else onToggleCheck()
            },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isCovered) maternal.successBorder else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = item.isCovered,
                    onCheckedChange = { onToggleCheck() },
                    colors = CheckboxDefaults.colors(checkedColor = maternal.successText)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = badgeBg
                        ) {
                            Text(
                                text = badgeText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg
                            )
                        }
                    }
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (isClinicalCard) {
                            "Sugerencia: ${item.minimumLabel}"
                        } else {
                            "En inventario: ${item.currentInInventory} • ${item.minimumLabel}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isCovered) maternal.successText else MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (item.matchedProductNames.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item.matchedProductNames.forEach { prodName ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = maternal.infoBg
                        ) {
                            Text(
                                text = prodName,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontSize = 10.sp,
                                color = maternal.infoText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (item.clinicalGuidance.isNotBlank()) {
                if (expanded) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = item.clinicalGuidance,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 18.sp
                        )
                    }
                } else {
                    Text(
                        text = "Toca para ver la guía de cuidado",
                        modifier = Modifier.padding(start = 48.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/**
 * 1. Tarjeta Consolidada: "Generalizar Todo" (Paquetes y Unidades Totales de Pañales y Toallitas).
 */
@Composable
fun GeneralConsumablesSummaryCard(general: GeneralConsumablesSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📦", fontSize = 20.sp)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Inventario Consolidado de Pañales y Toallitas",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Total Pañales en Casa: ${general.totalDiaperPackages} paquetes (${general.totalDiaperUnits} unidades en total)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = LocalMaternalColors.current.successText
                    )
                }
            }

            // Fila de tallas venezolanas de pañales
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DiaperSizeMiniRow(general.sizeRn)
                DiaperSizeMiniRow(general.sizeP)
                DiaperSizeMiniRow(general.sizeM)
                DiaperSizeMiniRow(general.sizeG)
                general.sizeXgPlus?.let { DiaperSizeMiniRow(it) }
            }

            // Toallitas húmedas
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🛁 Toallitas Húmedas:",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${general.totalWipesPackages} paquetes (${general.totalWipesUnits} toallitas)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
fun DiaperSizeMiniRow(size: DiaperSizeBreakdown) {
    val statusColor = Color(size.status.badgeColorHex)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = statusColor.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${size.sizeLabel} (${size.weightRange})",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${size.packagesCount} paquete(s) • ${size.unitsCount} pañales acumulados",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = statusColor
            ) {
                Text(
                    text = size.status.label,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * SECCIÓN 1: LLEGADA DEL BEBÉ (Hogar & Primeras Semanas)
 */
@Composable
fun HomeArrivalSection(
    summary: ConsumablesAuditSummary,
    ownedProducts: List<BabyProduct>,
    missingProducts: List<BabyProduct>
) {
    val maternal = LocalMaternalColors.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Tarjeta de Guía Pediátrica de Pañales para no comprar de más
        PediatricDiaperGuidanceCard()

        Text(
            text = "🍼 Metas de Consumibles para las Semanas 1 a 6:",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        AuditItemCard(summary.diapersRn)
        AuditItemCard(summary.diapersSizeP)
        AuditItemCard(summary.wipes)
        AuditItemCard(summary.babySoaps)
        summary.diaperCream?.let { AuditItemCard(it) }
        AuditItemCard(summary.clothingRn)
        AuditItemCard(summary.clothing0to3M)

        Text(
            text = "🩺 Cuidado, Alimentación y Espacio de Ethan:",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        summary.healthKit?.let { AuditItemCard(it) }
        summary.feedingEssentials?.let { AuditItemCard(it) }
        summary.sleepEssentials?.let { AuditItemCard(it) }
        summary.transportEssentials?.let { AuditItemCard(it) }

        if (missingProducts.isNotEmpty()) {
            Text(
                text = "🛒 Artículos esenciales pendientes por adquirir:",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = maternal.dangerText
            )
            missingProducts.forEach { prod ->
                InventoryBalanceProductRow(product = prod, isMissingView = true)
            }
        }

        if (ownedProducts.isNotEmpty()) {
            Text(
                text = "✅ Artículos que ya tenemos listos en casa:",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = maternal.successText
            )
            ownedProducts.take(8).forEach { prod ->
                InventoryBalanceProductRow(product = prod, isMissingView = false)
            }
        }
    }
}

/**
 * Tarjeta explicativa con la investigación médica de consumo de pañales.
 */
@Composable
fun PediatricDiaperGuidanceCard() {
    val maternal = LocalMaternalColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = maternal.successBg),
        border = BorderStroke(1.dp, maternal.successBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("💡", fontSize = 18.sp)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Investigación Pediátrica: ¿Cuánto comprar para no perder pañales?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = maternal.successText
                )
            }
            Text(
                text = "• Talla RN (0 a 4.5 kg): El bebé usa de 8 a 10 pañales/día. Crecen muy rápido (~25g al día) y esta talla dura solo 2 a 4 semanas. Meta recomendada: 140 a 160 pañales (máximo 180). ¡No compres de más!",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "• Talla P (4 a 6 kg / Etapa 1): Se usa del mes 1 al 2 (~7-9 pañales/día). Meta: 200 a 240 unidades. Es una compra segura que se aprovechará completamente.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * SECCIÓN 2: EL BOLSITO PARA EL DÍA DEL PARTO (Maleta Clínica con Checklist Interactivo)
 */
@Composable
fun HospitalBagSectionView(
    sections: List<HospitalBagSection>,
    checkedItemIds: Set<String>,
    inventoryMatchedItemIds: Set<String> = emptySet(),
    onToggleItem: (String) -> Unit
) {
    val maternal = LocalMaternalColors.current
    val totalItems = sections.sumOf { it.items.size }
    val packedCount = sections.sumOf { sec -> sec.items.count { checkedItemIds.contains(it.id) } }
    val progress = if (totalItems > 0) packedCount.toFloat() / totalItems.toFloat() else 0f

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.5.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFFDFBF7),
                    modifier = Modifier.size(72.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.illus_hospital_bag),
                        contentDescription = "Maleta de la clínica",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "🏥 Maleta de la Clínica",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "$packedCount de $totalItems empacados (${(progress * 100).toInt()}%)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (progress >= 1f) maternal.successText else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (progress >= 1f) maternal.successText else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Text(
                        text = "Toca cada artículo al guardarlo. Los marcados 'Ya en casa' fueron detectados en tu inventario.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        sections.forEach { section ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(section.icon, fontSize = 20.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = section.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = section.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        section.items.forEach { item ->
                            val isChecked = checkedItemIds.contains(item.id)
                            val isInInventory = inventoryMatchedItemIds.contains(item.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onToggleItem(item.id) }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { onToggleItem(item.id) },
                                    colors = CheckboxDefaults.colors(checkedColor = maternal.successText)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isChecked) FontWeight.Normal else FontWeight.Bold,
                                            color = if (isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isInInventory && !isChecked) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = maternal.infoBg
                                            ) {
                                                Text(
                                                    text = "Ya en casa",
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = maternal.infoText
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${item.subtitle} • Sugerido: ${item.quantityGuideline}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

/**
 * SECCIÓN 3: PARA DESPUÉS DEL NACIMIENTO (Etapas Posteriores & Reserva)
 */
@Composable
fun PostBirthSection(
    summary: ConsumablesAuditSummary,
    products: List<BabyProduct>
) {
    val maternal = LocalMaternalColors.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = maternal.warningBg),
            border = BorderStroke(1.dp, maternal.warningBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🚀", fontSize = 18.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Estrategia para después del 2do mes del bebé",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = maternal.warningText
                    )
                }
                Text(
                    text = "• Talla M (6 a 9.5 kg): Es la talla más duradera del primer año (desde los 3 hasta los 6-7 meses). Pueden aprovechar ofertas y pedir en Baby Shower.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "• Talla G (9 a 12.5 kg): Se usa a partir del 6to mes. No abran paquetes con anticipación para poder cambiarlos si el bebé tiene contextura diferente.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Text(
            text = "🧸 Pañales y Reservas para Etapas Posteriores:",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        AuditItemCard(summary.diapersSizeM)
        AuditItemCard(summary.diapersSizeG)

        summary.giftedAudit?.let { gifted ->
            AuditItemCard(gifted)
        }

        // Ropita 3M+
        val olderClothing = products.filter {
            it.category == ProductCategory.CLOTHING &&
                (it.stageSize.contains("3-6", ignoreCase = true) || it.stageSize.contains("6M", ignoreCase = true) || it.stageSize.contains("9M", ignoreCase = true) || it.stageSize.contains("12M", ignoreCase = true))
        }

        if (olderClothing.isNotEmpty()) {
            Text(
                text = "👕 Ropita registrada para 3 meses en adelante:",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            olderClothing.forEach { prod ->
                InventoryBalanceProductRow(product = prod, isMissingView = false)
            }
        }
    }
}

@Composable
fun InventoryBalanceProductRow(
    product: BabyProduct,
    isMissingView: Boolean
) {
    val maternal = LocalMaternalColors.current
    val accentColor = if (isMissingView) maternal.dangerText else maternal.successText
    val badgeBg = if (isMissingView) maternal.dangerBg else maternal.successBg

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${product.category.icon} ${product.name}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val sub = listOf(
                    product.brand.takeIf { it.isNotBlank() },
                    product.model.takeIf { it.isNotBlank() },
                    product.stageSize.takeIf { it.isNotBlank() }?.let { "Talla $it" }
                ).filterNotNull().joinToString(" • ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeBg
            ) {
                Text(
                    text = if (isMissingView) {
                        "Falta adquirir (${product.displayQuantityLabel})"
                    } else {
                        "Tenemos: ${product.displayQuantityLabel}"
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    color = accentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun AuditItemCard(item: ConsumableCategoryAudit) {
    val maternal = LocalMaternalColors.current
    val missingUnits = (item.recommendedUnits - item.currentUnits).coerceAtLeast(0)
    val progress = if (item.recommendedUnits > 0) {
        (item.currentUnits.toFloat() / item.recommendedUnits.toFloat()).coerceIn(0f, 1f)
    } else 1f
    val statusColor = when (item.status) {
        StockStatus.OPTIMAL -> maternal.successText
        StockStatus.DEFICIT -> maternal.dangerText
        StockStatus.EXCESS_WARNING -> maternal.warningText
        StockStatus.COVERED -> maternal.infoText
    }
    val statusBg = when (item.status) {
        StockStatus.OPTIMAL -> maternal.successBg
        StockStatus.DEFICIT -> maternal.dangerBg
        StockStatus.EXCESS_WARNING -> maternal.warningBg
        StockStatus.COVERED -> maternal.infoBg
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.categoryName,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusBg
                ) {
                    Text(
                        text = if (missingUnits > 0) "Faltan $missingUnits uds" else item.status.label,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tenemos: ${item.currentUnits} uds • Meta sugerida: ${item.recommendedUnits} uds",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "💡 ${item.recommendationMessage}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
