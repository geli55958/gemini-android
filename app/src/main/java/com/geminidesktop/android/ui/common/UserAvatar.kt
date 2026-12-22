package com.geminidesktop.android.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.data.files.AvatarImageCodec
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun UserAvatar(
    displayName: String,
    avatarDataUrl: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    fallbackFontSize: TextUnit = (size.value * 0.42f).sp,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null
) {
    val colors = GeminiTheme.colors
    val cachedBitmap = remember(avatarDataUrl) {
        AvatarImageCodec.getCachedImageBitmap(avatarDataUrl)
    }
    val asyncDecoded by produceState<Pair<String?, ImageBitmap?>>(
        initialValue = avatarDataUrl to cachedBitmap,
        key1 = avatarDataUrl
    ) {
        value = if (avatarDataUrl.isNullOrBlank()) {
            avatarDataUrl to null
        } else if (cachedBitmap != null) {
            avatarDataUrl to cachedBitmap
        } else {
            val decoded = withContext(Dispatchers.Default) {
                AvatarImageCodec.decodeImageBitmap(avatarDataUrl)
            }
            avatarDataUrl to decoded
        }
    }

    val activeBitmap: ImageBitmap? = when {
        avatarDataUrl.isNullOrBlank() -> null
        cachedBitmap != null -> cachedBitmap
        asyncDecoded.first == avatarDataUrl -> asyncDecoded.second
        else -> null
    }

    val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.bgSurfaceActive)
            .then(
                if (activeBitmap != null) {
                    Modifier.border(
                        width = 0.75.dp,
                        color = colors.borderDefault.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = onClickLabel,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (activeBitmap != null) {
            Image(
                bitmap = activeBitmap,
                contentDescription = if (onClick == null) "用户头像" else null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = initial,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = fallbackFontSize,
                    fontWeight = FontWeight.SemiBold
                ),
                color = colors.accentPrimary
            )
        }
    }
}
