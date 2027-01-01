package com.example.llegadadelbebe.domain.model

import kotlinx.serialization.Serializable

/**
 * Categorías de artículos para la llegada del bebé.
 */
enum class ProductCategory(val displayName: String, val icon: String) {
    CLOTHING("Ropita", "👕"),
    DIAPERS("Pañales", "🧷"),
    WIPES_HYGIENE("Higiene y Baño", "🛁"),
    FEEDING("Alimentación y Lactancia", "🍼"),
    CRIB_SLEEP("Cuna y Habitación", "🛏️"),
    TRANSPORT("Paseo y Auto", "🚗"),
    HEALTH("Salud y Botiquín", "🩺"),
    HOSPITAL_BAG("Maleta Clínica", "🏥")
}

/**
 * Estado de adquisición del producto.
 */
enum class ProductStatus(val label: String) {
    PURCHASED("Comprado"),
    GIFTED("Regalado / Baby Shower"),
    PENDING("Falta Adquirir"),
    HOSPITAL_PACKED("En Maleta Clínica")
}

/**
 * Nivel de seguridad dermatológica / pediátrica evaluado por Gemini 3.8.
 */
enum class ProductSafetyLevel(val label: String, val badgeIcon: String) {
    SAFE("Seguro RN", "🟢"),
    CAUTION("Precaución", "🟡"),
    WARNING("Riesgo / Evitar RN", "🔴")
}

/**
 * Entidad principal de producto para el inventario del bebé.
 */
@Serializable
data class BabyProduct(
    val id: String,
    val name: String,
    val brand: String = "",
    val model: String = "",
    val category: ProductCategory,
    val stageSize: String = "",       // Ej: "RN", "P", "M", "G", "0-3M", "3-6M"
    val packageCount: Int = 1,        // Paquetes contenidos (ej: 1 paquete)
    val unitsPerPackage: Int = 1,     // Unidades contenidas por paquete (ej: 24 pañales)
    val quantityCurrent: Int = 1,     // Total de unidades calculadas
    val quantityTarget: Int = 1,
    val status: ProductStatus = ProductStatus.PURCHASED,
    val ingredients: String = "",     // Ingredientes de cosméticos/alimentos o composición textil
    val risksAndWarnings: String = "",// Riesgos, alérgenos, fragancias, advertencias de uso detectadas por Gemini
    val safetyLevel: ProductSafetyLevel = ProductSafetyLevel.SAFE,
    val manufacturedIn: String = "",  // País o lugar de origen/fabricación
    val expirationDate: String = "",  // Fecha de vencimiento/caducidad (si aplica)
    val photoBase64: String = "",     // Miniatura optimizada en Base64 (fallback offline / retrocompatibilidad)
    val rawPhotoBase64: String = "",  // Miniatura de la foto real tomada con la cámara (respaldo)
    val photoUrl: String = "",        // URL HD en Google Drive (01_Portadas_Catalogo) o catálogo oficial
    val rawPhotoUrl: String = "",     // URL HD en Google Drive de la foto original tomada
    val galleryPhotoUrls: List<String> = emptyList(), // URLs HD en Drive de todas las fotos (frente, ingredientes, etiqueta, código)
    val barcode: String = "",         // Código de barras (EAN-13, UPC)
    val countryVariant: String = "",  // Variante regional (ej: "Venezuela 🇻🇪", "Internacional")
    val usefulUntilAge: String = "",  // Ropita: hasta qué edad/meses es útil
    val missingInfoPrompt: String = "",// Alerta si faltan datos y se requiere foto del reverso
    val notes: String = "",
    val geminiOpinion: String = "",   // Consejo u opinión extraído por Gemini 3.8
    val registeredBy: String = "",    // "Papá (Edward)" o "Mamá (Britney)"
    val updatedAt: Long = System.currentTimeMillis(),
    val referencePriceUsd: Double? = null, // Precio de referencia en USD fijado (por usuario o Farmatodo)
    val referencePriceSource: String = "",  // Fuente: "Cargado por usuario", "Farmatodo Oficial", etc.
    val requiresChemicalIngredients: Boolean = true // false para accesorios físicos/textiles sin INCI
) {
    val hasReferencePrice: Boolean get() = referencePriceUsd != null && referencePriceUsd > 0.0
    val hasAnyPhoto: Boolean
        get() = photoUrl.isNotBlank() ||
            photoBase64.isNotBlank() ||
            rawPhotoUrl.isNotBlank() ||
            rawPhotoBase64.isNotBlank() ||
            galleryPhotoUrls.isNotEmpty()

    /**
     * Determina de forma confiable si este artículo realmente necesita foto del reverso con ingredientes INCI.
     * Evita falsas alertas en accesorios físicos (termómetro, cortauñas, teteros, aspirador nasal, cepillo, etc.).
     */
    fun needsBackLabelIngredients(): Boolean {
        if (!requiresChemicalIngredients) return false
        if (category !in listOf(ProductCategory.WIPES_HYGIENE, ProductCategory.HEALTH, ProductCategory.FEEDING)) {
            return false
        }
        val lower = "$name $brand $model".lowercase()
        val physicalAccessoryKeywords = listOf(
            "termómetro", "termometro", "cortauñas", "cortaunas", "corta uña", "tijera",
            "aspirador", "pera nasal", "cepillo", "peine", "tetero", "biberón", "biberon",
            "tetina", "chupón", "chupon", "chupete", "extractor", "calentador", "esterilizador",
            "kit de aseo", "kit cuidado", "set de cuidado", "mordedor", "termo", "toalla",
            "esponja", "bañera", "banera", "bacinica", "cuchar", "plato", "babero", "muselina",
            "lima", "set manicura", "cojín", "cojin", "almohada"
        )
        return physicalAccessoryKeywords.none { lower.contains(it) }
    }
    /**
     * Resuelve cuántas unidades vienen contenidas en 1 paquete.
     * Si unitsPerPackage fue registrado como 1 pero quantityCurrent es mayor (ej: paquete de 20 pañales),
     * deduce fidedignamente las unidades del paquete.
     */
    val effectiveUnitsPerPackage: Int
        get() = when {
            unitsPerPackage > 1 -> unitsPerPackage
            packageCount <= 1 && quantityCurrent > 1 -> quantityCurrent
            packageCount > 1 && quantityCurrent > packageCount && quantityCurrent % packageCount == 0 -> quantityCurrent / packageCount
            else -> 1
        }

    /**
     * Calcula las unidades totales reales: paquetes poseídos * unidades por paquete.
     */
    val effectiveTotalUnits: Int
        get() = packageCount.coerceAtLeast(1) * effectiveUnitsPerPackage

    /**
     * Etiqueta amigable de presentación (ej: "1 pqte de 24 uds", "2 pqtes × 24 uds (48 total)" o "1 unidad").
     */
    val displayQuantityLabel: String
        get() = when {
            effectiveUnitsPerPackage > 1 && packageCount > 1 ->
                "$packageCount pqtes × $effectiveUnitsPerPackage uds (${effectiveTotalUnits} total)"
            effectiveUnitsPerPackage > 1 && packageCount == 1 ->
                "1 pqte de $effectiveUnitsPerPackage uds"
            packageCount > 1 ->
                "$packageCount unidades"
            else ->
                "1 unidad"
        }
}
