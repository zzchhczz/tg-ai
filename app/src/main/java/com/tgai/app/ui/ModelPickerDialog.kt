package com.tgai.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgai.app.data.AiDefaults
import com.tgai.app.data.t
import com.tgai.app.ui.theme.LocalGlassColors

enum class ModelPickerMode { TEXT, IMAGE }

/** Heuristic for filtering the live model catalog down to image-capable models. */
fun looksLikeImageModel(modelId: String): Boolean {
    val m = modelId.lowercase()
    return listOf(
        "image", "imagine", "dall-e", "gpt-image", "flux", "stable-diffusion", "sdxl",
        "midjourney", "ideogram", "recraft", "seedream", "kandinsky", "photon", "sd3",
        "diffusion", "imagen",
    ).any { m.contains(it) }
}

@Composable
fun ModelPickerDialog(
    vm: AppViewModel,
    mode: ModelPickerMode = ModelPickerMode.TEXT,
    onDismiss: () -> Unit,
) {
    val c = LocalGlassColors.current
    val ai = vm.ai
    val state = vm.modelsState
    var query by remember { mutableStateOf("") }
    val enter = remember { Animatable(0f) }
    val selectedModel = if (mode == ModelPickerMode.IMAGE) {
        ai.imageModel.trim().ifBlank { AiDefaults.imageModel(ai.provider) }
    } else {
        ai.model
    }
    val presets = if (mode == ModelPickerMode.IMAGE) {
        AiDefaults.imageModelPresets(ai.provider)
    } else {
        AiDefaults.modelPresets(ai.provider)
    }
    fun applyModel(model: String) {
        if (mode == ModelPickerMode.IMAGE) {
            vm.updateAi(ai.copy(imageModel = model))
        } else {
            vm.updateAi(ai.copy(model = model))
        }
    }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f))
    }
    LaunchedEffect(Unit) {
        vm.clearModelsState()
        vm.fetchModels()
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
                            text = t(
                                if (mode == ModelPickerMode.IMAGE) "ai_image_model_picker_title"
                                else "ai_model_picker_title",
                            ),
                            style = MaterialTheme.typography.titleLarge,
                            color = c.textPrimary,
                        )
                        Text(
                            text = selectedModel,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.accentSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = t("close"),
                        onClick = onDismiss,
                    )
                }
                Spacer(Modifier.height(10.dp))
                GlassTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = t("ai_model_search"),
                )
                Spacer(Modifier.height(10.dp))

                val custom = query.trim()
                if (custom.isNotEmpty()) {
                    ModelRow(
                        model = custom,
                        selected = custom == selectedModel,
                        highlighted = true,
                        subtitle = t("ai_model_use_custom", custom),
                    ) {
                        applyModel(custom)
                        onDismiss()
                    }
                    Spacer(Modifier.height(8.dp))
                }

                when (state) {
                    ModelsState.Loading, ModelsState.Idle -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = c.accent)
                        Spacer(Modifier.height(12.dp))
                        Text(t("ai_model_fetching"), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    }
                    is ModelsState.Loaded -> {
                        if (!state.warning.isNullOrBlank()) {
                            InfoNote(text = t("ai_model_fetch_fail") + " (" + state.warning + ")", tint = c.textTertiary)
                            Spacer(Modifier.height(4.dp))
                        }
                        val baseModels = if (mode == ModelPickerMode.IMAGE) {
                            state.models.filter { looksLikeImageModel(it) }
                        } else {
                            state.models
                        }
                        val filtered = baseModels.filter {
                            query.isBlank() || it.contains(query.trim(), ignoreCase = true)
                        }
                        val shownPresets = presets.filter {
                            query.isBlank() || it.contains(query.trim(), ignoreCase = true)
                        }
                        if (filtered.isEmpty() && shownPresets.isEmpty() && custom.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Close,
                                title = t("ai_model_empty"),
                                description = t("ai_model_search"),
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                                contentPadding = PaddingValues(bottom = 16.dp),
                            ) {
                                if (shownPresets.isNotEmpty()) {
                                    item {
                                        Text(
                                            text = t("ai_model_presets").uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.textTertiary,
                                            modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
                                        )
                                    }
                                    items(shownPresets, key = { "p_$it" }) { model ->
                                        ModelRow(
                                            model = model,
                                            selected = model == selectedModel,
                                            modifier = Modifier.animateItem(),
                                        ) {
                                            applyModel(model)
                                            onDismiss()
                                        }
                                    }
                                }
                                items(filtered, key = { "m_$it" }) { model ->
                                    ModelRow(
                                        model = model,
                                        selected = model == selectedModel,
                                        modifier = Modifier.animateItem(),
                                    ) {
                                        applyModel(model)
                                        onDismiss()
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
private fun ModelRow(
    model: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val c = LocalGlassColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    highlighted -> c.accent.copy(alpha = 0.16f)
                    selected -> c.accent.copy(alpha = 0.12f)
                    else -> c.surface
                },
            )
            .border(
                if (selected || highlighted) 1.dp else 0.7.dp,
                if (selected || highlighted) c.accent.copy(alpha = 0.7f) else c.cardBorder,
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank() && !highlighted) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = c.accent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
