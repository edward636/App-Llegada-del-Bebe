package com.example.llegadadelbebe.data.remote

import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductSafetyLevel
import com.example.llegadadelbebe.domain.model.ProductStatus
import com.example.llegadadelbebe.domain.model.StageGeminiVerdict
import com.example.llegadadelbebe.domain.model.StageReadinessStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Perfiles de tarea para enrutar cada llamada al modelo Gemini óptimo y sus respaldos verificados.
 */
enum class GeminiTaskProfile {
    MULTIMODAL_OCR,
    DEEP_ADVISORY,
    FAST_DAILY
}

/**
 * Tipos de error tipados al invocar Gemini API para mostrar mensajes honestos y accionables.
 */
enum class GeminiErrorType {
    AUTH_INVALID,
    QUOTA_EXCEEDED,
    MODEL_UNAVAILABLE,
    NETWORK_TIMEOUT,
    PARSE_ERROR,
    UNKNOWN
}

class GeminiApiException(
    val type: GeminiErrorType,
    override val message: String,
    val httpCode: Int = 0,
    cause: Throwable? = null
) : RuntimeException(message, cause)

/**
 * Cliente de integración oficial para Gemini API (Google AI Studio).
 * Utiliza Structured Outputs (JSON), enrutamiento inteligente por perfil de tarea
 * y failover automático verificado en vivo (sin modelos 404 retirados).
 */
class GeminiClient {

    private fun getUrlForModel(model: String) =
        "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

    /**
     * Limpia bloques Markdown (```json ... ```) y extrae de forma segura el objeto JSON principal.
     */
    internal fun extractCleanJsonObject(rawText: String): JSONObject {
        val trimmed = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        val jsonSubstring = if (firstBrace != -1 && lastBrace > firstBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else {
            trimmed
        }
        return JSONObject(jsonSubstring)
    }

    /**
     * Prueba rápida de conectividad y validez de la clave API en Ajustes.
     * Retorna el nombre del primer modelo saludable que respondió.
     */
    suspend fun testConnection(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val requestBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", "Responde únicamente con la palabra: OK"))
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.0)
                    put("maxOutputTokens", 16)
                })
            }
            val (_, usedModel) = executePostWithModel(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.FAST_DAILY
            )
            Result.success(usedModel)
        } catch (e: GeminiApiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(
                GeminiApiException(
                    GeminiErrorType.UNKNOWN,
                    e.localizedMessage ?: "Error desconocido al probar Gemini",
                    cause = e
                )
            )
        }
    }

    /**
     * Extrae información estructurada completa de un producto de bebé a partir de UNA foto en Base64.
     * Delega a [extractProductFromImages] para compartir el mismo prompt y mejoras.
     */
    suspend fun extractProductFromImage(
        base64Image: String,
        thumbnailBase64: String = "",
        mimeType: String = "image/jpeg",
        apiKey: String,
        detectedBarcode: String = ""
    ): Result<BabyProduct> {
        return extractProductFromImages(
            images = listOf(GeminiImagePart(base64 = base64Image, roleLabel = "Foto principal", mimeType = mimeType)),
            fallbackThumbnailBase64 = thumbnailBase64,
            apiKey = apiKey,
            detectedBarcode = detectedBarcode
        ).map { it.product }
    }

    /**
     * Extrae información estructurada completa analizando MÚLTIPLES fotografías en una sola llamada
     * (artículo completo, ingredientes, etiqueta, vencimiento, código de barras).
     * Permite a Gemini combinar todo el contexto e indicar qué foto sirve mejor como portada.
     */
    suspend fun extractProductFromImages(
        images: List<GeminiImagePart>,
        fallbackThumbnailBase64: String = "",
        apiKey: String,
        detectedBarcode: String = ""
    ): Result<MultiPhotoProductResult> = withContext(Dispatchers.IO) {
        if (images.isEmpty()) {
            return@withContext Result.failure(
                GeminiApiException(GeminiErrorType.PARSE_ERROR, "Agrega al menos una fotografía para analizar.")
            )
        }
        try {
            val barcodeHint = if (detectedBarcode.isNotBlank()) {
                "\n- PISTA DE CÓDIGO DE BARRAS LEÍDO POR ESCÁNER (ML Kit): \"$detectedBarcode\". Úsalo como verdad prioritaria en \"codigo_barra\" y para identificar la variante exacta (759 = Venezuela)."
            } else ""

            val multiPhotoNote = if (images.size > 1) {
                "\n- ANÁLISIS MULTI-FOTO (${images.size} imágenes): Combina la información de TODAS las fotografías enviadas (portada frontal, tabla de ingredientes, fecha de vencimiento, código de barras, talla o etiquetas). Identifica cuál índice (0 a ${images.lastIndex}) muestra mejor el ARTÍCULO COMPLETO de frente para portada."
            } else {
                "\n- ANALIZA si esta única foto (índice 0) muestra el artículo completo de frente o si es únicamente un código de barras / recorte de etiqueta."
            }

            val promptText = """
                Eres un asistente educativo de puericultura y organización familiar acompañando a Edward (Papá) y Britney (Mamá) en Venezuela ante la llegada de su hijo Ethan Eduardo.
                NO eres médico ni emites diagnósticos clínicos ni recetas: ofrece únicamente información orientativa de etiquetas y organización del hogar (recalca validar dudas de salud con su pediatra).
                Analiza con máxima precisión las fotografías del producto o su empaque (pañales, ropita, toallitas, champús, colonias, cortauñas, termómetro, cremas, teteros/biberones, etc.).$barcodeHint$multiPhotoNote

                Pautas específicas:
                - REGLA DE ORO DE VERACIDAD (CERO ALUCINACIÓN): NUNCA inventes o supongas ingredientes, lote, unidades o fecha de vencimiento que no estén 100% legibles en la imagen. Si un producto químico/cosmético/tópico (jabón, champú, crema, pomada, toallita, colonia, medicina, fórmula) no muestra los ingredientes o la fecha de caducidad en esta cara frontal, deja "ingredientes_materiales": "", marca "informacion_incompleta": true, y en "que_falta" redacta: "Falta fotografiar el reverso o lateral del empaque para leer la tabla de ingredientes (en inglés o español) y la fecha de caducidad con exactitud."
                - ACCESORIOS FÍSICOS (MUY IMPORTANTE): Si el artículo es un accesorio físico o textil (termómetro, cortauñas, tijera, aspirador nasal, cepillo/peine, tetero/biberón, chupón, extractor, cuna, coche, pañalera, manta, ropa), NO lleva tabla de ingredientes INCI: marca "requiere_ingredientes_quimicos": false, "informacion_incompleta": false y "que_falta": "". Describe su material en "ingredientes_materiales" (ej: "Plástico libre de BPA / Silicón grado médico / Acero inoxidable").
                - REGLA ESTRICTA DE UNIDADES VS PESO/VOLUMEN (CRÍTICO): NUNCA pongas gramos (g, gr), mililitros (ml, cc), onzas (oz), kilogramos (kg) o litros (L) en "unidades_por_paquete" ni en "unidades_totales".
                  * Ejemplo 1: Una barra de jabón de 90g -> paquetes: 1, unidades_por_paquete: 1, unidades_totales: 1 (coloca "90g" en "modelo" o "talla_etapa").
                  * Ejemplo 2: Un frasco de champú de 400ml -> paquetes: 1, unidades_por_paquete: 1, unidades_totales: 1.
                  * Ejemplo 3: 1 paquete de 24 pañales -> paquetes: 1, unidades_por_paquete: 24, unidades_totales: 24.
                  * Ejemplo 4: 1 paquete de 80 toallitas -> paquetes: 1, unidades_por_paquete: 80, unidades_totales: 80.
                  * Ejemplo 5: Set de 7 bodies/semanario -> paquetes: 1, unidades_por_paquete: 7, unidades_totales: 7.
                - INGREDIENTES EN INGLÉS / NOMENCLATURA INCI (CRUCIAL PARA JABONES, CHAMPÚS, CREMAS Y TOALLITAS): En la gran mayoría de jabones (en barra o líquidos), champús, geles de baño, cremas y lociones para bebés, la lista de ingredientes está obligatoriamente redactada en INGLÉS o bajo la norma internacional INCI (ej: 'INGREDIENTS: Sodium Palmate, Aqua, Glycerin, Sodium Palm Kernelate, Parfum, Titanium Dioxide, Tetrasodium EDTA...', o 'Water (Aqua), Cocamidopropyl Betaine, Sodium Cocoyl Isethionate, Stearic Acid...'). DEBES DETECTARLA Y EXTRAERLA OBLIGATORIAMENTE sin importar si está en INGLÉS, LATÍN, ESPAÑOL o bilingüe. Busca palabras clave: 'INGREDIENTS:', 'INGREDIENTES:', 'Aqua', 'Water', 'Sodium', 'Glycerin', 'Acid', 'Oil', 'Extract'. Transcribe todos los ingredientes en 'ingredientes_materiales'. En 'riesgos_advertencias', traduce y explica en español su función y perfil de seguridad pediátrica para recién nacidos (ej: 'Jabón vegetal neutro con glicerina hidratante. Libre de parabenos y sulfatos agresivos').
                - En PAÑALES: En Venezuela se usan las tallas RN (Recién Nacido / hasta 4.5kg), P (Pequeño / 4-6kg), M (Mediano / 6-9.5kg), G (Grande / 9-12.5kg), XG, XXG. Si el empaque indica una talla explícita (ej. "Pequeño" / "P" o "Recién Nacido" / "RN"), prioriza esa talla sobre cualquier número de etapa impreso en el diseño del empaque.
                - En ROPITA: Identifica talla (RN, 0-3M, 3-6M, etc.), tipo de tela (ej: 100% Algodón Pima) y analiza "edad_util": hasta qué edad en meses o peso estimado puede usarla el bebé antes de que le quede pequeña.
                - En HIGIENE/SALUD:
                  * Colonias: Revisa si contiene alcohol (Alcohol Denat). Si tiene alcohol, marca CAUTION/WARNING (nunca aplicar directo a piel de RN). Si es base agua sin alcohol, marca SAFE.
                  * Champús/Jabones: Verifica si es libre de lágrimas (No Tears), libre de sulfatos/parabenos y pH neutro.
                  * Cortauñas/Tijeras: Indica si tiene puntas romas/redondeadas de seguridad para RN.
                  * Termómetro: Indica calibración y rango normal neonatal (36.5°C a 37.5°C axilar).
                - En CÓDIGO DE BARRA Y VARIANTE: Si se aprecian los números bajo el código de barra (EAN-13 / UPC), extráelos. Indica si es variante para Venezuela (prefijo 759, texto en español venezolano, registro MPPS/SACS) o importado.

                Devuelve únicamente un objeto JSON válido con las siguientes propiedades exactas:
                1. "nombre": Nombre claro y descriptivo del producto.
                2. "marca": Marca visible (ej: Pampers, Huggies, Carter's, Avent, Mustela, WaterWipes, Chicco, Johnson's).
                3. "modelo": Línea o presentación específica que lo hace único (incluye peso/volumen si aplica, ej: "Baby Skin 90g", "Hydra Bebé 300ml").
                4. "categoria": Una de: CLOTHING, DIAPERS, WIPES_HYGIENE, FEEDING, CRIB_SLEEP, TRANSPORT, HEALTH, HOSPITAL_BAG.
                5. "talla_etapa": Talla precisa (ej: RN, P, M, G, XG para pañales; RN, 0-3M, 3-6M para ropita).
                6. "paquetes": Número de paquetes físicos (entero, ej: 1).
                7. "unidades_por_paquete": Cantidad de unidades DISCRETAS dentro de cada paquete (NUNCA gramos ni mililitros; entero, ej: 1 jabón, 1 frasco, 24 pañales, 80 toallitas).
                8. "unidades_totales": Total de unidades discretas = paquetes * unidades_por_paquete (entero).
                9. "ingredientes_materiales": Lista detallada de ingredientes químicos/activos o composición textil/material.
                10. "riesgos_advertencias": Análisis de riesgos, fragancias, alcohol, parabenos, asfixia o "Sin riesgos detectados; fórmula hipoalergénica segura para recién nacidos".
                11. "nivel_seguridad": "SAFE", "CAUTION" o "WARNING".
                12. "fabricado_en": País de fabricación visible o "No especificado en cara visible".
                13. "fecha_vencimiento": Fecha de vencimiento visible (ej: 12/2027) o "N/A" si no vence.
                14. "codigo_barra": Dígitos del código de barra si son legibles, o "".
                15. "variante_pais": Si es específico para Venezuela o importado (ej: "Variante Venezuela 🇻🇪", "Internacional").
                16. "edad_util": Para ropita o accesorios, hasta qué edad/peso es útil (ej: "Útil hasta los 3 meses (~6 kg)").
                17. "requiere_ingredientes_quimicos": true si es cosmético/higiene/medicina/fórmula con ingredientes químicos; false si es accesorio físico o textil.
                18. "informacion_incompleta": true o false.
                19. "que_falta": Explicación si falta foto de reverso/ingredientes, o "".
                20. "opinion_consejo": Consejo cariñoso y educativo para Edward y Britney sobre su uso óptimo con Ethan Eduardo.
                21. "detalles": Breve nota útil adicional o "".
                22. "indice_mejor_foto_portada": Entero base-0 (0..${images.lastIndex}) de la foto que mejor muestra el ARTÍCULO COMPLETO de frente. JAMÁS elijas una foto que sea solo un código de barras o un recorte de ingredientes/texto. Si ninguna muestra el artículo completo, devuelve -1.
                23. "es_solo_codigo_o_etiqueta": true si las fotos solo muestran un código de barras o recortes de etiqueta y falta la foto frontal del producto; false si alguna foto muestra el producto completo.
                24. "busqueda_catalogo": Consulta corta y limpia para buscar la foto oficial del producto completo en internet (ej: "Huggies Natural Care Recién Nacido").
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", promptText))
                            images.forEachIndexed { idx, img ->
                                put(JSONObject().put("text", "[Foto ${idx + 1} (índice $idx) — ${img.roleLabel}]"))
                                put(JSONObject().apply {
                                    put("inline_data", JSONObject().apply {
                                        put("mime_type", img.mimeType)
                                        put("data", img.base64)
                                    })
                                })
                            }
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)

                put("generationConfig", JSONObject().apply {
                    put("response_mime_type", "application/json")
                    put("temperature", 0.2)
                })
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.MULTIMODAL_OCR
            )
            val jsonResponse = JSONObject(responseString)
            val rawTextContent = extractCandidateText(jsonResponse)

            val productJson = extractCleanJsonObject(rawTextContent)

            val categoryString = productJson.optString("categoria", productJson.optString("category", "CLOTHING"))
            val resolvedCategory = runCatching {
                ProductCategory.valueOf(categoryString.uppercase().trim())
            }.getOrDefault(ProductCategory.CLOTHING)

            val safetyString = productJson.optString("nivel_seguridad", "SAFE")
            val resolvedSafety = runCatching {
                ProductSafetyLevel.valueOf(safetyString.uppercase().trim())
            }.getOrDefault(ProductSafetyLevel.SAFE)

            val parsedPacks = productJson.optInt("paquetes", 1).coerceAtLeast(1)
            val parsedUnitsPerPack = productJson.optInt("unidades_por_paquete", productJson.optInt("cantidad", 1)).coerceAtLeast(1)
            val parsedTotal = productJson.optInt("unidades_totales", parsedPacks * parsedUnitsPerPack).coerceAtLeast(1)

            val requiresChemical = productJson.optBoolean(
                "requiere_ingredientes_quimicos",
                resolvedCategory in listOf(ProductCategory.WIPES_HYGIENE, ProductCategory.HEALTH, ProductCategory.FEEDING)
            )
            val isInfoMissing = productJson.optBoolean("informacion_incompleta", false) && requiresChemical
            val missingPrompt = if (isInfoMissing) {
                productJson.optString("que_falta", "No se observan los ingredientes o vencimiento en esta cara. Se sugiere fotografiar el reverso.")
            } else ""

            val product = BabyProduct(
                id = UUID.randomUUID().toString(),
                name = productJson.optString("nombre", productJson.optString("name", "Producto de Bebé")),
                brand = productJson.optString("marca", productJson.optString("brand", "")),
                model = productJson.optString("modelo", productJson.optString("model", "")),
                category = resolvedCategory,
                stageSize = productJson.optString("talla_etapa", productJson.optString("stageSize", "")),
                packageCount = parsedPacks,
                unitsPerPackage = parsedUnitsPerPack,
                quantityCurrent = parsedTotal,
                quantityTarget = productJson.optInt("cantidad_meta", parsedTotal).coerceAtLeast(1),
                status = ProductStatus.PURCHASED,
                ingredients = productJson.optString("ingredientes_materiales", productJson.optString("ingredients", "")),
                risksAndWarnings = productJson.optString("riesgos_advertencias", "Fórmula segura para uso neonatal según etiqueta."),
                safetyLevel = resolvedSafety,
                manufacturedIn = productJson.optString("fabricado_en", productJson.optString("manufacturedIn", "")),
                expirationDate = productJson.optString("fecha_vencimiento", productJson.optString("expirationDate", "N/A")),
                photoBase64 = fallbackThumbnailBase64,
                rawPhotoBase64 = fallbackThumbnailBase64,
                barcode = productJson.optString("codigo_barra", "").ifBlank { detectedBarcode },
                countryVariant = productJson.optString("variante_pais", ""),
                usefulUntilAge = productJson.optString("edad_util", ""),
                missingInfoPrompt = missingPrompt,
                geminiOpinion = productJson.optString("opinion_consejo", productJson.optString("opinion", "")),
                notes = productJson.optString("detalles", ""),
                requiresChemicalIngredients = requiresChemical
            )

            val bestCoverIndex = productJson.optInt("indice_mejor_foto_portada", -1)
            val onlyBarcodeOrLabel = productJson.optBoolean("es_solo_codigo_o_etiqueta", bestCoverIndex < 0)
            val catalogSearchQuery = productJson.optString("busqueda_catalogo", "").trim()

            Result.success(
                MultiPhotoProductResult(
                    product = product,
                    bestCoverPhotoIndex = if (bestCoverIndex in images.indices) bestCoverIndex else -1,
                    onlyBarcodeOrLabel = onlyBarcodeOrLabel,
                    catalogSearchQuery = catalogSearchQuery
                )
            )
        } catch (e: GeminiApiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Analiza una fotografía complementaria (reverso, tabla de ingredientes o código de barra)
     * y fusiona los nuevos datos en el producto existente sin perder la foto de catálogo ni el nombre.
     */
    suspend fun extractAdditionalDetailsFromImage(
        base64Image: String,
        existingProduct: BabyProduct,
        apiKey: String
    ): Result<BabyProduct> = withContext(Dispatchers.IO) {
        try {
            val promptText = """
                Eres un asistente informativo de lectura de etiquetas cosméticas y de puericultura analizando una fotografía ADICIONAL (reverso, lateral, tabla de ingredientes o código de barra) del producto de bebé: "${existingProduct.brand} ${existingProduct.name} ${existingProduct.model}".
                NO emites diagnósticos médicos; solo transcribes ingredientes visibles y das orientación educativa para comentar con el pediatra.
                
                ESTADO ACTUAL DEL PRODUCTO:
                - Nombre: ${existingProduct.name}
                - Marca: ${existingProduct.brand}
                - Ingredientes detectados hasta ahora: ${existingProduct.ingredients.ifBlank { "NINGUNO DETECTADO AÚN" }}
                - Vencimiento previo: ${existingProduct.expirationDate.ifBlank { "NO DETECTADO AÚN" }}
                - Código de barras previo: ${existingProduct.barcode.ifBlank { "NO DETECTADO AÚN" }}
                
                DIRECTIVAS OBLIGATORIAS:
                1. INGREDIENTES EN INGLÉS / INCI (MÁXIMA PRIORIDAD PARA JABONES, CHAMPÚS, LOCIONES, POMADAS Y TOALLITAS):
                   En jabones de bebé (en barra o líquido), geles, champús y cremas corporales, casi el 100% de los envases imprimen la lista de ingredientes en INGLÉS o según el estándar cosmético internacional INCI.
                   Palabras clave a buscar: 'INGREDIENTS:', 'INGREDIENTES:', 'CONTIENE:', 'COMPOSITION:', 'FORMULA:', 'ACTIVE INGREDIENTS:', 'INACTIVE INGREDIENTS:'.
                   Componentes típicos: Sodium Palmate, Sodium Palm Kernelate, Aqua/Water, Glycerin, Stearic Acid, Sodium Tallowate, Titanium Dioxide, Tetrasodium EDTA, Etidronic Acid, Cocamidopropyl Betaine, Tocopherol, Avena Sativa, Chamomilla Recutita, etc.
                   INSTRUCCIÓN ESTRICTA: Si la imagen muestra cualquier lista de ingredientes o componentes en INGLÉS, DEBES TRANSCRIBIRLOS ÍNTEGRAMENTE en "ingredientes_materiales". NUNCA los descartes por estar en inglés. En "riesgos_advertencias", analiza y explica en español su compatibilidad dérmica con la piel de un recién nacido.
                2. CONTINUIDAD MULTI-FOTO (NO LIMITARSE):
                   - Si esta foto muestra los ingredientes (en inglés o español), extrae la lista completa en "ingredientes_materiales".
                   - Si a pesar de esta toma AÚN NO se logran leer los ingredientes o vencimiento con claridad, marca "informacion_incompleta": true y en "que_falta" redacta una guía clara (ej: "Aún no se aprecian los ingredientes con claridad. Toma una foto con mayor acercamiento al lateral donde dice 'INGREDIENTS:'").
                   - Si ya se leyeron con éxito los ingredientes y datos esenciales, marca "informacion_incompleta": false y "que_falta": "".
                
                Devuelve únicamente un objeto JSON con las siguientes claves:
                1. "ingredientes_materiales": Lista completa de ingredientes detectados (en inglés o español).
                2. "fecha_vencimiento": Fecha de vencimiento o caducidad visible (ej: 05/2027) o "N/A" si no vence.
                3. "codigo_barra": Números del código de barras si son visibles en esta toma.
                4. "fabricado_en": País de origen, laboratorio o distribuidor.
                5. "riesgos_advertencias": Análisis de riesgos, fragancias, sulfatos o confirmación de fórmula hipoalergénica en español.
                6. "nivel_seguridad": "SAFE", "CAUTION" o "WARNING".
                7. "informacion_incompleta": true o false.
                8. "que_falta": Explicación si se requiere otra foto adicional más cercana o de otro lateral.
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", promptText))
                            put(JSONObject().apply {
                                put("inline_data", JSONObject().apply {
                                    put("mime_type", "image/jpeg")
                                    put("data", base64Image)
                                })
                            })
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)
                put("generationConfig", JSONObject().apply {
                    put("response_mime_type", "application/json")
                    put("temperature", 0.2)
                })
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.MULTIMODAL_OCR
            )
            val jsonResponse = JSONObject(responseString)
            val rawText = extractCandidateText(jsonResponse)

            val extraJson = extractCleanJsonObject(rawText)

            val newIngredients = extraJson.optString("ingredientes_materiales").ifBlank { existingProduct.ingredients }
            val newExpiration = extraJson.optString("fecha_vencimiento").ifBlank { existingProduct.expirationDate }
            val newBarcode = extraJson.optString("codigo_barra").ifBlank { existingProduct.barcode }
            val newOrigin = extraJson.optString("fabricado_en").ifBlank { existingProduct.manufacturedIn }
            val newRisks = extraJson.optString("riesgos_advertencias").ifBlank { existingProduct.risksAndWarnings }

            val safetyStr = extraJson.optString("nivel_seguridad", existingProduct.safetyLevel.name)
            val newSafety = runCatching { ProductSafetyLevel.valueOf(safetyStr.uppercase()) }.getOrDefault(existingProduct.safetyLevel)

            val isStillIncomplete = extraJson.optBoolean("informacion_incompleta", false)
            val whatIsMissing = if (isStillIncomplete) {
                extraJson.optString("que_falta", "Se sugiere tomar otra foto con mayor acercamiento al lateral donde se aprecian los ingredientes.")
            } else if (newIngredients.isBlank() && existingProduct.needsBackLabelIngredients()) {
                "Aún no se detectaron los ingredientes en inglés o español. Toma otra foto más de cerca de la lista 'INGREDIENTS:'."
            } else ""

            val mergedProduct = existingProduct.copy(
                ingredients = newIngredients,
                expirationDate = newExpiration,
                barcode = newBarcode,
                manufacturedIn = newOrigin,
                risksAndWarnings = newRisks,
                safetyLevel = newSafety,
                missingInfoPrompt = whatIsMissing
            )

            Result.success(mergedProduct)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Busca información de catálogo precisa para un producto de bebé a partir de su código de barras (EAN-13, UPC).
     */
    suspend fun lookupProductByBarcode(
        barcode: String,
        apiKey: String
    ): Result<BabyProduct> = withContext(Dispatchers.IO) {
        try {
            val promptText = """
                Eres un experto en catálogo de productos infantiles, farmacia pediátrica y artículos de bebé para Venezuela e importaciones.
                Identifica el producto de bebé que corresponde exactamente al siguiente código de barras (EAN-13 o UPC): "$barcode".
                Si reconoces el producto con exactitud, extrae sus datos fidedignos. Si no lo reconoces al 100%, deduce la variante regional (ej: prefijo 759 de Venezuela) y devuelve datos coherentes para su posterior verificación.
                
                Devuelve únicamente un objeto JSON con:
                1. "nombre": Nombre comercial del producto.
                2. "marca": Marca.
                3. "modelo": Presentación o línea.
                4. "categoria": CLOTHING, DIAPERS, WIPES_HYGIENE, FEEDING, CRIB_SLEEP, TRANSPORT, HEALTH o HOSPITAL_BAG.
                5. "talla_etapa": RN, P, M, G, XG o según aplique.
                6. "paquetes": 1.
                7. "unidades_por_paquete": Unidades típicas del empaque.
                8. "unidades_totales": unidades_por_paquete.
                9. "ingredientes_materiales": Ingredientes o materiales típicos.
                10. "riesgos_advertencias": Advertencias pediátricas.
                11. "nivel_seguridad": "SAFE", "CAUTION" o "WARNING".
                12. "fabricado_en": País de origen.
                13. "fecha_vencimiento": "".
                14. "codigo_barra": "$barcode".
                15. "variante_pais": Si es prefijo 759 "Venezuela 🇻🇪 (GS1 Nacional)", u otro país.
                16. "edad_util": Rango de edad útil si aplica.
                17. "opinion_consejo": Breve consejo pediátrico.
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", promptText))
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)
                put("generationConfig", JSONObject().apply {
                    put("response_mime_type", "application/json")
                    put("temperature", 0.1)
                })
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.FAST_DAILY
            )
            val jsonResponse = JSONObject(responseString)
            val rawText = extractCandidateText(jsonResponse)

            val productJson = extractCleanJsonObject(rawText)

            val categoryString = productJson.optString("categoria", "DIAPERS")
            val resolvedCategory = runCatching {
                ProductCategory.valueOf(categoryString.uppercase().trim())
            }.getOrDefault(ProductCategory.DIAPERS)

            val safetyString = productJson.optString("nivel_seguridad", "SAFE")
            val resolvedSafety = runCatching {
                ProductSafetyLevel.valueOf(safetyString.uppercase().trim())
            }.getOrDefault(ProductSafetyLevel.SAFE)

            val parsedPacks = productJson.optInt("paquetes", 1).coerceAtLeast(1)
            val parsedUnitsPerPack = productJson.optInt("unidades_por_paquete", 1).coerceAtLeast(1)

            val product = BabyProduct(
                id = UUID.randomUUID().toString(),
                name = productJson.optString("nombre", "Producto escaneado"),
                brand = productJson.optString("marca", ""),
                model = productJson.optString("modelo", ""),
                category = resolvedCategory,
                stageSize = productJson.optString("talla_etapa", ""),
                packageCount = parsedPacks,
                unitsPerPackage = parsedUnitsPerPack,
                quantityCurrent = parsedPacks * parsedUnitsPerPack,
                ingredients = productJson.optString("ingredientes_materiales", ""),
                risksAndWarnings = productJson.optString("riesgos_advertencias", ""),
                safetyLevel = resolvedSafety,
                manufacturedIn = productJson.optString("fabricado_en", ""),
                expirationDate = productJson.optString("fecha_vencimiento", ""),
                barcode = barcode,
                countryVariant = productJson.optString("variante_pais", com.example.llegadadelbebe.core.util.BarcodeHelper.resolveCountryVariant(barcode, "")),
                usefulUntilAge = productJson.optString("edad_util", ""),
                geminiOpinion = productJson.optString("opinion_consejo", "")
            )

            Result.success(product)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Consulta a Gemini para obtener un diagnóstico inteligente de "¿Qué Tenemos y Qué Nos Falta?"
     * basado en el inventario real de Edward y Britney.
     */
    suspend fun getConsumablesAuditAdvice(
        auditSummaryText: String,
        apiKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val prompt = """
                Eres un asistente educativo de puericultura y organización familiar acompañando a Edward (Papá) y Britney (Mamá) en la espera de su hijo Ethan Eduardo.
                NO eres médico ni emites diagnósticos ni prescripciones; ofrece recomendaciones prácticas de organización e inventario y recuerda confirmar cualquier duda de salud con el pediatra.
                Revisa el balance actual de lo que ya tienen en su inventario y lo que aún les hace falta:
                $auditSummaryText
                
                Proporciona en un tono cariñoso, claro y estructurado (máximo 3 párrafos breves):
                1. ✅ Lo que ya tienen excelente y bien cubierto.
                2. ⚠️ Qué artículos o tallas conviene frenar de comprar para no acumular de más (ej. talla RN).
                3. 🛒 Lista priorizada de qué conviene organizar primero (incluyendo cuidados básicos del primer mes como el ombligo, termómetro e higiene suave).
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.DEEP_ADVISORY
            )
            val jsonResponse = JSONObject(responseString)
            val adviceText = extractCandidateText(jsonResponse)

            Result.success(adviceText.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Genera una lectura profunda de sinastría familiar para Edward, Britney y su bebé
     * combinando los 9 puntos astrales (Sol, Luna y Ascendente de los tres).
     */
    suspend fun getFamilySynastryReading(
        synastrySummaryText: String,
        apiKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val prompt = """
                Eres un narrador simbólico y asistente creativo de bienestar familiar acompañando a Edward (Papá) y Britney (Mamá) ante la llegada de su hijo Ethan Eduardo.
                NO sustituyes orientación psicológica ni médica profesional; ofrece una reflexión afectuosa e inspiradora con fines recreativos y de unión familiar.
                Analiza la siguiente configuración astral de la familia:
                $synastrySummaryText
                
                Redacta una lectura profunda, afectuosa, bien estructurada con subtítulos y emojis:
                1. 💑 Sinastría Parental (Edward ↔ Britney): El regalo cósmico de su unión (destacando la Conjunción Sol Géminis - Luna Géminis, el trígono de Aire y cómo complementan el orden de Virgo con la valentía de Aries).
                2. 💙👶 El Vínculo Padre-Hijo (Luna y Ascendente de Edward con Ethan Eduardo): Cómo Edward calmará, cuidará y guiará al niño desde su Luna protectora en Virgo.
                3. 🌸👶 El Vínculo Madre-Hijo (Britney con Ethan Eduardo): La nutrición emocional de su Luna en Géminis y la paz y armonía de su Ascendente en Libra.
                4. 👨‍👩‍👦 Consejo Práctico para el Hogar: Claves para apoyarse durante el posparto y mantener la alegría en casa.
                
                Tono: Cercano, inspirador, maduro y lleno de luz para su nueva etapa como padres.
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.DEEP_ADVISORY
            )
            val jsonResponse = JSONObject(responseString)
            val readingText = extractCandidateText(jsonResponse)

            Result.success(readingText.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Analiza una fotografía de un producto en un anaquel de tienda junto con su hablador o etiqueta de precio.
     * Extrae de forma estructurada el nombre del producto, marca, categoría, unidades, precio numérico,
     * moneda del comercio (USD o Bolívares) y sugerencia del nombre de la tienda si es visible.
     */
    suspend fun extractPriceQuoteFromImage(
        base64Image: String,
        mimeType: String = "image/jpeg",
        apiKey: String
    ): Result<ParsedPriceQuote> = withContext(Dispatchers.IO) {
        try {
            val promptText = """
                Eres un asistente de compras de supermercado y farmacias en Venezuela para Edward y Britney.
                Analiza con precisión milimétrica la imagen donde se aprecia un producto para bebé (pañales, toallas, fórmula, etc.) y/o el hablador de precio en el anaquel o etiqueta.

                Debes extraer:
                1. "nombre_producto": Nombre claro del producto (ej: "Pañales Huggies Active Sec", "Fórmula Enfamil 1", "Toallitas Babysec").
                2. "marca": Marca (ej: "Huggies", "Pampers", "Johnson's", "WaterWipes", "Enfamil").
                3. "categoria": Una de: CLOTHING, DIAPERS, WIPES_HYGIENE, FEEDING, CRIB_SLEEP, TRANSPORT, HEALTH, HOSPITAL_BAG.
                4. "talla_etapa": Talla si aplica (ej: "RN", "P", "M", "G", "XG", "0-3M").
                5. "paquetes": Número de paquetes (entero, por defecto 1).
                6. "unidades_por_paquete": Cantidad de unidades dentro del paquete (ej: 32 pañales, 80 toallitas, 400g fórmula).
                7. "monto_precio": Valor numérico del precio (ej: 12.50, 480.00). Si hay coma decimal, conviértela a número con punto. Si hay precio en Bs y en $, extrae el precio en $ preferentemente o el principal.
                8. "moneda_precio": "USD" si el precio está en dólares ('$', 'USD', 'REF') o "VES" si está en bolívares ('Bs.', 'Bs', 'VES').
                9. "tienda_sugerida": Nombre de la tienda si es identificable por el hablador o logo (ej: "Farmatodo", "Locatel", "Gama", "Plaza's", "Makro") o "".
                10. "codigo_barra": Dígitos del código de barra si son legibles, o "".
                11. "observaciones": Notas breves de la oferta o presentación especial (ej: "Promoción 2x1", "Precio de afiliado").

                Responde ÚNICAMENTE un objeto JSON válido con estas claves exactas.
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", promptText))
                            put(JSONObject().apply {
                                put("inline_data", JSONObject().apply {
                                    put("mime_type", mimeType)
                                    put("data", base64Image)
                                })
                            })
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)

                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.1)
                    put("response_mime_type", "application/json")
                })
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.MULTIMODAL_OCR
            )
            val root = JSONObject(responseString)
            val text = extractCandidateText(root)

            val json = extractCleanJsonObject(text)

            val rawCategory = json.optString("categoria", "DIAPERS")
            val cat = ProductCategory.entries.find { it.name.equals(rawCategory, ignoreCase = true) }
                ?: ProductCategory.DIAPERS

            val quote = ParsedPriceQuote(
                productName = json.optString("nombre_producto", "Producto sin nombre").trim(),
                brand = json.optString("marca", "").trim(),
                category = cat,
                stageSize = json.optString("talla_etapa", "").trim(),
                packageCount = json.optInt("paquetes", 1).coerceAtLeast(1),
                unitsPerPackage = json.optInt("unidades_por_paquete", 1).coerceAtLeast(1),
                priceAmount = json.optDouble("monto_precio", 0.0),
                priceCurrency = if (json.optString("moneda_precio", "USD").contains("VES", ignoreCase = true) || json.optString("moneda_precio").contains("BS", ignoreCase = true)) "VES" else "USD",
                storeNameHint = json.optString("tienda_sugerida", "").trim(),
                barcode = json.optString("codigo_barra", "").trim(),
                notes = json.optString("observaciones", "").trim()
            )

            Result.success(quote)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun executePost(
        jsonPayload: String,
        apiKey: String,
        profile: GeminiTaskProfile = GeminiTaskProfile.FAST_DAILY
    ): String = executePostWithModel(jsonPayload, apiKey, profile).first

    private fun executePostWithModel(
        jsonPayload: String,
        apiKey: String,
        profile: GeminiTaskProfile = GeminiTaskProfile.FAST_DAILY
    ): Pair<String, String> {
        var lastException: Exception? = null
        val cleanKey = apiKey.trim()
        val isMultimodal = profile == GeminiTaskProfile.MULTIMODAL_OCR

        if (cleanKey.isBlank()) {
            throw GeminiApiException(
                GeminiErrorType.AUTH_INVALID,
                "Configura tu clave API gratuita de Google AI Studio en Ajustes → Conexión con Gemini IA.",
                httpCode = 401
            )
        }

        // Si cambió la clave API, invalidar todos los modelos cacheados por perfil
        val keyHash = cleanKey.hashCode()
        if (stickyKeyHash != keyHash) {
            stickyModels.clear()
            stickyKeyHash = keyHash
        }

        val profileChain = modelChainFor(profile)
        // Priorizar el último modelo saludable verificado para este perfil de tarea
        val sticky = stickyModels[profile]
        val orderedModels = if (sticky != null && sticky in profileChain) {
            listOf(sticky) + profileChain.filterNot { it == sticky }
        } else {
            profileChain
        }

        for ((index, model) in orderedModels.withIndex()) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL("${getUrlForModel(model)}?key=$cleanKey")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8000
                    readTimeout = when (profile) {
                        GeminiTaskProfile.MULTIMODAL_OCR -> if (index < orderedModels.lastIndex) 20000 else 28000
                        GeminiTaskProfile.DEEP_ADVISORY -> if (index < orderedModels.lastIndex) 16000 else 24000
                        GeminiTaskProfile.FAST_DAILY -> if (index < orderedModels.lastIndex) 10000 else 16000
                    }
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", cleanKey)
                }

                OutputStreamWriter(connection.outputStream, "UTF-8").use { writer ->
                    writer.write(jsonPayload)
                    writer.flush()
                }

                val responseCode = connection.responseCode
                val stream = if (responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val response = if (stream != null) {
                    BufferedReader(InputStreamReader(stream, "UTF-8")).use { reader ->
                        reader.readText()
                    }
                } else {
                    connection.responseMessage ?: ""
                }

                if (responseCode in 200..299) {
                    stickyModels[profile] = model
                    return response to model
                }

                // Error de autenticación/clave borrada: abortar inmediatamente sin reintentar otros modelos
                if (responseCode == 401 || responseCode == 403) {
                    stickyModels.clear()
                    throw GeminiApiException(
                        GeminiErrorType.AUTH_INVALID,
                        "La clave API de Gemini fue rechazada o su proyecto fue eliminado ($responseCode). Crea una clave gratis en aistudio.google.com/apikey y pégala en Ajustes.",
                        httpCode = responseCode
                    )
                }

                if (responseCode == 429) {
                    if (stickyModels[profile] == model) stickyModels.remove(profile)
                    lastException = GeminiApiException(
                        GeminiErrorType.QUOTA_EXCEEDED,
                        "Límite de uso alcanzado temporalmente en $model (429).",
                        httpCode = 429
                    )
                    continue
                }

                if (responseCode in listOf(404, 500, 502, 503, 504)) {
                    if (stickyModels[profile] == model) stickyModels.remove(profile)
                    lastException = GeminiApiException(
                        GeminiErrorType.MODEL_UNAVAILABLE,
                        "Modelo $model no disponible temporalmente ($responseCode).",
                        httpCode = responseCode
                    )
                    continue
                }

                throw GeminiApiException(
                    GeminiErrorType.UNKNOWN,
                    "Error de Gemini ($responseCode): ${response.take(180)}",
                    httpCode = responseCode
                )
            } catch (e: GeminiApiException) {
                if (e.type == GeminiErrorType.AUTH_INVALID) throw e
                lastException = e
            } catch (e: SocketTimeoutException) {
                if (stickyModels[profile] == model) stickyModels.remove(profile)
                lastException = GeminiApiException(
                    GeminiErrorType.NETWORK_TIMEOUT,
                    "Tiempo de espera agotado conectando con $model. Verifica tu conexión.",
                    cause = e
                )
            } catch (e: Exception) {
                lastException = e
            } finally {
                connection?.disconnect()
            }
        }

        throw lastException ?: GeminiApiException(
            GeminiErrorType.MODEL_UNAVAILABLE,
            if (isMultimodal) "No se pudo analizar la imagen con ningún modelo de Gemini." else "No se pudo conectar con ningún modelo de Gemini."
        )
    }

    /**
     * Genera un mensaje tierno, personalizado y sabio para el día de hoy, combinando:
     * - El desarrollo del bebé para este día específico (semana, día, tamaño).
     * - Los datos de la base de datos (progreso de compras, pañales, preparación).
     * - Saludo amoroso dirigido a Britney o Edward.
     */
    suspend fun generateDailyBabyWisdom(
        activeUser: String,
        babyName: String,
        gestationalWeeks: Int,
        gestationalDays: Int,
        babySizeComparison: String,
        daysRemaining: Long,
        purchasedCount: Int,
        totalItems: Int,
        apiKey: String,
        lmpDate: String = "05/06/2026"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val isMom = activeUser.contains("Mamá", ignoreCase = true)
            val prompt = """
                Eres un asistente educativo de acompañamiento familiar muy cariñoso para los padres Britney y Edward en la dulce espera de su bebé '$babyName'.
                NO eres médico ni das diagnósticos; enfócate en el acompañamiento emocional, curiosidades generales del desarrollo y apoyo práctico en casa.
                Hoy están en:
                - Fecha de Última Regla (FUR / FUM): $lmpDate.
                - Semana gestacional: $gestationalWeeks semanas + $gestationalDays días.
                - Tamaño de referencia del bebé hoy: $babySizeComparison.
                - Días restantes para el parto: $daysRemaining días.
                - Base de datos de preparativos: Llevan $purchasedCount de $totalItems artículos ya listos en casa.
                - Lector del mensaje en este momento: ${if (isMom) "Mamita Britney 🌸" else "Papá Edward 💙"}.

                Escribe un mensaje de bienvenida para el DÍA DE HOY:
                1. Saludo breve y cariñoso mencionando el nombre del lector.
                2. Un hecho fascinante o hito del desarrollo del bebé hoy (ej: sus sentidos, sus manitas, latidos, o tamaño).
                3. Una mención motivadora y cariñosa sobre cómo avanzan sus preparativos en la base de datos de casa.
                4. Un consejo de amor o bienestar práctico (si es para Britney: hidratación, descanso, acariciar la pancita; si es para Edward: consentir a Britney, apoyo amoroso en el hogar).

                Longitud: 2 párrafos cortos (máximo 80-90 palabras). Tono cálido, alegre, esperanzador y familiar. Formato de texto limpio sin tecnicismos fríos.
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.7)
                })
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.FAST_DAILY
            )
            val root = JSONObject(responseString)
            val text = extractCandidateText(root)
            Result.success(text.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Analiza por IA multimodal la fotografía de una caja de medicamento, vitamina o récipe médico prenatal.
     */
    suspend fun extractMedicationFromImage(
        base64Image: String,
        mimeType: String = "image/jpeg",
        apiKey: String
    ): Result<ParsedMedicationInfo> = withContext(Dispatchers.IO) {
        try {
            val promptText = """
                Eres un asistente de lectura y transcripción de empaques de vitaminas y recetas para ayudar a organizar los recordatorios del embarazo de Britney.
                NO eres médico ni farmacéutico: NO cambies dosis, NO diagnostiques ni recetes. Limítate a transcribir exactamente lo visible y sugerir confirmar siempre los horarios e interacciones con su obstetra.
                Analiza la fotografía de la caja de medicamento/vitamina prenatal o del récipe médico.

                Debes extraer en un objeto JSON con estas claves exactas:
                1. "nombre_comercial": Nombre del medicamento o vitamina (ej: "Sulfato Ferroso", "Ácido Fólico", "Caltrate 600+D", "GestaDHA", "Progesterona").
                2. "principio_activo": Principio activo o composición principal (ej: "Hierro elemental 60mg", "Ácido Fólico 1mg", "Calcio 600mg + Vitamina D3 400UI").
                3. "dosis": Dosis unitaria (ej: "1 tableta", "1 cápsula blanda", "5 ml").
                4. "frecuencia_horas": Frecuencia en horas (entero: 24 para una vez al día, 12 para cada 12h, 8 para cada 8h). Por defecto 24.
                5. "horarios_sugeridos": Arreglo de strings en formato HH:mm según la frecuencia (ej: ["08:00"] para 24h, ["08:00", "20:00"] para 12h).
                6. "instrucciones_comidas": Cómo tomarlo con alimentos (ej: "En ayunas con jugo de naranja para mejor absorción", "Con el almuerzo", "Lejos de lácteos y café").
                7. "advertencias_clinicas": Interacciones o advertencias (ej: "No tomar junto al Calcio; esperar al menos 2 horas de separación", "Consumir abundante agua").
                8. "pastillas_en_caja": Total de pastillas o cápsulas que trae la caja (entero, ej: 30, 60, 100). Si no se aprecia, 30.
                9. "notas": Breve nota relevante del laboratorio o indicación obstétrica.

                Responde ÚNICAMENTE un objeto JSON válido con estas claves exactas.
            """.trimIndent()

            val requestBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().put("text", promptText))
                            put(JSONObject().apply {
                                put("inline_data", JSONObject().apply {
                                    put("mime_type", mimeType)
                                    put("data", base64Image)
                                })
                            })
                        }
                        put("parts", parts)
                    })
                }
                put("contents", contents)

                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.1)
                    put("response_mime_type", "application/json")
                })
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.MULTIMODAL_OCR
            )
            val root = JSONObject(responseString)
            val text = extractCandidateText(root)

            val json = extractCleanJsonObject(text)

            val rawTimes = json.optJSONArray("horarios_sugeridos")
            val scheduleTimes = mutableListOf<String>()
            if (rawTimes != null) {
                for (i in 0 until rawTimes.length()) {
                    val t = rawTimes.optString(i, "")
                    if (t.isNotBlank()) scheduleTimes.add(t)
                }
            }
            if (scheduleTimes.isEmpty()) {
                val freq = json.optInt("frecuencia_horas", 24)
                if (freq <= 12) scheduleTimes.addAll(listOf("08:00", "20:00"))
                else scheduleTimes.add("08:00")
            }

            val parsed = ParsedMedicationInfo(
                name = json.optString("nombre_comercial", "Medicamento Prenatal").trim(),
                activeIngredient = json.optString("principio_activo", "").trim(),
                dose = json.optString("dosis", "1 tableta").trim(),
                frequencyHours = json.optInt("frecuencia_horas", 24).coerceIn(4, 48),
                scheduleTimes = scheduleTimes,
                foodInstructions = json.optString("instrucciones_comidas", "Con abundante agua").trim(),
                clinicalWarnings = json.optString("advertencias_clinicas", "").trim(),
                pillsInBox = json.optInt("pastillas_en_caja", 30).coerceAtLeast(1),
                notes = json.optString("notas", "").trim()
            )

            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Evalúa una etapa específica de crecimiento (0–1M, 1–3M, 3–6M, 6–9M, 9–12M) indicando
     * si Edward y Britney están completos, deficientes o tienen cosas de más, teniendo en cuenta
     * los objetos duraderos multi-etapa ya adquiridos.
     */
    suspend fun evaluateGrowthStageReadiness(
        stage: BabyGrowthStage,
        stageContextPrompt: String,
        apiKey: String
    ): Result<StageGeminiVerdict> = withContext(Dispatchers.IO) {
        try {
            val prompt = """
                Eres un asistente educativo de puericultura y organización familiar acompañando a Edward (Papá) y Britney (Mamá) en Venezuela ante la llegada de su hijo Ethan Eduardo.
                NO eres médico ni emites diagnósticos: ofrece orientación práctica para organizar compras y evitar gastar de más, recordando confirmar dudas médicas con su pediatra.

                Evalúa ESPECÍFICAMENTE la etapa **${stage.title} (${stage.shortLabel})** (${stage.ageRange}) usando este inventario real:
                $stageContextPrompt

                Analiza con honestidad:
                1. Qué ya está BIEN cubierto (incluyendo objetos multi-etapa reutilizables que vienen de etapas anteriores como cuna/corral, termómetro, cortauñas, teteros, coche, etc.).
                2. Qué está DEFICIENTE o falta en esta etapa.
                3. Qué tenemos DE MÁS o sobrado (evitar sobrecompra de pañales/ropa que quedan pequeños rápido o duplicados innecesarios).
                4. Un plan de acción breve y priorizado.

                Responde ÚNICAMENTE con un objeto JSON válido con estas claves exactas:
                {
                  "veredicto": "COMPLETE" | "DEFICIENT" | "OVERSTOCKED" | "MIXED",
                  "titular": "Resumen claro de 1 oración sobre cómo van para ${stage.shortLabel}",
                  "cubierto_bien": ["ítem 1", "ítem 2"],
                  "deficientes_faltantes": ["ítem faltante o insuficiente 1"],
                  "cosas_de_mas": ["exceso o duplicado 1 (o lista vacía si no hay)"],
                  "multi_etapa_aprovechados": ["Corral Cuna", "Termómetro Digital"],
                  "plan_accion": "Consejo práctico en 1–2 párrafos breves."
                }
            """.trimIndent()

            val requestBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("response_mime_type", "application/json")
                    put("temperature", 0.25)
                })
            }

            val responseString = executePost(
                jsonPayload = requestBody.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.DEEP_ADVISORY
            )
            val root = JSONObject(responseString)
            val rawText = extractCandidateText(root)
            Result.success(parseStageGeminiVerdict(stage, rawText))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Busca en Google y páginas oficiales de la marca (vía Google Search Grounding en Gemini)
     * para obtener especificaciones verificadas (ingredientes/materiales, edad/peso exacto,
     * modelo oficial) y URLs reales de producto para extraer fotos de catálogo de alta fidelidad.
     */
    suspend fun enrichProductFromOfficialBrandWeb(
        name: String,
        brand: String,
        model: String,
        barcode: String,
        category: String,
        apiKey: String
    ): Result<OfficialBrandLookupResult> = withContext(Dispatchers.IO) {
        try {
            val cleanQueryParts = listOf(brand, name, model, barcode.takeIf { it.length >= 8 }.orEmpty())
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .joinToString(" ")

            val prompt = """
                Busca en Google y preferiblemente en la PÁGINA OFICIAL de la marca información exacta del siguiente producto de bebé (Categoría: $category):
                "$cleanQueryParts"

                Prioriza la web oficial del fabricante (ej. chicco.com, philips.com/avent, pampers.com, huggies.com, carters.com, mustela.com, johnsonsbaby.com, farmatodo.com.ve, locatel.com.ve).
                NO inventes datos ni URLs. Si no estás seguro de un campo, déjalo vacío "".

                Responde ÚNICAMENTE con un objeto JSON válido (sin texto adicional fuera del JSON):
                {
                  "url_pagina_oficial": "URL exacta de la ficha oficial si la encontraste o ''",
                  "dominio_oficial": "dominio limpio ej. chicco.com o ''",
                  "nombre_verificado": "nombre comercial exacto",
                  "marca_verificada": "marca oficial",
                  "modelo_verificado": "modelo/presentación/peso exacto",
                  "ingredientes_o_materiales_exactos": "lista de ingredientes INCI o materiales exactos si figuran en la fuente oficial",
                  "edad_o_peso_exacto": "rango de edad/peso recomendado por el fabricante (ej. '0m+ hasta 3 años' o '5.5–9.5 kg')",
                  "notas_seguridad_oficiales": "indicaciones de seguridad o certificaciones (libre de BPA, hipoalergénico, sin alcohol, etc.)",
                  "resumen_ficha": "resumen breve de 1–2 frases con detalles exactos verificados",
                  "urls_imagenes_directas": ["URLs https:// directas de foto de producto si las conoces y están verificadas"]
                }
            """.trimIndent()

            val buildPayload: (Boolean) -> String = { includeGoogleSearch ->
                JSONObject().apply {
                    put("contents", JSONArray().apply {
                        put(JSONObject().apply {
                            put("parts", JSONArray().apply {
                                put(JSONObject().put("text", prompt))
                            })
                        })
                    })
                    if (includeGoogleSearch) {
                        put("tools", JSONArray().apply {
                            put(JSONObject().put("google_search", JSONObject()))
                        })
                    }
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0.1)
                    })
                }.toString()
            }

            // Intentar primero con Google Search Grounding; si un modelo rechaza `tools` (HTTP 400), reintentar sin tools
            val responseString = try {
                executePost(
                    jsonPayload = buildPayload(true),
                    apiKey = apiKey,
                    profile = GeminiTaskProfile.DEEP_ADVISORY
                )
            } catch (e: GeminiApiException) {
                if (e.httpCode == 400) {
                    executePost(
                        jsonPayload = buildPayload(false),
                        apiKey = apiKey,
                        profile = GeminiTaskProfile.DEEP_ADVISORY
                    )
                } else {
                    throw e
                }
            }

            val root = JSONObject(responseString)
            val groundingPairs = extractGroundingUrls(root)
            val rawText = extractCandidateText(root)
            val json = runCatching { extractCleanJsonObject(rawText) }.getOrNull() ?: JSONObject()

            val brandToken = brand.lowercase().replace(Regex("[^a-z0-9]"), "")
            val prioritizedPages = groundingPairs
                .sortedByDescending { (label, uri) ->
                    if (brandToken.length >= 3 &&
                        (label.lowercase().contains(brandToken) || uri.lowercase().contains(brandToken))
                    ) 1 else 0
                }

            val jsonOfficialUrl = json.optString("url_pagina_oficial", "").trim()
            val allCandidatePages = mutableListOf<String>()
            if (jsonOfficialUrl.startsWith("http")) allCandidatePages.add(jsonOfficialUrl)
            prioritizedPages.forEach { (_, uri) ->
                if (uri.startsWith("http") && uri !in allCandidatePages) allCandidatePages.add(uri)
            }

            val directImgs = mutableListOf<String>()
            val imgArr = json.optJSONArray("urls_imagenes_directas")
            if (imgArr != null) {
                for (i in 0 until imgArr.length()) {
                    val u = imgArr.optString(i, "").trim()
                    if (u.startsWith("http") && u !in directImgs) directImgs.add(u)
                }
            }

            val officialDomain = json.optString("dominio_oficial", "").trim().ifBlank {
                prioritizedPages.firstOrNull()?.first.orEmpty()
            }

            Result.success(
                OfficialBrandLookupResult(
                    officialPageUrl = allCandidatePages.firstOrNull().orEmpty(),
                    officialSourceDomain = officialDomain,
                    verifiedName = json.optString("nombre_verificado", "").trim(),
                    verifiedBrand = json.optString("marca_verificada", "").trim(),
                    verifiedModel = json.optString("modelo_verificado", "").trim(),
                    exactIngredientsOrMaterials = json.optString("ingredientes_o_materiales_exactos", "").trim(),
                    exactAgeOrWeightRange = json.optString("edad_o_peso_exacto", "").trim(),
                    exactSafetyNotes = json.optString("notas_seguridad_oficiales", "").trim(),
                    exactSummary = json.optString("resumen_ficha", "").trim(),
                    candidatePageUrls = allCandidatePages.take(6),
                    candidateImageUrls = directImgs.take(6)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Genera un diagnóstico o reporte textual completo a partir de un prompt estructurado.
     */
    suspend fun generateTextDiagnosis(
        prompt: String,
        apiKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val jsonPayload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.4)
                })
            }
            val response = executePost(
                jsonPayload = jsonPayload.toString(),
                apiKey = apiKey,
                profile = GeminiTaskProfile.DEEP_ADVISORY
            )
            val jsonObject = JSONObject(response)
            val text = extractCandidateText(jsonObject)
            if (text.isNotBlank()) {
                return@withContext Result.success(text.trim())
            }
            Result.failure(GeminiApiException(GeminiErrorType.PARSE_ERROR, "Sin respuesta textual de Gemini"))
        } catch (e: GeminiApiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private val stickyModels = ConcurrentHashMap<GeminiTaskProfile, String>()

        @Volatile
        private var stickyKeyHash: Int = 0

        /**
         * Cadena de modelos ordenada por benchmark real en vivo (sin modelos 404 retirados).
         */
        fun modelChainFor(profile: GeminiTaskProfile): List<String> = when (profile) {
            GeminiTaskProfile.MULTIMODAL_OCR -> listOf(
                "gemini-3-flash-preview",
                "gemini-3.5-flash-lite",
                "gemini-flash-lite-latest",
                "gemini-3.1-flash-lite",
                "gemini-flash-latest",
                "gemini-3.8-flash"
            )
            GeminiTaskProfile.DEEP_ADVISORY -> listOf(
                "gemini-3-flash-preview",
                "gemini-3.5-flash-lite",
                "gemini-flash-latest",
                "gemini-flash-lite-latest",
                "gemini-3.8-flash"
            )
            GeminiTaskProfile.FAST_DAILY -> listOf(
                "gemini-flash-lite-latest",
                "gemini-3.5-flash-lite",
                "gemini-3-flash-preview",
                "gemini-3.1-flash-lite"
            )
        }

        /**
         * Parsea la respuesta JSON de evaluación de etapa de crecimiento emitida por Gemini.
         */
        internal fun parseStageGeminiVerdict(stage: BabyGrowthStage, rawText: String): StageGeminiVerdict {
            val clean = rawText.trim()
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = clean.indexOf('{')
            val end = clean.lastIndexOf('}')
            val json = if (start != -1 && end > start) {
                JSONObject(clean.substring(start, end + 1))
            } else {
                JSONObject(clean)
            }

            val rawStatus = json.optString("veredicto", "DEFICIENT").uppercase().trim()
            val status = runCatching { StageReadinessStatus.valueOf(rawStatus) }
                .getOrDefault(StageReadinessStatus.DEFICIENT)

            fun readStringList(key: String): List<String> {
                val arr = json.optJSONArray(key) ?: return emptyList()
                val out = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotBlank()) out.add(v)
                }
                return out
            }

            return StageGeminiVerdict(
                stage = stage,
                status = status,
                headline = json.optString("titular", "Evaluación completada para ${stage.title}").trim(),
                coveredWell = readStringList("cubierto_bien"),
                missingOrDeficient = readStringList("deficientes_faltantes"),
                excessOrRedundant = readStringList("cosas_de_mas"),
                multiStageCarriedOver = readStringList("multi_etapa_aprovechados"),
                actionAdvice = json.optString("plan_accion", "").trim()
            )
        }

        /**
         * Extrae pares (title/domain, uri) de `candidates[0].groundingMetadata.groundingChunks[].web`.
         */
        internal fun extractGroundingUrls(root: JSONObject): List<Pair<String, String>> {
            val candidates = root.optJSONArray("candidates") ?: return emptyList()
            if (candidates.length() == 0) return emptyList()
            val grounding = candidates.optJSONObject(0)?.optJSONObject("groundingMetadata") ?: return emptyList()
            val chunks = grounding.optJSONArray("groundingChunks") ?: return emptyList()
            val out = mutableListOf<Pair<String, String>>()
            val seen = mutableSetOf<String>()
            for (i in 0 until chunks.length()) {
                val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                val uri = web.optString("uri", "").trim()
                if (!uri.startsWith("http") || uri in seen) continue
                val label = web.optString("domain", "")
                    .ifBlank { web.optString("title", "") }
                    .trim()
                seen.add(uri)
                out.add(label to uri)
            }
            return out
        }

        /**
         * Extrae el texto final de respuesta omitiendo partes internas de razonamiento (`thought: true`).
         */
        internal fun extractCandidateText(root: JSONObject): String {
            val candidates = root.optJSONArray("candidates")
                ?: throw GeminiApiException(GeminiErrorType.PARSE_ERROR, "Respuesta sin candidatos de Gemini.")
            if (candidates.length() == 0) {
                throw GeminiApiException(GeminiErrorType.PARSE_ERROR, "Gemini devolvió una lista vacía de candidatos.")
            }
            val content = candidates.getJSONObject(0).optJSONObject("content")
                ?: throw GeminiApiException(GeminiErrorType.PARSE_ERROR, "Respuesta sin contenido de Gemini.")
            val parts = content.optJSONArray("parts")
                ?: throw GeminiApiException(GeminiErrorType.PARSE_ERROR, "Respuesta sin partes de Gemini.")

            val nonThoughtTexts = mutableListOf<String>()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val t = part.optString("text", "")
                if (t.isNotBlank()) nonThoughtTexts.add(t)
            }
            if (nonThoughtTexts.isNotEmpty()) {
                return nonThoughtTexts.joinToString("\n").trim()
            }
            throw GeminiApiException(GeminiErrorType.PARSE_ERROR, "Gemini no incluyó texto final en la respuesta.")
        }
    }
}

data class ParsedMedicationInfo(
    val name: String,
    val activeIngredient: String,
    val dose: String,
    val frequencyHours: Int,
    val scheduleTimes: List<String>,
    val foodInstructions: String,
    val clinicalWarnings: String,
    val pillsInBox: Int,
    val notes: String
)

data class ParsedPriceQuote(
    val productName: String,
    val brand: String,
    val category: ProductCategory,
    val stageSize: String,
    val packageCount: Int,
    val unitsPerPackage: Int,
    val priceAmount: Double,
    val priceCurrency: String,
    val storeNameHint: String,
    val barcode: String,
    val notes: String
)

data class GeminiImagePart(
    val base64: String,
    val roleLabel: String = "Foto del producto",
    val mimeType: String = "image/jpeg"
)

data class MultiPhotoProductResult(
    val product: BabyProduct,
    val bestCoverPhotoIndex: Int,
    val onlyBarcodeOrLabel: Boolean,
    val catalogSearchQuery: String
)

data class OfficialBrandLookupResult(
    val officialPageUrl: String = "",
    val officialSourceDomain: String = "",
    val verifiedName: String = "",
    val verifiedBrand: String = "",
    val verifiedModel: String = "",
    val exactIngredientsOrMaterials: String = "",
    val exactAgeOrWeightRange: String = "",
    val exactSafetyNotes: String = "",
    val exactSummary: String = "",
    val candidatePageUrls: List<String> = emptyList(),
    val candidateImageUrls: List<String> = emptyList()
)
