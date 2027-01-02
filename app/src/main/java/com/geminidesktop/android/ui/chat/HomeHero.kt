package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.common.AppBrandMark
import com.geminidesktop.android.ui.theme.GeminiTheme

internal fun resolveHomeGreetingText(displayName: String): String {
    val trimmedName = displayName.trim()
    return if (trimmedName.isNotEmpty() && trimmedName != "Gemini 用户") {
        "${trimmedName}，今天有什么安排？"
    } else {
        "需要我为你做些什么？"
    }
}

internal fun homeGreetingTextStyle(
    baseStyle: TextStyle,
    bodyFontFamily: FontFamily
): TextStyle = baseStyle.copy(
    fontFamily = bodyFontFamily,
    fontSize = 24.sp,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.3.sp,
    lineHeight = 32.sp
)

/**
 * Full-height Home empty state hero:
 * - Centered transparent app brand mark (no white rounded backing box) + 16dp gap + 24sp Normal greeting
 * - Subtle unconfigured API pill ONLY when `!hasConfiguredProvider`
 */
@Composable
fun HomeHero(
    displayName: String,
    hasConfiguredProvider: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GeminiTheme.colors
    val bodyFontFamily = GeminiTheme.bodyFontFamily
    val greetingText = resolveHomeGreetingText(displayName)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AppBrandMark(size = 52.dp)

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = greetingText,
                style = homeGreetingTextStyle(
                    baseStyle = MaterialTheme.typography.displaySmall,
                    bodyFontFamily = bodyFontFamily
                ),
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )

            if (!hasConfiguredProvider) {
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.bgSurfaceTonal.copy(alpha = 0.9f))
                        .border(
                            width = 1.dp,
                            color = colors.borderSubtle,
                            shape = RoundedCornerShape(20.dp)
                        )
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "前往设置配置 API 密钥",
                            onClick = onOpenSettings
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "尚未配置 API 密钥 · 前往设置",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = bodyFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}
