package com.example.llegadadelbebe

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.llegadadelbebe.core.notification.AppEngagementScheduler
import com.example.llegadadelbebe.core.notification.MedicationSyncScheduler
import com.example.llegadadelbebe.core.notification.NotificationHelper
import com.example.llegadadelbebe.core.security.SecureConfig
import com.example.llegadadelbebe.core.storage.LocalPreferences
import com.example.llegadadelbebe.core.update.OtaInstallOutcome
import com.example.llegadadelbebe.core.update.OtaUpdateManager
import com.example.llegadadelbebe.core.update.UpdateInfo
import com.example.llegadadelbebe.data.remote.GoogleSheetsService
import com.example.llegadadelbebe.data.repository.BabyInventoryRepository
import org.json.JSONObject
import com.example.llegadadelbebe.presentation.consumables.ConsumablesAuditScreen
import com.example.llegadadelbebe.presentation.consumables.ConsumablesAuditViewModel
import com.example.llegadadelbebe.presentation.home.HomeScreen
import com.example.llegadadelbebe.presentation.home.HomeViewModel
import com.example.llegadadelbebe.presentation.home.OtaUpdateDialog
import com.example.llegadadelbebe.presentation.inventory.InventoryScreen
import com.example.llegadadelbebe.presentation.inventory.InventoryViewModel
import com.example.llegadadelbebe.presentation.medications.PrenatalMedicationsScreen
import com.example.llegadadelbebe.presentation.medications.PrenatalMedicationsViewModel
import com.example.llegadadelbebe.presentation.radar.ShoppingRadarScreen
import com.example.llegadadelbebe.presentation.radar.ShoppingRadarViewModel
import com.example.llegadadelbebe.presentation.settings.SettingsScreen
import com.example.llegadadelbebe.presentation.zodiac.FamilySynastryScreen
import com.example.llegadadelbebe.presentation.zodiac.FamilySynastryViewModel
import kotlinx.coroutines.launch

@Composable
fun MainNavigation(
    currentThemeMode: String = com.example.llegadadelbebe.ui.theme.ThemeModes.SYSTEM,
    onThemeModeChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val backStack = rememberNavBackStack(NavHome)

    // Persistencia local en el dispositivo (Offline-First)
    val localPreferences = remember { LocalPreferences(context) }

    // Repositorio central compartido en memoria, caché local y Google Sheets
    val sharedRepository = remember { BabyInventoryRepository(localPreferences = localPreferences) }

    // Estados de configuración del Bebé y FUR persistidos en el teléfono
    var babyNameState by remember { mutableStateOf(localPreferences.getBabyName()) }
    var lmpDateState by remember { mutableStateOf(localPreferences.getLmpDate()) }
    var activeUserState by remember { mutableStateOf(localPreferences.getActiveUser()) }

    val googleSheetUrlState = remember { SecureConfig.getGoogleSheetUrl() }
    val familyConfigSheets = remember { GoogleSheetsService() }
    var geminiApiKeyState by remember { mutableStateOf(SecureConfig.resolveGeminiApiKey(localPreferences)) }

    suspend fun pushFamilyGeminiKeyToCloud(plainKey: String, updatedAt: Long = System.currentTimeMillis()) {
        val clean = plainKey.trim()
        if (clean.isBlank() || googleSheetUrlState.isBlank()) return
        val payloadObj = JSONObject().apply {
            put("encKey", SecureConfig.encrypt(clean))
            put("updatedAt", updatedAt)
            put("updatedBy", activeUserState)
        }
        familyConfigSheets.saveSystemRecord(
            webAppUrl = googleSheetUrlState,
            systemId = GoogleSheetsService.SYS_FAMILY_AI_CONFIG,
            name = "Configuración Gemini Familiar",
            jsonPayload = payloadObj.toString()
        )
    }

    suspend fun syncFamilyGeminiKeyWithCloud() {
        if (googleSheetUrlState.isBlank()) return
        val localKey = localPreferences.getCustomGeminiApiKey()
        val localUpdatedAt = localPreferences.getCustomGeminiApiKeyUpdatedAt()
        val remoteResult = familyConfigSheets.fetchSystemRecordWithMeta(
            webAppUrl = googleSheetUrlState,
            systemId = GoogleSheetsService.SYS_FAMILY_AI_CONFIG
        )
        if (remoteResult.isSuccess) {
            val remote = remoteResult.getOrNull()
            val payload = remote?.payload
            if (!payload.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(payload)
                    val encKey = obj.optString("encKey", "")
                    val remoteUpdatedAt = obj.optLong("updatedAt", remote.updatedAt)
                    if (encKey.isNotBlank()) {
                        val decrypted = SecureConfig.decrypt(encKey, "").trim()
                        if (decrypted.isNotBlank() && (localKey.isBlank() || remoteUpdatedAt > localUpdatedAt)) {
                            localPreferences.saveCustomGeminiApiKeyWithTimestamp(decrypted, remoteUpdatedAt)
                            geminiApiKeyState = decrypted
                        } else if (localKey.isNotBlank() && localUpdatedAt > remoteUpdatedAt) {
                            pushFamilyGeminiKeyToCloud(localKey, localUpdatedAt)
                        }
                    }
                }
            } else if (localKey.isNotBlank()) {
                // Auto-publicar la clave local de Edward una vez para que Britney la reciba sin configurar nada
                pushFamilyGeminiKeyToCloud(localKey, if (localUpdatedAt > 0L) localUpdatedAt else System.currentTimeMillis())
            }
        }
    }

    // Estado de actualización OTA
    var pendingUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var downloadProgress by remember { mutableIntStateOf(-1) }
    var otaDialogStatus by remember { mutableStateOf("") }
    var awaitingInstallPermission by remember { mutableStateOf(false) }

    // Lanzador para solicitar permisos de notificación en Android 13+ (Tiramisu)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            NotificationHelper.createNotificationChannels(context)
        }
    }

    // Si el usuario concede el permiso de "Instalar apps desconocidas" y regresa a la app,
    // lanza el instalador automáticamente usando el APK ya descargado en caché.
    DisposableEffect(lifecycleOwner, awaitingInstallPermission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingInstallPermission) {
                if (OtaUpdateManager.canInstallPackages(context) && OtaUpdateManager.hasCachedApk(context)) {
                    awaitingInstallPermission = false
                    coroutineScope.launch {
                        otaDialogStatus = "🚀 Permiso concedido. Abriendo instalador..."
                        OtaUpdateManager.launchCachedApkInstaller(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Sincronización automática de inicio, inicialización de notificaciones y chequeo OTA
    LaunchedEffect(Unit) {
        // Inicializar canales de notificaciones en el sistema
        NotificationHelper.createNotificationChannels(context)

        // Registrar apertura y programar chequeo de inactividad
        localPreferences.recordAppOpen()
        AppEngagementScheduler.scheduleNextCheck(context)
        MedicationSyncScheduler.scheduleNextSync(context)

        // Solicitar permiso de notificaciones en Android 13+ si no está concedido
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        sharedRepository.initializeSheetUrl(googleSheetUrlState)
        syncFamilyGeminiKeyWithCloud()

        val updateResult = OtaUpdateManager.checkForUpdate(
            context = context,
            checkUrl = googleSheetUrlState
        )
        if (updateResult.isSuccess) {
            val info = updateResult.getOrNull()
            if (info != null && info.hasUpdate) {
                pendingUpdate = info
                // Notificar en la barra de estado de Android
                NotificationHelper.showOtaUpdateNotification(context, info)
            }
        }
    }

    val homeViewModel: HomeViewModel = viewModel {
        HomeViewModel(sharedRepository, localPreferences).apply {
            updateBabySettings(babyNameState, lmpDateState)
        }
    }

    val inventoryViewModel: InventoryViewModel = viewModel {
        InventoryViewModel(sharedRepository).apply {
            setActiveUser(activeUserState)
        }
    }

    val consumablesViewModel: ConsumablesAuditViewModel = viewModel {
        ConsumablesAuditViewModel(sharedRepository, localPreferences = localPreferences)
    }

    val synastryViewModel: FamilySynastryViewModel = viewModel {
        FamilySynastryViewModel(localPreferences)
    }

    val radarViewModel: ShoppingRadarViewModel = viewModel {
        ShoppingRadarViewModel(
            application = context.applicationContext as android.app.Application,
            repository = sharedRepository
        )
    }

    val medicationsViewModel: PrenatalMedicationsViewModel = viewModel {
        PrenatalMedicationsViewModel(context.applicationContext as android.app.Application)
    }

    val syncedProducts by sharedRepository.products.collectAsStateWithLifecycle()
    LaunchedEffect(syncedProducts) {
        if (syncedProducts.isNotEmpty()) {
            medicationsViewModel.syncWithCloud(googleSheetUrlState)
        }
    }

    val syncedMedications by medicationsViewModel.medications.collectAsStateWithLifecycle()
    val pendingMedications = remember(syncedMedications) {
        syncedMedications.filterNot { it.isTakenToday }
    }
    LaunchedEffect(syncedMedications) {
        homeViewModel.refreshSnapshot()
    }

    // Sincronización global reactiva multi-dispositivo en ON_RESUME (al abrir o regresar a la app)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                medicationsViewModel.syncWithCloud(googleSheetUrlState)
                sharedRepository.triggerSync(googleSheetUrlState)
                radarViewModel.syncQuotesWithCloud(googleSheetUrlState)
                radarViewModel.syncStoresWithCloud(googleSheetUrlState)
                consumablesViewModel.syncHospitalBagWithCloud(googleSheetUrlState)
                coroutineScope.launch { syncFamilyGeminiKeyWithCloud() }
                homeViewModel.refreshSnapshot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun navigateToTab(destination: NavKey) {
        if (backStack.lastOrNull() == destination) return
        if (destination is NavHome) {
            while (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
            homeViewModel.refreshSnapshot()
            sharedRepository.triggerSync(googleSheetUrlState)
        } else {
            val current = backStack.lastOrNull()
            val isTopLevel = current is NavInventory || current is NavConsumables || current is NavMedications || current is NavShoppingRadar
            if (isTopLevel) {
                backStack.removeLastOrNull()
            }
            backStack.add(destination)

            // Disparar sincronización inmediata de la pestaña seleccionada
            when (destination) {
                is NavInventory -> sharedRepository.triggerSync(googleSheetUrlState)
                is NavConsumables -> consumablesViewModel.syncHospitalBagWithCloud(googleSheetUrlState)
                is NavMedications -> medicationsViewModel.syncWithCloud(googleSheetUrlState)
                is NavShoppingRadar -> {
                    radarViewModel.syncQuotesWithCloud(googleSheetUrlState)
                    radarViewModel.syncStoresWithCloud(googleSheetUrlState)
                }
                else -> {}
            }
        }
    }

    val currentKey = backStack.lastOrNull()
    val showBottomBar = currentKey !is NavSettings

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                BabyBottomNavigationBar(
                    currentKey = currentKey,
                    pendingMedicationsCount = pendingMedications.size,
                    onNavigateToTab = { key -> navigateToTab(key) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            NavDisplay(
                backStack = backStack,
                onBack = { backStack.removeLastOrNull() },
                entryProvider = entryProvider {
                    entry<NavHome> {
                        HomeScreen(
                            viewModel = homeViewModel,
                            geminiApiKey = geminiApiKeyState,
                            activeUser = activeUserState,
                            pendingMedications = pendingMedications,
                            onQuickTakeMedication = { medId ->
                                medicationsViewModel.markMedicationAsTaken(medId, activeUserState)
                            },
                            onNavigateToInventory = { navigateToTab(NavInventory) },
                            onNavigateToConsumables = { navigateToTab(NavConsumables) },
                            onNavigateToSynastry = { backStack.add(NavFamilySynastry) },
                            onNavigateToRadar = { navigateToTab(NavShoppingRadar) },
                            onNavigateToMedications = { navigateToTab(NavMedications) },
                            onNavigateToSettings = { backStack.add(NavSettings) }
                        )
                    }
                    entry<NavInventory> {
                        InventoryScreen(
                            viewModel = inventoryViewModel,
                            googleSheetUrl = googleSheetUrlState,
                            geminiApiKey = geminiApiKeyState,
                            onUserChanged = { newUser ->
                                activeUserState = newUser
                                localPreferences.saveActiveUser(newUser)
                                inventoryViewModel.setActiveUser(newUser)
                                radarViewModel.setActiveUser(newUser)
                                medicationsViewModel.setActiveUser(newUser)
                            },
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                    entry<NavConsumables> {
                        ConsumablesAuditScreen(
                            viewModel = consumablesViewModel,
                            apiKey = geminiApiKeyState,
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                    entry<NavFamilySynastry> {
                        FamilySynastryScreen(
                            viewModel = synastryViewModel,
                            apiKey = geminiApiKeyState,
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                    entry<NavShoppingRadar> {
                        ShoppingRadarScreen(
                            viewModel = radarViewModel,
                            geminiApiKey = geminiApiKeyState,
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                    entry<NavMedications> {
                        PrenatalMedicationsScreen(
                            viewModel = medicationsViewModel,
                            geminiApiKey = geminiApiKeyState,
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                    entry<NavSettings> {
                        SettingsScreen(
                            babyName = babyNameState,
                            currentLmp = lmpDateState,
                            currentUser = activeUserState,
                            currentThemeMode = currentThemeMode,
                            currentGeminiApiKey = localPreferences.getCustomGeminiApiKey(),
                            onGeminiApiKeySaved = { newKey ->
                                val now = System.currentTimeMillis()
                                localPreferences.saveCustomGeminiApiKeyWithTimestamp(newKey, now)
                                geminiApiKeyState = SecureConfig.resolveGeminiApiKey(localPreferences)
                                if (newKey.isNotBlank()) {
                                    coroutineScope.launch { pushFamilyGeminiKeyToCloud(newKey, now) }
                                }
                            },
                            onThemeModeChanged = onThemeModeChanged,
                            onSaveBabySettings = { newName, newLmp, newUser ->
                                babyNameState = newName
                                lmpDateState = newLmp
                                activeUserState = newUser
                                localPreferences.saveBabyName(newName)
                                localPreferences.saveLmpDate(newLmp)
                                localPreferences.saveActiveUser(newUser)
                                homeViewModel.updateBabySettings(newName, newLmp)
                                homeViewModel.refreshSnapshot()
                                inventoryViewModel.setActiveUser(newUser)
                                radarViewModel.setActiveUser(newUser)
                                medicationsViewModel.setActiveUser(newUser)
                                synastryViewModel.refreshCalculations()
                            },
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                }
            )
        }
    }

    // Diálogo de actualización OTA cuando se detecta una nueva versión
    pendingUpdate?.let { update ->
        OtaUpdateDialog(
            updateInfo = update,
            downloadProgress = downloadProgress,
            statusMessage = otaDialogStatus,
            onDismiss = {
                pendingUpdate = null
                downloadProgress = -1
                otaDialogStatus = ""
            },
            onConfirmUpdate = {
                coroutineScope.launch {
                    downloadProgress = 0
                    otaDialogStatus = ""
                    val result = OtaUpdateManager.downloadAndInstallApk(
                        context = context,
                        apkUrl = update.apkUrl,
                        onProgress = { progress -> downloadProgress = progress }
                    )
                    if (result.isSuccess) {
                        val outcome = result.getOrNull()
                        if (outcome == OtaInstallOutcome.PERMISSION_REQUIRED) {
                            awaitingInstallPermission = true
                            otaDialogStatus = "⚠️ Activa 'Permitir desde esta fuente' en tu teléfono y regresa; se instalará al instante."
                        } else {
                            otaDialogStatus = "🚀 Instalador abierto. Toca 'Actualizar' en la ventana de Android."
                        }
                    } else {
                        val err = result.exceptionOrNull()?.localizedMessage ?: "Error de red"
                        otaDialogStatus = "❌ Error al descargar: $err. Intenta de nuevo."
                        downloadProgress = -1
                    }
                }
            },
            onInstallCached = {
                coroutineScope.launch {
                    val result = OtaUpdateManager.launchCachedApkInstaller(context)
                    if (result.getOrNull() == OtaInstallOutcome.PERMISSION_REQUIRED) {
                        awaitingInstallPermission = true
                        otaDialogStatus = "⚠️ Activa 'Confiar en esta fuente' y regresa aquí."
                    } else if (result.isSuccess) {
                        otaDialogStatus = "🚀 Instalador de Android abierto."
                    }
                }
            }
        )
    }
}

private data class NavTabItem(
    val key: NavKey,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0
)

@Composable
fun BabyBottomNavigationBar(
    currentKey: Any?,
    pendingMedicationsCount: Int = 0,
    onNavigateToTab: (NavKey) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            val items = listOf(
                NavTabItem(NavHome, "Inicio", Icons.Rounded.Home, Icons.Outlined.Home),
                NavTabItem(NavInventory, "Inventario", Icons.Rounded.Inventory2, Icons.Outlined.Inventory2),
                NavTabItem(NavConsumables, "Maleta", Icons.Rounded.Work, Icons.Outlined.WorkOutline),
                NavTabItem(
                    NavMedications,
                    "Vitaminas",
                    Icons.Rounded.Medication,
                    Icons.Outlined.Medication,
                    badgeCount = pendingMedicationsCount
                ),
                NavTabItem(NavShoppingRadar, "Radar", Icons.Rounded.Storefront, Icons.Outlined.Storefront)
            )

            items.forEach { item ->
                val isSelected = currentKey == item.key
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onNavigateToTab(item.key) },
                    icon = {
                        if (item.badgeCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary
                                    ) {
                                        Text(
                                            text = item.badgeCount.coerceAtMost(9).toString(),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label
                                )
                            }
                        } else {
                            Icon(
                                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label
                            )
                        }
                    },
                    label = {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }
}
