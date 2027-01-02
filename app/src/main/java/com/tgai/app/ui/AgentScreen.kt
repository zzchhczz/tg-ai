package com.tgai.app.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgai.app.data.t
import com.tgai.app.ui.theme.LocalGlassColors

@Composable
fun AgentScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = LocalGlassColors.current
    val context = LocalContext.current
    val contacts = vm.agentContacts()
    val state = vm.agentState
    var instruction by rememberSaveable { mutableStateOf("") }
    var toAll by rememberSaveable { mutableStateOf(false) }

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(8.dp))
                SubScreenHeader(title = t("agent_title"), onBack = onBack)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                Reveal(index = 0) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(14.dp),
                        shape = RoundedCornerShape(24.dp),
                    ) {
                        Text(t("agent_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        Spacer(Modifier.height(8.dp))
                        if (contacts.isEmpty()) {
                            InfoNote(text = t("agent_contacts_empty"), tint = c.danger)
                        } else {
                            PillBadge(text = t("agent_contacts", contacts.size), color = c.accentSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                Reveal(index = 1) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(16.dp),
                        shape = RoundedCornerShape(26.dp),
                    ) {
                        GlassTextField(
                            value = instruction,
                            onValueChange = { instruction = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = t("agent_instruction"),
                            placeholder = t("agent_instruction_placeholder"),
                            singleLine = false,
                            minLines = 3,
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingSwitchRow(
                            title = t("agent_to_all"),
                            desc = t("agent_to_all_desc"),
                            checked = toAll,
                            onCheckedChange = { toAll = it },
                        )
                        Spacer(Modifier.height(10.dp))
                        AnimatedContent(
                            targetState = state,
                            transitionSpec = {
                                fadeIn(tween(220, delayMillis = 100)) togetherWith fadeOut(tween(120))
                            },
                            label = "agentState",
                        ) { current ->
                            when (current) {
                                is AgentState.Loading, is AgentState.Sending -> Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = if (current is AgentState.Loading) t("agent_planning") else t("agent_sending"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = c.textSecondary,
                                    )
                                }
                                is AgentState.Error -> Column {
                                    InfoNote(text = current.message, tint = c.danger)
                                    Spacer(Modifier.height(8.dp))
                                    PrimaryButton(
                                        text = t("agent_plan"),
                                        onClick = { vm.planAgent(instruction, toAll) },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = contacts.isNotEmpty() && instruction.isNotBlank(),
                                        compact = true,
                                    )
                                }
                                is AgentState.Done -> Column {
                                    GlassCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        padding = PaddingValues(12.dp),
                                        shape = RoundedCornerShape(18.dp),
                                        highlight = c.success.copy(alpha = 0.5f),
                                    ) {
                                        Text(
                                            text = t("agent_done_title"),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.success,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = if (current.failed == 0) {
                                                t("agent_sent", current.sent)
                                            } else {
                                                t("agent_sent_partial", current.sent, current.failed)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = c.textPrimary,
                                        )
                                        if (current.unmatched.isNotEmpty()) {
                                            Spacer(Modifier.height(4.dp))
                                            InfoNote(
                                                text = t("agent_unmatched", current.unmatched.joinToString(", ")),
                                                tint = c.danger,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    SecondaryButton(
                                        text = t("agent_replan"),
                                        onClick = { vm.resetAgent() },
                                        modifier = Modifier.fillMaxWidth(),
                                        compact = true,
                                    )
                                }
                                else -> Column {
                                    PrimaryButton(
                                        text = t("agent_plan"),
                                        onClick = { vm.planAgent(instruction, toAll) },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = contacts.isNotEmpty() && instruction.isNotBlank(),
                                        compact = true,
                                    )
                                    if (contacts.isEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        InfoNote(text = t("agent_contacts_empty"), tint = c.danger)
                                    }
                                }
                            }
                        }
                    }
                }

                if (state is AgentState.Ready) {
                    Spacer(Modifier.height(14.dp))
                    SectionLabel(text = t("agent_plan_title"))
                    if (state.unmatched.isNotEmpty()) {
                        Reveal(index = 2) {
                            InfoNote(
                                text = t("agent_unmatched", state.unmatched.joinToString(", ")),
                                tint = c.danger,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    state.plan.forEachIndexed { index, item ->
                        key(item.chatId, index) {
                            Reveal(index = 2 + index) {
                                GlassCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    padding = PaddingValues(12.dp),
                                    shape = RoundedCornerShape(22.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        ChatAvatar(
                                            chatId = item.chatId,
                                            fallbackText = item.chatTitle,
                                            size = 28.dp,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = item.chatTitle.ifBlank { item.chatId.toString() },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.accentSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        GlassIconButton(
                                            icon = Icons.Rounded.DeleteOutline,
                                            contentDescription = t("agent_remove"),
                                            onClick = { vm.removeAgentMessage(index) },
                                            size = 32.dp,
                                            iconSize = 16.dp,
                                            tint = c.danger,
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    GlassTextField(
                                        value = item.text,
                                        onValueChange = { vm.updateAgentMessage(index, it) },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = false,
                                        minLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Reveal(index = 4) {
                        PrimaryButton(
                            text = t("agent_send", state.plan.size),
                            onClick = { vm.sendAgentPlan() },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = state.plan.isNotEmpty(),
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
