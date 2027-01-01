package com.example.llegadadelbebe.domain.model

/**
 * Etapas de crecimiento de Ethan Eduardo para auditar inventario real vs. mínimos recomendados
 * y cuidados clave desde la llegada hasta el primer año.
 */
enum class BabyGrowthStage(
    val id: String,
    val shortLabel: String,
    val title: String,
    val ageRange: String,
    val diaperSizesHint: String,
    val clothingSizeHint: String
) {
    ARRIVAL_MONTH_1(
        id = "stage_0_1m",
        shortLabel = "0–1M",
        title = "Llegada y 1er Mes",
        ageRange = "Recién nacido (0 a 1 mes)",
        diaperSizesHint = "RN y transición a P",
        clothingSizeHint = "RN"
    ),
    MONTHS_1_TO_3(
        id = "stage_1_3m",
        shortLabel = "1–3M",
        title = "1 a 3 Meses",
        ageRange = "Primer trimestre (1 a 3 meses)",
        diaperSizesHint = "Talla P",
        clothingSizeHint = "0-3M"
    ),
    MONTHS_3_TO_6(
        id = "stage_3_6m",
        shortLabel = "3–6M",
        title = "3 a 6 Meses",
        ageRange = "Segundo trimestre (3 a 6 meses)",
        diaperSizesHint = "Talla M",
        clothingSizeHint = "3-6M"
    ),
    MONTHS_6_TO_9(
        id = "stage_6_9m",
        shortLabel = "6–9M",
        title = "6 a 9 Meses",
        ageRange = "Alimentación y movimiento (6 a 9 meses)",
        diaperSizesHint = "Talla G",
        clothingSizeHint = "6-9M"
    ),
    MONTHS_9_TO_12(
        id = "stage_9_12m",
        shortLabel = "9–12M",
        title = "9 a 12 Meses",
        ageRange = "Gateo y primeros pasos (9 a 12 meses)",
        diaperSizesHint = "Talla G / XG",
        clothingSizeHint = "9-12M"
    )
}

enum class ChecklistItemKind {
    INVENTORY_ESSENTIAL,
    CLINICAL_CARE
}

enum class ChecklistCoverageStatus {
    COVERED,
    PARTIAL,
    MISSING
}

data class GrowthChecklistItem(
    val id: String,
    val stage: BabyGrowthStage,
    val kind: ChecklistItemKind,
    val title: String,
    val subtitle: String,
    val minimumLabel: String,
    val minimumTarget: Int,
    val currentInInventory: Int,
    val matchedProductNames: List<String> = emptyList(),
    val isManuallyChecked: Boolean = false,
    val clinicalGuidance: String = ""
) {
    val isCovered: Boolean
        get() = isManuallyChecked || (minimumTarget > 0 && currentInInventory >= minimumTarget)

    val status: ChecklistCoverageStatus
        get() = when {
            isCovered -> ChecklistCoverageStatus.COVERED
            currentInInventory > 0 -> ChecklistCoverageStatus.PARTIAL
            else -> ChecklistCoverageStatus.MISSING
        }
}

data class GrowthStageSummary(
    val stage: BabyGrowthStage,
    val inventoryItems: List<GrowthChecklistItem>,
    val clinicalCareItems: List<GrowthChecklistItem>,
    val coveredCount: Int,
    val totalCount: Int,
    val carriedOverDurableNames: List<String> = emptyList(),
    val excessWarnings: List<String> = emptyList()
) {
    val progressPercent: Float
        get() = if (totalCount > 0) (coveredCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class StageReadinessStatus(val label: String, val emoji: String) {
    COMPLETE("Completos para esta etapa", "✅"),
    DEFICIENT("Faltan esenciales", "⚠️"),
    OVERSTOCKED("Tenemos cosas de más", "📦"),
    MIXED("Faltan esenciales y hay excesos", "⚖️")
}

data class StageGeminiVerdict(
    val stage: BabyGrowthStage,
    val status: StageReadinessStatus,
    val headline: String,
    val coveredWell: List<String> = emptyList(),
    val missingOrDeficient: List<String> = emptyList(),
    val excessOrRedundant: List<String> = emptyList(),
    val multiStageCarriedOver: List<String> = emptyList(),
    val actionAdvice: String = ""
)
