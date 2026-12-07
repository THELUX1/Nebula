package com.nebula.reader.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.Chapter
import com.nebula.reader.data.Work
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.components.CommentsSection
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun ReaderScreen(
    work: Work,
    chapter: Chapter,
    state: NebulaUiState,
    onBack: () -> Unit,
    onOpenChapter: (Work, Chapter) -> Unit,
    onPageChanged: (Int) -> Unit,
    onReachedLastPage: () -> Unit,
    onToggleReaderTheme: () -> Unit,
    onOpenReport: () -> Unit,
    onCloseReport: () -> Unit,
    onSendReport: (String) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onPublishComment: (String, String?, String?) -> Unit,
    onToggleCommentLike: (String) -> Unit,
    onDeleteComment: (String) -> Unit
) {
    val colors = LocalNebulaColors.current
    val isLight = state.isReaderLight
    val readerBg = if (isLight) Color(0xFFEEE9DF) else Color(0xFF0E0D0C)
    val barBg = if (isLight) Color(0xEEE8E1D5) else Color(0xEE171614)
    val barText = if (isLight) Color(0xFF211D18) else Color(0xFFEEEEEE)
    val btnBg = if (isLight) Color(0xFFD8D0C3) else Color(0xFF211F1D)
    val btnBorder = if (isLight) Color(0xFFC8BEAF) else Color(0xFF3A3631)

    var uiVisible by remember { mutableStateOf(true) }
    var lastObservedIndex by remember(chapter.id) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(listState, chapter.id) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { idx ->
                if (idx > lastObservedIndex) uiVisible = false
                else if (idx < lastObservedIndex) uiVisible = true
                lastObservedIndex = idx

                if (idx in chapter.pages.indices) {
                    onPageChanged(idx)
                }
                if (chapter.pages.isNotEmpty() && idx >= chapter.pages.lastIndex) {
                    onReachedLastPage()
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBg)
            .pointerInput(chapter.id) {
                detectTapGestures(onTap = { uiVisible = !uiVisible })
            }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp)
        ) {
            itemsIndexed(
                items = chapter.pages,
                key = { i, fileId -> "${chapter.id}_${i}_$fileId" }
            ) { index, fileId ->
                val url = NebulaConfig.workerImageUrl(fileId)
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(url)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Página ${index + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth(),
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .background(if (isLight) Color(0xFFE3DACB) else Color(0xFF1D1A17)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = colors.gold, strokeWidth = 2.dp)
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .background(if (isLight) Color(0xFFE3DACB) else Color(0xFF1D1A17)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Error cargando página ${index + 1}",
                                color = colors.muted,
                                fontSize = 12.sp
                            )
                        }
                    }
                )
            }

            // End of chapter card
            item {
                val cardBg = if (isLight) Color(0xFFE7DFD2) else Color(0xFF171512)
                val titleColor = if (isLight) Color(0xFF33291D) else Color(0xFFEEE4D4)
                val subColor = if (isLight) Color(0xFF776C5E) else Color(0xFFA9A096)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(colors.gold.copy(alpha = 0.14f), cardBg)
                            )
                        )
                        .padding(horizontal = 22.dp, vertical = 42.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .border(1.dp, colors.gold.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✦", color = colors.gold2, fontSize = 20.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "FIN DEL CAPÍTULO",
                        color = colors.gold,
                        fontSize = 9.sp,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "¿Qué te pareció?",
                        color = titleColor,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 28.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Has llegado al final del capítulo ${chapter.number} de ${work.title}.",
                        color = subColor,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val prev = state.readerPrevChapter
                        val next = state.readerNextChapter
                        if (prev != null) {
                            OutlinedButton(
                                onClick = { onOpenChapter(work, prev) },
                                border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("← Cap. ${prev.number}", color = colors.gold2, fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = onBack,
                            border = BorderStroke(1.dp, subColor.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Volver a la obra", color = subColor, fontSize = 12.sp)
                        }
                        if (next != null) {
                            Button(
                                onClick = { onOpenChapter(work, next) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.gold,
                                    contentColor = Color(0xFF17110A)
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Cap. ${next.number} →", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    if (state.readerNextChapter == null) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Has completado el último capítulo disponible.",
                            color = colors.gold2,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Chapter Comments
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isLight) Color(0xFFF1EADF) else Color(0xFF11100F))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 28.dp)
                ) {
                    CommentsSection(
                        threads = state.readerComments,
                        isLoading = state.readerCommentsLoading,
                        currentUser = state.currentUser,
                        publicProfile = state.publicProfile,
                        activeFrame = state.userActiveFrame,
                        placeholder = "¿Qué opinas de este capítulo?",
                        onOpenLogin = onOpenLogin,
                        onOpenProfile = onOpenProfile,
                        onPublish = onPublishComment,
                        onToggleLike = onToggleCommentLike,
                        onDelete = onDeleteComment
                    )
                }
            }
        }

        // Floating auto-hiding top bar
        AnimatedVisibility(
            visible = uiVisible,
            enter = slideInVertically(initialOffsetY = { -it }),
            exit = slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = barBg,
                border = BorderStroke(1.dp, Color(0x14FFFFFF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReaderBarButton("←", btnBg, btnBorder, barText, onClick = onBack)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = work.title,
                            color = barText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Capítulo ${chapter.number}",
                            color = colors.muted,
                            fontSize = 10.sp
                        )
                    }
                    ReaderBarButton("⚠️", btnBg, btnBorder, colors.gold, onClick = onOpenReport)
                    Spacer(Modifier.width(6.dp))
                    ReaderBarButton(
                        text = if (isLight) "☾" else "☼",
                        bg = btnBg,
                        border = colors.gold.copy(alpha = 0.45f),
                        textColor = colors.gold2,
                        onClick = onToggleReaderTheme
                    )
                }
            }
        }
    }

    if (state.reportModalOpen) {
        var reportText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onCloseReport,
            containerColor = colors.surface,
            title = {
                Text(
                    text = "⚠️ Reportar un error",
                    color = colors.gold2,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "¿Falta una página? ¿No carga una imagen? Cuéntanos qué pasa para que lo solucionemos.",
                        color = colors.muted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = reportText,
                        onValueChange = { if (it.length <= 300) reportText = it },
                        placeholder = { Text("Ej: Falta la página 5...", color = colors.muted) },
                        minLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.gold,
                            unfocusedBorderColor = colors.line,
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSendReport(reportText) },
                    enabled = !state.reportSending,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = Color(0xFF17110A)
                    )
                ) {
                    Text(if (state.reportSending) "Enviando..." else "Enviar Reporte", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onCloseReport) {
                    Text("Cancelar", color = colors.muted)
                }
            }
        )
    }
}

@Composable
private fun ReaderBarButton(
    text: String,
    bg: Color,
    border: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        onClick = onClick
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
