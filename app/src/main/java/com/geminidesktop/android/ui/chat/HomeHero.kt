package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.R
import com.geminidesktop.android.domain.model.GlowIntensity
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Modifier that renders the signature 2026 Gemini Android bottom sky-blue radial ambient glow
 * (Light: #C5E3FB -> #DCEEFD -> transparent; Dark: subtle midnight-blue radial glow),
 * respecting [GlowIntensity.STANDARD], [GlowIntensity.SOFT], and [GlowIntensity.OFF].
 */
fun Modifier.geminiAmbientGlow(
    glowIntensity: GlowIntensity,
    isDark: Boolean,
    coreColor: Color,
    midColor: Color,
    edgeColor: Color
): Modifier = if (glowIntensity == GlowIntensity.OFF) {
    this
} else {
    val alphaScale = when (glowIntensity) {
        GlowIntensity.STANDARD -> 1f
        GlowIntensity.SOFT -> 0.52f
        GlowIntensity.OFF -> 0f
    }
    this.drawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawBehind

        val glowCenter = Offset(x = w * 0.5f, y = h * 1.02f)
        val primaryRadius = maxOf(w * 0.95f, h * 0.46f)

        // Wide outer feather ring
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to coreColor.copy(alpha = (coreColor.alpha * alphaScale).coerceIn(0f, 1f)),
                    0.42f to midColor.copy(alpha = (midColor.alpha * alphaScale).coerceIn(0f, 1f)),
                    0.82f to edgeColor.copy(alpha = 0f),
                    1.0f to Color.Transparent
                ),
                center = glowCenter,
                radius = primaryRadius
            )
        )

        // Concentrated lower-center luminous bloom directly behind the floating composer
        val bloomColor = if (isDark) Color(0x243186FF) else Color(0xB8C5E3FB)
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to bloomColor.copy(alpha = (bloomColor.alpha * alphaScale).coerceIn(0f, 1f)),
                    0.55f to midColor.copy(alpha = (midColor.alpha * 0.65f * alphaScale).coerceIn(0f, 1f)),
                    1.0f to Color.Transparent
                ),
                center = Offset(x = w * 0.5f, y = h * 0.96f),
                radius = maxOf(w * 0.68f, h * 0.28f)
            )
        )
    }
}

/**
 * Full-height Home empty state hero (1:1 with Reference Images 3 & 5):
 * - Signature bottom sky-blue radial ambient glow (respects [GlowIntensity])
 * - Centered upper-middle 64dp app logo icon + 16dp gap + 28sp Regular greeting
 * - Subtle unconfigured API pill ONLY when `!hasConfiguredProvider`
 * - Zero `聊天 | 任务` or `对话 | 任务` toggle pill.
 */
@Composable
fun HomeHero(
    displayName: String,
    hasConfiguredProvider: Boolean,
    glowIntensity: GlowIntensity,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    drawAmbientGlow: Boolean = false
) {
    val colors = GeminiTheme.colors
    val trimmedName = displayName.trim()
    val greetingText = if (trimmedName.isNotEmpty() && trimmedName != "Gemini 用户") {
        "${trimmedName}，今天有什么安排？"
    } else {
        "需要我为你做些什么？"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (drawAmbientGlow) {
                    Modifier
                        .background(colors.bgCanvas)
                        .geminiAmbientGlow(
                            glowIntensity = glowIntensity,
                            isDark = colors.isDark,
                            coreColor = colors.glowBottomCore,
                            midColor = colors.glowBottomMid,
                            edgeColor = colors.glowBottomEdge
                        )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_home_logo),
                contentDescription = null,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(15.dp)),
                contentScale = ContentScale.Fit
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = greetingText,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 36.sp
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
