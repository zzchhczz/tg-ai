package com.tgai.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tgai.app.telegram.AuthState
import com.tgai.app.telegram.AvatarStore
import com.tgai.app.telegram.TelegramEngine
import com.tgai.app.ui.theme.LocalGlassColors

/**
 * Shows a real Telegram avatar (downloaded lazily from TDLib) for a chat or a person,
 * falling back to a letter bubble while loading or when the avatar is absent.
 */
@Composable
fun ChatAvatar(
    fallbackText: String,
    size: Dp,
    modifier: Modifier = Modifier,
    chatId: Long? = null,
    userId: Long? = null,
    shape: Shape = CircleShape,
    borderColor: Color? = null,
) {
    val c = LocalGlassColors.current
    val auth by TelegramEngine.auth.collectAsState()
    val ready = auth is AuthState.Ready
    val bitmap by produceState<ImageBitmap?>(null, Triple(chatId, userId, ready)) {
        if (ready && (chatId != null || userId != null)) {
            val bmp = runCatching { AvatarStore.avatarBitmap(chatId = chatId, userId = userId) }.getOrNull()
            value = bmp?.asImageBitmap()
        }
    }
    val bubbleModifier = modifier
        .size(size)
        .clip(shape)
        .background(c.accent.copy(alpha = 0.15f))
        .then(
            if (borderColor != null) {
                Modifier.border(1.dp, borderColor, shape)
            } else {
                Modifier.border(0.6.dp, c.cardBorder.copy(alpha = 0.6f), shape)
            },
        )
    Box(modifier = bubbleModifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(shape),
            )
        } else {
            Text(
                text = fallbackText.trim().take(1).uppercase().ifBlank { "#" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = c.accent,
            )
        }
    }
}
