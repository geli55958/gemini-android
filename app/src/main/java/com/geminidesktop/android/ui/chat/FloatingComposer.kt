package com.geminidesktop.android.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geminidesktop.android.ui.theme.GeminiTheme

private val SendTonalBgLight = Color(0xFFDCEBFC)
private val SendTonalIconLight = Color(0xFF1A73E8)

/**
 * Floating elevated composer pill (1:1 with Reference Images 3 & 5):
 * - Pure #FFFFFF (Light) / #1E1F20 (Dark) elevated card with RoundedCornerShape(32.dp)
 * - Smooth IME lift via `navigationBarsPadding()` + `imePadding()`
 * - Optional top [attachmentStrip] slot inside the pill
 * - Left: `+` attach button (44dp target)
 * - Center: Expanding multi-line `BasicTextField` (1..5 lines, placeholder `问问 Gemini`)
 * - Right: 42dp circular Send / Stop button (`ArrowUp` when ready, `Stop` square when streaming)
 * - Zero voice microphone, Gemini Live waveform, or screen share buttons.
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
    placeholder: String = "问问 Gemini",
    sendOnEnter: Boolean = false,
    topBarContent: (@Composable () -> Unit)? = null,
    attachmentStrip: (@Composable () -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val composerShape = RoundedCornerShape(32.dp)
    val shadowTint = if (colors.isDark) Color.Black else Color(0xFF3882D6)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)
    ) {
        if (topBarContent != null) {
            Box(modifier = Modifier.padding(bottom = 8.dp)) {
                topBarContent()
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (colors.isDark) 4.dp else 8.dp,
                    shape = composerShape,
                    ambientColor = shadowTint.copy(alpha = 0.22f),
                    spotColor = shadowTint.copy(alpha = 0.28f)
                ),
            shape = composerShape,
            color = colors.bgSurface,
            border = BorderStroke(
                width = 1.dp,
                color = if (colors.isDark) colors.borderSubtle else Color(0x140F172A)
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
                    // Left '+' attach button (44dp touch target)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "添加附件",
                                onClick = onAttachClick
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "添加附件",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    // Expanding multi-line input (1..5 lines)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp),
                                color = colors.textSecondary
                            )
                        }
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                color = colors.textPrimary
                            ),
                            cursorBrush = SolidColor(colors.accentPrimary),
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
                            )
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Right 42dp circular Send / Stop button
                    val actionBgColor = when {
                        isStreaming -> colors.textPrimary
                        canSend -> if (colors.isDark) colors.bgSurfaceActive else SendTonalBgLight
                        else -> colors.bgSurfaceTonal
                    }
                    val actionIconColor = when {
                        isStreaming -> colors.bgSurface
                        canSend -> if (colors.isDark) colors.accentPrimary else SendTonalIconLight
                        else -> colors.textTertiary
                    }

                    Box(
                        modifier = Modifier
                            .size(42.dp)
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
                            contentDescription = if (isStreaming) "停止生成" else "发送",
                            tint = actionIconColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
