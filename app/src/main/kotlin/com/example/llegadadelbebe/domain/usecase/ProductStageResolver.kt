package com.example.llegadadelbebe.domain.usecase

import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.DiaperSizeTier
import com.example.llegadadelbebe.domain.model.ProductCategory

/**
 * Resuelve en qué etapas de crecimiento de Ethan Eduardo aplica cada producto,
 * teniendo en cuenta tanto tallas puntuales (pañales, ropa) como artículos duraderos
 * que abarcan varias etapas o todo el primer año (cuna/corral, termómetro, cortauñas, teteros, etc.).
 */
object ProductStageResolver {

    val ALL_STAGES: Set<BabyGrowthStage> = BabyGrowthStage.entries.toSet()

    fun resolveApplicableStages(product: BabyProduct): Set<BabyGrowthStage> {
        val haystack = "${product.name} ${product.brand} ${product.model}".lowercase()
        val useful = product.usefulUntilAge.lowercase().trim()

        // 1. Pañales: dependen estrictamente de la talla clasificada
        if (product.category == ProductCategory.DIAPERS) {
            return when (EvaluateConsumablesUseCase.classifyDiaperSize(product)) {
                DiaperSizeTier.RN -> setOf(BabyGrowthStage.ARRIVAL_MONTH_1)
                DiaperSizeTier.P -> setOf(BabyGrowthStage.ARRIVAL_MONTH_1, BabyGrowthStage.MONTHS_1_TO_3)
                DiaperSizeTier.M -> setOf(BabyGrowthStage.MONTHS_3_TO_6)
                DiaperSizeTier.G -> setOf(BabyGrowthStage.MONTHS_6_TO_9, BabyGrowthStage.MONTHS_9_TO_12)
                DiaperSizeTier.XG_PLUS -> setOf(BabyGrowthStage.MONTHS_9_TO_12)
            }
        }

        // 2. Ropita: respeta etiquetas de talla explícitas (incluyendo rangos multi-talla como "RN / 0-3M")
        if (product.category == ProductCategory.CLOTHING) {
            val sizeText = "${product.stageSize} ${product.name}".trim()
            val matched = mutableSetOf<BabyGrowthStage>()
            if (Regex("0\\s*[-a–]\\s*6\\s*M", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)) {
                matched.addAll(
                    listOf(
                        BabyGrowthStage.ARRIVAL_MONTH_1,
                        BabyGrowthStage.MONTHS_1_TO_3,
                        BabyGrowthStage.MONTHS_3_TO_6
                    )
                )
            }
            if (Regex("\\bRN\\b|reci[eé]n\\s*nacido|newborn|0\\s*[-a–]\\s*1\\s*M", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)) {
                matched.add(BabyGrowthStage.ARRIVAL_MONTH_1)
            }
            if (Regex("0\\s*[-a–]\\s*3\\s*M", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)) {
                matched.add(BabyGrowthStage.ARRIVAL_MONTH_1)
                matched.add(BabyGrowthStage.MONTHS_1_TO_3)
            } else if (Regex("\\b3\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)) {
                matched.add(BabyGrowthStage.MONTHS_1_TO_3)
            }
            if (Regex("3\\s*[-a–]\\s*6\\s*M|\\b6\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)) {
                matched.add(BabyGrowthStage.MONTHS_3_TO_6)
            }
            if (Regex("6\\s*[-a–]\\s*9\\s*M|\\b9\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)) {
                matched.add(BabyGrowthStage.MONTHS_6_TO_9)
            }
            if (Regex("9\\s*[-a–]\\s*12\\s*M|\\b12\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)) {
                matched.add(BabyGrowthStage.MONTHS_9_TO_12)
            }
            if (matched.isNotEmpty()) return matched
            return setOf(
                BabyGrowthStage.ARRIVAL_MONTH_1,
                BabyGrowthStage.MONTHS_1_TO_3,
                BabyGrowthStage.MONTHS_3_TO_6
            )
        }

        // 3. Para categorías no-talla, inspeccionar `usefulUntilAge` si indica rango explícito multi-etapa
        if (useful.isNotBlank()) {
            resolveFromUsefulAge(useful)?.let { return it }
        }

        // 4. Reglas inteligentes por categoría para objetos duraderos / multi-etapa
        return when (product.category) {
            ProductCategory.CRIB_SLEEP -> {
                if (containsAny(haystack, "nido", "arrullo", "swaddle", "reductor")) {
                    setOf(
                        BabyGrowthStage.ARRIVAL_MONTH_1,
                        BabyGrowthStage.MONTHS_1_TO_3,
                        BabyGrowthStage.MONTHS_3_TO_6
                    )
                } else {
                    ALL_STAGES
                }
            }
            ProductCategory.TRANSPORT -> ALL_STAGES
            ProductCategory.HEALTH -> {
                if (containsAny(haystack, "gasa", "cordón", "cordon", "ombligo", "alcohol", "clorhexidina")) {
                    setOf(BabyGrowthStage.ARRIVAL_MONTH_1)
                } else {
                    ALL_STAGES
                }
            }
            ProductCategory.WIPES_HYGIENE -> ALL_STAGES
            ProductCategory.FEEDING -> {
                if (containsAny(haystack, "cuchar", "plato", "vaso", "silla de comer", "papilla", "babero impermeable", "procesador")) {
                    setOf(BabyGrowthStage.MONTHS_6_TO_9, BabyGrowthStage.MONTHS_9_TO_12)
                } else {
                    ALL_STAGES
                }
            }
            ProductCategory.HOSPITAL_BAG -> {
                if (containsAny(haystack, "pañalera", "panalera", "bolso", "mochila", "cambiador")) {
                    ALL_STAGES
                } else {
                    setOf(BabyGrowthStage.ARRIVAL_MONTH_1)
                }
            }
            ProductCategory.DIAPERS, ProductCategory.CLOTHING -> ALL_STAGES
        }
    }

    fun isMultiStageDurable(product: BabyProduct): Boolean {
        return resolveApplicableStages(product).size >= 3
    }

    fun stageRangeLabel(product: BabyProduct): String {
        val stages = BabyGrowthStage.entries.filter { it in resolveApplicableStages(product) }
        if (stages.isEmpty()) return ""
        if (stages.size == BabyGrowthStage.entries.size) return "0–12M"
        if (stages.size == 1) return stages.first().shortLabel
        val start = stages.first().shortLabel.substringBefore("–")
        val end = stages.last().shortLabel.substringAfter("–")
        return "$start–$end"
    }

    private fun resolveFromUsefulAge(useful: String): Set<BabyGrowthStage>? {
        return when {
            containsAny(
                useful,
                "0m+", "0+", "todas las etapas", "en adelante",
                "hasta 12", "hasta 24", "hasta 36", "2 años", "2 anos",
                "3 años", "3 anos", "primer año", "primer ano",
                "0 a 12", "0-12", "0–12"
            ) -> ALL_STAGES
            containsAny(useful, "hasta 9", "0-9", "0 a 9", "0–9") -> setOf(
                BabyGrowthStage.ARRIVAL_MONTH_1,
                BabyGrowthStage.MONTHS_1_TO_3,
                BabyGrowthStage.MONTHS_3_TO_6,
                BabyGrowthStage.MONTHS_6_TO_9
            )
            containsAny(useful, "hasta 6", "0-6", "0 a 6", "0–6") -> setOf(
                BabyGrowthStage.ARRIVAL_MONTH_1,
                BabyGrowthStage.MONTHS_1_TO_3,
                BabyGrowthStage.MONTHS_3_TO_6
            )
            containsAny(useful, "hasta 3", "0-3", "0 a 3", "0–3") -> setOf(
                BabyGrowthStage.ARRIVAL_MONTH_1,
                BabyGrowthStage.MONTHS_1_TO_3
            )
            containsAny(useful, "desde 6", "6m+", "6+") -> setOf(
                BabyGrowthStage.MONTHS_6_TO_9,
                BabyGrowthStage.MONTHS_9_TO_12
            )
            containsAny(useful, "desde 3", "3m+", "3+") -> setOf(
                BabyGrowthStage.MONTHS_3_TO_6,
                BabyGrowthStage.MONTHS_6_TO_9,
                BabyGrowthStage.MONTHS_9_TO_12
            )
            else -> null
        }
    }

    private fun containsAny(text: String, vararg tokens: String): Boolean {
        return tokens.any { text.contains(it) }
    }
}
