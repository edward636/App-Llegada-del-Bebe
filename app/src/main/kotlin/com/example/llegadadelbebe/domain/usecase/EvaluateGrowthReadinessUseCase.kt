package com.example.llegadadelbebe.domain.usecase

import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ChecklistItemKind
import com.example.llegadadelbebe.domain.model.DiaperSizeTier
import com.example.llegadadelbebe.domain.model.GrowthChecklistItem
import com.example.llegadadelbebe.domain.model.GrowthStageSummary
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductStatus

/**
 * Evalúa el inventario real del bebé contra una lista de chequeo progresiva por etapas
 * (0–1M, 1–3M, 3–6M, 6–9M, 9–12M) más los cuidados clínicos mínimos del primer año
 * (incluyendo cuidado del cordón umbilical/ombligo, control de temperatura, higiene nasal,
 * sueño seguro y controles pediátricos).
 */
class EvaluateGrowthReadinessUseCase {

    fun execute(
        products: List<BabyProduct>,
        checkedCareIds: Set<String> = emptySet()
    ): List<GrowthStageSummary> {
        val owned = products.filter { it.status != ProductStatus.PENDING }

        val ownedDiapers = owned.filter { it.category == ProductCategory.DIAPERS }
        val diapersByTier = ownedDiapers.groupBy { EvaluateConsumablesUseCase.classifyDiaperSize(it) }

        val ownedClothing = owned.filter { it.category == ProductCategory.CLOTHING }
        val clothingByStage = ownedClothing.groupBy { classifyClothingSize(it) }

        val wipesItems = owned.filter {
            it.category == ProductCategory.WIPES_HYGIENE && matchesAny(it, "toall", "wipes")
        }
        val soapItems = owned.filter {
            it.category == ProductCategory.WIPES_HYGIENE && matchesAny(it, "jab", "shamp", "chamb", "baño", "bano", "soap", "gel")
        }
        val creamItems = owned.filter {
            it.category in listOf(ProductCategory.WIPES_HYGIENE, ProductCategory.HEALTH) &&
                matchesAny(it, "crema cero", "pomada", "pañalitis", "panalitis", "antipa", "desitin", "óxido de zinc", "oxido de zinc", "protectora")
        }
        val blanketItems = owned.filter {
            matchesAny(it, "manta", "frazada", "arrullo", "cobija", "muselina")
        }
        val towelItems = owned.filter {
            matchesAny(it, "toalla") && !matchesAny(it, "toallita", "húmeda", "humeda", "sanitaria")
        }
        val burpItems = owned.filter {
            matchesAny(it, "babita", "pañito", "panito", "babero", "muselina")
        }
        val bibWaterproofItems = owned.filter {
            matchesAny(it, "babero", "impermeable", "silicona")
        }
        val feedingItems = owned.filter { it.category == ProductCategory.FEEDING }
        val complementaryFeedingItems = owned.filter {
            it.category == ProductCategory.FEEDING &&
                matchesAny(it, "cuchar", "plato", "vaso", "silla", "bowls", "alimentaci", "papilla", "entrenamiento")
        }
        val sleepItems = owned.filter { it.category == ProductCategory.CRIB_SLEEP }
        val carSeatItems = owned.filter {
            it.category == ProductCategory.TRANSPORT && matchesAny(it, "silla", "portabeb", "auto", "car seat", "huevito")
        }
        val strollerItems = owned.filter {
            it.category == ProductCategory.TRANSPORT && matchesAny(it, "coche", "stroller", "fular", "mochila", "portabeb", "cargador")
        }
        val teetherItems = owned.filter {
            matchesAny(it, "mordedor", "rasca", "sonajero", "estimula", "juguete", "gimnasio")
        }
        val shoesOrSocksItems = owned.filter {
            matchesAny(it, "zapato", "calzado", "media", "antidesliz", "calcet")
        }

        // Cuidados clínicos (búsqueda en inventario + check manual)
        val umbilicalItems = owned.filter {
            matchesAny(it, "gasa", "cordón", "cordon", "ombligo", "alcohol", "antiséptico", "antiseptico", "clorhexidina", "kit curaci")
        }
        val thermometerItems = owned.filter {
            matchesAny(it, "termómetro", "termometro")
        }
        val nasalItems = owned.filter {
            matchesAny(it, "aspirador", "pera nasal", "fisiol", "salina", "solución nasal", "solucion nasal", "rhinomer", "marimer")
        }
        val nailItems = owned.filter {
            matchesAny(it, "cortauñas", "cortaunas", "corta uña", "tijera", "lima", "cepillo", "peine", "manicura")
        }

        val stages = listOf(
            // 1. LLEGADA Y 1ER MES (0–1M)
            buildStageSummary(
                stage = BabyGrowthStage.ARRIVAL_MONTH_1,
                inventoryItems = listOf(
                    inventoryItem("inv_01_diaper_rn", BabyGrowthStage.ARRIVAL_MONTH_1, "Pañales Talla RN", "Para las primeras 2 a 4 semanas (sin exceder ~160–180 uds)", "Mín. 120 uds", 120, diapersByTier[DiaperSizeTier.RN].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_diaper_p", BabyGrowthStage.ARRIVAL_MONTH_1, "Pañales Talla P (transición)", "Listos para cuando supere ~4.5 kg", "Mín. 40 uds", 40, diapersByTier[DiaperSizeTier.P].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_wipes", BabyGrowthStage.ARRIVAL_MONTH_1, "Toallitas húmedas sin perfume", "Preferiblemente base agua, sin alcohol", "Mín. 3 pqtes", 3, wipesItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_clothes_rn", BabyGrowthStage.ARRIVAL_MONTH_1, "Ropita Talla RN", "Bodies cruzados, pijamas con pie, gorrito y mitones", "Mín. 6 prendas", 6, clothingByStage[BabyGrowthStage.ARRIVAL_MONTH_1].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_blankets", BabyGrowthStage.ARRIVAL_MONTH_1, "Mantas o arrullos de algodón", "Para conservar calor corporal y envolverlo suavemente", "Mín. 2 unidades", 2, blanketItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_soap", BabyGrowthStage.ARRIVAL_MONTH_1, "Jabón o champú neutro sin lágrimas", "Fórmula suave hipoalergénica para piel neonatal", "Mín. 1 frasco/barra", 1, soapItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_cream", BabyGrowthStage.ARRIVAL_MONTH_1, "Pomada antipañalitis (óxido de zinc)", "Protege la piel en los primeros cambios de pañal", "Mín. 1 tubo", 1, creamItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_towel", BabyGrowthStage.ARRIVAL_MONTH_1, "Toalla de baño con capucha", "Algodón suave para sus primeros baños", "Mín. 1 unidad", 1, towelItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_feeding", BabyGrowthStage.ARRIVAL_MONTH_1, "Teteros / apoyo de lactancia", "Biberones anticólicos o accesorios básicos de lactancia", "Mín. 2 artículos", 2, feedingItems, countPackages = false, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_sleep", BabyGrowthStage.ARRIVAL_MONTH_1, "Cuna / nido y sábanas ajustables", "Superficie firme para sueño seguro desde el día 1", "Mín. 2 artículos", 2, sleepItems, countPackages = false, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_01_carseat", BabyGrowthStage.ARRIVAL_MONTH_1, "Silla portabebé de auto", "Indispensable para el alta clínica segura", "Mín. 1 unidad", 1, carSeatItems.ifEmpty { owned.filter { it.category == ProductCategory.TRANSPORT } }, countPackages = false, checkedCareIds = checkedCareIds)
                ),
                clinicalCareItems = listOf(
                    clinicalItem(
                        id = "care_umbilical",
                        stage = BabyGrowthStage.ARRIVAL_MONTH_1,
                        title = "Cuidado del cordón umbilical (ombligo)",
                        subtitle = "Gasas estériles, alcohol al 70% o antiséptico indicado",
                        minimumLabel = "1 kit / listo",
                        matched = umbilicalItems,
                        checkedCareIds = checkedCareIds,
                        guidance = "Mantén el muñón umbilical limpio y seco al aire. Dobla el pañal por debajo del ombligo para evitar roce con orina. Limpia suavemente solo con lo indicado por el pediatra y consulta si notas enrojecimiento, calor, mal olor o secreción."
                    ),
                    clinicalItem(
                        id = "care_thermometer",
                        stage = BabyGrowthStage.ARRIVAL_MONTH_1,
                        title = "Control de temperatura neonatal",
                        subtitle = "Termómetro digital de punta flexible",
                        minimumLabel = "1 termómetro",
                        matched = thermometerItems,
                        checkedCareIds = checkedCareIds,
                        guidance = "Temperatura axilar normal: 36.5 °C a 37.5 °C. Una fiebre de 38.0 °C o más en menores de 3 meses requiere valoración pediátrica inmediata."
                    ),
                    clinicalItem(
                        id = "care_nasal",
                        stage = BabyGrowthStage.ARRIVAL_MONTH_1,
                        title = "Higiene nasal suave",
                        subtitle = "Solución salina 0.9% y aspirador/pera nasal",
                        minimumLabel = "1 kit nasal",
                        matched = nasalItems,
                        checkedCareIds = checkedCareIds,
                        guidance = "Los recién nacidos respiran principalmente por la nariz. Si hay congestión, aplica gotas salinas y aspira suavemente antes de las tomas siguiendo indicación pediátrica."
                    ),
                    clinicalItem(
                        id = "care_nails",
                        stage = BabyGrowthStage.ARRIVAL_MONTH_1,
                        title = "Uñas y cuero cabelludo seguros",
                        subtitle = "Cortauñas/tijera de punta roma, lima y cepillo suave",
                        minimumLabel = "1 kit aseo",
                        matched = nailItems,
                        checkedCareIds = checkedCareIds,
                        guidance = "Lima o corta las uñas con puntas redondeadas mientras duerme para prevenir rasguños en su carita."
                    ),
                    clinicalItem(
                        id = "care_safe_sleep",
                        stage = BabyGrowthStage.ARRIVAL_MONTH_1,
                        title = "Sueño seguro (prevención SMSL)",
                        subtitle = "Hábito clave desde la primera noche en casa",
                        minimumLabel = "Check de seguridad",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Acuesta siempre al bebé boca arriba sobre un colchón firme con sábana ajustada. Sin almohadas, peluches, protectores acolchados ni cobijas sueltas."
                    ),
                    clinicalItem(
                        id = "care_first_month_visits",
                        stage = BabyGrowthStage.ARRIVAL_MONTH_1,
                        title = "Controles del 1er mes y vacunas iniciales",
                        subtitle = "Consulta temprana, tamizaje neonatal y esquema inicial",
                        minimumLabel = "Agendar / listo",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Control pediátrico habitual a las 48–72 h tras el alta, tamizaje neonatal (prueba del talón) y vacunas iniciales (BCG / Hepatitis B) según calendario de su pediatra."
                    )
                ),
                owned = owned,
                diapersByTier = diapersByTier,
                clothingByStage = clothingByStage
            ),

            // 2. 1 A 3 MESES
            buildStageSummary(
                stage = BabyGrowthStage.MONTHS_1_TO_3,
                inventoryItems = listOf(
                    inventoryItem("inv_13_diaper_p", BabyGrowthStage.MONTHS_1_TO_3, "Pañales Talla P", "Para cubrir el mes 1 al 2–3 (~7–9 pañales/día)", "Mín. 200 uds", 200, diapersByTier[DiaperSizeTier.P].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_13_clothes_03", BabyGrowthStage.MONTHS_1_TO_3, "Ropita Talla 0–3M", "Bodies, mamelucos y pijamas frescas de algodón", "Mín. 10 prendas", 10, clothingByStage[BabyGrowthStage.MONTHS_1_TO_3].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_13_wipes", BabyGrowthStage.MONTHS_1_TO_3, "Toallitas húmedas", "Stock para el trimestre", "Mín. 4 pqtes", 4, wipesItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_13_cream", BabyGrowthStage.MONTHS_1_TO_3, "Pomada protectora de pañal", "Reposición para uso diario", "Mín. 1 tubo", 1, creamItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_13_burp", BabyGrowthStage.MONTHS_1_TO_3, "Babitas y pañitos de tela", "Para gases y regurgitaciones", "Mín. 4 unidades", 4, burpItems, countPackages = true, checkedCareIds = checkedCareIds)
                ),
                clinicalCareItems = listOf(
                    clinicalItem(
                        id = "care_2m_vaccines",
                        stage = BabyGrowthStage.MONTHS_1_TO_3,
                        title = "Control y vacunas de los 2 meses",
                        subtitle = "Seguimiento de peso, talla y esquema pediátrico",
                        minimumLabel = "Control 2M",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Agenda el control de los 2 meses para evaluar curva de crecimiento, reflejos y vacunas correspondientes con su pediatra."
                    ),
                    clinicalItem(
                        id = "care_tummy_time",
                        stage = BabyGrowthStage.MONTHS_1_TO_3,
                        title = "Tiempo boca abajo (Tummy Time)",
                        subtitle = "Estimulación motora diaria supervisada",
                        minimumLabel = "Rutina diaria",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Coloca a Ethan Eduardo boca abajo sobre una superficie firme y supervisada por pocos minutos varias veces al día (despierto) para fortalecer cuello y espalda."
                    )
                ),
                owned = owned,
                diapersByTier = diapersByTier,
                clothingByStage = clothingByStage
            ),

            // 3. 3 A 6 MESES
            buildStageSummary(
                stage = BabyGrowthStage.MONTHS_3_TO_6,
                inventoryItems = listOf(
                    inventoryItem("inv_36_diaper_m", BabyGrowthStage.MONTHS_3_TO_6, "Pañales Talla M", "La talla más duradera del primer semestre", "Mín. 180 uds", 180, diapersByTier[DiaperSizeTier.M].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_36_clothes_36", BabyGrowthStage.MONTHS_3_TO_6, "Ropita Talla 3–6M", "Prendas cómodas que permitan pataleo libre", "Mín. 10 prendas", 10, clothingByStage[BabyGrowthStage.MONTHS_3_TO_6].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_36_wipes", BabyGrowthStage.MONTHS_3_TO_6, "Toallitas húmedas", "Reserva de higiene para salidas y casa", "Mín. 4 pqtes", 4, wipesItems, countPackages = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_36_teether", BabyGrowthStage.MONTHS_3_TO_6, "Mordedor / estimulación segura", "Sin piezas pequeñas ni BPA para etapa oral", "Mín. 1 artículo", 1, teetherItems, countPackages = false, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_36_stroller", BabyGrowthStage.MONTHS_3_TO_6, "Coche o portabebé de paseo", "Para paseos cómodos y ergonómicos", "Mín. 1 unidad", 1, strollerItems, countPackages = false, checkedCareIds = checkedCareIds)
                ),
                clinicalCareItems = listOf(
                    clinicalItem(
                        id = "care_4m_vaccines",
                        stage = BabyGrowthStage.MONTHS_3_TO_6,
                        title = "Control y vacunas de los 4 meses",
                        subtitle = "Evaluación de sostén cefálico y esquema",
                        minimumLabel = "Control 4M",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Consulta de niño sano de los 4 meses: revisa hitos motores, lactancia y refuerzos de vacunas indicados por su pediatra."
                    ),
                    clinicalItem(
                        id = "care_gums",
                        stage = BabyGrowthStage.MONTHS_3_TO_6,
                        title = "Higiene bucal inicial de encías",
                        subtitle = "Gasa húmeda suave antes del primer diente",
                        minimumLabel = "Hábito diario",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Limpia suavemente sus encías con una gasita húmeda limpia una vez al día para acostumbrarlo a la rutina de higiene oral."
                    )
                ),
                owned = owned,
                diapersByTier = diapersByTier,
                clothingByStage = clothingByStage
            ),

            // 4. 6 A 9 MESES
            buildStageSummary(
                stage = BabyGrowthStage.MONTHS_6_TO_9,
                inventoryItems = listOf(
                    inventoryItem("inv_69_diaper_g", BabyGrowthStage.MONTHS_6_TO_9, "Pañales Talla G", "Ideal tener reserva cerrada desde Baby Shower", "Mín. 120 uds", 120, diapersByTier[DiaperSizeTier.G].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_69_clothes_69", BabyGrowthStage.MONTHS_6_TO_9, "Ropita Talla 6–9M", "Telas resistentes y frescas para sentarse y jugar", "Mín. 8 prendas", 8, clothingByStage[BabyGrowthStage.MONTHS_6_TO_9].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_69_solid_kit", BabyGrowthStage.MONTHS_6_TO_9, "Kit de alimentación complementaria", "Cuchara de silicona, plato con ventosa, vaso o silla", "Mín. 2 artículos", 2, complementaryFeedingItems, countPackages = false, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_69_bibs", BabyGrowthStage.MONTHS_6_TO_9, "Baberos impermeables", "Fáciles de lavar para sus primeras comidas", "Mín. 2 unidades", 2, bibWaterproofItems, countPackages = true, checkedCareIds = checkedCareIds)
                ),
                clinicalCareItems = listOf(
                    clinicalItem(
                        id = "care_6m_solids",
                        stage = BabyGrowthStage.MONTHS_6_TO_9,
                        title = "Inicio de alimentación complementaria (6M)",
                        subtitle = "Con aval pediátrico y señales de preparación",
                        minimumLabel = "Guía 6M",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Antes de ofrecer sólidos verifica con el pediatra que se mantenga sentado con mínimo apoyo, muestre interés por la comida y haya desaparecido el reflejo de extrusión."
                    ),
                    clinicalItem(
                        id = "care_6m_vaccines",
                        stage = BabyGrowthStage.MONTHS_6_TO_9,
                        title = "Vacunas y control de los 6 meses",
                        subtitle = "Revisión semestral y primera evaluación dental",
                        minimumLabel = "Control 6M",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Control de los 6 meses con actualización de vacunas e información sobre higiene al erupcionar los primeros dientes."
                    )
                ),
                owned = owned,
                diapersByTier = diapersByTier,
                clothingByStage = clothingByStage
            ),

            // 5. 9 A 12 MESES
            buildStageSummary(
                stage = BabyGrowthStage.MONTHS_9_TO_12,
                inventoryItems = listOf(
                    inventoryItem("inv_912_diaper_gxg", BabyGrowthStage.MONTHS_9_TO_12, "Pañales Talla G / XG", "Según contextura y movilidad del bebé", "Mín. 120 uds", 120, diapersByTier[DiaperSizeTier.G].orEmpty() + diapersByTier[DiaperSizeTier.XG_PLUS].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_912_clothes_912", BabyGrowthStage.MONTHS_9_TO_12, "Ropita Talla 9–12M", "Prendas cómodas para gateo y primeros pasos", "Mín. 8 prendas", 8, clothingByStage[BabyGrowthStage.MONTHS_9_TO_12].orEmpty(), countUnits = true, checkedCareIds = checkedCareIds),
                    inventoryItem("inv_912_socks", BabyGrowthStage.MONTHS_9_TO_12, "Medias antideslizantes o calzado blando", "Protegen sin limitar el arco del pie", "Mín. 2 pares", 2, shoesOrSocksItems, countPackages = true, checkedCareIds = checkedCareIds)
                ),
                clinicalCareItems = listOf(
                    clinicalItem(
                        id = "care_babyproof",
                        stage = BabyGrowthStage.MONTHS_9_TO_12,
                        title = "Seguridad del hogar para gateo",
                        subtitle = "Protectores de enchufes, esquinas y puertas",
                        minimumLabel = "Check hogar",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Asegura enchufes, esquinas de muebles, productos de limpieza fuera de alcance y barreras en escaleras antes de que gatee con soltura."
                    ),
                    clinicalItem(
                        id = "care_12m_check",
                        stage = BabyGrowthStage.MONTHS_9_TO_12,
                        title = "Controles de los 9 y 12 meses",
                        subtitle = "Evaluación del primer año y vacunas de cierre",
                        minimumLabel = "Control 9–12M",
                        matched = emptyList(),
                        checkedCareIds = checkedCareIds,
                        guidance = "Seguimiento de desarrollo motor, lenguaje inicial, alimentación familiar y vacunas del primer año indicadas por su pediatra."
                    )
                ),
                owned = owned,
                diapersByTier = diapersByTier,
                clothingByStage = clothingByStage
            )
        )

        return stages
    }

    private fun buildStageSummary(
        stage: BabyGrowthStage,
        inventoryItems: List<GrowthChecklistItem>,
        clinicalCareItems: List<GrowthChecklistItem>,
        owned: List<BabyProduct>,
        diapersByTier: Map<DiaperSizeTier, List<BabyProduct>>,
        clothingByStage: Map<BabyGrowthStage?, List<BabyProduct>>
    ): GrowthStageSummary {
        val all = inventoryItems + clinicalCareItems
        val carriedOver = owned
            .filter {
                ProductStageResolver.isMultiStageDurable(it) &&
                    stage in ProductStageResolver.resolveApplicableStages(it)
            }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)

        val excessWarnings = detectExcessWarnings(stage, owned, diapersByTier, clothingByStage)

        return GrowthStageSummary(
            stage = stage,
            inventoryItems = inventoryItems,
            clinicalCareItems = clinicalCareItems,
            coveredCount = all.count { it.isCovered },
            totalCount = all.size,
            carriedOverDurableNames = carriedOver,
            excessWarnings = excessWarnings
        )
    }

    private fun detectExcessWarnings(
        stage: BabyGrowthStage,
        owned: List<BabyProduct>,
        diapersByTier: Map<DiaperSizeTier, List<BabyProduct>>,
        clothingByStage: Map<BabyGrowthStage?, List<BabyProduct>>
    ): List<String> {
        val warnings = mutableListOf<String>()
        val stageClothes = clothingByStage[stage].orEmpty().sumOf { it.effectiveTotalUnits }
        when (stage) {
            BabyGrowthStage.ARRIVAL_MONTH_1 -> {
                val rnDiapers = diapersByTier[DiaperSizeTier.RN].orEmpty().sumOf { it.effectiveTotalUnits }
                if (rnDiapers > 180) {
                    warnings.add("Pañales RN: $rnDiapers uds (suele sobrar arriba de 180 uds; el bebé cambia rápido a talla P)")
                }
                if (stageClothes > 14) {
                    warnings.add("Ropita RN: $stageClothes prendas (suele quedar pequeña en pocas semanas arriba de 14 prendas)")
                }
                val thermometers = owned.count { matchesAny(it, "termómetro", "termometro") }
                if (thermometers > 2) {
                    warnings.add("Termómetros: tienes $thermometers registrados (con 1 o 2 suele bastar)")
                }
                val nailClippers = owned.count { matchesAny(it, "cortauñas", "cortaunas", "corta uña") }
                if (nailClippers > 2) {
                    warnings.add("Cortauñas: tienes $nailClippers registrados (con 1 o 2 suele bastar)")
                }
                val colognesAndSoaps = owned.count {
                    it.category == ProductCategory.WIPES_HYGIENE && matchesAny(it, "colonia", "jab", "shamp", "chamb")
                }
                if (colognesAndSoaps > 4) {
                    warnings.add("Jabones/colonias: $colognesAndSoaps artículos (evita acumular antes de probar tolerancia en su piel)")
                }
            }
            BabyGrowthStage.MONTHS_1_TO_3 -> {
                val pDiapers = diapersByTier[DiaperSizeTier.P].orEmpty().sumOf { it.effectiveTotalUnits }
                if (pDiapers > 320) {
                    warnings.add("Pañales Talla P: $pDiapers uds (sobrepasa el estimado típico de ~320 uds)")
                }
                if (stageClothes > 20) {
                    warnings.add("Ropita 0–3M: $stageClothes prendas (suele sobrar arriba de 20 prendas)")
                }
            }
            BabyGrowthStage.MONTHS_3_TO_6 -> {
                val mDiapers = diapersByTier[DiaperSizeTier.M].orEmpty().sumOf { it.effectiveTotalUnits }
                if (mDiapers > 360) {
                    warnings.add("Pañales Talla M: $mDiapers uds (sobrepasa el estimado típico de ~360 uds)")
                }
                if (stageClothes > 20) {
                    warnings.add("Ropita 3–6M: $stageClothes prendas (suele sobrar arriba de 20 prendas)")
                }
            }
            BabyGrowthStage.MONTHS_6_TO_9 -> {
                val gDiapers = diapersByTier[DiaperSizeTier.G].orEmpty().sumOf { it.effectiveTotalUnits }
                if (gDiapers > 320) {
                    warnings.add("Pañales Talla G: $gDiapers uds (revisa si conviene no seguir comprando antes de probar ajuste)")
                }
                if (stageClothes > 18) {
                    warnings.add("Ropita 6–9M: $stageClothes prendas (suele sobrar arriba de 18 prendas)")
                }
            }
            BabyGrowthStage.MONTHS_9_TO_12 -> {
                val gXgDiapers = (diapersByTier[DiaperSizeTier.G].orEmpty() + diapersByTier[DiaperSizeTier.XG_PLUS].orEmpty())
                    .sumOf { it.effectiveTotalUnits }
                if (gXgDiapers > 320) {
                    warnings.add("Pañales G/XG: $gXgDiapers uds (sobrepasa el estimado típico de ~320 uds)")
                }
                if (stageClothes > 18) {
                    warnings.add("Ropita 9–12M: $stageClothes prendas (suele sobrar arriba de 18 prendas)")
                }
            }
        }
        return warnings
    }

    private fun inventoryItem(
        id: String,
        stage: BabyGrowthStage,
        title: String,
        subtitle: String,
        minimumLabel: String,
        target: Int,
        matched: List<BabyProduct>,
        countUnits: Boolean = false,
        countPackages: Boolean = false,
        checkedCareIds: Set<String>
    ): GrowthChecklistItem {
        val current = when {
            countUnits -> matched.sumOf { it.effectiveTotalUnits }
            countPackages -> matched.sumOf { it.packageCount.coerceAtLeast(1) }
            else -> matched.size
        }
        return GrowthChecklistItem(
            id = id,
            stage = stage,
            kind = ChecklistItemKind.INVENTORY_ESSENTIAL,
            title = title,
            subtitle = subtitle,
            minimumLabel = minimumLabel,
            minimumTarget = target,
            currentInInventory = current,
            matchedProductNames = matched.map { it.name }.distinct().take(4),
            isManuallyChecked = id in checkedCareIds
        )
    }

    private fun clinicalItem(
        id: String,
        stage: BabyGrowthStage,
        title: String,
        subtitle: String,
        minimumLabel: String,
        matched: List<BabyProduct>,
        checkedCareIds: Set<String>,
        guidance: String
    ): GrowthChecklistItem {
        return GrowthChecklistItem(
            id = id,
            stage = stage,
            kind = ChecklistItemKind.CLINICAL_CARE,
            title = title,
            subtitle = subtitle,
            minimumLabel = minimumLabel,
            minimumTarget = 1,
            currentInInventory = matched.size,
            matchedProductNames = matched.map { it.name }.distinct().take(3),
            isManuallyChecked = id in checkedCareIds,
            clinicalGuidance = guidance
        )
    }

    private fun matchesAny(product: BabyProduct, vararg keywords: String): Boolean {
        val haystack = "${product.name} ${product.brand} ${product.model} ${product.ingredients}".lowercase()
        return keywords.any { haystack.contains(it.lowercase()) }
    }

    companion object {
        /**
         * Clasifica cada prenda en exactamente una etapa de crecimiento (sin doble conteo).
         */
        fun classifyClothingSize(product: BabyProduct): BabyGrowthStage? {
            val raw = product.stageSize.ifBlank { product.name }.trim()
            if (raw.isBlank()) return null

            return when {
                Regex("9\\s*[-a–]\\s*12\\s*M|\\b12\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> BabyGrowthStage.MONTHS_9_TO_12
                Regex("6\\s*[-a–]\\s*9\\s*M|\\b9\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> BabyGrowthStage.MONTHS_6_TO_9
                Regex("3\\s*[-a–]\\s*6\\s*M|\\b6\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> BabyGrowthStage.MONTHS_3_TO_6
                Regex("0\\s*[-a–]\\s*3\\s*M|\\b3\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> BabyGrowthStage.MONTHS_1_TO_3
                Regex("\\bRN\\b|reci[eé]n\\s*nacido|0\\s*[-a–]\\s*1\\s*M|newborn", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> BabyGrowthStage.ARRIVAL_MONTH_1
                else -> null
            }
        }
    }
}
