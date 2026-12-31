package com.nebula.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.ChestResult
import com.nebula.reader.data.FrameCatalog
import com.nebula.reader.data.FrameCatalogItem
import com.nebula.reader.data.LibraryListType
import com.nebula.reader.data.MainTab
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.components.AvatarImage
import com.nebula.reader.ui.components.FramedAvatar
import com.nebula.reader.ui.components.frameAccentColor
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    state: NebulaUiState,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onOpenPublicProfile: (String) -> Unit,
    onOpenChest: () -> Unit,
    onCloseChest: () -> Unit,
    onSpinChest: () -> Unit,
    onOpenFrameShop: () -> Unit,
    onCloseFrameShop: () -> Unit,
    onBuyFrame: (FrameCatalogItem) -> Unit,
    onEquipFrame: (String) -> Unit,
    onCheckUsername: (String) -> Unit,
    onSaveProfile: (username: String, avatarId: String, onDone: () -> Unit) -> Unit,
    onOpenSeries: (String) -> Unit,
    onExploreTab: (MainTab) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    isCheckingUpdates: Boolean = false,
    installedVersionLabel: String = "",
    systemNotificationsGranted: Boolean = true,
    onToggleNotifications: (Boolean) -> Unit = {}
) {
    val colors = LocalNebulaColors.current
    val user = state.currentUser

    if (user == null) {
        var isRegisterMode by remember { mutableStateOf(false) }
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Text(
                    text = "TU ESPACIO PERSONAL",
                    color = colors.gold2,
                    fontSize = 9.sp,
                    letterSpacing = 2.2.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = buildAnnotatedString {
                        append("Entra en tu ")
                        withStyle(SpanStyle(color = colors.gold2, fontStyle = FontStyle.Italic)) {
                            append("universo.")
                        }
                    },
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontSize = 36.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Inicia sesión o crea una cuenta para guardar tu biblioteca y tenerla disponible en tus dispositivos.",
                    color = colors.muted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface2)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(false to "Iniciar sesión", true to "Crear cuenta").forEach { (reg, label) ->
                                val active = isRegisterMode == reg
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) colors.gold else Color.Transparent)
                                        .clickable { isRegisterMode = reg }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) Color(0xFF1B140B) else colors.muted,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        Text("Correo electrónico", color = colors.muted, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            placeholder = { Text("tu@correo.com", color = colors.muted) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.gold2,
                                unfocusedBorderColor = colors.line,
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text,
                                focusedContainerColor = colors.bg,
                                unfocusedContainerColor = colors.bg
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(14.dp))
                        Text("Contraseña", color = colors.muted, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            placeholder = { Text("Mínimo 6 caracteres", color = colors.muted) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.gold2,
                                unfocusedBorderColor = colors.line,
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text,
                                focusedContainerColor = colors.bg,
                                unfocusedContainerColor = colors.bg
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = {
                                if (isRegisterMode) onRegister(email, password) else onSignIn(email, password)
                            },
                            enabled = !state.authLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.gold,
                                contentColor = Color(0xFF17110A)
                            ),
                            shape = RoundedCornerShape(30.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = when {
                                    state.authLoading -> "Un momento…"
                                    isRegisterMode -> "Crear cuenta"
                                    else -> "Iniciar sesión"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Tus datos se guardarán de forma privada en tu cuenta.",
                            color = colors.muted,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                UpdateCheckCard(
                    installedVersionLabel = installedVersionLabel,
                    isChecking = isCheckingUpdates,
                    onCheck = onCheckForUpdates
                )
            }
        }
        return
    }

    var editorOpen by remember { mutableStateOf(false) }
    var selectedLibraryTab by remember { mutableStateOf(LibraryListType.FAVORITES) }

    val displayName = state.publicProfile?.username
        ?: user.displayName?.takeIf { it.isNotBlank() }
        ?: user.email?.substringBefore("@")
        ?: "Lector"
    val currentAvatar = state.publicProfile?.avatarId ?: "avatar_01"

    val unlockedAvatars = remember(state.userInventory) {
        state.userInventory
            .filter { it.type.equals("avatar", ignoreCase = true) && it.effectiveId.isNotBlank() }
            .map { it.effectiveId }
    }
    val allAvatarIds = remember(unlockedAvatars) {
        (NebulaConfig.DEFAULT_AVATARS + unlockedAvatars).distinct()
    }
    val ownedFrames = remember(state.userInventory) {
        state.userInventory.filter { it.type.equals("frame", ignoreCase = true) }
    }

    val frameAccent = frameAccentColor(state.userActiveFrame)
    val equippedFrameName = remember(state.userActiveFrame) {
        val clean = state.userActiveFrame.removePrefix("frame-")
        if (clean == "default" || clean.isBlank()) {
            null
        } else {
            FrameCatalog.ALL_FRAMES.find { it.id == clean }?.name
        }
    }

    val worksReadCount = remember(state.readChapters, state.completed, state.history) {
        (state.readChapters.filterValues { it > 0 }.keys + state.completed + state.history).distinct().size
    }
    val chaptersCompletedCount = remember(state.completedChapters, state.readChapters) {
        maxOf(state.completedChapters.size, state.readChapters.count { it.value > 0 })
    }
    val readingTimeLabel = remember(state.readingTimeSeconds) {
        formatReadingTime(state.readingTimeSeconds)
    }

    val recentVisitedWorks = remember(state.recentVisits, state.history, state.works) {
        val ids = state.recentVisits.ifEmpty { state.history }
        ids.mapNotNull { id -> state.works.find { it.id == id } }.take(10)
    }

    var previousCoins by remember { mutableIntStateOf(state.userCoins) }
    var coinGainDelta by remember { mutableIntStateOf(0) }
    val coinPulseScale = remember { Animatable(1f) }
    val coinDeltaAlpha = remember { Animatable(0f) }
    val coinDeltaOffsetY = remember { Animatable(0f) }
    var coinFlashActive by remember { mutableStateOf(false) }

    LaunchedEffect(state.userCoins, state.lastCoinGainAt) {
        val liveIncrease = (state.userCoins - previousCoins).takeIf { it > 0 }
        val recentEventIncrease = if (
            state.lastCoinGain > 0 &&
            (System.currentTimeMillis() - state.lastCoinGainAt) in 0L..6000L
        ) {
            state.lastCoinGain
        } else null
        previousCoins = state.userCoins

        val delta = liveIncrease ?: recentEventIncrease
        if (delta != null && delta > 0) {
            coinGainDelta = delta
            coinFlashActive = true
            coinDeltaOffsetY.snapTo(0f)
            coinDeltaAlpha.snapTo(1f)
            launch {
                coinPulseScale.snapTo(1f)
                coinPulseScale.animateTo(
                    targetValue = 1.15f,
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium)
                )
                coinPulseScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow)
                )
            }
            launch {
                coinDeltaOffsetY.animateTo(-22f, animationSpec = tween(1200, easing = FastOutSlowInEasing))
            }
            launch {
                delay(450L)
                coinDeltaAlpha.animateTo(0f, animationSpec = tween(750))
                coinFlashActive = false
            }
        }
    }

    val animatedCoins by animateIntAsState(
        targetValue = state.userCoins,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "profileCoins"
    )

    val listsMap = remember(state.favorites, state.saved, state.following, state.completed, state.history) {
        mapOf(
            LibraryListType.FAVORITES to state.favorites,
            LibraryListType.SAVED to state.saved,
            LibraryListType.FOLLOWING to state.following,
            LibraryListType.COMPLETED to state.completed,
            LibraryListType.HISTORY to state.history
        )
    }
    val currentListWorks = remember(selectedLibraryTab, listsMap, state.works) {
        val ids = listsMap[selectedLibraryTab].orEmpty()
        ids.mapNotNull { id -> state.works.find { it.id == id } }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp)
    ) {
        item(key = "profile_head", contentType = "profile_head") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, frameAccent.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    frameAccent.copy(alpha = 0.16f),
                                    colors.surface,
                                    colors.surface
                                )
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 22.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(144.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            listOf(
                                                frameAccent.copy(alpha = 0.28f),
                                                frameAccent.copy(alpha = 0.08f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                            FramedAvatar(
                                avatarId = currentAvatar,
                                activeFrame = state.userActiveFrame,
                                size = 112.dp,
                                fallbackLabel = displayName
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = frameAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, frameAccent.copy(alpha = 0.42f))
                        ) {
                            Text(
                                text = if (equippedFrameName != null) {
                                    "✦ MARCO: ${equippedFrameName.uppercase()}"
                                } else {
                                    "✦ TU ESPACIO PERSONAL"
                                },
                                color = frameAccent,
                                fontSize = 9.sp,
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        Text(
                            text = displayName,
                            color = colors.text,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 28.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "@${state.publicProfile?.username ?: "lector"}",
                            color = colors.muted,
                            fontSize = 12.sp
                        )

                        Spacer(Modifier.height(12.dp))

                        // Animated Coins Chip with reward pop
                        val coinChipBorder by animateColorAsState(
                            targetValue = if (coinFlashActive) colors.gold2 else colors.gold.copy(alpha = 0.45f),
                            animationSpec = tween(260),
                            label = "coinBorder"
                        )
                        val coinChipBg by animateColorAsState(
                            targetValue = if (coinFlashActive) colors.gold.copy(alpha = 0.28f) else colors.surface2,
                            animationSpec = tween(260),
                            label = "coinBg"
                        )
                        Box(contentAlignment = Alignment.TopEnd) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = coinChipBg,
                                border = BorderStroke(1.dp, coinChipBorder),
                                modifier = Modifier.graphicsLayer {
                                    scaleX = coinPulseScale.value
                                    scaleY = coinPulseScale.value
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("🪙", fontSize = 14.sp)
                                    Text(
                                        text = "$animatedCoins Monedas",
                                        color = colors.gold2,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                            if (coinDeltaAlpha.value > 0.02f && coinGainDelta > 0) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.gold,
                                    modifier = Modifier
                                        .offset(x = 12.dp, y = (-12).dp)
                                        .graphicsLayer {
                                            alpha = coinDeltaAlpha.value
                                            translationY = coinDeltaOffsetY.value
                                        }
                                ) {
                                    Text(
                                        text = "+$coinGainDelta 🪙",
                                        color = Color(0xFF17110A),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        // User Reading Stats Strip
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface2.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProfileStatColumn(
                                    value = "$worksReadCount",
                                    label = "Obras leídas",
                                    accent = colors.gold2,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(28.dp)
                                        .background(colors.line)
                                )
                                ProfileStatColumn(
                                    value = "$chaptersCompletedCount",
                                    label = "Cap. completados",
                                    accent = colors.gold2,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(28.dp)
                                        .background(colors.line)
                                )
                                ProfileStatColumn(
                                    value = readingTimeLabel,
                                    label = "Tiempo leyendo",
                                    accent = colors.gold2,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Integrated 2x2 Action Dock
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface2.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (editorOpen) colors.gold.copy(alpha = 0.16f) else colors.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (editorOpen) colors.gold else colors.line
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .clickable { editorOpen = !editorOpen }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = if (editorOpen) "✕ Cerrar editor" else "✎ Personalizar",
                                                color = if (editorOpen) colors.gold2 else colors.text,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colors.gold,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .clickable { onOpenChest() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "🎁 Abrir Cofre",
                                                color = Color(0xFF17110A),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colors.surface,
                                        border = BorderStroke(1.dp, colors.line),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .clickable { onOpenPublicProfile(user.uid) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "✦ Perfil público",
                                                color = colors.text,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 11.5.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colors.surface,
                                        border = BorderStroke(1.dp, colors.line),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .clickable { onSignOut() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "Cerrar sesión",
                                                color = colors.muted,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 11.5.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "notifications_pref", contentType = "notifications_pref") {
            Box(modifier = Modifier.padding(bottom = 12.dp)) {
                NotificationsToggleCard(
                    enabled = state.notificationsEnabled,
                    systemPermissionGranted = systemNotificationsGranted,
                    followingCount = state.following.size,
                    onToggle = onToggleNotifications
                )
            }
        }

        item(key = "app_updates", contentType = "app_updates") {
            Box(modifier = Modifier.padding(bottom = 18.dp)) {
                UpdateCheckCard(
                    installedVersionLabel = installedVersionLabel,
                    isChecking = isCheckingUpdates,
                    onCheck = onCheckForUpdates
                )
            }
        }

        if (editorOpen) {
            item(key = "profile_editor", contentType = "profile_editor") {
                var draftUsername by remember(state.publicProfile?.username) {
                    mutableStateOf(state.publicProfile?.username ?: "")
                }
                var draftAvatar by remember(currentAvatar) { mutableStateOf(currentAvatar) }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Personalizar perfil",
                            color = colors.text,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 21.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Text("Nombre de usuario", color = colors.muted, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = draftUsername,
                            onValueChange = {
                                if (it.length <= 20) {
                                    draftUsername = it
                                    onCheckUsername(it)
                                }
                            },
                            placeholder = { Text("Ej. lector_nocturno", color = colors.muted) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.gold,
                                unfocusedBorderColor = colors.line,
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text,
                                focusedContainerColor = colors.bg,
                                unfocusedContainerColor = colors.bg
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.usernameStatus.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = state.usernameStatus,
                                color = when (state.usernameAvailable) {
                                    true -> colors.green
                                    false -> colors.red
                                    else -> colors.muted
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Elige tu avatar", color = colors.muted, fontSize = 11.sp)
                            Text("Desliza →", color = colors.muted, fontSize = 10.sp)
                        }
                        Spacer(Modifier.height(8.dp))

                        // 4-row horizontal grid matching .carousel-grid-4
                        val avatarRows = minOf(4, maxOf(1, (allAvatarIds.size + 1) / 2)).coerceAtLeast(2)
                        val avatarGridHeight = (avatarRows * 74).dp
                        LazyHorizontalGrid(
                            rows = GridCells.Fixed(4),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(avatarGridHeight.coerceAtLeast(296.dp))
                        ) {
                            items(allAvatarIds, key = { "pick_$it" }) { avId ->
                                val selected = draftAvatar == avId
                                Box(
                                    modifier = Modifier
                                        .size(66.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surface2)
                                        .border(
                                            width = 2.dp,
                                            color = if (selected) colors.gold2 else colors.line,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { draftAvatar = avId }
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AvatarImage(
                                        avatarId = avId,
                                        fallbackLabel = avId.removePrefix("avatar_"),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                        ) {
                            OutlinedButton(
                                onClick = { editorOpen = false },
                                border = BorderStroke(1.dp, colors.line),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Text("Cancelar", color = colors.muted, fontSize = 11.sp)
                            }
                            Button(
                                onClick = {
                                    onSaveProfile(draftUsername, draftAvatar) {
                                        editorOpen = false
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.gold,
                                    contentColor = Color(0xFF17110A)
                                ),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Text("Guardar cambios", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                        Text("Elige tu marco", color = colors.muted, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))

                        // 4-column grid matching .frame-picker (4 per row)
                        val frameSlots: List<FrameSlot> = remember(ownedFrames) {
                            listOf(FrameSlot.None) + ownedFrames.map { FrameSlot.Owned(it) }
                        }
                        val chunkedFrames = remember(frameSlots) { frameSlots.chunked(4) }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            chunkedFrames.forEach { rowSlots ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowSlots.forEach { slot ->
                                        when (slot) {
                                            FrameSlot.None -> {
                                                val noneSelected =
                                                    state.userActiveFrame == "default" || state.userActiveFrame.isBlank()
                                                Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = colors.surface2,
                                                    border = BorderStroke(
                                                        2.dp,
                                                        if (noneSelected) colors.gold else Color.Transparent
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable { onEquipFrame("default") }
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(46.dp)
                                                                .clip(CircleShape)
                                                                .border(1.dp, colors.line, CircleShape),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text("✕", color = colors.muted, fontSize = 18.sp)
                                                        }
                                                        Spacer(Modifier.height(6.dp))
                                                        Text("Ninguno", color = colors.text, fontSize = 10.sp, maxLines = 1)
                                                    }
                                                }
                                            }
                                            is FrameSlot.Owned -> {
                                                val frame = slot.item
                                                val frameVal = frame.effectiveId.removePrefix("frame-")
                                                val selected =
                                                    state.userActiveFrame.removePrefix("frame-") == frameVal
                                                Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = colors.surface2,
                                                    border = BorderStroke(
                                                        2.dp,
                                                        if (selected) colors.gold else Color.Transparent
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable { onEquipFrame(frameVal) }
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        FramedAvatar(
                                                            avatarId = "avatar_01",
                                                            activeFrame = frameVal,
                                                            size = 44.dp,
                                                            animate = true
                                                        )
                                                        Spacer(Modifier.height(8.dp))
                                                        Text(
                                                            text = frame.name,
                                                            color = colors.text,
                                                            fontSize = 10.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    repeat(4 - rowSlots.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onOpenFrameShop,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.gold,
                                contentColor = Color(0xFF17110A)
                            ),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("🛒 Abrir Tienda de Marcos", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item(key = "recent_activity", contentType = "recent_activity") {
            Column(modifier = Modifier.padding(bottom = 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = "ACTIVIDAD RECIENTE",
                            color = colors.gold2,
                            fontSize = 9.sp,
                            letterSpacing = 1.8.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Últimas obras visitadas",
                            color = colors.text,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp
                        )
                    }
                    if (recentVisitedWorks.isNotEmpty()) {
                        Text(
                            text = "${recentVisitedWorks.size} recientes",
                            color = colors.muted,
                            fontSize = 10.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (recentVisitedWorks.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Aquí verás las últimas obras que visites.",
                                color = colors.muted,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Explorar ↗",
                                color = colors.gold2,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable { onExploreTab(MainTab.CATALOG) }
                                    .padding(start = 10.dp)
                            )
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(recentVisitedWorks, key = { "visit_${it.id}" }) { work ->
                            val readCap = state.readChapters[work.id] ?: 0
                            Surface(
                                shape = RoundedCornerShape(13.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier
                                    .width(108.dp)
                                    .clickable { onOpenSeries(work.id) }
                            ) {
                                Column(modifier = Modifier.padding(7.dp)) {
                                    WorkCoverImage(
                                        coverId = work.cover,
                                        contentDescription = work.title,
                                        targetWidthPx = 240,
                                        targetHeightPx = 330,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.72f)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = work.title,
                                        color = colors.text,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        minLines = 2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (readCap > 0) "Cap. $readCap" else work.type,
                                        color = colors.gold2,
                                        fontSize = 9.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "library_tabs", contentType = "library_tabs") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                items(LibraryListType.entries, key = { it.name }) { tab ->
                    val active = selectedLibraryTab == tab
                    val count = listsMap[tab]?.size ?: 0
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = if (active) colors.gold else colors.surface,
                        border = BorderStroke(1.dp, if (active) colors.gold else colors.line),
                        modifier = Modifier.clickable { selectedLibraryTab = tab }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tab.label,
                                color = if (active) Color(0xFF21170B) else colors.muted,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "$count",
                                color = if (active) Color(0xCC21170B) else colors.muted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = selectedLibraryTab.label,
                color = colors.text,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp
            )
            Spacer(Modifier.height(12.dp))
        }

        if (currentListWorks.isEmpty()) {
            item(key = "empty_lib", contentType = "empty") {
                AnimatedContent(
                    targetState = selectedLibraryTab,
                    transitionSpec = {
                        fadeIn(tween(240)) togetherWith fadeOut(tween(150))
                    },
                    label = "emptyLibraryTab"
                ) { tab ->
                    EmptyLibraryState(
                        tab = tab,
                        onExplore = {
                            onExploreTab(
                                if (tab == LibraryListType.FOLLOWING) MainTab.CHAPTERS else MainTab.CATALOG
                            )
                        }
                    )
                }
            }
        } else {
            val rows = currentListWorks.chunked(3)
            items(rows, key = { row -> row.joinToString("_") { it.id } }, contentType = { "lib_row" }) { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { work ->
                        SeriesGridCard(
                            work = work,
                            onClick = { onOpenSeries(work.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (state.chestModalOpen) {
        AlertDialog(
            onDismissRequest = onCloseChest,
            containerColor = colors.surface,
            title = {
                Text(
                    text = "🎁 Cofre Misterioso",
                    color = colors.gold2,
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Gasta 500 monedas para abrir el cofre y ganar avatares exclusivos.",
                        color = colors.muted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    val res = state.chestResult
                    if (res != null) {
                        Spacer(Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surface2,
                            border = BorderStroke(1.dp, colors.gold),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                when (res) {
                                    is ChestResult.Duplicate -> {
                                        Text(
                                            text = "Repetido: ${res.item.name}",
                                            color = colors.red,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Lo tenías, así que lo vendimos por ${res.refundCoins} 🪙",
                                            color = colors.muted,
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    is ChestResult.NewReward -> {
                                        Text(
                                            text = "¡Nuevo! ${res.item.name}",
                                            color = colors.green,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        if (res.item.rarity.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "Rareza: ${res.item.rarity}",
                                                color = colors.muted,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onSpinChest,
                    enabled = !state.chestOpening,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = Color(0xFF17110A)
                    )
                ) {
                    Text(
                        text = when {
                            state.chestOpening -> "Abriendo..."
                            state.chestResult != null -> "Abrir otro (500 🪙)"
                            else -> "Abrir Cofre (500 🪙)"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onCloseChest) {
                    Text("Cerrar", color = colors.muted)
                }
            }
        )
    }

    if (state.frameShopOpen) {
        val availableFrames = remember(state.userInventory) {
            FrameCatalog.ALL_FRAMES.filter { f ->
                state.userInventory.none { it.type == "frame" && it.asset == "frame-${f.id}" }
            }
        }
        var pendingConfirmFrame by remember { mutableStateOf<FrameCatalogItem?>(null) }

        AlertDialog(
            onDismissRequest = onCloseFrameShop,
            containerColor = Color(0xFF141414),
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Tienda de Marcos",
                        color = colors.gold2,
                        fontFamily = FontFamily.Serif,
                        fontSize = 22.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Tus monedas: 🪙 ${state.userCoins}",
                        color = colors.muted,
                        fontSize = 12.sp
                    )
                }
            },
            text = {
                if (availableFrames.isEmpty()) {
                    Text(
                        text = "¡Ya tienes todos los marcos disponibles!",
                        color = colors.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(availableFrames, key = { it.id }) { frame ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF1A1A1A),
                                border = BorderStroke(1.dp, colors.gold),
                                modifier = Modifier.clickable { pendingConfirmFrame = frame }
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    FramedAvatar(
                                        avatarId = "avatar_01",
                                        activeFrame = frame.id,
                                        size = 46.dp,
                                        animate = true
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = frame.name,
                                        color = colors.gold2,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0x1AFFFFFF)
                                    ) {
                                        Text(
                                            text = "${frame.price} 🪙",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseFrameShop) {
                    Text("Cerrar", color = colors.gold2)
                }
            }
        )

        if (pendingConfirmFrame != null) {
            val f = pendingConfirmFrame!!
            AlertDialog(
                onDismissRequest = { pendingConfirmFrame = null },
                containerColor = colors.surface,
                title = { Text("Confirmar compra", color = colors.text) },
                text = {
                    Text(
                        text = "¿Seguro que quieres comprar el marco \"${f.name}\" por ${f.price} 🪙?",
                        color = colors.muted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingConfirmFrame = null
                            onBuyFrame(f)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.gold,
                            contentColor = Color(0xFF17110A)
                        )
                    ) {
                        Text("Comprar", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingConfirmFrame = null }) {
                        Text("Cancelar", color = colors.muted)
                    }
                }
            )
        }
    }
}

private sealed class FrameSlot {
    data object None : FrameSlot()
    data class Owned(val item: com.nebula.reader.data.InventoryItem) : FrameSlot()
}

@Composable
fun PublicProfileScreen(
    state: NebulaUiState,
    onBack: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val profile = state.viewedPublicProfile

    if (state.viewedPublicLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = colors.gold)
                Spacer(Modifier.height(10.dp))
                Text("Cargando perfil…", color = colors.muted, fontSize = 12.sp)
            }
        }
        return
    }

    if (profile == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Perfil no encontrado", color = colors.text, fontFamily = FontFamily.Serif, fontSize = 22.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onBack, border = BorderStroke(1.dp, colors.line)) {
                    Text("Volver", color = colors.text)
                }
            }
        }
        return
    }

    val accent = frameAccentColor(profile.activeFrame)
    val publicAvatars = remember(profile.inventory) {
        val unlocked = profile.inventory
            .filter { it.type.equals("avatar", ignoreCase = true) || (it.type.isBlank() && it.effectiveId.isNotBlank()) }
            .map { it.effectiveId }
        (NebulaConfig.DEFAULT_AVATARS + unlocked).distinct()
    }
    val publicFrames = remember(profile.inventory) {
        profile.inventory.filter {
            it.type.equals("frame", ignoreCase = true) ||
                it.type.equals("marco", ignoreCase = true) ||
                it.name.contains("marco", ignoreCase = true) ||
                it.asset.contains("frame", ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp)
    ) {
        item(key = "pub_card") {
            Text(
                text = "← Volver",
                color = colors.muted,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
            )

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.verticalGradient(
                                listOf(accent.copy(alpha = 0.12f), colors.surface)
                            )
                        )
                        .padding(vertical = 28.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    FramedAvatar(
                        avatarId = profile.avatarId,
                        activeFrame = profile.activeFrame,
                        size = 110.dp,
                        fallbackLabel = profile.username
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "LECTOR DE NÉBULA",
                        color = accent,
                        fontSize = 9.sp,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = profile.username,
                        color = accent,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp
                    )
                    Text(
                        text = "@${profile.username}",
                        color = colors.muted,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // 4-row Avatars Showcase matching .carousel-grid-4
        item(key = "pub_avatars") {
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "Avatares (${publicAvatars.size})",
                            color = colors.gold2,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                        Text("DESLIZA →", color = colors.muted, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(4),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(296.dp)
                    ) {
                        items(publicAvatars, key = { "pub_av_$it" }) { avId ->
                            Box(
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AvatarImage(
                                    avatarId = avId,
                                    fallbackLabel = avId.removePrefix("avatar_"),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4-row Frames Showcase matching .carousel-grid-4.frames-grid
        item(key = "pub_frames") {
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "Marcos (${publicFrames.size})",
                            color = colors.gold2,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                        Text("DESLIZA →", color = colors.muted, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    if (publicFrames.isEmpty()) {
                        Text(
                            text = "Este usuario aún no tiene marcos.",
                            color = colors.muted,
                            fontSize = 12.sp
                        )
                    } else {
                        val rowCount = minOf(4, publicFrames.size)
                        LazyHorizontalGrid(
                            rows = GridCells.Fixed(rowCount),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((rowCount * 92).dp)
                        ) {
                            items(publicFrames, key = { "pub_fr_${it.name}_${it.effectiveId}" }) { frame ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surface2,
                                    border = BorderStroke(1.dp, colors.line),
                                    modifier = Modifier.width(80.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        FramedAvatar(
                                            avatarId = "avatar_01",
                                            activeFrame = frame.effectiveId,
                                            size = 44.dp,
                                            animate = true
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = frame.name.ifBlank { "Marco" },
                                            color = colors.muted,
                                            fontSize = 9.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatColumn(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = accent,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = colors.muted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EmptyLibraryState(
    tab: LibraryListType,
    onExplore: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val (icon, title, subtitle, cta) = when (tab) {
        LibraryListType.FAVORITES -> listOf(
            "♥",
            "Tu lista de favoritos está vacía",
            "Marca con un corazón las historias que más te atrapen para tenerlas siempre a mano.",
            "Explorar series ↗"
        )
        LibraryListType.SAVED -> listOf(
            "⎙",
            "Sin series guardadas todavía",
            "Guarda las obras que quieras leer más adelante y organiza tu propia estantería.",
            "Descubrir obras ↗"
        )
        LibraryListType.COMPLETED -> listOf(
            "✓",
            "Aún no has marcado obras terminadas",
            "Cuando llegues al final de una historia, márcala como terminada para presumir tu progreso.",
            "Ver catálogo ↗"
        )
        LibraryListType.FOLLOWING -> listOf(
            "✦",
            "No sigues ninguna serie aún",
            "Sigue tus obras favoritas en emisión para enterarte rápido cuando salgan nuevos capítulos.",
            "Ver actualizaciones ↗"
        )
        LibraryListType.HISTORY -> listOf(
            "◷",
            "Tu historial está limpio",
            "Empieza a leer cualquier capítulo y registraremos automáticamente tu avance aquí.",
            "Explorar catálogo ↗"
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(colors.gold.copy(alpha = 0.07f), Color.Transparent)
                    )
                )
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(colors.gold.copy(alpha = 0.14f))
                    .border(1.dp, colors.gold.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = icon,
                    color = colors.gold2,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = title,
                color = colors.text,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = colors.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.gold.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.55f)),
                modifier = Modifier.clickable(onClick = onExplore)
            ) {
                Text(
                    text = cta,
                    color = colors.gold2,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                )
            }
        }
    }
}

private fun formatReadingTime(totalSeconds: Long): String {
    if (totalSeconds < 60L) return "0m"
    val totalMinutes = totalSeconds / 60L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

@Composable
private fun UpdateCheckCard(
    installedVersionLabel: String,
    isChecking: Boolean,
    onCheck: () -> Unit
) {
    val colors = LocalNebulaColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Actualizaciones",
                    color = colors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (installedVersionLabel.isNotBlank()) {
                        "Versión instalada: $installedVersionLabel"
                    } else {
                        "Comprueba nuevas versiones oficiales"
                    },
                    color = colors.muted,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            OutlinedButton(
                onClick = onCheck,
                enabled = !isChecking,
                border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isChecking) "Buscando…" else "Buscar",
                    color = colors.gold2,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun NotificationsToggleCard(
    enabled: Boolean,
    systemPermissionGranted: Boolean = true,
    followingCount: Int,
    onToggle: (Boolean) -> Unit
) {
    val colors = LocalNebulaColors.current
    val effectiveEnabled = enabled && systemPermissionGranted
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notificaciones de capítulos",
                    color = colors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when {
                        effectiveEnabled && followingCount > 0 ->
                            "Recibirás avisos de tus $followingCount obras seguidas"
                        effectiveEnabled ->
                            "Te avisaremos cuando salga un nuevo capítulo"
                        enabled && !systemPermissionGranted ->
                            "Permiso desactivado en Android. Activa el interruptor para permitir avisos."
                        else ->
                            "Desactivadas (sigues conservando tus obras seguidas)"
                    },
                    color = colors.muted,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = effectiveEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF17110A),
                    checkedTrackColor = colors.gold,
                    uncheckedThumbColor = colors.muted,
                    uncheckedTrackColor = colors.surface2,
                    uncheckedBorderColor = colors.line
                )
            )
        }
    }
}
