package com.tgai.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgai.app.data.AiDefaults
import com.tgai.app.data.AiProvider
import com.tgai.app.data.LocalLang
import com.tgai.app.data.PromptPreset
import com.tgai.app.data.promptPresetText
import com.tgai.app.data.t
import com.tgai.app.data.tr
import com.tgai.app.ui.theme.LocalGlassColors

private fun detectPreset(prompt: String, lang: String): PromptPreset {
    if (prompt.isBlank()) return PromptPreset.ORIGINAL
    val trimmed = prompt.trim()
    for (p in listOf(PromptPreset.ORIGINAL, PromptPreset.SHORT, PromptPreset.FRIENDLY, PromptPreset.HUMOR, PromptPreset.ASSISTANT)) {
        if (promptPresetText(p, lang)?.trim() == trimmed) return p
    }
    return PromptPreset.CUSTOM
}

@Composable
fun AiScreen(vm: AppViewModel) {
    val c = LocalGlassColors.current
    val ai = vm.ai
    val bot = vm.bot
    val lang = LocalLang.current

    var showAdvanced by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showImageModelPicker by remember { mutableStateOf(false) }
    var sandboxInput by remember { mutableStateOf("") }
    val selectedPreset = remember(bot.systemPrompt, lang) { detectPreset(bot.systemPrompt, lang) }
    val testState = vm.testState
    val sandboxState = vm.sandboxState
    val advancedRotation by animateFloatAsState(
        targetValue = if (showAdvanced) 90f else 0f,
        animationSpec = tween(240),
        label = "advancedChevron",
    )
    val effectiveImageModel = ai.imageModel.trim().ifBlank { AiDefaults.imageModel(ai.provider) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        MainHeader(title = t("nav_ai"), subtitle = t("ai_header_sub"))
        Spacer(Modifier.height(10.dp))

        Reveal(index = 0) {
        // ---------------------------------------------------------- provider
        SectionLabel(text = t("ai_provider"))
        SegmentedControl(
            options = listOf(
                AiProvider.OPENROUTER to "OpenRouter",
                AiProvider.OPENAI to "OpenAI API",
                AiProvider.GEMINI to "Gemini",
            ),
            selected = ai.provider,
            onSelect = { p ->
                if (p != ai.provider) {
                    vm.updateAi(
                        ai.copy(
                            provider = p,
                            baseUrl = AiDefaults.baseUrl(p),
                            model = AiDefaults.model(p),
                            imageModel = "",
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))

        // -------------------------------------------------------- connection
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            GlassTextField(
                value = ai.apiKey,
                onValueChange = { vm.updateAi(ai.copy(apiKey = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = t("ai_key"),
                placeholder = "sk-…",
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    GlassIconButton(
                        icon = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        onClick = { showKey = !showKey },
                        size = 34.dp,
                        iconSize = 17.dp,
                    )
                },
            )
            Spacer(Modifier.height(6.dp))
            InfoNote(text = t("ai_key_hint_${ai.provider.key}"))

            if (ai.provider == AiProvider.OPENAI) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = t("ai_presets"),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiDefaults.openAiCompatiblePresets.forEach { preset ->
                        SelectableChip(
                            text = preset.name,
                            selected = ai.baseUrl.trimEnd('/') == preset.baseUrl.trimEnd('/'),
                            onClick = {
                                vm.updateAi(ai.copy(baseUrl = preset.baseUrl, model = preset.model))
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            GlassTextField(
                value = ai.baseUrl,
                onValueChange = { vm.updateAi(ai.copy(baseUrl = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = t("ai_base_url"),
                placeholder = AiDefaults.baseUrl(ai.provider),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            Spacer(Modifier.height(4.dp))
            InfoNote(text = t("ai_base_url_desc"))

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.surface)
                    .border(0.8.dp, c.cardBorder, RoundedCornerShape(18.dp))
                    .clickable { showModelPicker = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = t("ai_model"),
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary,
                    )
                    Text(
                        text = ai.model.ifBlank { t("none") },
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            InfoNote(text = t("ai_model_desc"))

            Spacer(Modifier.height(12.dp))
            SecondaryButton(
                text = if (testState is TestState.Loading) t("ai_testing") else t("ai_test"),
                onClick = { vm.testAi() },
                modifier = Modifier.fillMaxWidth(),
                enabled = ai.isConfigured && testState !is TestState.Loading,
                compact = true,
            )
            AnimatedContent(
                targetState = testState,
                transitionSpec = {
                    fadeIn(tween(200, delayMillis = 80)) togetherWith fadeOut(tween(120))
                },
                label = "aiTestState",
            ) { st ->
                when (st) {
                    is TestState.Ok -> Column {
                        Spacer(Modifier.height(6.dp))
                        InfoNote(text = t("ai_test_ok", st.reply.take(60)), tint = c.success)
                    }
                    is TestState.Fail -> Column {
                        Spacer(Modifier.height(6.dp))
                        InfoNote(text = t("ai_test_fail", st.message), tint = c.danger)
                    }
                    else -> Unit
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 1) {
        // -------------------------------------------------------- generation
        SectionLabel(text = t("ai_gen_section"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            SettingSlider(
                title = t("ai_temperature"),
                desc = t("ai_temperature_desc"),
                value = ai.temperature,
                valueRange = 0f..2f,
                steps = 39,
                valueText = { "%.2f".format(it) },
                onChange = { vm.updateAi(ai.copy(temperature = it)) },
            )
            SettingIntSlider(
                title = t("ai_max_tokens"),
                desc = t("ai_max_tokens_desc"),
                value = ai.maxTokens,
                range = 32..4096,
                step = 32,
                onChange = { vm.updateAi(ai.copy(maxTokens = it)) },
            )
            SettingIntSlider(
                title = t("ai_history_limit"),
                desc = t("ai_history_limit_desc"),
                value = ai.historyLimit,
                range = 2..1000,
                step = 2,
                onChange = { vm.updateAi(ai.copy(historyLimit = it)) },
            )

            if (ai.provider != AiProvider.OPENAI) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = t("ai_reasoning"),
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textPrimary,
                )
                Text(
                    text = t("ai_reasoning_desc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiDefaults.reasoningLevels.forEach { level ->
                        SelectableChip(
                            text = t("reasoning_$level"),
                            selected = ai.reasoning == level,
                            onClick = { vm.updateAi(ai.copy(reasoning = level)) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = t("ai_advanced"),
                    style = MaterialTheme.typography.titleSmall,
                    color = c.accent,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = advancedRotation },
                )
            }
            AnimatedVisibility(
                visible = showAdvanced,
                enter = fadeIn(tween(220)) + expandVertically(tween(260)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
            ) {
                Column {
                SettingSlider(
                    title = t("ai_top_p"),
                    value = ai.topP,
                    valueRange = 0f..1f,
                    steps = 19,
                    valueText = { "%.2f".format(it) },
                    onChange = { vm.updateAi(ai.copy(topP = it)) },
                )
                SettingIntSlider(
                    title = t("ai_top_k"),
                    value = ai.topK,
                    range = 0..200,
                    step = 5,
                    onChange = { vm.updateAi(ai.copy(topK = it)) },
                )
                SettingSlider(
                    title = t("ai_min_p"),
                    value = ai.minP,
                    valueRange = 0f..1f,
                    steps = 19,
                    valueText = { "%.2f".format(it) },
                    onChange = { vm.updateAi(ai.copy(minP = it)) },
                )
                SettingSlider(
                    title = t("ai_presence"),
                    value = ai.presencePenalty,
                    valueRange = -2f..2f,
                    steps = 39,
                    valueText = { "%.2f".format(it) },
                    onChange = { vm.updateAi(ai.copy(presencePenalty = it)) },
                )
                SettingSlider(
                    title = t("ai_frequency"),
                    value = ai.frequencyPenalty,
                    valueRange = -2f..2f,
                    steps = 39,
                    valueText = { "%.2f".format(it) },
                    onChange = { vm.updateAi(ai.copy(frequencyPenalty = it)) },
                )
                SettingSlider(
                    title = t("ai_repetition"),
                    value = ai.repetitionPenalty,
                    valueRange = 0f..2f,
                    steps = 19,
                    valueText = { "%.2f".format(it) },
                    onChange = { vm.updateAi(ai.copy(repetitionPenalty = it)) },
                )
                InfoNote(text = t("ai_penalty_desc"))
                if (ai.provider != AiProvider.OPENROUTER) {
                    InfoNote(text = t("ai_openrouter_only"), tint = c.textTertiary)
                }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 2) {
        // ------------------------------------------------------ media & links
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            SettingSwitchRow(
                title = t("ai_images"),
                desc = t("ai_images_desc"),
                checked = ai.supportsImages,
                onCheckedChange = { vm.updateAi(ai.copy(supportsImages = it)) },
            )
            if (ai.supportsImages) {
                SettingIntSlider(
                    title = t("ai_image_size"),
                    desc = t("ai_image_size_desc"),
                    value = ai.maxImageBytesMb,
                    range = 1..10,
                    step = 1,
                    suffix = " MB",
                    onChange = { vm.updateAi(ai.copy(maxImageBytesMb = it)) },
                )
            }
            SettingSwitchRow(
                title = t("ai_links"),
                desc = t("ai_links_desc"),
                checked = ai.followLinks,
                onCheckedChange = { vm.updateAi(ai.copy(followLinks = it)) },
            )
            if (ai.followLinks) {
                SettingIntSlider(
                    title = t("ai_link_chars"),
                    desc = t("ai_link_chars_desc"),
                    value = ai.linkMaxChars,
                    range = 300..8000,
                    step = 250,
                    onChange = { vm.updateAi(ai.copy(linkMaxChars = it)) },
                )
            }
            SettingSwitchRow(
                title = t("ai_image_gen"),
                desc = t("ai_image_gen_desc"),
                checked = ai.imageGenEnabled,
                onCheckedChange = { vm.updateAi(ai.copy(imageGenEnabled = it)) },
            )
            AnimatedVisibility(
                visible = ai.imageGenEnabled,
                enter = fadeIn(tween(220)) + expandVertically(tween(260)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surface)
                            .border(0.8.dp, c.cardBorder, RoundedCornerShape(18.dp))
                            .clickable { showImageModelPicker = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = t("ai_image_model"),
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textSecondary,
                            )
                            Text(
                                text = effectiveImageModel.ifBlank { t("none") },
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = c.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    InfoNote(text = t("ai_image_model_desc", AiDefaults.imageModel(ai.provider)))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 3) {
        // ------------------------------------------------- persona and result
        SectionLabel(text = t("ai_persona_section"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Text(t("ai_prompt_presets"), style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    PromptPreset.ORIGINAL,
                    PromptPreset.SHORT,
                    PromptPreset.FRIENDLY,
                    PromptPreset.HUMOR,
                    PromptPreset.ASSISTANT,
                ).forEach { preset ->
                    SelectableChip(
                        text = t("preset_${preset.key}"),
                        selected = selectedPreset == preset,
                        onClick = {
                            val text = promptPresetText(preset, lang) ?: return@SelectableChip
                            vm.updateBot(bot.copy(systemPrompt = text))
                        },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = bot.systemPrompt,
                onValueChange = { vm.updateBot(bot.copy(systemPrompt = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = t("ai_system_prompt"),
                placeholder = tr(lang, if (lang == "en") "ai_system_prompt_ph_en" else "ai_system_prompt_ph_ru"),
                singleLine = false,
                minLines = 5,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InfoNote(text = t("ai_system_prompt_desc"), modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.updateBot(bot.copy(systemPrompt = "")) }) {
                    Text(t("ai_reset_prompt"), style = MaterialTheme.typography.labelSmall, color = c.accent)
                }
            }
            Spacer(Modifier.height(6.dp))
            GlassTextField(
                value = bot.extraPrompt,
                onValueChange = { vm.updateBot(bot.copy(extraPrompt = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = t("ai_extra_prompt"),
                singleLine = false,
                minLines = 2,
            )
            InfoNote(text = t("ai_extra_prompt_desc"))

            Spacer(Modifier.height(10.dp))
            Text(t("ai_reply_lang"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Spacer(Modifier.height(6.dp))
            SegmentedControl(
                options = listOf(
                    "auto" to t("reply_lang_auto"),
                    "ru" to t("reply_lang_ru"),
                    "en" to t("reply_lang_en"),
                ),
                selected = bot.replyLanguage,
                onSelect = { vm.updateBot(bot.copy(replyLanguage = it)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            SettingSwitchRow(
                title = t("ai_human_clean"),
                desc = t("ai_human_clean_desc"),
                checked = bot.humanClean,
                onCheckedChange = { vm.updateBot(bot.copy(humanClean = it)) },
            )
            SettingIntSlider(
                title = t("ai_max_reply_chars"),
                desc = t("ai_max_reply_chars_desc"),
                value = bot.maxReplyChars,
                range = 200..8000,
                step = 100,
                onChange = { vm.updateBot(bot.copy(maxReplyChars = it)) },
            )
            Spacer(Modifier.height(4.dp))
            InfoNote(text = t("ai_personal_hint"))
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 4) {
        // ------------------------------------------------------------- sandbox
        SectionLabel(text = t("ai_test_section"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Text(t("ai_test_section_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = sandboxInput,
                onValueChange = { sandboxInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = t("ai_test_input"),
                placeholder = t("ai_test_input_placeholder"),
            )
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = if (sandboxState is SandboxState.Loading) t("ai_test_generating") else t("ai_test_run"),
                onClick = { vm.runSandbox(sandboxInput) },
                modifier = Modifier.fillMaxWidth(),
                enabled = sandboxState !is SandboxState.Loading,
                compact = true,
            )
            when (sandboxState) {
                is SandboxState.Loading -> {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = c.accent, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(t("ai_test_generating"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                is SandboxState.Done -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = t("ai_test_result_raw"),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.surface)
                            .border(0.7.dp, c.cardBorder, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                    ) {
                        Text(sandboxState.raw, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = t("ai_test_result_final"),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accentSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.accent.copy(alpha = 0.10f))
                            .border(1.dp, c.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            .padding(10.dp),
                    ) {
                        Text(
                            text = sandboxState.finalText.ifBlank { "—" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = c.textPrimary,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    InfoNote(
                        text = t(
                            "ai_test_usage",
                            sandboxState.usage.promptTokens,
                            sandboxState.usage.completionTokens,
                            sandboxState.ms,
                        ),
                    )
                }
                is SandboxState.Fail -> {
                    Spacer(Modifier.height(10.dp))
                    InfoNote(text = t("ai_test_fail", sandboxState.message), tint = c.danger)
                }
                else -> Unit
            }
        }
        }

        Spacer(Modifier.height(8.dp))
        InfoNote(text = t("ai_autosave"))
        Spacer(Modifier.height(24.dp))
    }

    if (showModelPicker) {
        ModelPickerDialog(vm = vm, mode = ModelPickerMode.TEXT, onDismiss = { showModelPicker = false })
    }
    if (showImageModelPicker) {
        ModelPickerDialog(vm = vm, mode = ModelPickerMode.IMAGE, onDismiss = { showImageModelPicker = false })
    }
}
