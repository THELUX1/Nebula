package com.nebula.reader.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.google.firebase.auth.FirebaseUser
import com.nebula.reader.data.CommentItem
import com.nebula.reader.data.CommentThread
import com.nebula.reader.data.UserProfile
import com.nebula.reader.ui.theme.LocalNebulaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatCommentDate(millis: Long): String {
    if (millis <= 0L) return "Ahora"
    val fmt = SimpleDateFormat("dd MMM HH:mm", Locale("es", "AR"))
    return fmt.format(Date(millis))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommentsSection(
    threads: List<CommentThread>,
    isLoading: Boolean,
    currentUser: FirebaseUser?,
    publicProfile: UserProfile?,
    activeFrame: String,
    placeholder: String,
    onOpenLogin: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onPublish: (text: String, replyToId: String?, replyToName: String?) -> Unit,
    onToggleLike: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    var draft by remember { mutableStateOf("") }
    var replyToId by remember { mutableStateOf<String?>(null) }
    var replyToName by remember { mutableStateOf<String?>(null) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var composerFocused by remember { mutableStateOf(false) }
    val composerBringIntoView = remember { BringIntoViewRequester() }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)

    LaunchedEffect(composerFocused, imeBottom, replyToId) {
        if ((composerFocused && imeBottom > 0) || replyToId != null) {
            delay(140L)
            composerBringIntoView.bringIntoView()
        }
    }

    val totalCount = threads.sumOf { 1 + it.replies.size }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LA CONVERSACIÓN CONTINÚA",
                    color = colors.gold2,
                    fontSize = 9.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Comentarios",
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp
                )
                Text(
                    text = "Comparte tus opiniones y lee lo que piensa la comunidad.",
                    color = colors.muted,
                    fontSize = 12.sp
                )
            }
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = colors.surface2,
                border = BorderStroke(1.dp, colors.line)
            ) {
                Text(
                    text = if (isLoading) "✧ Cargando" else "✧ $totalCount ${if (totalCount == 1) "comentario" else "comentarios"}",
                    color = colors.gold2,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        if (currentUser != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(composerBringIntoView)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        FramedAvatar(
                            avatarId = publicProfile?.avatarId ?: "avatar_01",
                            activeFrame = activeFrame,
                            size = 42.dp,
                            fallbackLabel = publicProfile?.username ?: "L"
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            if (replyToName != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Respondiendo a @$replyToName",
                                        color = colors.gold2,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    TextButton(onClick = {
                                        replyToId = null
                                        replyToName = null
                                    }) {
                                        Text("Cancelar", fontSize = 11.sp, color = colors.muted)
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { if (it.length <= 1000) draft = it },
                                placeholder = {
                                    Text(
                                        text = if (replyToName != null) "Escribe tu respuesta..." else placeholder,
                                        color = colors.muted,
                                        fontSize = 12.sp
                                    )
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.gold,
                                    unfocusedBorderColor = colors.line,
                                    focusedTextColor = colors.text,
                                    unfocusedTextColor = colors.text,
                                    focusedContainerColor = colors.bg,
                                    unfocusedContainerColor = colors.bg
                                ),
                                minLines = 2,
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { composerFocused = it.isFocused }
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${draft.length}/1000 caracteres",
                                    color = colors.muted,
                                    fontSize = 10.sp
                                )
                                Button(
                                    onClick = {
                                        val clean = draft.trim()
                                        if (clean.isNotEmpty()) {
                                            onPublish(clean, replyToId, replyToName)
                                            draft = ""
                                            replyToId = null
                                            replyToName = null
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.gold,
                                        contentColor = Color(0xFF17110A)
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Publicar ↗", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.gold.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenLogin)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Para participar en la conversación, inicia sesión →",
                    color = colors.gold2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        when {
            isLoading -> {
                Text(
                    text = "Cargando conversación…",
                    color = colors.muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
            threads.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Todavía no hay comentarios. ¡Puedes iniciar la conversación!",
                        color = colors.muted,
                        fontSize = 12.sp
                    )
                }
            }
            else -> {
                threads.forEach { thread ->
                    CommentCard(
                        item = thread.root,
                        isReply = false,
                        currentUid = currentUser?.uid,
                        onOpenProfile = onOpenProfile,
                        onLike = { onToggleLike(thread.root.id) },
                        onReply = {
                            replyToId = thread.root.id
                            replyToName = thread.root.username
                        },
                        onDelete = { pendingDeleteId = thread.root.id }
                    )
                    if (thread.replies.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .padding(start = 28.dp, top = 4.dp)
                                .border(0.dp, Color.Transparent)
                        ) {
                            thread.replies.forEach { reply ->
                                CommentCard(
                                    item = reply,
                                    isReply = true,
                                    currentUid = currentUser?.uid,
                                    onOpenProfile = onOpenProfile,
                                    onLike = { onToggleLike(reply.id) },
                                    onReply = {
                                        replyToId = reply.id
                                        replyToName = reply.username
                                    },
                                    onDelete = { pendingDeleteId = reply.id }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingDeleteId != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            containerColor = colors.surface,
            title = { Text("¿Eliminar tu comentario?", color = colors.text) },
            text = { Text("Esta acción no se puede deshacer.", color = colors.muted) },
            confirmButton = {
                TextButton(onClick = {
                    val id = pendingDeleteId!!
                    pendingDeleteId = null
                    onDelete(id)
                }) {
                    Text("Eliminar", color = colors.red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text("Cancelar", color = colors.muted)
                }
            }
        )
    }
}

@Composable
private fun CommentCard(
    item: CommentItem,
    isReply: Boolean,
    currentUid: String?,
    onOpenProfile: (String) -> Unit,
    onLike: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val hasFrameAccent = item.activeFrame.isNotBlank() && item.activeFrame != "default"
    val bubbleBorder = if (hasFrameAccent) frameAccentColor(item.activeFrame).copy(alpha = 0.55f) else colors.line

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { onOpenProfile(item.uid) }
        ) {
            FramedAvatar(
                avatarId = item.avatarId,
                activeFrame = item.activeFrame,
                size = if (isReply) 34.dp else 40.dp,
                fallbackLabel = item.username
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = item.username,
                    color = colors.text,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                Text(
                    text = formatCommentDate(item.createdAtMillis),
                    color = colors.muted,
                    fontSize = 10.sp
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isReply) colors.surface else colors.surface2,
            border = BorderStroke(1.dp, bubbleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = item.text,
                color = colors.text,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(12.dp)
            )
        }

        Row(
            modifier = Modifier.padding(top = 4.dp, start = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "${if (item.likedByMe) "♥" else "♡"} ${item.likeCount}",
                color = if (item.likedByMe) colors.gold2 else colors.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onLike)
            )
            Text(
                text = "Responder",
                color = colors.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onReply)
            )
            if (currentUid == item.uid) {
                Text(
                    text = "Eliminar",
                    color = colors.red.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onDelete)
                )
            }
        }
    }
}
