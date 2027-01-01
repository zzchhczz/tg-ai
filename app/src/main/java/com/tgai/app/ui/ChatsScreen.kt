package com.tgai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tgai.app.data.t
import com.tgai.app.ui.theme.LocalGlassColors
import kotlin.math.roundToInt

@Composable
fun ChatsScreen(vm: AppViewModel) {
    val c = LocalGlassColors.current
    val bot = vm.bot
    var picker by remember { mutableStateOf<PickerMode?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        MainHeader(title = t("nav_chats"), subtitle = t("chats_header_sub"))
        Spacer(Modifier.height(10.dp))

        // ------------------------------------------------------ private chats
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
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------ groups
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
                range = 0..1800,
                step = 60,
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
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------- study style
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
                range = 10..250,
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
                range = 0..120,
                step = 10,
                onChange = { vm.updateBot(bot.copy(styleSamples = it)) },
            )
            SettingIntSlider(
                title = t("chats_others_samples"),
                value = bot.othersSamples,
                range = 0..60,
                step = 5,
                onChange = { vm.updateBot(bot.copy(othersSamples = it)) },
            )
            SettingIntSlider(
                title = t("chats_max_people"),
                value = bot.maxPeople,
                range = 0..100,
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
        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------- keywords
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
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------ timing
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
                range = 0..300,
                step = 5,
                suffix = " " + t("unit_sec"),
                onChange = { vm.updateBot(bot.copy(delayMinSec = it)) },
            )
            SettingIntSlider(
                title = t("chats_delay_max"),
                value = bot.delayMaxSec,
                range = 5..600,
                step = 5,
                suffix = " " + t("unit_sec"),
                onChange = { vm.updateBot(bot.copy(delayMaxSec = it)) },
            )
            SettingSlider(
                title = t("chats_typing_min"),
                desc = t("chats_typing_desc"),
                value = bot.typingMinCps,
                valueRange = 1f..15f,
                steps = 27,
                valueText = { "%.1f".format(it) },
                onChange = { vm.updateBot(bot.copy(typingMinCps = it)) },
            )
            SettingSlider(
                title = t("chats_typing_max"),
                value = bot.typingMaxCps,
                valueRange = 1f..15f,
                steps = 27,
                valueText = { "%.1f".format(it) },
                onChange = { vm.updateBot(bot.copy(typingMaxCps = it)) },
            )
            SettingIntSlider(
                title = t("chats_max_typing"),
                value = bot.maxTypingSec,
                range = 10..180,
                step = 10,
                suffix = " " + t("unit_sec"),
                onChange = { vm.updateBot(bot.copy(maxTypingSec = it)) },
            )
            SettingIntSlider(
                title = t("chats_min_gap"),
                value = bot.minGapSec,
                range = 0..300,
                step = 5,
                suffix = " " + t("unit_sec"),
                onChange = { vm.updateBot(bot.copy(minGapSec = it)) },
            )
            SettingIntSlider(
                title = t("chats_max_per_hour"),
                desc = t("chats_limits_desc"),
                value = bot.maxPerHour,
                range = 0..60,
                step = 1,
                onChange = { vm.updateBot(bot.copy(maxPerHour = it)) },
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    picker?.let { mode ->
        ChatPickerDialog(mode = mode, vm = vm, onDismiss = { picker = null })
    }
}
