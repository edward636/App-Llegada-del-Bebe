package com.example.llegadadelbebe.presentation.consumables

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.llegadadelbebe.data.remote.GeminiClient
import com.example.llegadadelbebe.data.repository.BabyInventoryRepository
import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.ConsumablesAuditSummary
import com.example.llegadadelbebe.domain.model.GrowthStageSummary
import com.example.llegadadelbebe.domain.model.ProductStatus
import com.example.llegadadelbebe.domain.model.StageGeminiVerdict
import com.example.llegadadelbebe.domain.usecase.EvaluateConsumablesUseCase
import com.example.llegadadelbebe.domain.usecase.EvaluateGrowthReadinessUseCase
import com.example.llegadadelbebe.domain.usecase.ProductStageResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ConsumablesAuditViewModel(
    private val repository: BabyInventoryRepository,
    private val evaluateUseCase: EvaluateConsumablesUseCase = EvaluateConsumablesUseCase(),
    private val evaluateGrowthUseCase: EvaluateGrowthReadinessUseCase = EvaluateGrowthReadinessUseCase(),
    private val geminiClient: GeminiClient = GeminiClient(),
    private val localPreferences: com.example.llegadadelbebe.core.storage.LocalPreferences? = null
) : ViewModel() {

    private val googleSheetsService = com.example.llegadadelbebe.data.remote.GoogleSheetsService()
    private val bagSyncMutex = Mutex()

    private val _checkedBagIds = MutableStateFlow<Set<String>>(localPreferences?.getHospitalBagCheckedIds() ?: emptySet())
    val checkedBagIds: StateFlow<Set<String>> = _checkedBagIds.asStateFlow()

    private val _checkedCareIds = MutableStateFlow<Set<String>>(localPreferences?.getCareChecklistCheckedIds() ?: emptySet())
    val checkedCareIds: StateFlow<Set<String>> = _checkedCareIds.asStateFlow()

    val growthStages: StateFlow<List<GrowthStageSummary>> = combine(
        repository.products,
        _checkedCareIds
    ) { products, checkedCare ->
        evaluateGrowthUseCase.execute(products, checkedCare)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = evaluateGrowthUseCase.execute(repository.products.value, _checkedCareIds.value)
    )

    fun toggleCareChecklistItem(itemId: String) {
        val updated = localPreferences?.toggleCareChecklistItem(itemId) ?: run {
            val copy = _checkedCareIds.value.toMutableSet()
            if (!copy.add(itemId)) copy.remove(itemId)
            copy
        }
        _checkedCareIds.value = updated
    }

    init {
        syncHospitalBagWithCloud()
    }

    fun toggleBagItem(itemId: String, sheetUrl: String = com.example.llegadadelbebe.core.security.SecureConfig.getGoogleSheetUrl()): Set<String> {
        val updated = localPreferences?.toggleHospitalBagItemChecked(itemId) ?: emptySet()
        _checkedBagIds.value = updated
        syncHospitalBagWithCloud(sheetUrl, forceUpload = true)
        return updated
    }

    fun syncHospitalBagWithCloud(
        sheetUrl: String = com.example.llegadadelbebe.core.security.SecureConfig.getGoogleSheetUrl(),
        forceUpload: Boolean = false
    ) {
        if (sheetUrl.isBlank()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            bagSyncMutex.withLock {
                val localUpdatedAt = localPreferences?.getHospitalBagUpdatedAt() ?: 0L
                val remoteResult = googleSheetsService.fetchSystemRecordWithMeta(
                    sheetUrl,
                    com.example.llegadadelbebe.data.remote.GoogleSheetsService.SYS_HOSPITAL_BAG
                )

                if (remoteResult.isSuccess) {
                    val remoteData = remoteResult.getOrThrow()
                    val remotePayload = remoteData.payload
                    var remoteUpdatedAt = 0L
                    val remoteSet = mutableSetOf<String>()

                    if (!remotePayload.isNullOrBlank()) {
                        if (remotePayload.trim().startsWith("{")) {
                            val obj = org.json.JSONObject(remotePayload)
                            remoteUpdatedAt = obj.optLong("updatedAt", 0L)
                            val array = obj.optJSONArray("checkedIds") ?: org.json.JSONArray()
                            for (i in 0 until array.length()) remoteSet.add(array.getString(i))
                        } else if (remotePayload.trim().startsWith("[")) {
                            val array = org.json.JSONArray(remotePayload)
                            for (i in 0 until array.length()) remoteSet.add(array.getString(i))
                        }

                        if (remoteUpdatedAt >= localUpdatedAt && !forceUpload) {
                            localPreferences?.saveHospitalBagCheckedIds(remoteSet)
                            localPreferences?.saveHospitalBagUpdatedAt(remoteUpdatedAt)
                            _checkedBagIds.value = remoteSet
                            return@withLock
                        }
                    }

                    if (localUpdatedAt > remoteUpdatedAt || forceUpload || remotePayload.isNullOrBlank()) {
                        val current = localPreferences?.getHospitalBagCheckedIds() ?: emptySet()
                        val array = org.json.JSONArray()
                        current.forEach { array.put(it) }
                        val payloadObj = org.json.JSONObject().apply {
                            put("updatedAt", if (localUpdatedAt > 0L) localUpdatedAt else 1000L)
                            put("checkedIds", array)
                        }

                        googleSheetsService.saveSystemRecord(
                            webAppUrl = sheetUrl,
                            systemId = com.example.llegadadelbebe.data.remote.GoogleSheetsService.SYS_HOSPITAL_BAG,
                            name = "Maleta Clínica Empacada",
                            jsonPayload = payloadObj.toString()
                        )
                    }
                }
            }
        }
    }

    private val _geminiAdvice = MutableStateFlow("")
    val geminiAdvice: StateFlow<String> = _geminiAdvice.asStateFlow()

    private val _isLoadingAdvice = MutableStateFlow(false)
    val isLoadingAdvice: StateFlow<Boolean> = _isLoadingAdvice.asStateFlow()

    private val _stageVerdicts = MutableStateFlow<Map<BabyGrowthStage, StageGeminiVerdict>>(emptyMap())
    val stageVerdicts: StateFlow<Map<BabyGrowthStage, StageGeminiVerdict>> = _stageVerdicts.asStateFlow()

    private val _evaluatingStage = MutableStateFlow<BabyGrowthStage?>(null)
    val evaluatingStage: StateFlow<BabyGrowthStage?> = _evaluatingStage.asStateFlow()

    private val _stageEvalError = MutableStateFlow<String?>(null)
    val stageEvalError: StateFlow<String?> = _stageEvalError.asStateFlow()

    val products: StateFlow<List<BabyProduct>> = repository.products

    fun evaluateStageWithGemini(stage: BabyGrowthStage, apiKey: String) {
        if (apiKey.isBlank()) {
            _stageEvalError.value = "Configura tu clave API de Gemini en Ajustes para evaluar esta etapa."
            return
        }
        viewModelScope.launch {
            _evaluatingStage.value = stage
            _stageEvalError.value = null

            val stageSummary = growthStages.value.firstOrNull { it.stage == stage }
            val owned = repository.products.value.filter { it.status != ProductStatus.PENDING }
            val applicable = owned.filter { stage in ProductStageResolver.resolveApplicableStages(it) }
            val specificItems = applicable.filterNot { ProductStageResolver.isMultiStageDurable(it) }
            val multiStageItems = applicable.filter { ProductStageResolver.isMultiStageDurable(it) }

            val checklistLines = stageSummary?.let { st ->
                (st.inventoryItems + st.clinicalCareItems).joinToString("\n") { item ->
                    val statusTag = if (item.isCovered) "LISTO" else if (item.currentInInventory > 0) "PARCIAL" else "FALTA"
                    "- [$statusTag] ${item.title}: ${item.currentInInventory}/${item.minimumTarget} (${item.minimumLabel})"
                }
            }.orEmpty()

            val specificText = specificItems.joinToString("\n") {
                "- ${it.name} (${it.brand}): ${it.displayQuantityLabel}, Talla ${it.stageSize.ifBlank { "Única" }}"
            }.ifBlank { "- Ninguno específico registrado aún." }

            val multiStageText = multiStageItems.joinToString("\n") {
                "- ${it.name} (útil ${ProductStageResolver.stageRangeLabel(it)}): ${it.displayQuantityLabel}"
            }.ifBlank { "- Ningún artículo multi-etapa registrado aún." }

            val excessText = stageSummary?.excessWarnings.orEmpty()
                .joinToString("\n") { "- $it" }
                .ifBlank { "- Sin alertas automáticas de exceso." }

            val lmp = localPreferences?.getLmpDate() ?: com.example.llegadadelbebe.core.storage.LocalPreferences.DEFAULT_LMP_DATE
            val stats = com.example.llegadadelbebe.core.util.PregnancyCalculator.calculateFromLmp(lmp)
            val bagLine = if (stage == BabyGrowthStage.ARRIVAL_MONTH_1) {
                val checkedCount = _checkedBagIds.value.size
                "- Maleta clínica: $checkedCount ítems marcados como empacados."
            } else ""

            val contextPrompt = """
                Contexto familiar: Ethan Eduardo (Semana ${stats.currentWeeks} + ${stats.currentDays}d, faltan ${stats.daysRemaining} días para la FPP).
                $bagLine

                CHECKLIST DE LA ETAPA ${stage.shortLabel}:
                $checklistLines

                ARTÍCULOS ESPECÍFICOS DE ESTA ETAPA:
                $specificText

                OBJETOS MULTI-ETAPA REUTILIZABLES (sirven en ${stage.shortLabel} y otras etapas):
                $multiStageText

                ALERTAS AUTOMÁTICAS DE POSIBLE EXCESO:
                $excessText
            """.trimIndent()

            val res = geminiClient.evaluateGrowthStageReadiness(stage, contextPrompt, apiKey)
            _evaluatingStage.value = null
            if (res.isSuccess) {
                val verdict = res.getOrThrow()
                _stageVerdicts.value = _stageVerdicts.value + (stage to verdict)
            } else {
                _stageEvalError.value = res.exceptionOrNull()?.message
                    ?: "No se pudo evaluar la etapa ${stage.shortLabel} con Gemini."
            }
        }
    }

    val auditSummary: StateFlow<ConsumablesAuditSummary> = combine(
        repository.products,
        _geminiAdvice
    ) { products, advice ->
        evaluateUseCase.execute(products, advice)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = evaluateUseCase.execute(repository.products.value, "")
    )

    fun requestGeminiAdvice(apiKey: String) {
        if (apiKey.isBlank()) {
            _geminiAdvice.value = "Clave API no disponible."
            return
        }

        viewModelScope.launch {
            _isLoadingAdvice.value = true
            val currentSummary = auditSummary.value
            val currentProducts = repository.products.value

            val ownedText = currentProducts
                .filter { it.status != ProductStatus.PENDING }
                .joinToString("\n") { "- ${it.name} (${it.brand} ${it.model}): ${it.quantityCurrent} uds (Meta: ${it.quantityTarget}), Talla ${it.stageSize.ifBlank { "Única" }}" }
                .ifBlank { "- Ningún producto comprado aún." }

            val missingText = currentProducts
                .filter { it.status == ProductStatus.PENDING || it.quantityCurrent < it.quantityTarget }
                .joinToString("\n") {
                    val faltan = (it.quantityTarget - it.quantityCurrent).coerceAtLeast(1)
                    "- ${it.name} (${it.brand}): Tenemos ${it.quantityCurrent}, faltan $faltan uds"
                }
                .ifBlank { "- Sin artículos marcados como pendientes." }

            val lmp = localPreferences?.getLmpDate() ?: com.example.llegadadelbebe.core.storage.LocalPreferences.DEFAULT_LMP_DATE
            val babyName = localPreferences?.getBabyName() ?: com.example.llegadadelbebe.core.storage.LocalPreferences.DEFAULT_BABY_NAME
            val stats = com.example.llegadadelbebe.core.util.PregnancyCalculator.calculateFromLmp(lmp)
            val furFormatted = stats.lmpDate.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))

            val stageSummaries = growthStages.value
            val stage0to1 = stageSummaries.firstOrNull()
            val stage0to1Missing = stage0to1?.let { st ->
                (st.inventoryItems + st.clinicalCareItems)
                    .filterNot { it.isCovered }
                    .joinToString("\n") { "- [${st.stage.shortLabel}] ${it.title}: ${it.currentInInventory}/${it.minimumTarget} (${it.minimumLabel})" }
            }.orEmpty().ifBlank { "- Etapa 0–1M completamente cubierta." }

            val nextStagesOverview = stageSummaries.drop(1).joinToString("\n") { st ->
                "- Etapa ${st.stage.shortLabel} (${st.stage.title}): ${st.coveredCount}/${st.totalCount} cubiertos"
            }

            val summaryText = """
                ESTADO GESTACIONAL DE EDWARD Y BRITNEY (Bebé: $babyName):
                - Fecha de Última Regla (FUR / FUM): $furFormatted
                - Semanas actuales: Semana ${stats.currentWeeks} + ${stats.currentDays} días (${if (stats.trimester == 1) "1er" else if (stats.trimester == 2) "2do" else "3er"} Trimestre)
                - Días restantes para el parto: ${stats.daysRemaining} días

                ARTÍCULOS QUE YA TENEMOS EN EL INVENTARIO:
                $ownedText

                ARTÍCULOS DEL INVENTARIO QUE NOS FALTAN O ESTÁN INCOMPLETOS:
                $missingText

                FALTANTES Y CUIDADOS MÍNIMOS ETAPA 0–1M (LLEGADA Y 1ER MES):
                $stage0to1Missing

                AVANCE DE PRÓXIMAS ETAPAS (1–3M, 3–6M, 6–9M, 9–12M):
                $nextStagesOverview

                EVALUACIÓN DE METAS ESENCIALES:
                - Pañales RN: ${currentSummary.diapersRn.currentUnits} uds (Meta: ${currentSummary.diapersRn.recommendedUnits})
                - Pañales Talla P: ${currentSummary.diapersSizeP.currentUnits} uds (Meta: ${currentSummary.diapersSizeP.recommendedUnits})
                - Pañales Talla M: ${currentSummary.diapersSizeM.currentUnits} uds (Meta: ${currentSummary.diapersSizeM.recommendedUnits})
                - Pañales Talla G: ${currentSummary.diapersSizeG.currentUnits} uds (Meta: ${currentSummary.diapersSizeG.recommendedUnits})
                - Toallitas húmedas: ${currentSummary.wipes.currentUnits} paquetes (Meta: ${currentSummary.wipes.recommendedUnits})
                - Jabón/Shampoo de bebé: ${currentSummary.babySoaps.currentUnits} frascos (Meta: ${currentSummary.babySoaps.recommendedUnits})
                - Pomada antipañalitis: ${currentSummary.diaperCream?.currentUnits ?: 0} tubo(s) (Meta: ${currentSummary.diaperCream?.recommendedUnits ?: 1})
                - Ropita RN: ${currentSummary.clothingRn.currentUnits} prendas (Meta: ${currentSummary.clothingRn.recommendedUnits})
                - Ropita 0-3M: ${currentSummary.clothing0to3M.currentUnits} prendas (Meta: ${currentSummary.clothing0to3M.recommendedUnits})
                - Kit de salud y aseo: ${currentSummary.healthKit?.currentUnits ?: 0} artículo(s) (Meta: ${currentSummary.healthKit?.recommendedUnits ?: 4})
                - Alimentación y lactancia: ${currentSummary.feedingEssentials?.currentUnits ?: 0} artículo(s) (Meta: ${currentSummary.feedingEssentials?.recommendedUnits ?: 2})
                - Cuna y descanso: ${currentSummary.sleepEssentials?.currentUnits ?: 0} artículo(s) (Meta: ${currentSummary.sleepEssentials?.recommendedUnits ?: 2})
                - Paseo y transporte: ${currentSummary.transportEssentials?.currentUnits ?: 0} artículo(s) (Meta: ${currentSummary.transportEssentials?.recommendedUnits ?: 1})
            """.trimIndent()

            val result = geminiClient.getConsumablesAuditAdvice(summaryText, apiKey)
            _isLoadingAdvice.value = false

            if (result.isSuccess) {
                _geminiAdvice.value = result.getOrNull() ?: ""
            } else {
                _geminiAdvice.value = "Aviso: No se pudo conectar con Gemini (${result.exceptionOrNull()?.message}). Intenta de nuevo en unos segundos."
            }
        }
    }
}
