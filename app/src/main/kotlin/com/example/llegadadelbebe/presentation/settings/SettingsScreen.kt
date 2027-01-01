package com.example.llegadadelbebe.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.llegadadelbebe.core.ui.MaternalTopBar
import com.example.llegadadelbebe.data.remote.GeminiClient
import com.example.llegadadelbebe.ui.theme.LocalMaternalColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.llegadadelbebe.core.security.SecureConfig
import com.example.llegadadelbebe.core.update.OtaInstallOutcome
import com.example.llegadadelbebe.core.update.OtaUpdateManager
import com.example.llegadadelbebe.core.util.OemOptimizationHelper
import com.example.llegadadelbebe.core.util.PregnancyCalculator
import com.example.llegadadelbebe.core.util.ZodiacPredictor
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    babyName: String,
    currentLmp: LocalDate,
    currentUser: String,
    currentThemeMode: String = com.example.llegadadelbebe.ui.theme.ThemeModes.SYSTEM,
    currentGeminiApiKey: String = "",
    onGeminiApiKeySaved: (String) -> Unit = {},
    onThemeModeChanged: (String) -> Unit = {},
    onSaveBabySettings: (name: String, lmp: LocalDate, user: String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val maternal = LocalMaternalColors.current
    val geminiClient = remember { GeminiClient() }
    var name by remember { mutableStateOf(babyName.ifBlank { "Ethan Eduardo" }) }
    var lmpDate by remember { mutableStateOf(currentLmp) }
    var selectedUser by remember { mutableStateOf(currentUser.ifBlank { "Papá (Edward)" }) }
    var apiKeyDraft by remember(currentGeminiApiKey) { mutableStateOf(currentGeminiApiKey) }
    var showApiKeyText by remember { mutableStateOf(false) }
    var isTestingGemini by remember { mutableStateOf(false) }
    var geminiStatusMessage by remember { mutableStateOf<String?>(null) }
    var geminiStatusSuccess by remember { mutableStateOf<Boolean?>(null) }

    var otaCheckStatus by remember { mutableStateOf("") }
    var isCheckingOta by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(-1) }
    var awaitingInstallPermission by remember { mutableStateOf(false) }
    val currentAppVersionName = remember { OtaUpdateManager.getAppVersionName(context) }

    // Si el usuario fue a Ajustes de Android a activar "Instalar apps desconocidas" y regresa,
    // se lanza el instalador automáticamente sin tener que volver a descargar el APK.
    DisposableEffect(lifecycleOwner, awaitingInstallPermission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingInstallPermission) {
                if (OtaUpdateManager.canInstallPackages(context) && OtaUpdateManager.hasCachedApk(context)) {
                    awaitingInstallPermission = false
                    coroutineScope.launch {
                        otaCheckStatus = "🚀 Permiso concedido. Abriendo instalador de Android..."
                        OtaUpdateManager.launchCachedApkInstaller(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Cálculo dinámico en tiempo real derivado de la FUR seleccionada
    val calculatedStats = remember(lmpDate) {
        PregnancyCalculator.calculateFromLmp(lmpDate)
    }
    val calculatedZodiac = remember(calculatedStats.estimatedDueDate) {
        ZodiacPredictor.predictFromDate(calculatedStats.estimatedDueDate)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            MaternalTopBar(
                title = "Ajustes del Nido",
                subtitle = "Perfil, tema y actualizaciones",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Identificación de Usuario (Papá vs Mamá)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "👤 Usuario en este teléfono",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Selecciona quién está usando la app (se guarda permanentemente en este teléfono y etiqueta cada registro en Google Sheets):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val isDadSelected = selectedUser.contains("Papá")
                        val isMomSelected = selectedUser.contains("Mamá")
                        Surface(
                            onClick = {
                                selectedUser = "Papá (Edward)"
                                onSaveBabySettings(name, lmpDate, selectedUser)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isDadSelected) maternal.dadContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = if (isDadSelected) 2.dp else 1.dp,
                                color = if (isDadSelected) maternal.dadAccent else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Papá Edward",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDadSelected) maternal.dadOnContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (isDadSelected) "Activo" else "Elegir",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isDadSelected) maternal.dadAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                selectedUser = "Mamá (Britney)"
                                onSaveBabySettings(name, lmpDate, selectedUser)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isMomSelected) maternal.momContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = if (isMomSelected) 2.dp else 1.dp,
                                color = if (isMomSelected) maternal.momAccent else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Mamá Britney",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isMomSelected) maternal.momOnContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (isMomSelected) "Activa" else "Elegir",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMomSelected) maternal.momAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 2. Identidad del Bebé y Estado Obstétrico Oficial
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "👶 Identidad del Bebé",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.primary
                    )

                    com.example.llegadadelbebe.core.ui.BabyTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "Nombre o Apodo del Bebé",
                        placeholder = "Ej: Liam, Mateo, Thiago",
                        leadingEmoji = "👶",
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Tarjeta de Control Clínico Obstétrico Inmutable (FUR Oficial 05/06/2026)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "🩺 Control Clínico Obstétrico Oficial",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "🔒 Fija",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = "• Fecha de Última Regla (FUR): ${calculatedStats.lmpDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "• Edad gestacional: Semana ${calculatedStats.currentWeeks} + ${calculatedStats.currentDays} días (${if (calculatedStats.trimester == 1) "1er" else if (calculatedStats.trimester == 2) "2do" else "3er"} Trimestre)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "• Fecha Probable de Parto (FPP Naegele): ${calculatedStats.estimatedDueDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "• Signo del Bebé: ${calculatedZodiac.signName} (${calculatedZodiac.element})",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "• Cuenta regresiva: Faltan ${calculatedStats.daysRemaining} días (~${calculatedStats.weeksRemaining} semanas)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "ℹ️ La FUR está anclada permanentemente al 05/06/2026 para garantizar que Gemini 3.8 Flash, la Sabiduría Diaria y el crecimiento del bebé operen con máxima fidelidad médica.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            // 3. Conexión real con Google Gemini IA y Sincronización
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.5.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "✨ Conexión con Gemini IA",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Pega tu clave gratuita de Google AI Studio (empieza por AIza...) para activar el escáner de productos, recetas y recomendaciones. Se guarda solo en este teléfono.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = {
                            apiKeyDraft = it.trim()
                            geminiStatusMessage = null
                            geminiStatusSuccess = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Clave API de Gemini (AIza...)") },
                        placeholder = { Text("Pega aquí tu clave de AI Studio") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = if (showApiKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKeyText = !showApiKeyText }) {
                                Icon(
                                    imageVector = if (showApiKeyText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showApiKeyText) "Ocultar clave" else "Mostrar clave"
                                )
                            }
                        }
                    )

                    val badgeStatusText = when (geminiStatusSuccess) {
                        true -> "🟢 Conectada"
                        false -> "🔴 Requiere revisión"
                        null -> if (currentGeminiApiKey.isNotBlank()) "🟡 Guardada (sin probar)" else "⚪ Sin clave configurada"
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusChip(label = "Google Sheets", status = "🟢 Automático")
                        StatusChip(label = "Gemini IA", status = badgeStatusText)
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Enrutamiento inteligente de modelos",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "📷 Escaneo y etiquetas: gemini-3-flash-preview (respaldo: 3.5-flash-lite / flash-lite-latest)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "📋 Asesoría y balance: gemini-3-flash-preview (respaldo: 3.5-flash-lite / flash-latest)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "✨ Carta diaria y código: gemini-flash-lite-latest (respaldo: 3.5-flash-lite)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = "Privacidad y uso responsable: la clave nunca se sube a GitHub. Al guardarla aquí, se sincroniza cifrada en tu hoja privada de Google Sheets para que Britney la reciba automáticamente sin configurar nada. Las sugerencias de IA son educativas y no sustituyen la consulta con el pediatra u obstetra.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        lineHeight = 15.sp
                    )

                    if (!geminiStatusMessage.isNullOrBlank()) {
                        val statusBg = if (geminiStatusSuccess == true) maternal.successBg else maternal.dangerBg
                        val statusFg = if (geminiStatusSuccess == true) maternal.successText else maternal.dangerText
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = statusBg
                        ) {
                            Text(
                                text = geminiStatusMessage ?: "",
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = statusFg,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                val candidateKey = apiKeyDraft.trim()
                                onGeminiApiKeySaved(candidateKey)
                                isTestingGemini = true
                                geminiStatusMessage = null
                                coroutineScope.launch {
                                    if (candidateKey.isBlank()) {
                                        isTestingGemini = false
                                        geminiStatusSuccess = false
                                        geminiStatusMessage = "Pega tu clave API de Google AI Studio antes de probar la conexión."
                                        return@launch
                                    }
                                    val testResult = geminiClient.testConnection(candidateKey)
                                    isTestingGemini = false
                                    if (testResult.isSuccess) {
                                        val modelUsed = testResult.getOrNull() ?: "Gemini"
                                        geminiStatusSuccess = true
                                        geminiStatusMessage = "✅ ¡Conexión exitosa! Respondió el modelo: $modelUsed."
                                    } else {
                                        geminiStatusSuccess = false
                                        geminiStatusMessage = testResult.exceptionOrNull()?.message
                                            ?: "No se pudo verificar la clave API."
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            enabled = !isTestingGemini
                        ) {
                            if (isTestingGemini) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("Guardar y Probar Conexión", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (apiKeyDraft.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    apiKeyDraft = ""
                                    onGeminiApiKeySaved("")
                                    geminiStatusSuccess = null
                                    geminiStatusMessage = "Se borró la clave personalizada en este teléfono."
                                }
                            ) {
                                Text("Limpiar", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // 3. Tema Visual de la App (Modo Claro vs Modo Oscuro AMOLED)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "🎨 Tema Visual y Pantalla AMOLED",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Optimizado especialmente para pantallas OLED/AMOLED de 120Hz (HyperOS y ColorOS).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ThemeOptionCard(
                        title = "Noche de Cuna AMOLED",
                        description = "Negro puro #000000 con tarjetas azul noche y acentos suaves para cuidar la vista.",
                        swatchBg = Color(0xFF000000),
                        swatchAccent = Color(0xFF63B3ED),
                        isSelected = currentThemeMode == com.example.llegadadelbebe.ui.theme.ThemeModes.AMOLED_DARK,
                        onClick = { onThemeModeChanged(com.example.llegadadelbebe.ui.theme.ThemeModes.AMOLED_DARK) }
                    )

                    ThemeOptionCard(
                        title = "Nido Cálido (Día)",
                        description = "Fondo crema algodón (#FDFBF7) con acentos cielo, salvia y durazno.",
                        swatchBg = Color(0xFFFDFBF7),
                        swatchAccent = Color(0xFF4A90C2),
                        isSelected = currentThemeMode == com.example.llegadadelbebe.ui.theme.ThemeModes.LIGHT,
                        onClick = { onThemeModeChanged(com.example.llegadadelbebe.ui.theme.ThemeModes.LIGHT) }
                    )

                    ThemeOptionCard(
                        title = "Automático del Sistema",
                        description = "Cambia solo entre Nido Cálido y Noche de Cuna según Android.",
                        swatchBg = Color(0xFFE6F2FF),
                        swatchAccent = Color(0xFF5E9E8F),
                        isSelected = currentThemeMode == com.example.llegadadelbebe.ui.theme.ThemeModes.SYSTEM,
                        onClick = { onThemeModeChanged(com.example.llegadadelbebe.ui.theme.ThemeModes.SYSTEM) }
                    )
                }
            }

            // 4. Actualizaciones Inalámbricas OTA
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🚀 Actualizaciones OTA",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "v$currentAppVersionName",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "Distribución inalámbrica desde GitHub: Edward636/App-Llegada-del-Bebe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (otaCheckStatus.isNotBlank()) {
                        Text(
                            text = otaCheckStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (downloadProgress >= 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (downloadProgress >= 100) {
                                "✅ Descarga completada (100%)"
                            } else {
                                "Descargando actualización: $downloadProgress%"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        LinearProgressIndicator(
                            progress = { (downloadProgress.coerceIn(0, 100)) / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }

                    val isActivelyDownloading = downloadProgress in 0..99

                    Button(
                        onClick = {
                            coroutineScope.launch {
                                // Si ya se descargó al 100%, lanzar directamente el instalador desde caché
                                if (downloadProgress >= 100 && OtaUpdateManager.hasCachedApk(context)) {
                                    val launchResult = OtaUpdateManager.launchCachedApkInstaller(context)
                                    val outcome = launchResult.getOrNull()
                                    if (outcome == OtaInstallOutcome.PERMISSION_REQUIRED) {
                                        awaitingInstallPermission = true
                                        otaCheckStatus = "⚠️ Activa 'Confiar en esta fuente' en la pantalla que se abrió y regresa aquí."
                                    } else if (launchResult.isSuccess) {
                                        otaCheckStatus = "🚀 Instalador de Android abierto. Confirma 'Actualizar' en pantalla."
                                    } else {
                                        otaCheckStatus = "❌ Error al abrir instalador: ${launchResult.exceptionOrNull()?.localizedMessage}"
                                    }
                                    return@launch
                                }

                                isCheckingOta = true
                                otaCheckStatus = "🔍 Comprobando actualizaciones en GitHub..."
                                val result = OtaUpdateManager.checkForUpdate(
                                    context = context,
                                    checkUrl = SecureConfig.getGoogleSheetUrl()
                                )
                                if (result.isSuccess) {
                                    val info = result.getOrNull()
                                    if (info != null && info.hasUpdate && info.apkUrl.isNotBlank()) {
                                        otaCheckStatus = "📥 ¡Nueva versión ${info.latestVersionName} lista! Descargando..."
                                        downloadProgress = 0
                                        val downloadResult = OtaUpdateManager.downloadAndInstallApk(
                                            context = context,
                                            apkUrl = info.apkUrl,
                                            onProgress = { progress -> downloadProgress = progress }
                                        )
                                        isCheckingOta = false
                                        if (downloadResult.isSuccess) {
                                            val outcome = downloadResult.getOrNull()
                                            if (outcome == OtaInstallOutcome.PERMISSION_REQUIRED) {
                                                awaitingInstallPermission = true
                                                otaCheckStatus = "⚠️ Activa 'Permitir desde esta fuente' en tu teléfono y regresa; se instalará al instante."
                                            } else {
                                                otaCheckStatus = "🚀 Instalador abierto. Confirma 'Actualizar' en pantalla."
                                            }
                                        } else {
                                            val err = downloadResult.exceptionOrNull()?.localizedMessage ?: "Error desconocido"
                                            otaCheckStatus = "❌ Error al descargar/instalar: $err"
                                            downloadProgress = -1
                                        }
                                    } else {
                                        isCheckingOta = false
                                        otaCheckStatus = "✅ ¡Tu app ya está en la versión más reciente (v$currentAppVersionName)!"
                                    }
                                } else {
                                    isCheckingOta = false
                                    otaCheckStatus = "⚠️ No se pudo comprobar actualización. Revisa la conexión a internet."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        enabled = !isCheckingOta && !isActivelyDownloading
                    ) {
                        if (isCheckingOta || isActivelyDownloading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                        } else {
                            Text(
                                if (downloadProgress >= 100) {
                                    "📲 Instalar Actualización Descargada"
                                } else {
                                    "Buscar y Actualizar Ahora"
                                }
                            )
                        }
                    }
                }
            }

            // 5. Optimización de Batería y Sistema (HyperOS / ColorOS)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "⚡ Optimización de Sistema (HyperOS / ColorOS)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Dispositivo: ${OemOptimizationHelper.detectedOemName}.\n" +
                               "Para que las alarmas de vitaminas suenen con total precisión y nunca sean cerradas en segundo plano por el sistema, activa el inicio automático y batería sin restricciones.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(OemOptimizationHelper.createIgnoreBatteryOptimizationIntent(context))
                                } catch (_: Exception) {}
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Batería Sin Restricción", fontSize = 11.sp, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                OemOptimizationHelper.openOemAutostartSettings(context)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Text("Inicio Automático", fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }

            // 6. Guardar Ajustes
            Button(
                onClick = {
                    onSaveBabySettings(name, lmpDate, selectedUser)
                    onBack()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Guardar Cambios", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun StatusChip(label: String, status: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall)
            Text(text = status, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ThemeOptionCard(
    title: String,
    description: String,
    swatchBg: Color,
    swatchAccent: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val bgColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = swatchBg,
                border = BorderStroke(1.5.dp, swatchAccent),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 8.dp),
                        color = swatchAccent,
                        modifier = Modifier.size(16.dp)
                    ) {}
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
