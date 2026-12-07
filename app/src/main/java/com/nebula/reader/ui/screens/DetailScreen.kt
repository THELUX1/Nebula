package com.nebula.reader.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.reader.data.Chapter
import com.nebula.reader.data.LibraryListType
import com.nebula.reader.data.Work
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.components.CommentsSection
import com.nebula.reader.ui.components.NebulaLoaderOverlay
import com.nebula.reader.ui.theme.LocalNebulaColors
import java.util.Locale

@Composable
fun DetailScreen(
    state: NebulaUiState,
    onBack: () -> Unit,
    onToggleLibrary: (LibraryListType, String) -> Unit,
    onStartReading: (Work) -> Unit,
    onOpenChapter: (Work, Chapter) -> Unit,
    onMarkAllRead: (Work) -> Unit,
    onSubmitRating: (Work, Int) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onPublishComment: (Work, String, String?, String?) -> Unit,
    onToggleCommentLike: (String) -> Unit,
    onDeleteComment: (String) -> Unit,
    onDismissMaintenance: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val work = state.detailWork

    if (state.detailLoading) {
        NebulaLoaderOverlay(
            message = if (work != null) "Abriendo ${work.title}…" else "Cargando obra…"
        )
        return
    }

    if (work == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Obra no encontrada", color = colors.muted)
        }
        return
    }

    var selectedTab by remember(work.id) { mutableStateOf("chapters") }
    var chapterFilter by remember(work.id) { mutableStateOf("") }
    var sortDesc by remember(work.id) { mutableStateOf(true) }

    val readMax = state.readChapters[work.id] ?: 0
    val prog = state.readProgress[work.id]
    val hasProgress = (prog != null && (prog.chapterId.isNotBlank() || prog.chapterNumber > 0)) || readMax > 0

    val filteredChapters = remember(state.detailChapters, chapterFilter, sortDesc) {
        val digits = chapterFilter.filter { it.isDigit() }
        val base = if (digits.isNotEmpty()) {
            state.detailChapters.filter { it.number.toString().contains(digits) }
        } else {
            state.detailChapters
        }
        if (sortDesc) base.sortedByDescending { it.number } else base.sortedBy { it.number }
    }

    val displayRating = if (state.detailRating.totalVotes > 0) {
        String.format(Locale.US, "%.1f", state.detailRating.average)
    } else {
        work.avgRatingLabel
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp)
    ) {
        item {
            Text(
                text = "← Volver",
                color = colors.muted,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
            )
        }

        // Main detail card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WorkCoverImage(
                        coverId = work.cover,
                        contentDescription = work.title,
                        modifier = Modifier
                            .width(200.dp)
                            .aspectRatio(0.72f)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = work.title,
                        color = colors.text,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DetailChip(work.type)
                        DetailChip("● ${work.status}")
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DetailChip("★ $displayRating valoración")
                        DetailChip("${work.chaptersCount} capítulos")
                    }

                    Spacer(Modifier.height(14.dp))

                    // Rating widget
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface2,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = String.format(Locale.US, "%.1f", state.detailRating.average),
                                    color = colors.gold2,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 28.sp
                                )
                                Text(
                                    text = "/10",
                                    color = colors.muted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(bottom = 3.dp, start = 2.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "(${state.detailRating.totalVotes} ${if (state.detailRating.totalVotes == 1) "voto" else "votos"})",
                                    color = colors.muted,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            val canVote = state.currentUser != null && readMax > 0
                            val filledLimit = state.detailRating.userVote ?: Math.round(state.detailRating.average).toInt()
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (i in 1..10) {
                                    Text(
                                        text = "★",
                                        fontSize = 22.sp,
                                        color = if (i <= filledLimit) colors.gold else colors.line,
                                        modifier = Modifier.clickable {
                                            onSubmitRating(work, i)
                                        }
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            val note = when {
                                state.currentUser == null -> "Inicia sesión para votar."
                                !canVote -> "Lee al menos un capítulo para poder votar."
                                state.detailRating.userVote != null ->
                                    "Tu voto: ${state.detailRating.userVote}/10 · Promedio: ${String.format(Locale.US, "%.1f", state.detailRating.average)}/10"
                                else -> "¡Vota esta obra!"
                            }
                            Text(note, color = colors.muted, fontSize = 11.sp, textAlign = TextAlign.Center)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Library 2x2 buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isSaved = state.saved.contains(work.id)
                        val isFav = state.favorites.contains(work.id)
                        LibraryActionButton(
                            label = if (isSaved) "✔ Guardado" else "⎙ Guardar",
                            active = isSaved,
                            onClick = { onToggleLibrary(LibraryListType.SAVED, work.id) },
                            modifier = Modifier.weight(1f)
                        )
                        LibraryActionButton(
                            label = if (isFav) "♥ Favorito" else "♡ Favorito",
                            active = isFav,
                            onClick = { onToggleLibrary(LibraryListType.FAVORITES, work.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isFollowing = state.following.contains(work.id)
                        val isCompleted = state.completed.contains(work.id)
                        LibraryActionButton(
                            label = if (isFollowing) "✓ Siguiendo" else "+ Seguir",
                            active = isFollowing,
                            onClick = { onToggleLibrary(LibraryListType.FOLLOWING, work.id) },
                            modifier = Modifier.weight(1f)
                        )
                        LibraryActionButton(
                            label = if (isCompleted) "✓ Terminada" else "Marcar terminada",
                            active = isCompleted,
                            onClick = { onToggleLibrary(LibraryListType.COMPLETED, work.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Button(
                        onClick = { onStartReading(work) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.gold,
                            contentColor = Color(0xFF17110A)
                        ),
                        shape = RoundedCornerShape(30.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = if (hasProgress) "▶  Continuar leyendo" else "▶  Empezar a leer",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        // Responsible author card
        item {
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(colors.surface2, colors.bg)))
                            .border(1.dp, colors.line, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("N", color = colors.muted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "RESPONSABLE ACTUAL",
                            color = colors.muted,
                            fontSize = 9.sp,
                            letterSpacing = 1.8.sp
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = work.author.ifBlank { "Desconocido" },
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        // Tabs panel
        item {
            Spacer(Modifier.height(18.dp))
            Surface(
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            "chapters" to "Capítulos ${work.chaptersCount}",
                            "comments" to "Comentarios",
                            "synopsis" to "Sinopsis"
                        ).forEach { (key, label) ->
                            val active = selectedTab == key
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedTab = key }
                                    .padding(vertical = 15.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) colors.text else colors.muted,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.7f)
                                        .height(2.5.dp)
                                        .background(if (active) colors.gold else Color.Transparent)
                                )
                            }
                        }
                    }

                    if (selectedTab == "chapters") {
                        Column(modifier = Modifier.padding(12.dp)) {
                            OutlinedTextField(
                                value = chapterFilter,
                                onValueChange = { chapterFilter = it },
                                placeholder = { Text("⌕  Ir al capítulo...", color = colors.muted, fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.gold,
                                    unfocusedBorderColor = colors.line,
                                    focusedTextColor = colors.text,
                                    unfocusedTextColor = colors.text
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onMarkAllRead(work) },
                                    border = BorderStroke(1.dp, colors.line),
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("✓ Marcar todo leído", color = colors.muted, fontSize = 11.sp)
                                }
                                OutlinedButton(
                                    onClick = { sortDesc = !sortDesc },
                                    border = BorderStroke(1.dp, colors.line),
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (sortDesc) "Más reciente ↓" else "Más antiguo ↑",
                                        color = colors.muted,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        when (selectedTab) {
            "chapters" -> {
                if (filteredChapters.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface)
                                .border(1.dp, colors.line, RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Aún no hay capítulos publicados.",
                                color = colors.muted,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    items(filteredChapters, key = { it.id }) { chapter ->
                        val isRead = chapter.number <= readMax
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .alpha(if (isRead) 0.6f else 1f)
                                .clickable { onOpenChapter(work, chapter) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isRead) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(colors.gold)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }
                                Text(
                                    text = "Capítulo ${chapter.number}" +
                                        if (chapter.title.isNotBlank()) " - ${chapter.title}" else "",
                                    color = colors.text,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${chapter.pages.size} páginas",
                                    color = colors.muted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
            "synopsis" -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = work.synopsis.ifBlank { "Sin sinopsis." },
                            color = colors.muted,
                            fontSize = 13.sp,
                            lineHeight = 22.sp,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            }
            "comments" -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CommentsSection(
                            threads = state.detailComments,
                            isLoading = state.detailCommentsLoading,
                            currentUser = state.currentUser,
                            publicProfile = state.publicProfile,
                            activeFrame = state.userActiveFrame,
                            placeholder = "¿Qué opinas de esta obra?",
                            onOpenLogin = onOpenLogin,
                            onOpenProfile = onOpenProfile,
                            onPublish = { text, rId, rName -> onPublishComment(work, text, rId, rName) },
                            onToggleLike = onToggleCommentLike,
                            onDelete = onDeleteComment,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }

    val noticeWork = state.maintenanceNoticeWork
    if (noticeWork != null) {
        AlertDialog(
            onDismissRequest = onDismissMaintenance,
            containerColor = Color(0xFF191613),
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("⚠️", fontSize = 34.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Aviso de la obra",
                        color = colors.gold2,
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp
                    )
                    Text(
                        text = noticeWork.title.uppercase(),
                        color = colors.muted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp
                    )
                }
            },
            text = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x0DFFFFFF),
                    border = BorderStroke(1.dp, Color(0x14FFFFFF))
                ) {
                    Text(
                        text = noticeWork.maintenanceNotice,
                        color = Color(0xFFD8CFC1),
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onDismissMaintenance,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = Color(0xFF17110A)
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Entendido", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun DetailChip(text: String) {
    val colors = LocalNebulaColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, colors.line)
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun LibraryActionButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, if (active) colors.gold else colors.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (active) colors.gold.copy(alpha = 0.14f) else Color.Transparent,
            contentColor = if (active) colors.gold2 else colors.text
        ),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Text(label, fontSize = 11.sp, maxLines = 1)
    }
}
