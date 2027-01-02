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
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.PlatformLock
import com.geminidesktop.android.ui.theme.GeminiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cross-platform data-URL decoder and bounded LRU cache for user avatar [ImageBitmap]s.
 */
internal object SharedAvatarBitmapCache {
    private const val MAX_DECODED_BYTES: Int = 2 * 1024 * 1024
    private const val CACHE_CAPACITY: Int = 4

    private val lock = PlatformLock()
    private val cache = LinkedHashMap<String, ImageBitmap>()

    fun getCached(avatarDataUrl: String?): ImageBitmap? {
        if (avatarDataUrl.isNullOrBlank()) return null
        return lock.withLock {
            val hit = cache.remove(avatarDataUrl) ?: return@withLock null
            cache[avatarDataUrl] = hit
            hit
        }
    }

    fun decodeAndCache(avatarDataUrl: String?): ImageBitmap? {
        if (avatarDataUrl.isNullOrBlank()) return null
        getCached(avatarDataUrl)?.let { return it }

        val bytes = decodeDataUrlBytes(avatarDataUrl) ?: return null
        val bitmap = decodeImageBitmap(bytes) ?: return null
        lock.withLock {
            cache.remove(avatarDataUrl)
            cache[avatarDataUrl] = bitmap
            while (cache.size > CACHE_CAPACITY) {
                val eldestKey = cache.keys.firstOrNull() ?: break
                cache.remove(eldestKey)
            }
        }
        return bitmap
    }

    private fun decodeDataUrlBytes(dataUrl: String): ByteArray? {
        val commaIndex = dataUrl.indexOf(',')
        if (commaIndex <= 0 || commaIndex >= dataUrl.lastIndex) return null

        val header = dataUrl.substring(0, commaIndex).trim().lowercase()
        if (!header.startsWith("data:image/") || !header.endsWith(";base64")) {
            return null
        }

        val payload = dataUrl.substring(commaIndex + 1).filterNot { it.isWhitespace() }
        val bytes = runCatching { AppBase64.decode(payload) }.getOrNull() ?: return null
        if (bytes.isEmpty() || bytes.size > MAX_DECODED_BYTES) {
            return null
        }
        return bytes
    }
}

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
        SharedAvatarBitmapCache.getCached(avatarDataUrl)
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
                SharedAvatarBitmapCache.decodeAndCache(avatarDataUrl)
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
