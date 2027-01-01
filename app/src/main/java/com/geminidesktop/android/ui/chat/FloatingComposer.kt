package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.common.ClaudePlusIcon
import com.geminidesktop.android.ui.common.SoftShadowLayer
import com.geminidesktop.android.ui.common.softDiffusedShadow
import com.geminidesktop.android.ui.theme.GeminiTheme

private val LightComposerBorderColor = Color(0x12000000)
internal val LightComposerPlaceholderColor = Color(0xFF70706C)
internal val DarkComposerPlaceholderColor = Color(0xFF8E8E89)

private val LightComposerShadowLayers = listOf(
    SoftShadowLayer(blur = 22.dp, offsetY = 4.dp, alpha = 0.07f),
    SoftShadowLayer(blur = 6.dp, offsetY = 1.dp, alpha = 0.04f)
)

private val DarkComposerShadowLayers = listOf(
    SoftShadowLayer(blur = 14.dp, offsetY = 3.dp, alpha = 0.20f)
)

/**
 * Elevated floating capsule composer (Claude Android floating-jade aesthetic):
 * - Surface: `bgSurfaceElevated` with subtle neutral `0.5.dp` hairline border (never colored on focus)
 * - Soft dual-layer diffused shadow via `Paint.setShadowLayer` (no harsh Compose `Modifier.shadow`)
 * - Left: `+` attach button (40dp target)
 * - Center: Expanding multi-line `BasicTextField` (1..5 lines) with neutral `textPrimary` cursor
 *   and model-linked AppFontFamily 17sp placeholder centered vertically with the cursor
 * - Right: 40dp circular Send/Stop button
 */
@Composable
fun FloatingComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttachClick: () -> Unit,
    isStreaming: Boolean,
    canSend: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "向 AI 提问",
    sendOnEnter: Boolean = false,
    applyInsets: Boolean = true,
    topBarContent: (@Composable () -> Unit)? = null,
    attachmentStrip: (@Composable () -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val bodyFontFamily = GeminiTheme.bodyFontFamily
    val composerShape = remember { RoundedCornerShape(30.dp) }
    val borderColor = if (colors.isDark) colors.borderDefault else LightComposerBorderColor
    val placeholderColor = if (colors.isDark) DarkComposerPlaceholderColor else LightComposerPlaceholderColor
    val shadowLayers = if (colors.isDark) DarkComposerShadowLayers else LightComposerShadowLayers

    val inputTextStyle = remember(colors.textPrimary, bodyFontFamily) {
        TextStyle(
            fontFamily = bodyFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 17.sp,
            lineHeight = 23.sp,
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.None
            ),
            color = colors.textPrimary
        )
    }

    val containerModifier = modifier
        .fillMaxWidth()
        .then(
            if (applyInsets) {
                Modifier
                    .navigationBarsPadding()
                    .imePadding()
            } else {
                Modifier
            }
        )
        .padding(start = 20.dp, end = 20.dp, top = 0.dp, bottom = 12.dp)

    Column(modifier = containerModifier) {
        if (topBarContent != null) {
            Box(modifier = Modifier.padding(bottom = 8.dp)) {
                topBarContent()
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .softDiffusedShadow(
                    shape = composerShape,
                    fillColor = colors.bgSurfaceElevated,
                    layers = shadowLayers
                ),
            shape = composerShape,
            color = colors.bgSurfaceElevated,
            shadowElevation = 0.dp,
            border = BorderStroke(
                width = 0.5.dp,
                color = borderColor
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                if (attachmentStrip != null) {
                    attachmentStrip()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    // Left '+' attach button
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.bgUserBubble)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "添加附件",
                                onClick = onAttachClick
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        ClaudePlusIcon(
                            tint = colors.textPrimary,
                            modifier = Modifier.size(17.dp),
                            strokeWidth = 1.5.dp
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Expanding multi-line input (1..5 lines), centered vertically with 40dp buttons
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                        textStyle = inputTextStyle,
                        cursorBrush = SolidColor(colors.textPrimary),
                        minLines = 1,
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = if (sendOnEnter) ImeAction.Send else ImeAction.Default
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (canSend && !isStreaming) onSend()
                            }
                        ),
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 40.dp)
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (value.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = inputTextStyle.copy(color = placeholderColor),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    // Right 40dp circular accent Send / Stop button
                    val actionBgColor = when {
                        isStreaming || canSend -> colors.accentPrimary
                        else -> colors.bgSurfaceTonal
                    }
                    val actionIconColor = when {
                        isStreaming || canSend -> colors.accentFg
                        else -> colors.textTertiary
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(actionBgColor)
                            .clickable(
                                enabled = isStreaming || canSend,
                                role = Role.Button,
                                onClickLabel = if (isStreaming) "停止生成" else "发送消息",
                                onClick = {
                                    if (isStreaming) onStop() else if (canSend) onSend()
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                            contentDescription = if (isStreaming) "停止生成" else "发送消息",
                            tint = actionIconColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
