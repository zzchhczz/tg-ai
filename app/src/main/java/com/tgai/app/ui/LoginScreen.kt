package com.tgai.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.tgai.app.data.t
import com.tgai.app.telegram.AuthState
import com.tgai.app.telegram.TelegramEngine
import com.tgai.app.ui.theme.LocalGlassColors

private fun qrImageBitmap(text: String): androidx.compose.ui.graphics.ImageBitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 640, 640, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[y * w + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        bmp.asImageBitmap()
    }.getOrNull()
}

@Composable
fun LoginScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
) {
    val c = LocalGlassColors.current
    val auth by TelegramEngine.auth.collectAsState()
    val authError = vm.authError
    var phone by rememberSaveable { mutableStateOf("+") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var forcePhone by rememberSaveable { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }
    val codeRequired = t("login_code_label")
    val passwordRequired = t("login_password_label")
    val phoneInvalid = t("login_phone_invalid")

    LaunchedEffect(auth) {
        if (auth is AuthState.NeedPhone) forcePhone = false
    }

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            SubScreenHeader(title = t("login_title"), onBack = onBack)
            Spacer(Modifier.height(10.dp))

            val errorText = localError ?: authError
            val screenKey = when {
                auth is AuthState.Ready -> "ready"
                auth is AuthState.NeedCode && !forcePhone -> "code"
                auth is AuthState.NeedPassword && !forcePhone -> "password"
                auth is AuthState.WaitQr && !forcePhone -> "qr"
                auth is AuthState.Loading && !forcePhone -> "loading"
                else -> "phone"
            }

            AnimatedContent(
                targetState = screenKey,
                transitionSpec = {
                    (
                        slideInHorizontally(tween(280)) { it } +
                            fadeIn(tween(220))
                        ) togetherWith (
                        slideOutHorizontally(tween(280)) { -it } +
                            fadeOut(tween(180))
                        )
                },
                label = "loginState",
            ) { _ ->
            // AnimatedContent lays out siblings in a Box, so every state must be a single child.
            Column(modifier = Modifier.fillMaxWidth()) {
            when {
                auth is AuthState.Ready -> {
                    val ready = auth as AuthState.Ready
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(20.dp),
                        shape = RoundedCornerShape(28.dp),
                        highlight = c.success.copy(alpha = 0.55f),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IconBubble(
                                icon = Icons.Rounded.CheckCircle,
                                tint = c.success,
                                background = c.success.copy(alpha = 0.14f),
                                size = 64.dp,
                                iconSize = 32.dp,
                                shape = RoundedCornerShape(20.dp),
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = t("login_logged_in_title"),
                                style = MaterialTheme.typography.titleLarge,
                                color = c.textPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = ready.name + if (ready.username.isNotBlank()) " · @${ready.username}" else "",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.accentSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = t("login_logged_in_desc"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        text = t("done"),
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = t("more_account_logout"),
                        onClick = { confirmLogout = true },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.Close,
                    )
                }

                auth is AuthState.NeedCode && !forcePhone -> {
                    val need = auth as AuthState.NeedCode
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(18.dp),
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Text(t("login_code_title"), style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = t(
                                when (need.codeType) {
                                    "sms" -> "login_code_desc_sms"
                                    "call" -> "login_code_desc_call"
                                    "flashcall" -> "login_code_desc_flashcall"
                                    else -> "login_code_desc_telegram"
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary,
                        )
                        if (need.phone.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(need.phone, style = MaterialTheme.typography.labelLarge, color = c.accentSecondary)
                        }
                        Spacer(Modifier.height(14.dp))
                        GlassTextField(
                            value = code,
                            onValueChange = { v -> code = v.filter { it.isDigit() }.take(8); localError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = t("login_code_label"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        )
                        if (errorText != null) {
                            Spacer(Modifier.height(8.dp))
                            InfoNote(text = errorText, tint = c.danger)
                        }
                        Spacer(Modifier.height(14.dp))
                        PrimaryButton(
                            text = t("login_code_submit"),
                            onClick = {
                                if (code.isBlank()) localError = codeRequired else vm.submitCode(code)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !vm.authBusy,
                        )
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            text = t("back"),
                            onClick = { forcePhone = true; vm.clearAuthError() },
                            modifier = Modifier.fillMaxWidth(),
                            compact = true,
                        )
                    }
                }

                auth is AuthState.NeedPassword && !forcePhone -> {
                    val need = auth as AuthState.NeedPassword
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(18.dp),
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Text(t("login_password_title"), style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(t("login_password_desc"), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        if (need.hint.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = t("login_password_hint", need.hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.accentSecondary,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        GlassTextField(
                            value = password,
                            onValueChange = { password = it; localError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = t("login_password_label"),
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                GlassIconButton(
                                    icon = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    onClick = { showPassword = !showPassword },
                                    size = 34.dp,
                                    iconSize = 17.dp,
                                )
                            },
                        )
                        if (errorText != null) {
                            Spacer(Modifier.height(8.dp))
                            InfoNote(text = errorText, tint = c.danger)
                        }
                        Spacer(Modifier.height(14.dp))
                        PrimaryButton(
                            text = t("login_password_submit"),
                            onClick = {
                                if (password.isEmpty()) localError = passwordRequired else vm.submitPassword(password)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !vm.authBusy,
                        )
                    }
                }

                auth is AuthState.WaitQr && !forcePhone -> {
                    val wait = auth as AuthState.WaitQr
                    val qr by remember(wait.link) { mutableStateOf(qrImageBitmap(wait.link)) }
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(18.dp),
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(t("login_qr_title"), style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = t("login_qr_desc"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(14.dp))
                            if (qr != null) {
                                Box(
                                    modifier = Modifier
                                        .size(232.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color.White)
                                        .padding(10.dp),
                                ) {
                                    Image(
                                        bitmap = qr!!,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else {
                                CircularProgressIndicator(color = c.accent)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(t("login_qr_waiting"), style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
                        }
                        if (errorText != null) {
                            Spacer(Modifier.height(8.dp))
                            InfoNote(text = errorText, tint = c.danger)
                        }
                        Spacer(Modifier.height(14.dp))
                        SecondaryButton(
                            text = t("login_qr_phone_button"),
                            onClick = { forcePhone = true; vm.clearAuthError() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                auth is AuthState.Loading && !forcePhone -> {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(24.dp),
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(color = c.accent)
                            Spacer(Modifier.height(14.dp))
                            Text(t("login_waiting"), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        }
                    }
                }

                else -> {
                    // Phone form — also used for WaitPhoneNumber, errors and the QR fallback.
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(18.dp),
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Text(t("bot_not_logged_title"), style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(t("bot_not_logged_desc"), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                        Spacer(Modifier.height(14.dp))
                        GlassTextField(
                            value = phone,
                            onValueChange = { phone = it; localError = null; vm.clearAuthError() },
                            modifier = Modifier.fillMaxWidth(),
                            label = t("login_phone_label"),
                            placeholder = t("login_phone_placeholder"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(t("login_phone_desc"), style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
                        val shownError = errorText ?: (auth as? AuthState.Error)?.message
                        if (shownError != null) {
                            Spacer(Modifier.height(8.dp))
                            InfoNote(text = shownError, tint = c.danger)
                        }
                        Spacer(Modifier.height(14.dp))
                        PrimaryButton(
                            text = t("login_send_code"),
                            onClick = {
                                val cleaned = phone.replace(" ", "").replace("-", "").replace("(", "").replace(")", "")
                                if (!cleaned.startsWith("+") || cleaned.count { it.isDigit() } < 7) {
                                    localError = phoneInvalid
                                } else {
                                    forcePhone = false
                                    vm.loginWithPhone(cleaned)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !vm.authBusy,
                        )
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = t("login_qr_button"),
                            onClick = { vm.loginWithQr() },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !vm.authBusy,
                            compact = true,
                        )
                    }
                }
            }
            }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            containerColor = c.dialog,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text(t("login_logout_confirm"), fontWeight = FontWeight.SemiBold) },
            text = { Text(t("login_logout_confirm_desc")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    vm.logoutTelegram()
                }) { Text(t("more_account_logout"), color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text(t("cancel"), color = c.textSecondary) }
            },
        )
    }
}
