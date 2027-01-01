package com.tgai.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgai.app.data.ChatKind
import com.tgai.app.data.LocalLang
import com.tgai.app.data.t
import com.tgai.app.data.tr
import com.tgai.app.telegram.AuthState
import com.tgai.app.telegram.ChatInfo
import com.tgai.app.telegram.TelegramEngine
import com.tgai.app.ui.theme.LocalGlassColors
import kotlinx.coroutines.launch

enum class PickerMode { PRIVATE, GROUP, STUDY }

private fun pickerTitleKey(mode: PickerMode): String = when (mode) {
    PickerMode.PRIVATE -> "picker_title_private"
    PickerMode.GROUP -> "picker_title_group"
    PickerMode.STUDY -> "picker_title_study"
}

@Composable
private fun kindLabel(kind: ChatKind): String = when (kind) {
    ChatKind.PRIVATE -> t("picker_private_tag")
    ChatKind.GROUP, ChatKind.SUPERGROUP -> t("picker_group_tag")
    ChatKind.CHANNEL -> "channel"
    ChatKind.UNKNOWN -> "chat"
}

@Composable
fun ChatPickerDialog(
    mode: PickerMode,
    vm: AppViewModel,
    onDismiss: () -> Unit,
) {
    val c = LocalGlassColors.current
    val auth by TelegramEngine.auth.collectAsState()
    val ready = auth is AuthState.Ready
    var chats by remember { mutableStateOf<List<ChatInfo>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lang = LocalLang.current
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f)) }

    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        chats = null
        loadError = null
        val res = runCatching { TelegramEngine.loadChatList(120) }
        res.onSuccess { chats = it }
        res.onFailure { loadError = it.message ?: tr(lang, "picker_error"); chats = emptyList() }
    }

    fun isSelected(info: ChatInfo): Boolean {
        val bot = vm.bot
        return when (mode) {
            PickerMode.PRIVATE -> bot.privateChats.any { it.id == info.id }
            PickerMode.GROUP -> bot.groups.any { it.id == info.id }
            PickerMode.STUDY -> bot.studyChats.any { it.id == info.id }
        }
    }

    fun addSelected(info: ChatInfo): Boolean {
        val bot = vm.bot
        when (mode) {
            PickerMode.PRIVATE -> {
                if (bot.privateChats.any { it.id == info.id }) return false
                vm.updateBot(bot.copy(privateChats = bot.privateChats + info.toRef()))
            }
            PickerMode.GROUP -> {
                if (bot.groups.any { it.id == info.id }) return false
                vm.updateBot(bot.copy(groups = bot.groups + info.toRef()))
            }
            PickerMode.STUDY -> {
                if (bot.studyChats.any { it.id == info.id }) return false
                vm.updateBot(bot.copy(studyChats = bot.studyChats + info.toRef()))
            }
        }
        return true
    }

    fun toggle(info: ChatInfo) {
        if (isSelected(info)) {
            val bot = vm.bot
            when (mode) {
                PickerMode.PRIVATE -> vm.updateBot(bot.copy(privateChats = bot.privateChats.filterNot { it.id == info.id }))
                PickerMode.GROUP -> vm.updateBot(bot.copy(groups = bot.groups.filterNot { it.id == info.id }))
                PickerMode.STUDY -> vm.updateBot(bot.copy(studyChats = bot.studyChats.filterNot { it.id == info.id }))
            }
        } else {
            addSelected(info)
        }
        message = null
    }

    fun matchesMode(info: ChatInfo): Boolean = when (mode) {
        PickerMode.PRIVATE -> info.kind == ChatKind.PRIVATE && !info.isBot
        PickerMode.GROUP -> info.kind.isGroup
        PickerMode.STUDY -> info.kind == ChatKind.PRIVATE || info.kind.isGroup
    }

    fun submitUsername() {
        val raw = username.trim()
        if (raw.isEmpty() || adding) return
        adding = true
        message = null
        scope.launch {
            val info = vm.resolveUsername(raw)
            if (info == null) {
                message = tr(lang, "picker_username_not_found")
            } else if (!matchesMode(info)) {
                message = tr(lang, "picker_username_not_found")
            } else {
                val added = addSelected(info)
                message = tr(lang, "picker_username_added", info.title)
                if (added) username = ""
            }
            adding = false
        }
    }

    val selectedCount = when (mode) {
        PickerMode.PRIVATE -> vm.bot.privateChats.size
        PickerMode.GROUP -> vm.bot.groups.size
        PickerMode.STUDY -> vm.bot.studyChats.size
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        GlassBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .graphicsLayer {
                        alpha = enter.value
                        scaleX = 0.94f + 0.06f * enter.value
                        scaleY = 0.94f + 0.06f * enter.value
                    }
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = t(pickerTitleKey(mode)),
                            style = MaterialTheme.typography.titleLarge,
                            color = c.textPrimary,
                        )
                        Text(
                            text = t("picker_selected", selectedCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = t("close"),
                        onClick = onDismiss,
                    )
                }
                Spacer(Modifier.height(10.dp))

                if (!ready) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Close,
                        title = t("bot_not_logged_title"),
                        description = t("picker_need_login"),
                        modifier = Modifier.padding(top = 20.dp),
                    )
                    return@Column
                }

                GlassTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = t("picker_search"),
                )
                Spacer(Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassTextField(
                        value = username,
                        onValueChange = { username = it; message = null },
                        modifier = Modifier.weight(1f),
                        placeholder = t("picker_by_username"),
                    )
                    Spacer(Modifier.width(8.dp))
                    SecondaryButton(
                        text = if (adding) "…" else t("picker_add_username"),
                        onClick = { submitUsername() },
                        enabled = !adding && username.isNotBlank(),
                        compact = true,
                    )
                }
                val msg = message
                if (!msg.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    InfoNote(text = msg, tint = c.accentSecondary)
                }
                Spacer(Modifier.height(8.dp))

                val list = chats
                when {
                    list == null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(color = c.accent)
                            Spacer(Modifier.height(12.dp))
                            Text(t("picker_loading"), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        }
                    }
                    else -> {
                        val filtered = list
                            .filter { matchesMode(it) }
                            .filter {
                                query.isBlank() ||
                                    it.title.contains(query, ignoreCase = true) ||
                                    it.username.orEmpty().contains(query.removePrefix("@"), ignoreCase = true)
                            }
                            .sortedWith(compareByDescending<ChatInfo> { isSelected(it) }.thenBy { it.title.lowercase() })
                        if (!loadError.isNullOrBlank()) {
                            InfoNote(text = loadError ?: "", tint = c.danger)
                        }
                        if (filtered.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Close,
                                title = t("picker_empty"),
                                description = t("picker_by_username"),
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp),
                            ) {
                                items(filtered, key = { it.id }) { info ->
                                    PickerChatRow(
                                        info = info,
                                        selected = isSelected(info),
                                        modifier = Modifier.animateItem(),
                                        onClick = { toggle(info) },
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                PrimaryButton(
                    text = t("picker_done"),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun PickerChatRow(
    info: ChatInfo,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalGlassColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) c.accent.copy(alpha = 0.12f) else c.surface)
            .border(if (selected) 1.dp else 0.7.dp, if (selected) c.accent.copy(alpha = 0.7f) else c.cardBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(c.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = info.title.take(1).uppercase(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = c.accent,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = info.title,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = kindLabel(info.kind) + (if (!info.username.isNullOrBlank()) " · @${info.username}" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) c.accent else c.surface)
                .border(1.dp, if (selected) c.accent else c.cardBorderStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = c.onAccent,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}
