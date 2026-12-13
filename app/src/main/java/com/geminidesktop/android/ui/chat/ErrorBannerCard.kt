package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiTheme

enum class ChatErrorCategory {
    AUTH,
    RATE_LIMIT,
    MODEL_NOT_FOUND,
    NETWORK_OR_SERVER,
    PARSE_ERROR,
    UNKNOWN
}

data class ClassifiedChatError(
    val category: ChatErrorCategory,
    val title: String,
    val hint: String,
    val rawDetail: String?
)

/**
 * Classifies HTTP status codes and provider error strings into actionable Chinese guidance.
 */
fun classifyChatError(
    errorMessage: String?,
    statusCode: Int? = null
): ClassifiedChatError {
    val raw = errorMessage?.trim().orEmpty()
    val upper = raw.uppercase()

    return when {
        statusCode == 401 || statusCode == 403 ||
            upper.contains("401") ||
            upper.contains("PROVIDER_AUTH_ERROR") ||
            upper.contains("API_KEY_INVALID") ||
            upper.contains("INVALID_API_KEY") ||
            upper.contains("UNAUTHORIZED") ||
            upper.contains("PERMISSION_DENIED") -> ClassifiedChatError(
            category = ChatErrorCategory.AUTH,
            title = "API 密钥无效或权限不足",
            hint = "请检查设置中的 API 密钥是否正确，并确认该密钥具备当前模型的访问权限。",
            rawDetail = raw.ifBlank { null }
        )

        statusCode == 429 ||
            upper.contains("429") ||
            upper.contains("PROVIDER_RATE_LIMIT") ||
            upper.contains("RESOURCE_EXHAUSTED") ||
            upper.contains("RATE_LIMIT") ||
            upper.contains("RATE LIMIT") ||
            upper.contains("QUOTA") -> ClassifiedChatError(
            category = ChatErrorCategory.RATE_LIMIT,
            title = "请求过于频繁或额度不足",
            hint = "已触发接口速率限制或账户配额耗尽，请稍后重试或切换其他模型。",
            rawDetail = raw.ifBlank { null }
        )

        statusCode == 404 ||
            upper.contains("404") ||
            upper.contains("MODEL_NOT_FOUND") ||
            upper.contains("NOT FOUND") -> ClassifiedChatError(
            category = ChatErrorCategory.MODEL_NOT_FOUND,
            title = "接口地址或模型 ID 不存在",
            hint = "请核对 API Base URL 与所选模型 ID 是否匹配。",
            rawDetail = raw.ifBlank { null }
        )

        (statusCode != null && statusCode in 500..599) ||
            upper.contains("PROVIDER_NETWORK_ERROR") ||
            upper.contains("500") || upper.contains("502") || upper.contains("503") || upper.contains("504") ||
            upper.contains("TIMEOUT") ||
            upper.contains("TIMED OUT") ||
            upper.contains("UNKNOWNHOST") ||
            upper.contains("UNABLE TO RESOLVE HOST") ||
            upper.contains("CONNECTEXCEPTION") ||
            upper.contains("NETWORK") -> ClassifiedChatError(
            category = ChatErrorCategory.NETWORK_OR_SERVER,
            title = "无法连接到模型服务",
            hint = "请检查网络连接、代理设置或服务商接口状态后重试。",
            rawDetail = raw.ifBlank { null }
        )

        upper.contains("PARSE_ERROR") ||
            upper.contains("SERIALIZATION") ||
            upper.contains("JSONDECODING") ||
            upper.contains("MALFORMED JSON") -> ClassifiedChatError(
            category = ChatErrorCategory.PARSE_ERROR,
            title = "响应数据解析失败",
            hint = "服务商返回了非预期的数据格式，请检查接口兼容性或稍后重试。",
            rawDetail = raw.ifBlank { null }
        )

        else -> ClassifiedChatError(
            category = ChatErrorCategory.UNKNOWN,
            title = "请求未能完成",
            hint = "发生未知错误，请重试或前往设置检查 API 配置。",
            rawDetail = raw.ifBlank { null }
        )
    }
}

/**
 * Actionable Chinese error banner card with Retry (`重试`) and Go to Settings (`前往设置`).
 */
@Composable
fun ErrorBannerCard(
    errorMessage: String?,
    statusCode: Int? = null,
    onRetry: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val classified = remember(errorMessage, statusCode) {
        classifyChatError(errorMessage = errorMessage, statusCode = statusCode)
    }

    val shape = RoundedCornerShape(16.dp)
    val bgTint = colors.statusDanger.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
    val borderTint = colors.statusDanger.copy(alpha = if (colors.isDark) 0.35f else 0.25f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgTint)
            .border(1.dp, borderTint, shape)
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = colors.statusDanger,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = classified.title,
                color = colors.statusDanger,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = classified.hint,
            color = colors.textPrimary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )

        if (!classified.rawDetail.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = classified.rawDetail,
                color = colors.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (onRetry != null || onOpenSettings != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onRetry != null) {
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.statusDanger,
                            contentColor = if (colors.isDark) colors.bgCanvas else androidx.compose.ui.graphics.Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "重试",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (onOpenSettings != null) {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(20.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = SolidColor(borderTint)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = colors.textPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "前往设置",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
