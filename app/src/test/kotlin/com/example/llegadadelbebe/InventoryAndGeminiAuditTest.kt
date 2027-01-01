package com.example.llegadadelbebe

import com.example.llegadadelbebe.core.security.SecureConfig
import com.example.llegadadelbebe.core.util.CatalogStudioEnhancer
import com.example.llegadadelbebe.data.remote.CatalogImageFetcher
import com.example.llegadadelbebe.data.remote.GeminiClient
import com.example.llegadadelbebe.data.remote.GeminiTaskProfile
import com.example.llegadadelbebe.domain.model.BabyGrowthStage
import com.example.llegadadelbebe.domain.model.BabyProduct
import com.example.llegadadelbebe.domain.model.DiaperSizeTier
import com.example.llegadadelbebe.domain.model.ProductCategory
import com.example.llegadadelbebe.domain.model.ProductStatus
import com.example.llegadadelbebe.domain.model.StageReadinessStatus
import com.example.llegadadelbebe.domain.usecase.EvaluateConsumablesUseCase
import com.example.llegadadelbebe.domain.usecase.EvaluateGrowthReadinessUseCase
import com.example.llegadadelbebe.domain.usecase.OmniPregnancyContextUseCase
import com.example.llegadadelbebe.domain.usecase.ProductStageResolver
import org.json.JSONObject
import com.example.llegadadelbebe.presentation.inventory.InventoryViewModel
import com.example.llegadadelbebe.presentation.inventory.ScanPhotoAttachment
import com.example.llegadadelbebe.presentation.inventory.ScanPhotoRole
import com.example.llegadadelbebe.presentation.inventory.buildProductGalleryPhotos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InventoryAndGeminiAuditTest {

    private val auditUseCase = EvaluateConsumablesUseCase()
    private val omniUseCase = OmniPregnancyContextUseCase(auditUseCase)

    @Test
    fun testClassifyDiaperSize_OkiEtapa2Pequeno_CountsOnlyInP() {
        val oki = BabyProduct(
            id = "d_oki",
            name = "Pañales Oki Basic Etapa 2 Pequeño",
            category = ProductCategory.DIAPERS,
            stageSize = "P",
            packageCount = 1,
            unitsPerPackage = 20,
            quantityCurrent = 20,
            status = ProductStatus.PURCHASED
        )
        assertEquals(DiaperSizeTier.P, EvaluateConsumablesUseCase.classifyDiaperSize(oki))

        val summary = auditUseCase.execute(listOf(oki))
        assertEquals(20, summary.diapersSizeP.currentUnits)
        assertEquals(0, summary.diapersSizeM.currentUnits)
        assertEquals(0, summary.diapersSizeG.currentUnits)
        assertEquals(20, summary.generalSummary?.totalDiaperUnits)
        assertEquals(1, summary.generalSummary?.totalDiaperPackages)
    }

    @Test
    fun testClassifyDiaperSize_WeightInKgDoesNotTriggerG_AndXgIncludedInTotal() {
        val pWithWeight = BabyProduct(
            id = "d_p_kg",
            name = "Pañales Huggies Natural Care",
            category = ProductCategory.DIAPERS,
            stageSize = "P (4-6 kg)",
            packageCount = 1,
            unitsPerPackage = 30,
            quantityCurrent = 30,
            status = ProductStatus.PURCHASED
        )
        val xgDiaper = BabyProduct(
            id = "d_xg",
            name = "Pañales Pampers XG",
            category = ProductCategory.DIAPERS,
            stageSize = "XG",
            packageCount = 2,
            unitsPerPackage = 24,
            quantityCurrent = 48,
            status = ProductStatus.PURCHASED
        )
        assertEquals(DiaperSizeTier.P, EvaluateConsumablesUseCase.classifyDiaperSize(pWithWeight))
        assertEquals(DiaperSizeTier.XG_PLUS, EvaluateConsumablesUseCase.classifyDiaperSize(xgDiaper))

        val summary = auditUseCase.execute(listOf(pWithWeight, xgDiaper))
        assertEquals(30, summary.diapersSizeP.currentUnits)
        assertEquals(0, summary.diapersSizeG.currentUnits)
        assertEquals(78, summary.generalSummary?.totalDiaperUnits)
        assertEquals(3, summary.generalSummary?.totalDiaperPackages)
        assertEquals(48, summary.generalSummary?.sizeXgPlus?.unitsCount)
    }

    @Test
    fun testClothingRnAnd0to3_DoesNotDoubleCount() {
        val semanario = BabyProduct(
            id = "c_sem",
            name = "Set Semanario de Ropa",
            category = ProductCategory.CLOTHING,
            stageSize = "RN / 0-3M",
            packageCount = 1,
            unitsPerPackage = 7,
            quantityCurrent = 7,
            status = ProductStatus.PURCHASED
        )
        val bodyRn = BabyProduct(
            id = "c_rn",
            name = "Body Algodón Recién Nacido",
            category = ProductCategory.CLOTHING,
            stageSize = "RN",
            packageCount = 1,
            unitsPerPackage = 3,
            quantityCurrent = 3,
            status = ProductStatus.PURCHASED
        )

        val summary = auditUseCase.execute(listOf(semanario, bodyRn))
        assertEquals(3, summary.clothingRn.currentUnits)
        assertEquals(7, summary.clothing0to3M.currentUnits)
    }

    @Test
    fun testNewCategoriesAndHospitalBagAutoMatching() {
        val products = listOf(
            BabyProduct(id = "1", name = "Pañales RN Pampers", category = ProductCategory.DIAPERS, stageSize = "RN", packageCount = 1, unitsPerPackage = 36, quantityCurrent = 36),
            BabyProduct(id = "2", name = "Toallitas Húmedas WaterWipes", category = ProductCategory.WIPES_HYGIENE, packageCount = 2, unitsPerPackage = 60, quantityCurrent = 120),
            BabyProduct(id = "3", name = "Crema Cero Antipañalitis", category = ProductCategory.WIPES_HYGIENE, packageCount = 1, unitsPerPackage = 1, quantityCurrent = 1),
            BabyProduct(id = "4", name = "Termómetro Digital Flexible", category = ProductCategory.HEALTH, packageCount = 1, unitsPerPackage = 1, quantityCurrent = 1, requiresChemicalIngredients = false),
            BabyProduct(id = "5", name = "Tetero Philips Avent Anticólico", category = ProductCategory.FEEDING, packageCount = 1, unitsPerPackage = 1, quantityCurrent = 1, requiresChemicalIngredients = false),
            BabyProduct(id = "6", name = "Frazada de Algodón Suave", category = ProductCategory.CRIB_SLEEP, packageCount = 1, unitsPerPackage = 1, quantityCurrent = 1),
            BabyProduct(id = "7", name = "Silla Portabebé Auto", category = ProductCategory.TRANSPORT, packageCount = 1, unitsPerPackage = 1, quantityCurrent = 1)
        )

        val summary = auditUseCase.execute(products)
        assertEquals(1, summary.diaperCream?.currentUnits)
        assertEquals(1, summary.healthKit?.currentUnits)
        assertEquals(1, summary.feedingEssentials?.currentUnits)
        assertEquals(1, summary.sleepEssentials?.currentUnits)
        assertEquals(1, summary.transportEssentials?.currentUnits)

        assertTrue("b_diapers" in summary.inventoryMatchedBagItemIds)
        assertTrue("b_wipes" in summary.inventoryMatchedBagItemIds)
        assertTrue("b_cream" in summary.inventoryMatchedBagItemIds)
        assertTrue("b_blankets" in summary.inventoryMatchedBagItemIds)
    }

    @Test
    fun testOmniSnapshot_DynamicHospitalBagTotalIs22_AndBalancedScore() {
        val snapshot = omniUseCase.computeSnapshot(
            lmpDate = LocalDate.of(2026, 6, 5),
            products = listOf(
                BabyProduct(
                    id = "d_rn",
                    name = "Pañales RN",
                    category = ProductCategory.DIAPERS,
                    stageSize = "RN",
                    packageCount = 4,
                    unitsPerPackage = 35,
                    quantityCurrent = 140
                )
            ),
            medications = emptyList(),
            quotes = emptyList(),
            checkedHospitalBagIds = setOf("b_clothes", "b_diapers", "stale_removed_id"),
            bcvRate = 886.22
        )

        assertEquals(22, snapshot.hospitalBagTotalCount)
        assertEquals(2, snapshot.hospitalBagCheckedCount)
        // Solo 1 de 13 categorías está cubierta al 100%, el score balanceado debe rondar ~8% (no 96%)
        assertTrue("Score balanceado debe ser < 25%, fue ${snapshot.inventoryScorePercent}%", snapshot.inventoryScorePercent in 5..25)
    }

    @Test
    fun testCatalogQuery_DoesNotDuplicateBrandName() {
        val query = CatalogImageFetcher.buildCleanQuery(
            name = "Huggies Natural Care",
            brand = "Huggies",
            model = "Recién Nacido"
        )
        assertEquals("Huggies Natural Care Recién Nacido producto empaque original", query)

        val hinted = CatalogImageFetcher.buildCleanQuery(
            name = "Pañales",
            brand = "Pampers",
            model = "RN",
            searchHint = "Pampers Recien Nacido 36"
        )
        assertEquals("Pampers Recien Nacido 36", hinted)
    }

    @Test
    fun testNeedsBackLabelIngredients_SkipsPhysicalAccessories() {
        val thermometer = BabyProduct(
            id = "h1",
            name = "Termómetro Digital Pediátrico",
            category = ProductCategory.HEALTH
        )
        val bottle = BabyProduct(
            id = "f1",
            name = "Tetero Philips Avent Natural",
            category = ProductCategory.FEEDING
        )
        val soap = BabyProduct(
            id = "w1",
            name = "Jabón Líquido Baby Skin",
            category = ProductCategory.WIPES_HYGIENE
        )

        assertFalse(thermometer.needsBackLabelIngredients())
        assertFalse(bottle.needsBackLabelIngredients())
        assertTrue(soap.needsBackLabelIngredients())
    }

    @Test
    fun testFindExistingDuplicate_MatchesByBarcodeOrNormalizedName() {
        val existing = listOf(
            BabyProduct(
                id = "ex1",
                name = "Pañales Pampers Confort Sec",
                brand = "Pampers",
                stageSize = "P",
                category = ProductCategory.DIAPERS,
                barcode = "7591234567890"
            ),
            BabyProduct(
                id = "ex2",
                name = "Toallitas Húmedas Babysec",
                brand = "Babysec",
                stageSize = "Única",
                category = ProductCategory.WIPES_HYGIENE
            )
        )

        val sameBarcode = BabyProduct(
            id = "cand1",
            name = "Otro nombre",
            category = ProductCategory.DIAPERS,
            barcode = "7591234567890"
        )
        assertNotNull(InventoryViewModel.findExistingDuplicate(sameBarcode, existing))
        assertEquals("ex1", InventoryViewModel.findExistingDuplicate(sameBarcode, existing)?.id)

        val sameNameNormalized = BabyProduct(
            id = "cand2",
            name = "toallitas humedas babysec",
            brand = "Babysec",
            stageSize = "Unica",
            category = ProductCategory.WIPES_HYGIENE
        )
        assertEquals("ex2", InventoryViewModel.findExistingDuplicate(sameNameNormalized, existing)?.id)

        val differentSize = BabyProduct(
            id = "cand3",
            name = "Pañales Pampers Confort Sec",
            brand = "Pampers",
            stageSize = "M",
            category = ProductCategory.DIAPERS
        )
        assertNull(InventoryViewModel.findExistingDuplicate(differentSize, existing))
    }

    @Test
    fun testGeminiModelRouting_UsesVerifiedModelsWithoutRetired25Series() {
        val ocr = GeminiClient.modelChainFor(GeminiTaskProfile.MULTIMODAL_OCR)
        val advisory = GeminiClient.modelChainFor(GeminiTaskProfile.DEEP_ADVISORY)
        val fast = GeminiClient.modelChainFor(GeminiTaskProfile.FAST_DAILY)

        assertEquals("gemini-3-flash-preview", ocr.first())
        assertEquals("gemini-3-flash-preview", advisory.first())
        assertEquals("gemini-flash-lite-latest", fast.first())

        val allModels = ocr + advisory + fast
        assertFalse(allModels.any { it.startsWith("gemini-2.5-") })
        assertFalse(allModels.any { it == "gemini-4-argon" })
        assertFalse(allModels.any { it == "gemini-4-carbon" })
    }

    @Test
    fun testSecureConfig_HasNoHardcodedGeminiApiKey() {
        assertEquals("", SecureConfig.getGeminiApiKey())
    }

    @Test
    fun testGrowthReadinessUseCase_CoversFiveStagesAndClinicalCare() {
        val growthUseCase = EvaluateGrowthReadinessUseCase()
        val products = listOf(
            BabyProduct(id = "c1", name = "Body RN", category = ProductCategory.CLOTHING, stageSize = "RN", packageCount = 1, unitsPerPackage = 6, quantityCurrent = 6),
            BabyProduct(id = "c2", name = "Semanario 0-3M", category = ProductCategory.CLOTHING, stageSize = "RN / 0-3M", packageCount = 1, unitsPerPackage = 7, quantityCurrent = 7),
            BabyProduct(id = "c3", name = "Conjunto 6-9M", category = ProductCategory.CLOTHING, stageSize = "6-9M", packageCount = 1, unitsPerPackage = 4, quantityCurrent = 4),
            BabyProduct(id = "c4", name = "Pijama 9-12M", category = ProductCategory.CLOTHING, stageSize = "9-12M", packageCount = 1, unitsPerPackage = 3, quantityCurrent = 3),
            BabyProduct(id = "k1", name = "Kit Gasas Estériles Cordón", category = ProductCategory.HEALTH, packageCount = 1, unitsPerPackage = 1, quantityCurrent = 1),
            BabyProduct(id = "k2", name = "Termómetro Digital Punta Flexible", category = ProductCategory.HEALTH, packageCount = 1, unitsPerPackage = 1, quantityCurrent = 1)
        )

        val stages = growthUseCase.execute(products, checkedCareIds = setOf("care_safe_sleep"))
        assertEquals(5, stages.size)
        assertEquals(
            listOf(
                BabyGrowthStage.ARRIVAL_MONTH_1,
                BabyGrowthStage.MONTHS_1_TO_3,
                BabyGrowthStage.MONTHS_3_TO_6,
                BabyGrowthStage.MONTHS_6_TO_9,
                BabyGrowthStage.MONTHS_9_TO_12
            ),
            stages.map { it.stage }
        )

        val stage01 = stages[0]
        val clothesRnItem = stage01.inventoryItems.first { it.id == "inv_01_clothes_rn" }
        assertEquals(6, clothesRnItem.currentInInventory)
        assertTrue(clothesRnItem.isCovered)
        assertTrue("Body RN" in clothesRnItem.matchedProductNames)

        val umbilical = stage01.clinicalCareItems.first { it.id == "care_umbilical" }
        assertTrue(umbilical.isCovered)
        assertTrue("Kit Gasas Estériles Cordón" in umbilical.matchedProductNames)

        val thermometer = stage01.clinicalCareItems.first { it.id == "care_thermometer" }
        assertTrue(thermometer.isCovered)

        val safeSleep = stage01.clinicalCareItems.first { it.id == "care_safe_sleep" }
        assertTrue(safeSleep.isCovered)

        // Semanario "RN / 0-3M" cuenta una sola vez en 1-3M
        val stage13 = stages[1]
        val clothes03Item = stage13.inventoryItems.first { it.id == "inv_13_clothes_03" }
        assertEquals(7, clothes03Item.currentInInventory)

        val stage69 = stages[3]
        assertEquals(4, stage69.inventoryItems.first { it.id == "inv_69_clothes_69" }.currentInInventory)

        val stage912 = stages[4]
        assertEquals(3, stage912.inventoryItems.first { it.id == "inv_912_clothes_912" }.currentInInventory)
    }

    @Test
    fun testSelectBestUserCover_PrefersFullProductOverBarcode() {
        val barcodePhoto = ScanPhotoAttachment(
            id = "p_bar",
            highResBase64 = "b",
            thumbBase64 = "tb",
            detectedBarcode = "7591234567890",
            role = ScanPhotoRole.BARCODE,
            isPreferredCover = true // Aunque esté marcada, existe FULL_PRODUCT
        )
        val ingredientsPhoto = ScanPhotoAttachment(
            id = "p_ing",
            highResBase64 = "i",
            thumbBase64 = "ti",
            role = ScanPhotoRole.INGREDIENTS
        )
        val fullPhoto = ScanPhotoAttachment(
            id = "p_full",
            highResBase64 = "f",
            thumbBase64 = "tf",
            role = ScanPhotoRole.FULL_PRODUCT
        )

        val chosen = InventoryViewModel.selectBestUserCover(
            attachments = listOf(barcodePhoto, ingredientsPhoto, fullPhoto),
            geminiBestIndex = 0
        )
        assertEquals("p_full", chosen?.id)

        val chosenByGemini = InventoryViewModel.selectBestUserCover(
            attachments = listOf(barcodePhoto, ingredientsPhoto),
            geminiBestIndex = 1
        )
        assertEquals("p_ing", chosenByGemini?.id)
    }

    @Test
    fun testCatalogImageFetcher_RejectsBarcodeAndQrUrls() {
        assertFalse(CatalogImageFetcher.isValidImageUrl("https://example.com/barcode_759123.png"))
        assertFalse(CatalogImageFetcher.isValidImageUrl("https://example.com/ean-13/sample.jpg"))
        assertFalse(CatalogImageFetcher.isValidImageUrl("https://example.com/qrcode-item.webp"))
        assertTrue(CatalogImageFetcher.isValidImageUrl("https://cdn.farmatodo.com/product/pampers-rn.jpg"))
    }

    @Test
    fun testSecureConfig_EncryptDecryptRoundTripForFamilySync() {
        val sampleKey = "AIzaSyFakeTestKeyForRoundTripCheck_12345"
        val encrypted = SecureConfig.encrypt(sampleKey)
        assertTrue(encrypted.isNotBlank())
        assertEquals(sampleKey, SecureConfig.decrypt(encrypted, ""))
    }

    @Test
    fun testCatalogStudioEnhancer_ComputeAlphaBoundingBox() {
        // Matriz 4x4 con píxeles opacos entre (1, 2) y (2, 3)
        val alphas = intArrayOf(
            0,   0,   0,   0,
            0,   10,  0,   0,
            0,   255, 120, 0,
            0,   30,  200, 0
        )
        val bbox = CatalogStudioEnhancer.computeAlphaBoundingBox(alphas, width = 4, height = 4, threshold = 28)
        assertNotNull(bbox)
        assertEquals(1, bbox!![0])
        assertEquals(2, bbox[1])
        assertEquals(2, bbox[2])
        assertEquals(3, bbox[3])

        val empty = IntArray(16) { 0 }
        assertNull(CatalogStudioEnhancer.computeAlphaBoundingBox(empty, width = 4, height = 4))
    }

    @Test
    fun testBabyProduct_HasAnyPhotoSupportsDriveUrlsAndGallery() {
        val noPhoto = BabyProduct(id = "p0", name = "Sin foto", category = ProductCategory.DIAPERS)
        assertFalse(noPhoto.hasAnyPhoto)

        val driveCover = BabyProduct(
            id = "p1",
            name = "Con Drive URL",
            category = ProductCategory.DIAPERS,
            photoUrl = "https://lh3.googleusercontent.com/d/FILE_ID_123=w1080"
        )
        assertTrue(driveCover.hasAnyPhoto)

        val galleryOnly = BabyProduct(
            id = "p2",
            name = "Con Galería",
            category = ProductCategory.WIPES_HYGIENE,
            galleryPhotoUrls = listOf("https://lh3.googleusercontent.com/d/ORIG_456=w1080")
        )
        assertTrue(galleryOnly.hasAnyPhoto)
    }

    @Test
    fun testCatalogImageFetcher_AcceptsFarmatodoAndLocatelUrls() {
        assertTrue(CatalogImageFetcher.isValidImageUrl("https://lh3.googleusercontent.com/d/abc123=w1080"))
        assertTrue(CatalogImageFetcher.isValidImageUrl("https://locatelvenezuela.vteximg.com.br/arquivos/ids/123456/pampers.jpg"))
        assertTrue(CatalogImageFetcher.isValidImageUrl("https://tse2.mm.bing.net/th?id=OIP.xyz123&pid=Api"))
        assertFalse(CatalogImageFetcher.isValidImageUrl("https://example.com/barcode_759001.jpg"))
        assertFalse(CatalogImageFetcher.isValidImageUrl("https://example.com/qrcode/item.png"))
    }

    @Test
    fun testBuildProductGalleryPhotos_DeduplicatesCoverAndRawPhoto() {
        val product = BabyProduct(
            id = "g1",
            name = "Corral Cuna",
            category = ProductCategory.CRIB_SLEEP,
            photoUrl = "https://lh3.googleusercontent.com/d/COVER=w1080",
            rawPhotoUrl = "https://lh3.googleusercontent.com/d/REAL2=w1080",
            galleryPhotoUrls = listOf(
                "https://lh3.googleusercontent.com/d/REAL1=w1080",
                "https://lh3.googleusercontent.com/d/REAL2=w1080",
                "https://lh3.googleusercontent.com/d/REAL3=w1080"
            )
        )
        val gallery = buildProductGalleryPhotos(product)
        assertEquals(4, gallery.size)
        assertEquals(listOf("Catálogo", "Real 1", "Real 2", "Real 3"), gallery.map { it.label })
    }

    @Test
    fun testBuildProductGalleryPhotos_SkipsDuplicateWhenCoverIsFirstGalleryPhoto() {
        val product = BabyProduct(
            id = "g2",
            name = "Termómetro Biovitak",
            category = ProductCategory.HEALTH,
            photoUrl = "https://lh3.googleusercontent.com/d/REAL1=w1080",
            galleryPhotoUrls = listOf(
                "https://lh3.googleusercontent.com/d/REAL1=w1080",
                "https://lh3.googleusercontent.com/d/REAL2=w1080"
            )
        )
        val gallery = buildProductGalleryPhotos(product)
        assertEquals(2, gallery.size)
        assertEquals(listOf("Portada", "Real 1"), gallery.map { it.label })
    }

    @Test
    fun testBuildProductGalleryPhotos_LegacyBase64Only() {
        val distinct = BabyProduct(
            id = "g3",
            name = "Jabón Baby",
            category = ProductCategory.WIPES_HYGIENE,
            photoBase64 = "CATALOG_B64",
            rawPhotoBase64 = "RAW_B64"
        )
        assertEquals(listOf("Catálogo", "Foto Real"), buildProductGalleryPhotos(distinct).map { it.label })

        val same = BabyProduct(
            id = "g4",
            name = "Crema Baby",
            category = ProductCategory.WIPES_HYGIENE,
            photoBase64 = "SAME_B64",
            rawPhotoBase64 = "SAME_B64"
        )
        assertEquals(listOf("Portada"), buildProductGalleryPhotos(same).map { it.label })
    }

    @Test
    fun testProductStageResolver_MultiStageDurablesAndSizedItems() {
        val crib = BabyProduct(id = "d1", name = "Corral Cuna", category = ProductCategory.CRIB_SLEEP)
        assertEquals(ProductStageResolver.ALL_STAGES, ProductStageResolver.resolveApplicableStages(crib))
        assertTrue(ProductStageResolver.isMultiStageDurable(crib))
        assertEquals("0–12M", ProductStageResolver.stageRangeLabel(crib))

        val thermometer = BabyProduct(id = "d2", name = "Termómetro Digital", category = ProductCategory.HEALTH)
        assertTrue(ProductStageResolver.isMultiStageDurable(thermometer))

        val nailClipper = BabyProduct(id = "d3", name = "Cortauñas Genial", category = ProductCategory.HEALTH, usefulUntilAge = "0m+ en adelante")
        assertEquals(ProductStageResolver.ALL_STAGES, ProductStageResolver.resolveApplicableStages(nailClipper))

        val wipes = BabyProduct(id = "d4", name = "Toallitas 99% Agua", category = ProductCategory.WIPES_HYGIENE)
        assertTrue(ProductStageResolver.isMultiStageDurable(wipes))

        val gauze = BabyProduct(id = "d5", name = "Compresa de Gasa Estéril", category = ProductCategory.HEALTH)
        assertEquals(setOf(BabyGrowthStage.ARRIVAL_MONTH_1), ProductStageResolver.resolveApplicableStages(gauze))

        val diaperRn = BabyProduct(id = "d6", name = "Pañales RN", category = ProductCategory.DIAPERS, stageSize = "RN")
        assertEquals(setOf(BabyGrowthStage.ARRIVAL_MONTH_1), ProductStageResolver.resolveApplicableStages(diaperRn))

        val diaperP = BabyProduct(id = "d7", name = "Pañales P", category = ProductCategory.DIAPERS, stageSize = "P")
        assertEquals(setOf(BabyGrowthStage.ARRIVAL_MONTH_1, BabyGrowthStage.MONTHS_1_TO_3), ProductStageResolver.resolveApplicableStages(diaperP))

        val clothingMulti = BabyProduct(id = "d8", name = "Semanario", category = ProductCategory.CLOTHING, stageSize = "RN / 0-3M")
        assertEquals(setOf(BabyGrowthStage.ARRIVAL_MONTH_1, BabyGrowthStage.MONTHS_1_TO_3), ProductStageResolver.resolveApplicableStages(clothingMulti))

        val spoon = BabyProduct(id = "d9", name = "Cuchara de Silicona", category = ProductCategory.FEEDING)
        assertEquals(setOf(BabyGrowthStage.MONTHS_6_TO_9, BabyGrowthStage.MONTHS_9_TO_12), ProductStageResolver.resolveApplicableStages(spoon))
    }

    @Test
    fun testEvaluateGrowthReadiness_TracksCarriedOverDurablesAndExcess() {
        val growthUseCase = EvaluateGrowthReadinessUseCase()
        val products = listOf(
            BabyProduct(id = "e1", name = "Corral Cuna", category = ProductCategory.CRIB_SLEEP),
            BabyProduct(id = "e2", name = "Termómetro Digital", category = ProductCategory.HEALTH),
            BabyProduct(
                id = "e3",
                name = "Pañales RN",
                category = ProductCategory.DIAPERS,
                stageSize = "RN",
                packageCount = 6,
                unitsPerPackage = 40,
                quantityCurrent = 240
            )
        )
        val stages = growthUseCase.execute(products)
        val stage01 = stages.first { it.stage == BabyGrowthStage.ARRIVAL_MONTH_1 }
        val stage36 = stages.first { it.stage == BabyGrowthStage.MONTHS_3_TO_6 }
        val stage69 = stages.first { it.stage == BabyGrowthStage.MONTHS_6_TO_9 }

        assertTrue("Corral Cuna" in stage36.carriedOverDurableNames)
        assertTrue("Termómetro Digital" in stage69.carriedOverDurableNames)
        assertTrue(stage01.excessWarnings.any { it.contains("Pañales RN") && it.contains("240") })
    }

    @Test
    fun testCatalogImageFetcher_ExtractsJsonLdAndOgImageFromOfficialHtml() {
        val html = """
            <html>
              <head>
                <meta property="og:image" content="/assets/products/chicco-colonia.jpg" />
                <meta property="twitter:image" content="https://example.com/barcode_123.png" />
                <link rel="image_src" href="https://example.com/logo.svg" />
                <script type="application/ld+json">
                  {"@context":"https://schema.org","@type":"Product","name":"Chicco Colonia","image":["https://cdn.chicco.com/colonia-hd.png"]}
                </script>
              </head>
            </html>
        """.trimIndent()

        val imgs = CatalogImageFetcher.extractProductImagesFromHtml(html, "https://www.chicco.com/es/colonia")
        assertTrue("https://cdn.chicco.com/colonia-hd.png" in imgs)
        assertTrue("https://www.chicco.com/assets/products/chicco-colonia.jpg" in imgs)
        assertFalse(imgs.any { it.contains("barcode") || it.endsWith(".svg") })
    }

    @Test
    fun testGeminiClient_ParseStageVerdictAndGroundingChunks() {
        val verdictRaw = """
            ```json
            {
              "veredicto": "MIXED",
              "titular": "Buena base, pero faltan toallitas y sobran pañales RN",
              "cubierto_bien": ["Corral Cuna", "Termómetro"],
              "deficientes_faltantes": ["Toallitas húmedas"],
              "cosas_de_mas": ["Pañales RN (240 uds)"],
              "multi_etapa_aprovechados": ["Corral Cuna"],
              "plan_accion": "Prioriza toallitas antes de comprar más RN."
            }
            ```
        """.trimIndent()
        val verdict = GeminiClient.parseStageGeminiVerdict(BabyGrowthStage.ARRIVAL_MONTH_1, verdictRaw)
        assertEquals(StageReadinessStatus.MIXED, verdict.status)
        assertEquals(listOf("Corral Cuna", "Termómetro"), verdict.coveredWell)
        assertEquals(listOf("Toallitas húmedas"), verdict.missingOrDeficient)
        assertEquals(listOf("Pañales RN (240 uds)"), verdict.excessOrRedundant)

        val groundingRoot = JSONObject("""
            {
              "candidates": [{
                "groundingMetadata": {
                  "groundingChunks": [
                    {"web": {"uri": "https://www.chicco.com/es/colonia", "title": "Chicco Oficial", "domain": "chicco.com"}},
                    {"web": {"uri": "https://www.farmatodo.com.ve/producto/123", "title": "Farmatodo"}}
                  ]
                }
              }]
            }
        """.trimIndent())
        val urls = GeminiClient.extractGroundingUrls(groundingRoot)
        assertEquals(2, urls.size)
        assertEquals("chicco.com", urls[0].first)
        assertEquals("https://www.chicco.com/es/colonia", urls[0].second)
        assertEquals("Farmatodo", urls[1].first)
    }
}
