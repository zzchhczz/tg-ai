package com.tgai.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.tgai.app.data.PersonalRule
import com.tgai.app.data.t
import com.tgai.app.ui.theme.LocalGlassColors

@Composable
fun PersonalRuleDialog(
    vm: AppViewModel,
    existing: PersonalRule?,
    onDismiss: () -> Unit,
) {
    val c = LocalGlassColors.current
    val contacts = vm.bot.allowedChats
    var mode by remember { mutableStateOf(existing?.mode ?: "chat") }
    var chatId by remember { mutableStateOf(existing?.chatId ?: 0L) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var instruction by remember { mutableStateOf(existing?.instruction ?: "") }
    var scope by remember { mutableStateOf(existing?.scope ?: "all") }
    var enabled by remember { mutableStateOf(existing?.enabled ?: true) }
    var error by remember { mutableStateOf<String?>(null) }
    val missingChat = t("rule_missing_chat")
    val missingName = t("rule_missing_name")
    val missingInstruction = t("rule_missing_instruction")

    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f)) }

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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = t(if (existing == null) "rule_new_title" else "rule_edit_title"),
                        style = MaterialTheme.typography.titleLarge,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = t("close"),
                        onClick = onDismiss,
                    )
                }
                Spacer(Modifier.height(12.dp))

                GlassCard(
                    modifier = Modifier.fillMaxWidth().animateContentSize(),
                    padding = PaddingValues(16.dp),
                    shape = RoundedCornerShape(26.dp),
                ) {
                    Text(t("rule_mode"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(
                        options = listOf(
                            "chat" to t("rule_mode_chat"),
                            "name" to t("rule_mode_name"),
                        ),
                        selected = mode,
                        onSelect = { mode = it; error = null },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    AnimatedContent(
                        targetState = mode,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                        label = "ruleMode",
                    ) { currentMode ->
                        if (currentMode == "chat") {
                            Column {
                                InfoNote(text = t("rule_mode_chat_desc"))
                                Spacer(Modifier.height(6.dp))
                                if (contacts.isEmpty()) {
                                    InfoNote(text = t("my_chats_empty"), tint = c.danger)
                                } else {
                                    contacts.forEach { ref ->
                                        val selected = chatId == ref.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (selected) c.accent.copy(alpha = 0.14f) else c.surface)
                                                .border(
                                                    width = if (selected) 1.dp else 0.7.dp,
                                                    color = if (selected) c.accent else c.cardBorder,
                                                    shape = RoundedCornerShape(14.dp),
                                                )
                                                .clickable {
                                                    chatId = ref.id
                                                    error = null
                                                }
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = ref.title.ifBlank { ref.id.toString() },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = c.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (selected) {
                                                Spacer(Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = c.accent,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Column {
                                InfoNote(text = t("rule_mode_name_desc"))
                                Spacer(Modifier.height(8.dp))
                                GlassTextField(
                                    value = name,
                                    onValueChange = { name = it; error = null },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = t("rule_name"),
                                    placeholder = t("rule_name_placeholder"),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(t("rule_scope"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    SegmentedControl(
                        options = listOf(
                            "all" to t("scope_all"),
                            "private" to t("scope_private"),
                            "group" to t("scope_group"),
                        ),
                        selected = scope,
                        onSelect = { scope = it },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(14.dp))
                    GlassTextField(
                        value = instruction,
                        onValueChange = { instruction = it; error = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = t("rule_instruction"),
                        placeholder = t("rule_instruction_placeholder"),
                        singleLine = false,
                        minLines = 3,
                    )

                    Spacer(Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = t("rule_enabled"),
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )

                    AnimatedVisibility(
                        visible = error != null,
                        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
                    ) {
                        InfoNote(text = error.orEmpty(), tint = c.danger)
                    }
                }
                Spacer(Modifier.height(14.dp))
                PrimaryButton(
                    text = t("rule_save"),
                    onClick = {
                        when {
                            mode == "chat" && chatId == 0L -> error = missingChat
                            mode == "name" && name.trim().isEmpty() -> error = missingName
                            instruction.trim().isEmpty() -> error = missingInstruction
                            else -> {
                                val rule = PersonalRule(
                                    id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                                    mode = mode,
                                    chatId = if (mode == "chat") chatId else 0L,
                                    name = if (mode == "name") name.trim() else "",
                                    instruction = instruction.trim(),
                                    scope = scope,
                                    enabled = enabled,
                                )
                                val current = vm.bot
                                val rules = if (existing == null) {
                                    current.personalRules + rule
                                } else {
                                    current.personalRules.map { if (it.id == existing.id) rule else it }
                                }
                                vm.updateBot(current.copy(personalRules = rules))
                                onDismiss()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Check,
                )
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = t("cancel"),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
