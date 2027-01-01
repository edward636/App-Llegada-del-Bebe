package com.example.llegadadelbebe.domain.usecase

import com.example.llegadadelbebe.core.storage.LocalPreferences
import com.example.llegadadelbebe.core.util.PregnancyCalculator
import com.example.llegadadelbebe.core.util.PregnancyStats
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.BcvExchangeRate
import com.example.llegadadelbebe.domain.model.MedicationAdherenceSummary
import com.example.llegadadelbebe.domain.model.PrenatalMedication
import com.example.llegadadelbebe.domain.model.ProductPriceQuote
import java.time.LocalDate

data class OmniDashboardSnapshot(
    val pregnancyStats: PregnancyStats,
    val readinessScorePercent: Int,       // 0 a 100
    val inventoryScorePercent: Int,       // 0 a 100
    val hospitalBagScorePercent: Int,     // 0 a 100
    val medicationScorePercent: Int,      // 0 a 100
    val clinicalVisitsScorePercent: Int,  // 0 a 100
    val criticalDeficits: List<String>,
    val bcvRate: Double,
    val totalPendingBudgetUsd: Double,
    val totalPendingBudgetVes: Double,
    val medicationsAdherence: MedicationAdherenceSummary,
    val hospitalBagCheckedCount: Int,
    val hospitalBagTotalCount: Int
)

class OmniPregnancyContextUseCase(
    private val evaluateConsumablesUseCase: EvaluateConsumablesUseCase = EvaluateConsumablesUseCase()
) {

    fun computeSnapshot(
        lmpDate: LocalDate,
        products: List<BabyProduct>,
        medications: List<PrenatalMedication>,
        quotes: List<ProductPriceQuote>,
        checkedHospitalBagIds: Set<String>,
        bcvRate: Double
    ): OmniDashboardSnapshot {
        val pregnancyStats = PregnancyCalculator.calculateFromLmp(lmpDate)
        val consumablesAudit = evaluateConsumablesUseCase.execute(products)

        val allCategories = listOfNotNull(
            consumablesAudit.diapersRn,
            consumablesAudit.diapersSizeP,
            consumablesAudit.diapersSizeM,
            consumablesAudit.diapersSizeG,
            consumablesAudit.wipes,
            consumablesAudit.babySoaps,
            consumablesAudit.clothingRn,
            consumablesAudit.clothing0to3M,
            consumablesAudit.diaperCream,
            consumablesAudit.healthKit,
            consumablesAudit.feedingEssentials,
            consumablesAudit.sleepEssentials,
            consumablesAudit.transportEssentials
        )

        // 1. Puntaje de Inventario balanceado (35% peso): promedio de cumplimiento por categoría (0..1)
        // Evita que los pañales (cientos de unidades) dominen el 96% del puntaje.
        val inventoryScore = if (allCategories.isNotEmpty()) {
            val avgRatio = allCategories.map { cat ->
                if (cat.recommendedUnits > 0) {
                    (cat.currentUnits.toDouble() / cat.recommendedUnits.toDouble()).coerceIn(0.0, 1.0)
                } else 1.0
            }.average()
            (avgRatio * 100.0).toInt().coerceIn(0, 100)
        } else 50

        // 2. Puntaje de Maleta Clínica dinámico (25% peso) basado en los ítems reales (22 ítems)
        val validBagIds = consumablesAudit.hospitalBagSections.flatMap { sec -> sec.items.map { it.id } }.toSet()
        val totalBagItems = validBagIds.size.coerceAtLeast(1)
        val checkedBagItems = if (validBagIds.isNotEmpty()) {
            checkedHospitalBagIds.intersect(validBagIds).size
        } else {
            checkedHospitalBagIds.size.coerceAtMost(totalBagItems)
        }
        val hospitalBagScore = ((checkedBagItems.toDouble() / totalBagItems) * 100).toInt().coerceIn(0, 100)

        // 3. Puntaje de Vitaminas Prenatales (25% peso)
        val medicationScore = if (medications.isNotEmpty()) {
            val takenCount = medications.count { it.isTakenToday }
            val inStockCount = medications.count { !it.isOutOfStock }
            val dailyRate = (takenCount.toDouble() / medications.size) * 60
            val stockRate = (inStockCount.toDouble() / medications.size) * 40
            (dailyRate + stockRate).toInt().coerceIn(0, 100)
        } else 70

        // 4. Puntaje de Semanas Gestacionales / Control Clínico (15% peso)
        val clinicalScore = (pregnancyStats.progressPercent * 100).toInt().coerceIn(10, 100)

        // Cálculo Ponderado Total (0 - 100)
        val overallScore = (
            (inventoryScore * 0.35) +
            (hospitalBagScore * 0.25) +
            (medicationScore * 0.25) +
            (clinicalScore * 0.15)
        ).toInt().coerceIn(0, 100)

        // Déficits clínicos críticos
        val criticalDeficits = mutableListOf<String>()
        allCategories.filter { it.status == com.example.llegadadelbebe.domain.model.StockStatus.DEFICIT }.forEach {
            criticalDeficits.add("${it.categoryName}: ${it.currentUnits}/${it.recommendedUnits} unidades")
        }
        if (checkedBagItems < 10 && pregnancyStats.currentWeeks >= 32) {
            criticalDeficits.add("Maleta clínica incompleta ($checkedBagItems/$totalBagItems empacados)")
        }
        val outOfStockMeds = medications.filter { it.isOutOfStock }
        if (outOfStockMeds.isNotEmpty()) {
            criticalDeficits.add("Vitaminas agotadas: ${outOfStockMeds.joinToString { it.name }}")
        }

        // Presupuesto pendiente
        val pendingProducts = products.filter { it.status == com.example.llegadadelbebe.domain.model.ProductStatus.PENDING }
        val pendingUsd = pendingProducts.sumOf { prod ->
            val ref = prod.referencePriceUsd
            if (ref != null && ref > 0.0) ref * prod.packageCount else 0.0
        }
        val pendingVes = pendingUsd * (if (bcvRate > 0) bcvRate else 1.0)

        val totalMeds = medications.size
        val takenToday = medications.count { it.isTakenToday }
        val medSummary = MedicationAdherenceSummary(
            totalMedications = totalMeds,
            takenTodayCount = takenToday,
            pendingTodayCount = (totalMeds - takenToday).coerceAtLeast(0),
            lowStockCount = medications.count { it.isLowStock || it.isOutOfStock }
        )

        return OmniDashboardSnapshot(
            pregnancyStats = pregnancyStats,
            readinessScorePercent = overallScore,
            inventoryScorePercent = inventoryScore,
            hospitalBagScorePercent = hospitalBagScore,
            medicationScorePercent = medicationScore,
            clinicalVisitsScorePercent = clinicalScore,
            criticalDeficits = criticalDeficits,
            bcvRate = bcvRate,
            totalPendingBudgetUsd = pendingUsd,
            totalPendingBudgetVes = pendingVes,
            medicationsAdherence = medSummary,
            hospitalBagCheckedCount = checkedBagItems,
            hospitalBagTotalCount = totalBagItems
        )
    }

    fun buildAiPrompt(snapshot: OmniDashboardSnapshot, babyName: String): String {
        val growthSummary = EvaluateGrowthReadinessUseCase().execute(emptyList(), emptySet())
        val firstMonthCareHint = growthSummary.firstOrNull()?.clinicalCareItems
            ?.joinToString(", ") { it.title }
            .orEmpty()
        return """
            Actúa como un asistente educativo de puericultura y organización familiar para los padres Edward y Britney en Venezuela.
            REGLA DE SEGURIDAD: No eres médico ni pediatra. No emitas diagnósticos, recetas ni indicaciones clínicas definitivas; recuerda siempre validar dudas de salud con el pediatra u obstetra de $babyName.
            Bebé en camino: $babyName.
            
            ESTADO INTEGRAL 360° DE LA FAMILIA:
            - Fecha de Última Regla (FUR / FUM): ${snapshot.pregnancyStats.lmpDate.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))}.
            - Semana Gestacional: ${snapshot.pregnancyStats.currentWeeks} semanas + ${snapshot.pregnancyStats.currentDays} días (${if (snapshot.pregnancyStats.trimester == 1) "1er" else if (snapshot.pregnancyStats.trimester == 2) "2do" else "3er"} Trimestre).
            - Fecha Probable de Parto (FPP según Naegele): ${snapshot.pregnancyStats.estimatedDueDate.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))} (Faltan ${snapshot.pregnancyStats.daysRemaining} días).
            - Referencia de crecimiento: ${snapshot.pregnancyStats.growthMilestone.fruitName} (${snapshot.pregnancyStats.growthMilestone.lengthCm} cm, ${snapshot.pregnancyStats.growthMilestone.weightGrams} g) / ${snapshot.pregnancyStats.growthMilestone.animalName}.
            - Índice de Preparación General: ${snapshot.readinessScorePercent}% sobre 100%.
              * Preparación de Inventario: ${snapshot.inventoryScorePercent}%
              * Maleta Clínica: ${snapshot.hospitalBagCheckedCount}/${snapshot.hospitalBagTotalCount} ítems listos (${snapshot.hospitalBagScorePercent}%)
              * Registro de Vitaminas de Mamá: ${snapshot.medicationsAdherence.takenTodayCount}/${snapshot.medicationsAdherence.totalMedications} tomadas hoy.
            - Cuidados clave del primer mes a recordar: ${firstMonthCareHint.ifBlank { "Cordón umbilical, control de temperatura, higiene nasal, sueño seguro y controles pediátricos" }}.
            - Faltantes de Inventario detectados:
              ${if (snapshot.criticalDeficits.isEmpty()) "• ¡El inventario base y la maleta lucen muy bien encaminados!" else snapshot.criticalDeficits.joinToString("\n              ") { "• $it" }}
            - Presupuesto Pendiente Estimado: $${String.format(java.util.Locale.US, "%.2f", snapshot.totalPendingBudgetUsd)} USD (Tasa BCV: ${snapshot.bcvRate} Bs/USD).

            INSTRUCCIONES DE RESPUESTA:
            Genera una guía informativa cálida, motivadora y bien estructurada con:
            1. 🌱 **Resumen de la Etapa de $babyName:** Qué ocurre en esta semana del embarazo y cómo acompañar a Britney hoy.
            2. 🎯 **Las 3 Prioridades Inmediatas:** Qué conviene organizar o comprar primero sin gastar de más en Venezuela (evitando exceso en talla RN).
            3. 🎒 **Maleta y Cuidados del 1er Mes:** Recordatorio práctico (ej. cuidado del ombligo, temperatura y sueño seguro) y cuándo tener lista la maleta.
            4. 💌 **Mensaje de Aliento Familiar:** Para Edward y Britney con amor.
            Cierra con una nota breve: "Guía informativa familiar — confirma cualquier decisión de salud con el pediatra u obstetra."
        """.trimIndent()
    }
}
