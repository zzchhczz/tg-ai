package com.tgai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgai.app.data.AppPrefs
import com.tgai.app.data.ChatRef
import com.tgai.app.data.PersonalRule
import com.tgai.app.data.t
import com.tgai.app.telegram.BotRuntime
import com.tgai.app.ui.theme.LocalGlassColors
import kotlin.math.roundToInt

@Composable
fun ChatsScreen(
    vm: AppViewModel,
    onOpenThread: (ChatRef) -> Unit,
    onOpenAgent: () -> Unit,
) {
    val c = LocalGlassColors.current
    val context = LocalContext.current
    val bot = vm.bot
    val stats by BotRuntime.stats.collectAsState()
    var picker by remember { mutableStateOf<PickerMode?>(null) }
    var showRuleDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<PersonalRule?>(null) }
    var deletingRule by remember { mutableStateOf<PersonalRule?>(null) }
    val allowed = bot.allowedChats
    val aiCounts = remember(bot, stats.repliesTotal, stats.lastReplyAt) {
        AppPrefs.get(context).loadAiReplies().mapValues { it.value.size }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        MainHeader(title = t("nav_chats"), subtitle = t("chats_header_sub"))
        Spacer(Modifier.height(10.dp))

        // ---------------------------------------------------------- my chats
        Reveal(index = 0) {
            SectionLabel(text = t("my_chats_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(12.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                Text(t("my_chats_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                if (allowed.isEmpty()) {
                    InfoNote(text = t("my_chats_empty"))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        allowed.forEach { ref ->
                            val count = aiCounts[ref.id] ?: 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(c.surface)
                                    .border(0.7.dp, c.cardBorder, RoundedCornerShape(16.dp))
                                    .clickable { onOpenThread(ref) }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ChatAvatar(
                                    chatId = ref.id,
                                    fallbackText = ref.title,
                                    size = 34.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ref.title.ifBlank { ref.id.toString() },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = t(if (ref.isGroup) "picker_group_tag" else "picker_private_tag") +
                                            if (count > 0) " · " + t("my_chats_ai_count", count) else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (count > 0) c.success else c.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = t("my_chats_open"),
                                    tint = c.textTertiary,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Reveal(index = 1) {
            ActionRow(
                icon = Icons.Rounded.AutoAwesome,
                title = t("agent_open_title"),
                desc = t("agent_open_desc"),
                onClick = onOpenAgent,
            )
        }
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------ private chats
        Reveal(index = 2) {
            SectionLabel(text = t("chats_private_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(14.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                SettingSwitchRow(
                    title = t("chats_private_all"),
                    desc = t("chats_private_all_desc"),
                    checked = bot.privateAll,
                    onCheckedChange = { vm.updateBot(bot.copy(privateAll = it)) },
                )
                Spacer(Modifier.height(4.dp))
                if (bot.privateChats.isEmpty()) {
                    InfoNote(text = t("chats_private_empty"))
                } else {
                    ChatRefsCardList(
                        refs = bot.privateChats,
                        kindLabel = { t("picker_private_tag") },
                        onRemove = { ref ->
                            vm.updateBot(bot.copy(privateChats = bot.privateChats.filterNot { it.id == ref.id }))
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = t("chats_add_private"),
                    onClick = { picker = PickerMode.PRIVATE },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------ groups
        Reveal(index = 3) {
            SectionLabel(text = t("chats_groups_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(14.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                SettingSwitchRow(
                    title = t("chats_groups_all"),
                    desc = t("chats_groups_all_desc"),
                    checked = bot.groupsAll,
                    onCheckedChange = { vm.updateBot(bot.copy(groupsAll = it)) },
                )
                SettingIntSlider(
                    title = t("chats_groups_chance"),
                    desc = t("chats_groups_chance_desc"),
                    value = (bot.groupReplyChance * 100).roundToInt(),
                    range = 0..100,
                    step = 5,
                    suffix = "%",
                    onChange = { vm.updateBot(bot.copy(groupReplyChance = it / 100f)) },
                )
                SettingIntSlider(
                    title = t("chats_groups_cooldown"),
                    desc = t("chats_groups_cooldown_desc"),
                    value = bot.groupCooldownSec,
                    range = 0..3600,
                    step = 30,
                    suffix = " " + t("unit_sec"),
                    onChange = { vm.updateBot(bot.copy(groupCooldownSec = it)) },
                )
                SettingSwitchRow(
                    title = t("chats_groups_ping"),
                    desc = t("chats_groups_ping_desc"),
                    checked = bot.groupPingAlways,
                    onCheckedChange = { vm.updateBot(bot.copy(groupPingAlways = it)) },
                )
                if (bot.groups.isEmpty()) {
                    InfoNote(text = t("chats_groups_empty"))
                } else {
                    Spacer(Modifier.height(4.dp))
                    ChatRefsCardList(
                        refs = bot.groups,
                        kindLabel = { t("picker_group_tag") },
                        onRemove = { ref ->
                            vm.updateBot(bot.copy(groups = bot.groups.filterNot { it.id == ref.id }))
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = t("chats_add_group"),
                    onClick = { picker = PickerMode.GROUP },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------- study style
        Reveal(index = 4) {
            SectionLabel(text = t("chats_study_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(14.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                Text(t("chats_study_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Spacer(Modifier.height(10.dp))
                if (bot.studyChats.isEmpty()) {
                    InfoNote(text = t("chats_study_empty"))
                } else {
                    ChatRefsCardList(
                        refs = bot.studyChats,
                        kindLabel = { ref -> t(if (ref.isGroup) "picker_group_tag" else "picker_private_tag") },
                        onRemove = { ref ->
                            vm.updateBot(bot.copy(studyChats = bot.studyChats.filterNot { it.id == ref.id }))
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = t("chats_add_study"),
                    onClick = { picker = PickerMode.STUDY },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
                Spacer(Modifier.height(6.dp))
                SettingIntSlider(
                    title = t("chats_study_last"),
                    desc = t("chats_study_last_desc"),
                    value = bot.studyLast,
                    range = 5..1000,
                    step = 5,
                    onChange = { vm.updateBot(bot.copy(studyLast = it)) },
                )
                SettingSwitchRow(
                    title = t("chats_learn_people"),
                    desc = t("chats_learn_people_desc"),
                    checked = bot.learnPeople,
                    onCheckedChange = { vm.updateBot(bot.copy(learnPeople = it)) },
                )
                SettingIntSlider(
                    title = t("chats_style_samples"),
                    value = bot.styleSamples,
                    range = 0..1000,
                    step = 10,
                    onChange = { vm.updateBot(bot.copy(styleSamples = it)) },
                )
                SettingIntSlider(
                    title = t("chats_others_samples"),
                    value = bot.othersSamples,
                    range = 0..1000,
                    step = 10,
                    onChange = { vm.updateBot(bot.copy(othersSamples = it)) },
                )
                SettingIntSlider(
                    title = t("chats_max_people"),
                    value = bot.maxPeople,
                    range = 0..1000,
                    step = 5,
                    onChange = { vm.updateBot(bot.copy(maxPeople = it)) },
                )
                Spacer(Modifier.height(4.dp))
                SecondaryButton(
                    text = t("chats_restudy"),
                    onClick = { vm.restudy() },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------- personal instructions
        Reveal(index = 5) {
            SectionLabel(text = t("rules_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(14.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                Text(t("rules_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                if (bot.personalRules.isEmpty()) {
                    InfoNote(text = t("rules_empty"))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        bot.personalRules.forEach { rule ->
                            val target = if (rule.isNameMode) {
                                rule.name.ifBlank { "?" }
                            } else {
                                allowed.firstOrNull { it.id == rule.chatId }?.title?.ifBlank { null } ?: "id ${rule.chatId}"
                            }
                            val scopeLabel = t("scope_${rule.scope}")
                            val modeLabel = t(if (rule.isNameMode) "rule_mode_name" else "rule_mode_chat")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(c.surface)
                                    .border(
                                        0.7.dp,
                                        if (rule.enabled) c.cardBorder else c.danger.copy(alpha = 0.35f),
                                        RoundedCornerShape(16.dp),
                                    )
                                    .clickable {
                                        editingRule = rule
                                        showRuleDialog = true
                                    }
                                    .padding(start = 11.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!rule.isNameMode) {
                                    ChatAvatar(
                                        chatId = rule.chatId,
                                        fallbackText = target,
                                        size = 34.dp,
                                    )
                                    Spacer(Modifier.width(9.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = target,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "$modeLabel · $scopeLabel" + if (!rule.enabled) " · off" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.accentSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val rulePreview = rule.instruction.ifBlank {
                                        rule.systemPrompt.ifBlank { rule.extraPrompt }
                                    }
                                    if (rulePreview.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = rulePreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    val badges = buildList {
                                        if (rule.systemPrompt.isNotBlank()) add(t("rule_badge_system"))
                                        if (rule.extraPrompt.isNotBlank()) add(t("rule_badge_extra"))
                                    }
                                    if (badges.isNotEmpty()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = badges.joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.success,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                GlassIconButton(
                                    icon = Icons.Rounded.Edit,
                                    contentDescription = t("rule_edit_title"),
                                    onClick = {
                                        editingRule = rule
                                        showRuleDialog = true
                                    },
                                    size = 32.dp,
                                    iconSize = 16.dp,
                                    tint = c.accent,
                                )
                                GlassIconButton(
                                    icon = Icons.Rounded.DeleteOutline,
                                    contentDescription = t("delete"),
                                    onClick = { deletingRule = rule },
                                    size = 32.dp,
                                    iconSize = 16.dp,
                                    tint = c.danger,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = t("rules_add"),
                    onClick = {
                        editingRule = null
                        showRuleDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------- keywords
        Reveal(index = 6) {
            SectionLabel(text = t("chats_keywords_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(14.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                GlassTextField(
                    value = bot.skipKeywords,
                    onValueChange = { vm.updateBot(bot.copy(skipKeywords = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = t("chats_keywords_label"),
                    label = t("chats_keywords_title"),
                    singleLine = false,
                    minLines = 2,
                )
                Spacer(Modifier.height(6.dp))
                Text(t("chats_keywords_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------ timing
        Reveal(index = 7) {
            SectionLabel(text = t("chats_timing_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(14.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                SettingIntSlider(
                    title = t("chats_delay_min"),
                    desc = t("chats_delay_desc"),
                    value = bot.delayMinSec,
                    range = 0..1000,
                    step = 5,
                    suffix = " " + t("unit_sec"),
                    onChange = { vm.updateBot(bot.copy(delayMinSec = it)) },
                )
                SettingIntSlider(
                    title = t("chats_delay_max"),
                    value = bot.delayMaxSec,
                    range = 0..1000,
                    step = 5,
                    suffix = " " + t("unit_sec"),
                    onChange = { vm.updateBot(bot.copy(delayMaxSec = it)) },
                )
                SettingSlider(
                    title = t("chats_typing_min"),
                    desc = t("chats_typing_desc"),
                    value = bot.typingMinCps,
                    valueRange = 1f..30f,
                    steps = 57,
                    valueText = { "%.1f".format(it) },
                    onChange = { vm.updateBot(bot.copy(typingMinCps = it)) },
                )
                SettingSlider(
                    title = t("chats_typing_max"),
                    value = bot.typingMaxCps,
                    valueRange = 1f..30f,
                    steps = 57,
                    valueText = { "%.1f".format(it) },
                    onChange = { vm.updateBot(bot.copy(typingMaxCps = it)) },
                )
                SettingIntSlider(
                    title = t("chats_max_typing"),
                    desc = t("chats_max_typing_desc"),
                    value = bot.maxTypingSec,
                    range = 0..1000,
                    step = 5,
                    suffix = " " + t("unit_sec"),
                    onChange = { vm.updateBot(bot.copy(maxTypingSec = it)) },
                )
                SettingIntSlider(
                    title = t("chats_min_gap"),
                    value = bot.minGapSec,
                    range = 0..1000,
                    step = 5,
                    suffix = " " + t("unit_sec"),
                    onChange = { vm.updateBot(bot.copy(minGapSec = it)) },
                )
                SettingIntSlider(
                    title = t("chats_max_per_hour"),
                    desc = t("chats_limits_desc"),
                    value = bot.maxPerHour,
                    range = 0..1000,
                    step = 1,
                    onChange = { vm.updateBot(bot.copy(maxPerHour = it)) },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    picker?.let { mode ->
        ChatPickerDialog(mode = mode, vm = vm, onDismiss = { picker = null })
    }

    if (showRuleDialog) {
        PersonalRuleDialog(
            vm = vm,
            existing = editingRule,
            onDismiss = {
                showRuleDialog = false
                editingRule = null
            },
        )
    }

    deletingRule?.let { rule ->
        AlertDialog(
            onDismissRequest = { deletingRule = null },
            containerColor = c.dialog,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text(t("rule_delete_title"), fontWeight = FontWeight.SemiBold) },
            text = { Text(rule.instruction, maxLines = 4, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(onClick = {
                    vm.updateBot(vm.bot.copy(personalRules = vm.bot.personalRules.filterNot { it.id == rule.id }))
                    deletingRule = null
                }) { Text(t("delete"), color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deletingRule = null }) { Text(t("cancel"), color = c.textSecondary) }
            },
        )
    }
}
