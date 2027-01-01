package com.example.llegadadelbebe.domain.usecase

import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ConsumableCategoryAudit
import com.example.llegadadelbebe.domain.model.ConsumablesAuditSummary
import com.example.llegadadelbebe.domain.model.DiaperSizeBreakdown
import com.example.llegadadelbebe.domain.model.DiaperSizeTier
import com.example.llegadadelbebe.domain.model.GeneralConsumablesSummary
import com.example.llegadadelbebe.domain.model.HospitalBagCheckItem
import com.example.llegadadelbebe.domain.model.HospitalBagSection
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductStatus
import com.example.llegadadelbebe.domain.model.StockStatus

/**
 * Caso de uso para auditar consumibles neonatales basados en guías pediátricas y tallas de Venezuela:
 * - Tallas de pañales: RN (hasta 4.5kg), P (4 a 6kg), M (6 a 9.5kg), G (9 a 12.5kg).
 * - Conteo estricto por paquetes y unidades totales (ej: 1 paquete de 24 pañales = 24 unidades).
 * - Talla RN: se usa solo 2-3 semanas (máx 160-180 unidades recomendadas para evitar compras en exceso).
 * - Talla P: requerirá entre 200 y 240 unidades para el primer mes y medio.
 * - Talla M: 2do y 3er mes (~200 a 300 unidades).
 * - Talla G: Para cuando supere los 9 kg (excelente si se recibe en baby shower o regalos).
 * - Toallitas húmedas: Conteo de paquetes y toallitas totales (meta ~3-4 paquetes / 240 toallitas).
 * - Organizado en 3 secciones:
 *   1) Llegada del Bebé (Casa / Semanas Iniciales)
 *   2) El Bolsito para el Día del Parto (Maleta Clínica: Bebé, Mamá Britney, Papá Edward)
 *   3) Para Después del Nacimiento (Etapas Posteriores & Reserva)
 */
class EvaluateConsumablesUseCase {

    fun execute(products: List<BabyProduct>, geminiCustomAdvice: String = ""): ConsumablesAuditSummary {
        // Filtro de pañales que ya poseemos (excluyendo pendientes por comprar)
        val ownedProducts = products.filter { it.status != ProductStatus.PENDING }
        val diaperProducts = ownedProducts.filter { it.category == ProductCategory.DIAPERS }

        // Clasificación determinista y mutuamente excluyente por talla (sin doble conteo ni falsos positivos por "kg")
        val diapersByTier = diaperProducts.groupBy { classifyDiaperSize(it) }
        val diapersRnItems = diapersByTier[DiaperSizeTier.RN].orEmpty()
        val diapersPItems = diapersByTier[DiaperSizeTier.P].orEmpty()
        val diapersMItems = diapersByTier[DiaperSizeTier.M].orEmpty()
        val diapersGItems = diapersByTier[DiaperSizeTier.G].orEmpty()
        val diapersXgItems = diapersByTier[DiaperSizeTier.XG_PLUS].orEmpty()

        // 1. Pañales Talla RN (Recién Nacido / hasta 4.5 kg)
        val diapersRnCount = diapersRnItems.sumOf { it.effectiveTotalUnits }
        val diapersRnPacks = diapersRnItems.sumOf { it.packageCount.coerceAtLeast(1) }

        val diapersRnAudit = when {
            diapersRnCount > 180 -> ConsumableCategoryAudit(
                categoryName = "Pañales Talla RN (Recién Nacido)",
                detailLabel = "$diapersRnCount pañales en $diapersRnPacks paquete(s)",
                currentUnits = diapersRnCount,
                recommendedUnits = 140,
                status = StockStatus.EXCESS_WARNING,
                recommendationMessage = "¡Tienen $diapersRnCount pañales RN! Se sugiere no comprar más; el bebé crece rápido (~25g/día) y podrían perderse."
            )
            diapersRnCount in 100..180 -> ConsumableCategoryAudit(
                categoryName = "Pañales Talla RN (Recién Nacido)",
                detailLabel = "$diapersRnCount pañales en $diapersRnPacks paquete(s) (~2-3 semanas)",
                currentUnits = diapersRnCount,
                recommendedUnits = 140,
                status = StockStatus.OPTIMAL,
                recommendationMessage = "Excelente reserva de talla RN para las primeras semanas del bebé y la clínica."
            )
            else -> ConsumableCategoryAudit(
                categoryName = "Pañales Talla RN (Recién Nacido)",
                detailLabel = "$diapersRnCount pañales registrados ($diapersRnPacks paquete(s))",
                currentUnits = diapersRnCount,
                recommendedUnits = 120,
                status = StockStatus.DEFICIT,
                recommendationMessage = "Se sugiere adquirir al menos 1 o 2 paquetes más de Talla RN (meta sugerida: ~120-140 uds)."
            )
        }

        // 2. Pañales Talla P (Pequeño / 4 a 6 kg / Etapa 1)
        val diapersPCount = diapersPItems.sumOf { it.effectiveTotalUnits }
        val diapersPPacks = diapersPItems.sumOf { it.packageCount.coerceAtLeast(1) }

        val diapersPAudit = if (diapersPCount >= 180) {
            ConsumableCategoryAudit(
                categoryName = "Pañales Talla P (Pequeño / 4-6 kg)",
                detailLabel = "$diapersPCount pañales en $diapersPPacks paquete(s)",
                currentUnits = diapersPCount,
                recommendedUnits = 200,
                status = StockStatus.COVERED,
                recommendationMessage = "Buena cobertura para cuando el niño supere los 4 kg (mes 1 al 2)."
            )
        } else {
            ConsumableCategoryAudit(
                categoryName = "Pañales Talla P (Pequeño / 4-6 kg)",
                detailLabel = "$diapersPCount pañales en $diapersPPacks paquete(s)",
                currentUnits = diapersPCount,
                recommendedUnits = 200,
                status = StockStatus.DEFICIT,
                recommendationMessage = "Es momento de aprovechar ofertas en Talla P (meta: ~180-200 pañales)."
            )
        }

        // 3. Pañales Talla M (Mediano / 6 a 9.5 kg / Etapa 2)
        val diapersMCount = diapersMItems.sumOf { it.effectiveTotalUnits }
        val diapersMPacks = diapersMItems.sumOf { it.packageCount.coerceAtLeast(1) }

        val diapersMAudit = if (diapersMCount >= 160) {
            ConsumableCategoryAudit(
                categoryName = "Pañales Talla M (Mediano / 6-9.5 kg)",
                detailLabel = "$diapersMCount pañales en $diapersMPacks paquete(s)",
                currentUnits = diapersMCount,
                recommendedUnits = 180,
                status = StockStatus.COVERED,
                recommendationMessage = "Excelente reserva de Talla M. Es la que más tiempo durará en el primer semestre."
            )
        } else {
            ConsumableCategoryAudit(
                categoryName = "Pañales Talla M (Mediano / 6-9.5 kg)",
                detailLabel = "$diapersMCount pañales en $diapersMPacks paquete(s)",
                currentUnits = diapersMCount,
                recommendedUnits = 180,
                status = if (diapersMCount > 0) StockStatus.COVERED else StockStatus.DEFICIT,
                recommendationMessage = if (diapersMCount > 0) "Tienen $diapersMCount pañales de reserva para cuando crezca." else "Pueden ir adquiriendo paquetes de Talla M si ven promociones."
            )
        }

        // 4. Pañales Talla G (Grande / 9 a 12.5 kg / Etapa 3)
        val diapersGCount = diapersGItems.sumOf { it.effectiveTotalUnits }
        val diapersGPacks = diapersGItems.sumOf { it.packageCount.coerceAtLeast(1) }

        val diapersGAudit = ConsumableCategoryAudit(
            categoryName = "Pañales Talla G (Grande / 9-12.5 kg)",
            detailLabel = "$diapersGCount pañales en $diapersGPacks paquete(s)",
            currentUnits = diapersGCount,
            recommendedUnits = 120,
            status = if (diapersGCount > 0) StockStatus.OPTIMAL else StockStatus.COVERED,
            recommendationMessage = if (diapersGCount > 0) "¡Genial! Ya tienen reserva de Talla G (comprados o regalados) para cuando supere los 9 kg." else "Talla G es para más adelante (a partir del 5to-6to mes). ¡Ideal para pedir en baby shower!"
        )

        // 4b. Pañales Talla XG / XXG (incluidos en el total consolidado)
        val diapersXgCount = diapersXgItems.sumOf { it.effectiveTotalUnits }
        val diapersXgPacks = diapersXgItems.sumOf { it.packageCount.coerceAtLeast(1) }

        // 5. Toallitas húmedas
        val wipesItems = products.filter {
            it.category == ProductCategory.WIPES_HYGIENE &&
            it.status != ProductStatus.PENDING &&
            (it.name.contains("toall", ignoreCase = true) || it.name.contains("wipes", ignoreCase = true))
        }
        val wipesPacks = wipesItems.sumOf { it.packageCount.coerceAtLeast(1) }
        val wipesTotalUnits = wipesItems.sumOf { it.effectiveTotalUnits }

        val wipesAudit = if (wipesPacks >= 3 || wipesTotalUnits >= 200) {
            ConsumableCategoryAudit(
                categoryName = "Toallitas Húmedas",
                detailLabel = "$wipesPacks paquetes ($wipesTotalUnits toallitas en total)",
                currentUnits = wipesPacks,
                recommendedUnits = 3,
                status = StockStatus.OPTIMAL,
                recommendationMessage = "Cubierto para el primer mes. Asegurarse de que sean hipoalergénicas y sin perfume."
            )
        } else {
            ConsumableCategoryAudit(
                categoryName = "Toallitas Húmedas",
                detailLabel = "$wipesPacks paquete(s) ($wipesTotalUnits toallitas)",
                currentUnits = wipesPacks,
                recommendedUnits = 3,
                status = StockStatus.DEFICIT,
                recommendationMessage = "Faltan ${3 - wipesPacks} paquete(s) para asegurar el primer mes (~200 toallitas)."
            )
        }

        // 6. Champús / Jabones / Baño
        val soapsItems = products.filter {
            it.category == ProductCategory.WIPES_HYGIENE &&
            it.status != ProductStatus.PENDING &&
            (it.name.contains("jab", ignoreCase = true) || it.name.contains("shamp", ignoreCase = true) || it.name.contains("chamb", ignoreCase = true) || it.name.contains("baño", ignoreCase = true) || it.name.contains("soap", ignoreCase = true))
        }
        val soapsCount = soapsItems.sumOf { it.packageCount.coerceAtLeast(1) }

        val soapsAudit = if (soapsCount >= 1) {
            ConsumableCategoryAudit(
                categoryName = "Champú / Jabón Líquido Neutro",
                detailLabel = "$soapsCount frasco(s)",
                currentUnits = soapsCount,
                recommendedUnits = 1,
                status = StockStatus.OPTIMAL,
                recommendationMessage = "1 frasco de 400ml dura entre 3 y 4 meses. ¡Están cubiertos!"
            )
        } else {
            ConsumableCategoryAudit(
                categoryName = "Champú / Jabón Líquido Neutro",
                detailLabel = "$soapsCount frasco(s)",
                currentUnits = soapsCount,
                recommendedUnits = 1,
                status = StockStatus.DEFICIT,
                recommendationMessage = "Falta adquirir 1 frasco de champú/jabón líquido hipoalergénico sin lágrimas."
            )
        }

        // 7 & 8. Ropita RN y 0-3M sin doble conteo (ej. "RN / 0-3M" cuenta una sola vez en 0-3M)
        val ownedClothing = ownedProducts.filter { it.category == ProductCategory.CLOTHING }
        var clothesRn = 0
        var clothes0to3 = 0
        ownedClothing.forEach { item ->
            val sizeText = item.stageSize.ifBlank { item.name }
            val is0to3 = sizeText.contains("0-3", ignoreCase = true) ||
                Regex("\\b3\\s*M\\b", RegexOption.IGNORE_CASE).containsMatchIn(sizeText)
            val isRn = sizeText.contains("RN", ignoreCase = true) ||
                sizeText.contains("Recién Nacido", ignoreCase = true) ||
                sizeText.contains("Recien Nacido", ignoreCase = true)
            when {
                is0to3 -> clothes0to3 += item.effectiveTotalUnits
                isRn -> clothesRn += item.effectiveTotalUnits
            }
        }

        val clothingRnAudit = ConsumableCategoryAudit(
            categoryName = "Ropita Talla RN (0-1 Mes)",
            detailLabel = "$clothesRn prendas registradas",
            currentUnits = clothesRn,
            recommendedUnits = 8,
            status = if (clothesRn >= 6) StockStatus.OPTIMAL else StockStatus.DEFICIT,
            recommendationMessage = if (clothesRn >= 6) "Suficiente para la clínica y las primeras 2 semanas." else "Recomendado tener 6 a 8 mudas en RN."
        )

        val clothing0to3Audit = ConsumableCategoryAudit(
            categoryName = "Ropita Talla 0-3 Meses",
            detailLabel = "$clothes0to3 prendas registradas",
            currentUnits = clothes0to3,
            recommendedUnits = 12,
            status = if (clothes0to3 >= 10) StockStatus.OPTIMAL else StockStatus.DEFICIT,
            recommendationMessage = if (clothes0to3 >= 10) "Excelente guardarropa para el primer trimestre del niño." else "Recomendado acumular entre 10 y 12 bodies/pijamas."
        )

        // 8b. Pomada / Crema Protectora de Pañal
        val creamItems = ownedProducts.filter { prod ->
            val text = "${prod.name} ${prod.brand} ${prod.model}".lowercase()
            prod.category in listOf(ProductCategory.WIPES_HYGIENE, ProductCategory.HEALTH) &&
                (text.contains("crema cero") || text.contains("pomada") || text.contains("pañalitis") ||
                 text.contains("panalitis") || text.contains("antipa") || text.contains("desitin") ||
                 text.contains("óxido de zinc") || text.contains("oxido de zinc") || text.contains("crema protectora"))
        }
        val creamCount = creamItems.sumOf { it.packageCount.coerceAtLeast(1) }
        val diaperCreamAudit = ConsumableCategoryAudit(
            categoryName = "Pomada Protectora de Pañal",
            detailLabel = "$creamCount tubo(s) / frasco(s)",
            currentUnits = creamCount,
            recommendedUnits = 1,
            status = if (creamCount >= 1) StockStatus.OPTIMAL else StockStatus.DEFICIT,
            recommendationMessage = if (creamCount >= 1) "Ya tienen pomada protectora para prevenir rozaduras desde la clínica." else "Agrega 1 tubo de crema antipañalitis con óxido de zinc para la clínica y casa."
        )

        // 8c. Kit de Salud y Aseo (termómetro, cortauñas, aspirador nasal, cepillo/peine)
        val healthKitItems = ownedProducts.filter { prod ->
            val text = "${prod.name} ${prod.model}".lowercase()
            prod.category == ProductCategory.HEALTH ||
                text.contains("termómetro") || text.contains("termometro") ||
                text.contains("cortauñas") || text.contains("cortaunas") ||
                text.contains("aspirador") || text.contains("cepillo") || text.contains("peine")
        }
        val healthKitCount = healthKitItems.size
        val healthKitAudit = ConsumableCategoryAudit(
            categoryName = "Kit de Salud y Cuidado Neonatal",
            detailLabel = "$healthKitCount artículo(s) esenciales",
            currentUnits = healthKitCount,
            recommendedUnits = 4,
            status = when {
                healthKitCount >= 4 -> StockStatus.OPTIMAL
                healthKitCount >= 2 -> StockStatus.COVERED
                else -> StockStatus.DEFICIT
            },
            recommendationMessage = if (healthKitCount >= 4) {
                "Botiquín neonatal bien equipado (termómetro, cortauñas, aspirador, cepillo)."
            } else {
                "Ideal reunir termómetro digital, cortauñas punta roma, aspirador nasal y cepillo suave."
            }
        )

        // 8d. Alimentación y Lactancia (teteros, biberones, chupones, extractores)
        val feedingItems = ownedProducts.filter { it.category == ProductCategory.FEEDING }
        val feedingCount = feedingItems.size
        val feedingAudit = ConsumableCategoryAudit(
            categoryName = "Alimentación y Lactancia",
            detailLabel = "$feedingCount artículo(s) listos",
            currentUnits = feedingCount,
            recommendedUnits = 2,
            status = if (feedingCount >= 2) StockStatus.OPTIMAL else StockStatus.DEFICIT,
            recommendationMessage = if (feedingCount >= 2) {
                "Cuentan con apoyo de alimentación/biberones listo para Ethan Eduardo."
            } else {
                "Tener al menos 2 teteros anticólicos o accesorios básicos de lactancia da tranquilidad."
            }
        )

        // 8e. Cuna y Descanso Seguro
        val sleepItems = ownedProducts.filter { it.category == ProductCategory.CRIB_SLEEP }
        val sleepCount = sleepItems.size
        val sleepAudit = ConsumableCategoryAudit(
            categoryName = "Cuna, Nido y Descanso",
            detailLabel = "$sleepCount artículo(s) registrados",
            currentUnits = sleepCount,
            recommendedUnits = 2,
            status = if (sleepCount >= 2) StockStatus.OPTIMAL else StockStatus.DEFICIT,
            recommendationMessage = if (sleepCount >= 2) {
                "Espacio de sueño acolchado y frazadas/nido en marcha para las noches en casa."
            } else {
                "Aseguren superficie firme de descanso y 2 sábanas o frazadas de algodón."
            }
        )

        // 8f. Paseo y Transporte
        val transportItems = ownedProducts.filter { it.category == ProductCategory.TRANSPORT }
        val transportCount = transportItems.size
        val transportAudit = ConsumableCategoryAudit(
            categoryName = "Paseo y Transporte Seguro",
            detailLabel = "$transportCount artículo(s) registrados",
            currentUnits = transportCount,
            recommendedUnits = 1,
            status = if (transportCount >= 1) StockStatus.OPTIMAL else StockStatus.DEFICIT,
            recommendationMessage = if (transportCount >= 1) {
                "Ya tienen artículo clave de traslado/paseo para el regreso a casa."
            } else {
                "Recuerden planificar portabebé/silla de auto homologada para el alta clínica."
            }
        )

        // 9. Artículos Regalados / Baby Shower
        val giftedProducts = products.filter { it.status == ProductStatus.GIFTED }
        val giftedCount = giftedProducts.sumOf { it.effectiveTotalUnits }
        val giftedAudit = if (giftedProducts.isNotEmpty()) {
            ConsumableCategoryAudit(
                categoryName = "Regalos Recibidos / Baby Shower 🎁",
                detailLabel = "$giftedCount artículos obsequiados con amor",
                currentUnits = giftedCount,
                recommendedUnits = 1,
                status = StockStatus.OPTIMAL,
                recommendationMessage = "Tienen ${giftedProducts.size} tipos de artículos regalados por familiares y amigos."
            )
        } else null

        // Desglose consolidado para "Generalizar todo en Qué Tenemos" (incluyendo XG/XXG si existen)
        val totalDiapersPacks = diapersRnPacks + diapersPPacks + diapersMPacks + diapersGPacks + diapersXgPacks
        val totalDiapersUnits = diapersRnCount + diapersPCount + diapersMCount + diapersGCount + diapersXgCount
        val xgBreakdown = if (diapersXgCount > 0) {
            DiaperSizeBreakdown(
                sizeLabel = "Talla XG / XXG",
                weightRange = "Más de 12 kg (reserva futura)",
                packagesCount = diapersXgPacks,
                unitsCount = diapersXgCount,
                recommendedMaxUnits = 120,
                status = StockStatus.OPTIMAL,
                pediatricNote = "Reserva a largo plazo guardada cerrada en casa."
            )
        } else null

        val generalSummary = GeneralConsumablesSummary(
            totalDiaperPackages = totalDiapersPacks,
            totalDiaperUnits = totalDiapersUnits,
            sizeRn = DiaperSizeBreakdown(
                sizeLabel = "Talla RN (Recién Nacido)",
                weightRange = "Hasta 4.5 kg (~2-4 semanas)",
                packagesCount = diapersRnPacks,
                unitsCount = diapersRnCount,
                recommendedMaxUnits = 160,
                status = diapersRnAudit.status,
                pediatricNote = "Uso: 8-10 pañales/día. Consejo: No superar 160 uds; el bebé sube ~25g al día y pasarán rápido a talla P."
            ),
            sizeP = DiaperSizeBreakdown(
                sizeLabel = "Talla P (Etapa 1)",
                weightRange = "4 a 6 kg (~1.5 a 2 meses)",
                packagesCount = diapersPPacks,
                unitsCount = diapersPCount,
                recommendedMaxUnits = 240,
                status = diapersPAudit.status,
                pediatricNote = "Uso: 7-9 pañales/día. Requerimiento promedio para 6 semanas: 200 a 240 unidades."
            ),
            sizeM = DiaperSizeBreakdown(
                sizeLabel = "Talla M (Etapa 2)",
                weightRange = "6 a 9.5 kg (~3 a 6 meses)",
                packagesCount = diapersMPacks,
                unitsCount = diapersMCount,
                recommendedMaxUnits = 300,
                status = diapersMAudit.status,
                pediatricNote = "Es la talla más duradera del primer año (~6 pañales/día). Pueden acumular paquetes en ofertas."
            ),
            sizeG = DiaperSizeBreakdown(
                sizeLabel = "Talla G (Etapa 3)",
                weightRange = "9 a 12.5 kg (a partir del 6to mes)",
                packagesCount = diapersGPacks,
                unitsCount = diapersGCount,
                recommendedMaxUnits = 150,
                status = diapersGAudit.status,
                pediatricNote = "Reserva a largo plazo. Ideal para pedir en Baby Shower sin abrir empaques."
            ),
            totalWipesPackages = wipesPacks,
            totalWipesUnits = wipesTotalUnits,
            sizeXgPlus = xgBreakdown
        )

        // Secciones completas para el Bolsito del Día del Parto (Maleta Clínica)
        val hospitalBagSections = listOf(
            HospitalBagSection(
                id = "baby",
                title = "Bolso del Bebé",
                icon = "👶",
                description = "Mudas, higiene inmediata y confort para el recién nacido.",
                items = listOf(
                    HospitalBagCheckItem("b_clothes", "4 Mudas Completas de Ropita", "Bodies cruzados, batitas de algodón, pantalón con pie, gorrito y mitones", "4 mudas completas", "BABY"),
                    HospitalBagCheckItem("b_leaving", "1 Muda Especial para la Salida", "Conjunto de algodón suave para el primer regreso a casa", "1 muda", "BABY"),
                    HospitalBagCheckItem("b_diapers", "Pañales Talla RN para la Clínica", "Paquete cerrado de Talla RN (o 12-14 pañales en bolsita hermética)", "1 pqte / 14 uds", "BABY"),
                    HospitalBagCheckItem("b_wipes", "Toallitas Húmedas para Recién Nacido", "Sin alcohol, sin perfume, con tapa dura para evitar que se sequen", "1 paquete", "BABY"),
                    HospitalBagCheckItem("b_blankets", "2 Mantas o Arrullos de Algodón", "Para envolver al bebé y mantener su temperatura tras nacer", "2 mantitas", "BABY"),
                    HospitalBagCheckItem("b_burp", "4 Pañitos de Tela / Babitas", "Algodón suave para limpiar gases o regurgitación", "4 babitas", "BABY"),
                    HospitalBagCheckItem("b_towel", "1 Toalla de Baño con Capucha", "100% algodón suave para su primer aseo", "1 toalla", "BABY"),
                    HospitalBagCheckItem("b_cream", "Pomada Protectora de Pañal", "Con óxido de zinc para prevenir irritaciones por meconio", "1 tubo", "BABY"),
                    HospitalBagCheckItem("b_cord", "Kit de Curación de Cordón Umbilical", "Alcohol al 70% y gasas estériles (o antiséptico pediátrico)", "1 kit", "BABY")
                )
            ),
            HospitalBagSection(
                id = "mom",
                title = "Bolso de Mamá (Britney)",
                icon = "🌸",
                description = "Comodidad, recuperación postparto y lactancia materna.",
                items = listOf(
                    HospitalBagCheckItem("m_gowns", "2 a 3 Batas o Camisones de Lactancia", "Abiertos al frente con botones para amamantar con comodidad", "2-3 camisones", "MOM"),
                    HospitalBagCheckItem("m_leaving", "1 Muda Cómoda y Holgada para el Alta", "Ropa de maternidad suave para salir del hospital", "1 muda", "MOM"),
                    HospitalBagCheckItem("m_bras", "2 Sostenes de Lactancia y Discos Absorbentes", "Sin aros metálicos que compriman el pecho + discos protectores", "2 sostenes + discos", "MOM"),
                    HospitalBagCheckItem("m_pads", "1 Paquete de Toallas Sanitarias Postparto", "De maternidad (máxima absorción para los loquios)", "1 paquete", "MOM"),
                    HospitalBagCheckItem("m_underwear", "4 Bragas de Algodón o Desechables Postparto", "Tiro alto que no presione la zona pélvica", "4-5 unidades", "MOM"),
                    HospitalBagCheckItem("m_slippers", "Pantuflas y Sandalias Antideslizantes", "Para caminar en la habitación y para entrar a la ducha", "2 pares", "MOM"),
                    HospitalBagCheckItem("m_toiletry", "Neceser de Aseo Personal Completo", "Cepillo, pasta dental, jabón neutro, champú, cepillo y bálsamo labial", "1 neceser", "MOM"),
                    HospitalBagCheckItem("m_pillow", "Almohada o Cojín de Lactancia", "Facilita la postura correcta para amamantar sin forzar la espalda", "1 unidad", "MOM")
                )
            ),
            HospitalBagSection(
                id = "dad",
                title = "Bolso de Papá (Edward) y Documentos",
                icon = "💙",
                description = "Documentación legal, logística, energía y apoyo.",
                items = listOf(
                    HospitalBagCheckItem("d_docs", "Carpeta con Documentos y Cédulas", "Cédulas originales de Edward y Britney, seguro, analíticas y ecografías", "Carpeta completa", "DAD"),
                    HospitalBagCheckItem("d_chargers", "Cargadores de Celular de Cable Largo y Powerbank", "Para mantener los teléfonos con batería para fotos y llamadas familiares", "2 cables + powerbank", "DAD"),
                    HospitalBagCheckItem("d_clothes", "Muda Cómoda y Chaqueta/Suéter Abrigado", "En la clínica el aire acondicionado suele ser muy frío durante la noche", "1 muda + suéter", "DAD"),
                    HospitalBagCheckItem("d_snacks", "Botellas de Agua y Snacks Ligeros", "Frutos secos, barras de cereal o galletas para reponer energías", "Agua + snacks", "DAD"),
                    HospitalBagCheckItem("d_contacts", "Lista de Contactos Prioritarios", "Familiares cercanos para avisar inmediatamente la llegada del bebé", "Lista lista", "DAD")
                )
            )
        )

        // Coincidencia automática de ítems del bolso del bebé que ya existen en el inventario de casa
        val matchedBagIds = buildSet {
            if (clothesRn + clothes0to3 >= 4) add("b_clothes")
            if (diapersRnCount > 0) add("b_diapers")
            if (wipesPacks > 0) add("b_wipes")
            if (creamCount > 0) add("b_cream")
            val ownedTextAll = ownedProducts.map { "${it.name} ${it.model}".lowercase() }
            if (ownedTextAll.any { it.contains("manta") || it.contains("frazada") || it.contains("arrullo") || it.contains("cobija") }) {
                add("b_blankets")
            }
            if (ownedTextAll.any { it.contains("toalla") && !it.contains("toallita") && !it.contains("húmeda") && !it.contains("humeda") }) {
                add("b_towel")
            }
            if (ownedTextAll.any { it.contains("babita") || it.contains("pañito") || it.contains("panito") || it.contains("muselina") }) {
                add("b_burp")
            }
            if (ownedTextAll.any { it.contains("gasa") || it.contains("cordón") || it.contains("cordon") || it.contains("antiséptico") || it.contains("antiseptico") }) {
                add("b_cord")
            }
        }

        return ConsumablesAuditSummary(
            diapersRn = diapersRnAudit,
            diapersSizeP = diapersPAudit,
            diapersSizeM = diapersMAudit,
            diapersSizeG = diapersGAudit,
            wipes = wipesAudit,
            babySoaps = soapsAudit,
            clothingRn = clothingRnAudit,
            clothing0to3M = clothing0to3Audit,
            giftedAudit = giftedAudit,
            geminiSmartAdvice = geminiCustomAdvice,
            generalSummary = generalSummary,
            hospitalBagSections = hospitalBagSections,
            diaperCream = diaperCreamAudit,
            healthKit = healthKitAudit,
            feedingEssentials = feedingAudit,
            sleepEssentials = sleepAudit,
            transportEssentials = transportAudit,
            inventoryMatchedBagItemIds = matchedBagIds
        )
    }

    companion object {
        /**
         * Clasifica un pañal en una única talla sin solapamiento:
         * - Elimina expresiones de peso ("4-6 kg", "9kg") para que "kg" jamás dispare Talla G.
         * - Prioriza los tokens explícitos en `stageSize` antes de revisar `name` (ej. "Etapa 2 Pequeño" con stageSize="P" -> P).
         */
        fun classifyDiaperSize(product: BabyProduct): DiaperSizeTier {
            fun stripWeights(raw: String): String = raw
                .replace(Regex("\\d+(\\.\\d+)?\\s*[-a–]\\s*\\d+(\\.\\d+)?\\s*k?g\\b", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("\\d+(\\.\\d+)?\\s*k?g\\b", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("\\d+(\\.\\d+)?\\s*lbs?\\b", RegexOption.IGNORE_CASE), " ")

            fun matchTier(text: String): DiaperSizeTier? {
                val cleaned = stripWeights(text).trim()
                if (cleaned.isBlank()) return null
                return when {
                    Regex("\\b(XXG|XXL|XG|XL)\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) -> DiaperSizeTier.XG_PLUS
                    Regex("\\bRN\\b|reci[eé]n\\s*nacido|newborn", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) -> DiaperSizeTier.RN
                    Regex("\\bP\\b|peque[nñ]|etapa\\s*1\\b|stage\\s*1\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) || cleaned == "1" -> DiaperSizeTier.P
                    Regex("\\bM\\b|median|etapa\\s*2\\b|stage\\s*2\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) || cleaned == "2" -> DiaperSizeTier.M
                    Regex("\\bG\\b|grand|etapa\\s*3\\b|stage\\s*3\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) || cleaned == "3" -> DiaperSizeTier.G
                    else -> null
                }
            }

            return matchTier(product.stageSize)
                ?: matchTier(product.name)
                ?: matchTier(product.model)
                ?: DiaperSizeTier.P
        }
    }
}
