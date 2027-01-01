package com.tgai.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tgai.app.data.t
import com.tgai.app.telegram.AuthState
import com.tgai.app.telegram.TelegramEngine
import com.tgai.app.ui.theme.LocalGlassColors

@Composable
fun MoreScreen(
    vm: AppViewModel,
    onOpenGuide: () -> Unit,
    onOpenLog: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val c = LocalGlassColors.current
    val context = LocalContext.current
    val auth by TelegramEngine.auth.collectAsState()
    val ready = auth as? AuthState.Ready
    val bot = vm.bot
    val settings = vm.settings
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    val exportedText = t("more_exported")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        MainHeader(title = t("more_title"), subtitle = t("more_header_sub"))
        Spacer(Modifier.height(14.dp))

        ActionRow(
            icon = Icons.Rounded.MenuBook,
            title = t("more_guide_title"),
            desc = t("more_guide_desc"),
            onClick = onOpenGuide,
        )
        Spacer(Modifier.height(8.dp))
        ActionRow(
            icon = Icons.Rounded.Article,
            title = t("more_log_title"),
            desc = t("more_log_desc"),
            onClick = onOpenLog,
        )
        Spacer(Modifier.height(16.dp))

        // ---------------------------------------------------------- account
        SectionLabel(text = t("more_account_title"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Text(
                text = if (ready != null) {
                    t(
                        "more_account_logged",
                        ready.name,
                        if (ready.username.isNotBlank()) " (@${ready.username})" else "",
                    )
                } else {
                    t("more_account_not")
                },
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            if (ready != null) {
                SecondaryButton(
                    text = t("more_account_logout"),
                    onClick = { showLogoutDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Logout,
                    compact = true,
                )
            } else {
                PrimaryButton(
                    text = t("more_account_login"),
                    onClick = onOpenLogin,
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        // --------------------------------------------------------- language
        SectionLabel(text = t("more_language_title"))
        SegmentedControl(
            options = listOf(
                "ru" to t("language_russian"),
                "en" to t("language_english"),
            ),
            selected = settings.language,
            onSelect = { vm.setLanguage(it) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))

        // --------------------------------------------------------- advanced
        SectionLabel(text = t("more_advanced_title"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            GlassTextField(
                value = if (bot.apiIdOverride > 0) bot.apiIdOverride.toString() else "",
                onValueChange = { v ->
                    val digits = v.filter { it.isDigit() }.take(9)
                    vm.updateBot(bot.copy(apiIdOverride = digits.toIntOrNull() ?: 0))
                },
                modifier = Modifier.fillMaxWidth(),
                label = t("more_api_id"),
                placeholder = "0",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Spacer(Modifier.height(8.dp))
            GlassTextField(
                value = bot.apiHashOverride,
                onValueChange = { vm.updateBot(bot.copy(apiHashOverride = it.trim())) },
                modifier = Modifier.fillMaxWidth(),
                label = t("more_api_hash"),
                placeholder = "—",
            )
            Spacer(Modifier.height(4.dp))
            InfoNote(text = t("more_api_desc"))

            Spacer(Modifier.height(8.dp))
            SettingSwitchRow(
                title = t("more_verbose"),
                desc = t("more_verbose_desc"),
                checked = bot.verbose,
                onCheckedChange = { vm.updateBot(bot.copy(verbose = it)) },
            )

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(
                    icon = Icons.Rounded.History,
                    tint = c.accentSecondary,
                    background = c.accentSecondary.copy(alpha = 0.12f),
                    size = 36.dp,
                    iconSize = 18.dp,
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(t("more_commands_title"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Text(t("more_commands_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------- data
        SectionLabel(text = t("more_data_title"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            SecondaryButton(
                text = t("more_export"),
                onClick = {
                    val ok = vm.exportSettings()
                    if (ok) Toast.makeText(context, exportedText, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                compact = true,
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = t("more_reset"),
                onClick = { showResetDialog = true },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.RestartAlt,
                compact = true,
            )
            Spacer(Modifier.height(6.dp))
            InfoNote(text = t("more_reset_desc"))
        }
        Spacer(Modifier.height(16.dp))

        // ------------------------------------------------------------ about
        SectionLabel(text = t("more_about_title"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Text(t("app_name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(t("more_about_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Spacer(Modifier.height(10.dp))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
            highlight = c.danger.copy(alpha = 0.45f),
        ) {
            Text(t("more_risk_title"), style = MaterialTheme.typography.titleSmall, color = c.danger)
            Spacer(Modifier.height(4.dp))
            Text(t("more_risk_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            containerColor = c.dialog,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text(t("login_logout_confirm"), fontWeight = FontWeight.SemiBold) },
            text = { Text(t("login_logout_confirm_desc")) },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutDialog = false
                    vm.logoutTelegram()
                }) { Text(t("more_account_logout"), color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text(t("cancel"), color = c.textSecondary) }
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = c.dialog,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text(t("more_reset_confirm_title"), fontWeight = FontWeight.SemiBold) },
            text = { Text(t("more_reset_confirm_desc")) },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    vm.resetAll()
                }) { Text(t("more_reset"), color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text(t("cancel"), color = c.textSecondary) }
            },
        )
    }
}
