package com.example.llegadadelbebe.presentation.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.llegadadelbebe.R
import com.example.llegadadelbebe.core.ui.FormattedMarkdownText
import com.example.llegadadelbebe.core.ui.MaternalCard
import com.example.llegadadelbebe.core.ui.MaternalIconPill
import com.example.llegadadelbebe.core.ui.bouncyPress
import com.example.llegadadelbebe.core.ui.greetingForHour
import com.example.llegadadelbebe.core.util.BabyGrowthMilestones
import com.example.llegadadelbebe.core.util.PregnancyStats
import com.example.llegadadelbebe.core.util.ZodiacProfile
import com.example.llegadadelbebe.domain.model.PrenatalMedication
import com.example.llegadadelbebe.domain.usecase.OmniDashboardSnapshot
import com.example.llegadadelbebe.ui.theme.LocalMaternalColors
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    geminiApiKey: String = "",
    activeUser: String = "Papá (Edward)",
    pendingMedications: List<PrenatalMedication> = emptyList(),
    onQuickTakeMedication: (String) -> Unit = {},
    onNavigateToInventory: () -> Unit,
    onNavigateToConsumables: () -> Unit,
    onNavigateToSynastry: () -> Unit = {},
    onNavigateToRadar: () -> Unit = {},
    onNavigateToMedications: () -> Unit = {},
    onNavigateToSettings: () -> Unit
) {
    val stats by viewModel.pregnancyStats.collectAsStateWithLifecycle()
    val zodiac by viewModel.zodiacProfile.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val babyName by viewModel.babyName.collectAsStateWithLifecycle()
    val dailyWisdom by viewModel.dailyWisdom.collectAsStateWithLifecycle()
    val omniSnapshot by viewModel.omniSnapshot.collectAsStateWithLifecycle()
    val isGeneratingDiagnosis by viewModel.isGeneratingDiagnosis.collectAsStateWithLifecycle()
    val diagnosisReport by viewModel.diagnosisReport.collectAsStateWithLifecycle()

    val isMom = activeUser.contains("Mamá", ignoreCase = true)
    val greeting = remember { greetingForHour(LocalTime.now().hour) }
    var showAllWeeksAlbum by remember { mutableStateOf(false) }

    LaunchedEffect(activeUser) {
        viewModel.refreshDailyWisdom(geminiApiKey, activeUser)
        viewModel.refreshSnapshot()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. CABECERA HUMANA Y SERENA
        MaternalHomeHeader(
            greeting = greeting,
            isMom = isMom,
            babyName = babyName,
            onSettingsClick = onNavigateToSettings
        )

        // 2. HERO CARD UNIFICADA "NUESTRO BEBÉ HOY" (Arco + Acuarela + Fruta/Fauna + Línea de Tiempo)
        UnifiedBabyHeroCard(
            babyName = babyName,
            stats = stats,
            onOpenAlbum = { showAllWeeksAlbum = true }
        )

        // 3. BLOQUE "TU DÍA CON EL BEBÉ" (Toma de vitamina en 1 toque + Maleta de la Clínica)
        TodayWithBabyCard(
            babyName = babyName,
            isMom = isMom,
            snapshot = omniSnapshot,
            pendingMedications = pendingMedications,
            onQuickTakeMedication = onQuickTakeMedication,
            onNavigateToMedications = onNavigateToMedications,
            onNavigateToConsumables = onNavigateToConsumables
        )

        // 4. CARTA DEL DÍA (Notita de diario maternal con IA, 100% compatible con AMOLED)
        DailyAiWisdomCard(
            wisdom = dailyWisdom,
            babyName = babyName,
            onRefresh = { viewModel.refreshDailyWisdom(geminiApiKey, activeUser, forceRefresh = true) }
        )

        // 5. PREPARATIVOS DEL NIDO & SIGNO DE ETHAN EDUARDO (Resumen unificado sin duplicar tarjetas)
        OmniReadinessCard(
            babyName = babyName,
            snapshot = omniSnapshot,
            inventoryTotal = summary.totalItems,
            inventoryPurchased = summary.purchasedCount,
            inventoryPending = summary.pendingCount,
            isGeneratingReport = isGeneratingDiagnosis,
            reportText = diagnosisReport,
            onGenerateReport = { viewModel.generateOmniDiagnosis(geminiApiKey) },
            onOpenInventory = onNavigateToInventory
        )

        ZodiacCompactCard(
            babyName = babyName,
            zodiac = zodiac,
            onSynastryClick = onNavigateToSynastry
        )

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showAllWeeksAlbum) {
        BabyGrowthAlbumBottomSheet(
            currentWeeks = stats.currentWeeks,
            onDismiss = { showAllWeeksAlbum = false }
        )
    }
}

@Composable
private fun MaternalHomeHeader(
    greeting: String,
    isMom: Boolean,
    babyName: String,
    onSettingsClick: () -> Unit
) {
    val maternal = LocalMaternalColors.current
    val avatarBg = if (isMom) maternal.momContainer else maternal.dadContainer
    val avatarFg = if (isMom) maternal.momOnContainer else maternal.dadOnContainer
    val accentBorder = if (isMom) maternal.momAccent else maternal.dadAccent

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = avatarBg,
            border = BorderStroke(1.5.dp, accentBorder.copy(alpha = 0.45f)),
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (isMom) "B" else "E",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = avatarFg
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$greeting, ${if (isMom) "Mamita Britney" else "Papá Edward"}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Esperando a $babyName",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        MaternalIconPill(
            icon = Icons.Rounded.Settings,
            contentDescription = "Ajustes",
            onClick = onSettingsClick
        )
    }
}

/**
 * Hero Card maternal unificada ("Nido Cálido"):
 * Combina arco gestacional animado + ilustración acuarela flotante + cuenta regresiva emotiva
 * + selector Fruta Criolla / Fauna Venezolana + línea de tiempo deslizable.
 */
@Composable
private fun UnifiedBabyHeroCard(
    babyName: String,
    stats: PregnancyStats,
    onOpenAlbum: () -> Unit
) {
    val maternal = LocalMaternalColors.current
    var viewingWeeks by remember(stats.currentWeeks) { mutableIntStateOf(stats.currentWeeks) }
    var selectedMode by remember { mutableIntStateOf(0) } // 0 = Fruta Criolla, 1 = Fauna

    val milestone = remember(viewingWeeks) {
        BabyGrowthMilestones.getMilestoneForWeek(viewingWeeks)
    }

    val animatedProgress by animateFloatAsState(
        targetValue = stats.progressPercent,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessVeryLow
        ),
        label = "hero_gestational_arc"
    )

    val infinite = rememberInfiniteTransition(label = "hero_baby_breathe")
    val floatOffset by infinite.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hero_baby_float"
    )

    val heroBrush = Brush.verticalGradient(
        colors = listOf(maternal.heroTintStart, maternal.heroTintEnd)
    )

    val arcColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (maternal.isDark) 0.7f else 0.9f)
    val fppFormatted = remember(stats.estimatedDueDate) {
        stats.estimatedDueDate.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-ES")))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroBrush)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Fila superior: Trimestre + FPP
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Trimestre ${stats.trimester} · ${(animatedProgress * 100).toInt()}%",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Text(
                    text = "FPP: $fppFormatted",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Centro emocional: Arco de gestación + Ilustración acuarela del bebé en nube
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .drawWithCache {
                            val strokeWidth = 7.dp.toPx()
                            val inset = strokeWidth / 2f
                            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                            onDrawBehind {
                                drawArc(
                                    color = trackColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )
                                drawArc(
                                    color = arcColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f * animatedProgress,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(94.dp)
                            .graphicsLayer { translationY = floatOffset }
                            .clip(CircleShape)
                            .background(Color(0xFFFDFBF7)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.illus_baby_cloud_hero),
                            contentDescription = "Ilustración de $babyName durmiendo en una nube",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(94.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Semana ${stats.currentWeeks} · ${stats.currentDays} días",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Faltan ${stats.daysRemaining} días para conocer a $babyName",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        lineHeight = 19.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "~${stats.weeksRemaining} semanas · ${stats.babyWeightEstimate}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Separador sutil
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            )

            // Selector Fruta Criolla / Fauna Venezolana
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tamaño en la semana $viewingWeeks",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        HeroPillOption("Fruta", selectedMode == 0) { selectedMode = 0 }
                        HeroPillOption("Fauna", selectedMode == 1) { selectedMode = 1 }
                    }
                }
            }

            // Hito interactivo de Fruta/Fauna
            AnimatedContent(
                targetState = Pair(selectedMode, viewingWeeks),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "hero_milestone_content"
            ) { (mode, _) ->
                val modeEmoji = if (mode == 0) milestone.fruitEmoji else milestone.animalEmoji
                val modeName = if (mode == 0) milestone.fruitName else milestone.animalName
                val modeColor = if (mode == 0) milestone.fruitColor else milestone.animalColor
                val weightStr = if (milestone.weightGrams >= 1000) {
                    String.format(Locale.US, "%.1f kg", milestone.weightGrams / 1000.0)
                } else {
                    "${milestone.weightGrams.toInt()} g"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(modeColor.copy(alpha = if (maternal.isDark) 0.25f else 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = modeEmoji, fontSize = 28.sp)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = modeName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${milestone.lengthCm} cm · $weightStr — ${milestone.headline}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Línea de tiempo horizontal compacta de semanas 4 a 40
            val timelineListState = rememberLazyListState()
            LaunchedEffect(viewingWeeks) {
                val index = (viewingWeeks - 4).coerceIn(0, 36)
                timelineListState.animateScrollToItem((index - 2).coerceAtLeast(0))
            }

            LazyRow(
                state = timelineListState,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    count = 37,
                    key = { idx -> idx + 4 },
                    contentType = { "week_chip" }
                ) { idx ->
                    val week = idx + 4
                    val isSelected = week == viewingWeeks
                    val isTodayWeek = week == stats.currentWeeks
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            isTodayWeek -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                isSelected || isTodayWeek -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier.bouncyPress { viewingWeeks = week }
                    ) {
                        Text(
                            text = "S$week",
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected || isTodayWeek) FontWeight.Bold else FontWeight.Medium,
                            color = when {
                                isSelected -> MaterialTheme.colorScheme.onPrimary
                                isTodayWeek -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            // Acción inferior: volver a hoy (si exploró otra semana) + abrir álbum
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (viewingWeeks != stats.currentWeeks) {
                    TextButton(
                        onClick = { viewingWeeks = stats.currentWeeks },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Volver a hoy (S${stats.currentWeeks})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                TextButton(
                    onClick = onOpenAlbum,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Álbum Semana 4 a 40",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroPillOption(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = Modifier.bouncyPress(onClick = onClick)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Bloque accionable en 1 toque: próxima vitamina pendiente de Britney + progreso de la Maleta.
 */
@Composable
private fun TodayWithBabyCard(
    babyName: String,
    isMom: Boolean,
    snapshot: OmniDashboardSnapshot,
    pendingMedications: List<PrenatalMedication>,
    onQuickTakeMedication: (String) -> Unit,
    onNavigateToMedications: () -> Unit,
    onNavigateToConsumables: () -> Unit
) {
    val maternal = LocalMaternalColors.current
    val nextMed = remember(pendingMedications) {
        pendingMedications.minByOrNull { it.scheduleTimes.firstOrNull() ?: "23:59" }
    }
    val allTaken = snapshot.medicationsAdherence.totalMedications > 0 && nextMed == null

    val bagProgress = if (snapshot.hospitalBagTotalCount > 0) {
        (snapshot.hospitalBagCheckedCount.toFloat() / snapshot.hospitalBagTotalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val animatedBag by animateFloatAsState(
        targetValue = bagProgress,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "bag_progress"
    )

    MaternalCard(verticalSpacing = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Tu día con $babyName",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = maternal.momContainer
            ) {
                Text(
                    text = "${snapshot.medicationsAdherence.takenTodayCount}/${snapshot.medicationsAdherence.totalMedications} tomas",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = maternal.momOnContainer
                )
            }
        }

        // Fila 1: Próxima vitamina con confirmación en 1 toque
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (allTaken) maternal.successBg else MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                1.dp,
                if (allTaken) maternal.successBorder else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .bouncyPress { onNavigateToMedications() }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (allTaken) maternal.successBorder.copy(alpha = 0.25f) else maternal.momContainer,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (allTaken) Icons.Rounded.CheckCircle else Icons.Rounded.Medication,
                            contentDescription = null,
                            tint = if (allTaken) maternal.successText else maternal.momAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            snapshot.medicationsAdherence.totalMedications == 0 -> "Vitaminas de Britney"
                            allTaken -> "¡Todas las vitaminas al día!"
                            else -> nextMed?.name ?: "Siguiente vitamina"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (allTaken) maternal.successText else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            snapshot.medicationsAdherence.totalMedications == 0 -> "Toca para cargar el récipe"
                            allTaken -> "Cuidado completo hoy"
                            else -> "${nextMed?.scheduleTimes?.firstOrNull() ?: "08:00"} · ${nextMed?.dose ?: "1 tableta"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (allTaken) maternal.successText.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (nextMed != null) {
                    Button(
                        onClick = { onQuickTakeMedication(nextMed.id) },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = if (isMom) "Ya me la tomé" else "Confirmar",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = if (allTaken) maternal.successText else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Fila 2: Maleta de la Clínica con barra limpia
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .bouncyPress { onNavigateToConsumables() }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.WorkOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Maleta de la Clínica",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${snapshot.hospitalBagCheckedCount} de ${snapshot.hospitalBagTotalCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { animatedBag },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Carta del Día con IA: estética de diario maternal con gradiente pastel cálido
 * completamente adaptado a Modo Día y Noche de Cuna AMOLED (sin parches blancos).
 */
@Composable
fun DailyAiWisdomCard(
    wisdom: DailyAiWisdom,
    babyName: String = "Ethan Eduardo",
    onRefresh: () -> Unit
) {
    val maternal = LocalMaternalColors.current
    var isExpanded by remember { mutableStateOf(false) }

    val bgBrush = Brush.linearGradient(
        colors = listOf(
            maternal.diaryGradientStart,
            maternal.diaryGradientMid,
            maternal.diaryGradientEnd
        )
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, maternal.diaryBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = if (maternal.isDark) 0.dp else 1.5.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clickable { isExpanded = !isExpanded }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = maternal.diaryTitleText,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Carta del día para $babyName",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = maternal.diaryTitleText
                    )
                }

                if (wisdom.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = maternal.diaryTitleText
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = maternal.diaryInnerSurface,
                        border = BorderStroke(1.dp, maternal.diaryBorder),
                        onClick = onRefresh,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Nuevo mensaje",
                                tint = maternal.diaryTitleText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = maternal.diaryInnerSurface,
                border = BorderStroke(1.dp, maternal.diaryBorder.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    AnimatedVisibility(visible = !isExpanded) {
                        Text(
                            text = wisdom.message.lines().firstOrNull { it.isNotBlank() } ?: wisdom.message,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = maternal.diaryBodyText,
                            lineHeight = 20.sp
                        )
                    }
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn(tween(200)) + expandVertically(tween(240)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                    ) {
                        FormattedMarkdownText(
                            text = wisdom.message,
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 21.sp,
                            color = maternal.diaryBodyText
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isExpanded) "Ocultar carta" else "Leer carta completa",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = maternal.diaryTitleText
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = maternal.diaryTitleText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tarjeta poética y compacta del Signo de Ethan Eduardo & acceso a Sinastría Familiar.
 */
@Composable
private fun ZodiacCompactCard(
    babyName: String,
    zodiac: ZodiacProfile,
    onSynastryClick: () -> Unit
) {
    MaternalCard(
        modifier = Modifier.bouncyPress(onClick = onSynastryClick),
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        verticalSpacing = 8.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFDFBF7),
                    modifier = Modifier.size(54.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.illus_baby_constellation),
                        contentDescription = "Constelación de $babyName",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                Column {
                    Text(
                        text = "$babyName será ${zodiac.signName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${zodiac.element} · ${zodiac.dateRange}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Ver sinastría",
                tint = MaterialTheme.colorScheme.primary
            )
        }

        Text(
            text = zodiac.boyTraits,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp
        )
    }
}
