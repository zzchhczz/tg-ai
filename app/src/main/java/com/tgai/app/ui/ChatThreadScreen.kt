package com.tgai.app.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgai.app.data.FeedbackNote
import com.tgai.app.data.LocalLang
import com.tgai.app.data.t
import com.tgai.app.data.tr
import com.tgai.app.telegram.AuthState
import com.tgai.app.telegram.AvatarStore
import com.tgai.app.telegram.FileBitmapStore
import com.tgai.app.telegram.TelegramEngine
import com.tgai.app.ui.theme.LocalGlassColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatThreadScreen(
    vm: AppViewModel,
    chatId: Long,
    chatTitle: String,
    isGroup: Boolean,
    onBack: () -> Unit,
) {
    val c = LocalGlassColors.current
    val context = LocalContext.current
    val auth by TelegramEngine.auth.collectAsState()
    val ready = auth is AuthState.Ready
    var limit by rememberSaveable { mutableIntStateOf(50) }
    var messages by remember { mutableStateOf<List<ThreadMessage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var fixTarget by remember { mutableStateOf<ThreadMessage?>(null) }
    var deleteTarget by remember { mutableStateOf<ThreadMessage?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val deletedToast = t("thread_deleted")
    val editedToast = t("thread_edited")
    val feedbackSavedToast = t("thread_feedback_saved")
    val chatLabel = chatTitle.ifBlank { chatId.toString() }
    val lang = LocalLang.current

    LaunchedEffect(chatId, limit, reloadTick, ready) {
        if (!ready) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        val loaded = runCatching { vm.loadThreadMessages(chatId, limit) }
        loaded.onSuccess { messages = it }
        loaded.onFailure { loadError = it.message }
        loading = false
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            runCatching { listState.scrollToItem(messages.lastIndex) }
        }
    }

    val feedback = vm.bot.feedback.filter { it.chatId == chatId }

    Box(modifier = Modifier.fillMaxSize()) {
        GlassBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = t("back"),
                        onClick = onBack,
                        size = 40.dp,
                        iconSize = 19.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    ChatAvatar(chatId = chatId, fallbackText = chatLabel, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = chatLabel,
                            style = MaterialTheme.typography.titleLarge,
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = t(if (isGroup) "picker_group_tag" else "picker_private_tag") + " · id $chatId",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                            maxLines = 1,
                        )
                    }
                }

                if (!ready) {
                    EmptyStateCard(
                        icon = Icons.Rounded.AutoAwesome,
                        title = t("bot_not_logged_title"),
                        description = t("thread_need_login"),
                        modifier = Modifier.padding(top = 20.dp),
                    )
                    return@Column
                }

                InfoNote(text = t("thread_loaded", messages.size) + " · " + t("thread_actions_hint"))
                if (loadError != null) {
                    InfoNote(text = loadError.orEmpty(), tint = c.danger)
                }

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    when {
                        loading && messages.isEmpty() -> Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(color = c.accent)
                            Spacer(Modifier.height(10.dp))
                            Text(t("thread_loading"), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        }
                        messages.isEmpty() && !loading -> EmptyStateCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = t("thread_empty"),
                            description = t("thread_actions_hint"),
                            modifier = Modifier.padding(top = 16.dp),
                        )
                        else -> LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                        ) {
                            items(messages, key = { it.id }) { message ->
                                ThreadBubble(
                                    message = message,
                                    isGroupChat = isGroup,
                                    modifier = Modifier.animateItem(),
                                    onFix = { fixTarget = message },
                                    onDelete = { deleteTarget = message },
                                )
                            }
                        }
                    }
                    if (loading && messages.isNotEmpty()) {
                        CircularProgressIndicator(
                            color = c.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 6.dp)
                                .size(20.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        
                        .padding(bottom = 8.dp),
                ) {
                    if (feedback.isNotEmpty()) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            padding = PaddingValues(12.dp),
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Text(
                                text = t("thread_feedback_list_title"),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textTertiary,
                            )
                            Spacer(Modifier.height(6.dp))
                            feedback.takeLast(4).forEach { note ->
                                FeedbackRow(note = note, onDelete = { vm.removeFeedback(note.id) })
                            }
                            if (feedback.size > 4) {
                                InfoNote(text = "+${feedback.size - 4}")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (messages.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (limit < 1000) {
                                SecondaryButton(
                                    text = t("thread_load_more", messages.size),
                                    onClick = {
                                        limit = when {
                                            limit < 100 -> 100
                                            limit < 200 -> 200
                                            limit < 500 -> 500
                                            else -> 1000
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    compact = true,
                                )
                            }
                        }
                    }
                }
            }
        }

        fixTarget?.let { target ->
            FixMessageDialog(
                vm = vm,
                chatId = chatId,
                chatTitle = chatLabel,
                message = target,
                onDismiss = { fixTarget = null },
                onEdited = {
                    Toast.makeText(context, editedToast, Toast.LENGTH_SHORT).show()
                    fixTarget = null
                    reloadTick++
                },
                onFeedbackSaved = {
                    Toast.makeText(context, feedbackSavedToast, Toast.LENGTH_SHORT).show()
                    fixTarget = null
                },
            )
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = c.dialog,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text(t("thread_delete_title"), fontWeight = FontWeight.SemiBold) },
            text = { Text(t("thread_delete_desc")) },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    deleteTarget = null
                    vm.deleteAiMessage(chatId, chatLabel, id) { ok, err ->
                        if (ok) {
                            messages = messages.filterNot { it.id == id }
                            Toast.makeText(context, deletedToast, Toast.LENGTH_SHORT).show()
                        } else if (err != null) {
                            Toast.makeText(context, tr(lang, "thread_error", err), Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text(t("thread_delete"), color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(t("cancel"), color = c.textSecondary) }
            },
        )
    }
}

@Composable
private fun ThreadBubble(
    message: ThreadMessage,
    isGroupChat: Boolean,
    modifier: Modifier = Modifier,
    onFix: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalGlassColors.current
    val timeText = remember(message.date) {
        runCatching {
            SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(message.date * 1000L))
        }.getOrDefault("")
    }
    // Dominant avatar colour of the participant for group messages.
    val senderColor by produceState<Color?>(null, Triple(message.senderId, isGroupChat, message.isOutgoing)) {
        if (isGroupChat && !message.isOutgoing && message.senderId != 0L) {
            val argb = runCatching { AvatarStore.dominantColorForUser(message.senderId) }.getOrNull()
            if (argb != null) value = Color(argb)
        }
    }
    // Message photo decoded lazily from its TDLib file (only for visible list items).
    val photo by produceState<Bitmap?>(FileBitmapStore.cached(message.imageFileId), message.imageFileId) {
        val fileId = message.imageFileId
        if (fileId != null && value == null) {
            value = runCatching { FileBitmapStore.load(fileId) }.getOrNull()
        }
    }
    val bubbleShape = RoundedCornerShape(
        topStart = if (message.isOutgoing) 18.dp else 6.dp,
        topEnd = if (message.isOutgoing) 6.dp else 18.dp,
        bottomStart = 18.dp,
        bottomEnd = 18.dp,
    )
    val tint = if (isGroupChat && !message.isOutgoing) senderColor else null
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isOutgoing) Alignment.End else Alignment.Start,
    ) {
        if (!message.isOutgoing && message.sender.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
            ) {
                if (isGroupChat && message.senderId != 0L) {
                    ChatAvatar(
                        userId = message.senderId,
                        fallbackText = message.sender,
                        size = 22.dp,
                        borderColor = tint?.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = message.sender,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (tint != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = tint ?: c.accentSecondary,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clip(bubbleShape)
                .then(
                    when {
                        message.isOutgoing -> Modifier.background(
                            Brush.linearGradient(listOf(c.accent, c.accentSecondary)),
                        )
                        tint != null -> Modifier
                            .background(
                                Brush.linearGradient(
                                    listOf(tint.copy(alpha = 0.46f), tint.copy(alpha = 0.16f)),
                                ),
                            )
                            .border(1.dp, tint.copy(alpha = 0.65f), bubbleShape)
                        else -> Modifier
                            .background(c.surfaceHigh)
                            .border(0.8.dp, c.cardBorder, bubbleShape)
                    },
                )
                .then(
                    if (message.isAi) {
                        Modifier.border(1.4.dp, c.specular.copy(alpha = 0.75f), bubbleShape)
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (message.isAi) Modifier.clickable(onClick = onFix) else Modifier,
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (message.isAi) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (message.isOutgoing) c.onAccent else c.accentSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = t("thread_ai_badge"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (message.isOutgoing) c.onAccent else c.accentSecondary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (message.isOutgoing) c.onAccent.copy(alpha = 0.75f) else c.textTertiary,
                    )
                }
                Spacer(Modifier.height(3.dp))
            }
            val bitmap = photo
            val showText = message.text.isNotBlank() &&
                !(bitmap != null && isImagePlaceholder(message.text))
            if (bitmap != null) {
                val ratio = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1))
                    .coerceIn(0.72f, 1.9f)
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(12.dp)),
                )
                if (showText) Spacer(Modifier.height(6.dp))
            }
            if (showText) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.isOutgoing) c.onAccent else c.textPrimary,
                )
            }
            if (!message.isAi) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.isOutgoing) c.onAccent.copy(alpha = 0.75f) else c.textTertiary,
                )
            }
        }
        if (message.isAi) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(top = 1.dp),
            ) {
                TextButton(onClick = onFix, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text(t("thread_fix"), style = MaterialTheme.typography.labelSmall, color = c.accent)
                }
                TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text(t("thread_delete"), style = MaterialTheme.typography.labelSmall, color = c.danger)
                }
            }
        } else {
            Spacer(Modifier.height(2.dp))
        }
    }
}

private fun isImagePlaceholder(text: String): Boolean {
    val t = text.trim().lowercase()
    return t == "[фото]" || t == "[photo]" || t.startsWith("[файл") || t.startsWith("[file")
}

@Composable
private fun FeedbackRow(note: FeedbackNote, onDelete: () -> Unit) {
    val c = LocalGlassColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = note.text,
            style = MaterialTheme.typography.bodySmall,
            color = c.textPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        GlassIconButton(
            icon = Icons.Rounded.DeleteOutline,
            contentDescription = t("thread_feedback_delete"),
            onClick = onDelete,
            size = 30.dp,
            iconSize = 15.dp,
            tint = c.danger,
        )
    }
}

@Composable
private fun FixMessageDialog(
    vm: AppViewModel,
    chatId: Long,
    chatTitle: String,
    message: ThreadMessage,
    onDismiss: () -> Unit,
    onEdited: () -> Unit,
    onFeedbackSaved: () -> Unit,
) {
    val c = LocalGlassColors.current
    val defaultFeedback = t("thread_ai_feedback_default", message.text.take(80))
    var newText by remember { mutableStateOf(message.text) }
    var feedbackText by remember { mutableStateOf(defaultFeedback) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 16.dp)
                .padding(top = 60.dp, bottom = 30.dp),
            contentAlignment = Alignment.Center,
        ) {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = enter.value
                        scaleX = 0.92f + 0.08f * enter.value
                        scaleY = 0.92f + 0.08f * enter.value
                    },
                padding = PaddingValues(0.dp),
                shape = RoundedCornerShape(28.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = t("thread_edit_title"),
                            style = MaterialTheme.typography.titleLarge,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = t("close"),
                            onClick = onDismiss,
                            size = 34.dp,
                            iconSize = 16.dp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = t("thread_ai_original"),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    GlassTextField(
                        value = newText,
                        onValueChange = { newText = it; error = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = t("thread_edit_new_text"),
                        singleLine = false,
                        minLines = 2,
                    )
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(
                        text = t("thread_edit_apply"),
                        onClick = {
                            if (newText.isBlank() || busy) return@PrimaryButton
                            busy = true
                            error = null
                            vm.editAiMessage(chatId, chatTitle, message.id, newText.trim()) { ok, err ->
                                busy = false
                                if (ok) onEdited() else error = err
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && newText.isNotBlank() && newText.trim() != message.text.trim(),
                        compact = true,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = t("thread_feedback_title"),
                        style = MaterialTheme.typography.titleSmall,
                        color = c.textPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    GlassTextField(
                        value = feedbackText,
                        onValueChange = { feedbackText = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = t("thread_feedback_placeholder"),
                        singleLine = false,
                        minLines = 2,
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        text = t("thread_feedback_save"),
                        onClick = {
                            if (feedbackText.isBlank()) return@SecondaryButton
                            vm.saveFeedback(chatId, chatTitle, feedbackText)
                            onFeedbackSaved()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        compact = true,
                    )
                    AnimatedVisibility(
                        visible = error != null,
                        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
                    ) {
                        InfoNote(text = t("thread_error", error.orEmpty()), tint = c.danger)
                    }
                }
            }
        }
    }
}
