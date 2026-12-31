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

private val SendSolidInkLight = Color(0xFF1A1A1C)
private val SendSolidInkDark = Color(0xFFF2F2F4)

/**
 * Claude-style elevated floating capsule composer:
 * - RoundedCornerShape(28.dp), neutral diffused shadow, subtle hairline border
 * - Left: `+` attach button (40dp target)
 * - Center: Expanding multi-line `BasicTextField` (1..5 lines)
 * - Right: 40dp circular solid dark primary Send/Stop button
 * - Optional [applyInsets] lets callers manage `navigationBarsPadding().imePadding()` once on an
 *   enclosing transparent floating overlay container.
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
    applyInsets: Boolean = true,
    topBarContent: (@Composable () -> Unit)? = null,
    attachmentStrip: (@Composable () -> Unit)? = null
) {
    val colors = GeminiTheme.colors
    val composerShape = RoundedCornerShape(30.dp)
    val shadowAmbient = Color.Black.copy(alpha = if (colors.isDark) 0.40f else 0.14f)
    val shadowSpot = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.18f)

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
                .shadow(
                    elevation = if (colors.isDark) 6.dp else 10.dp,
                    shape = composerShape,
                    ambientColor = shadowAmbient,
                    spotColor = shadowSpot
                ),
            shape = composerShape,
            color = colors.bgFloatingPill,
            border = BorderStroke(
                width = 0.8.dp,
                color = colors.borderDefault.copy(alpha = 0.7f)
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
                    // Left '+' attach button (40dp target)
                    Box(
                        modifier = Modifier
                            .size(40.dp)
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
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(2.dp))

                    // Expanding multi-line input (1..5 lines)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp),
                                color = colors.textTertiary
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

                    // Right 40dp circular Send / Stop button (solid dark ink when active)
                    val actionBgColor = when {
                        isStreaming || canSend -> if (colors.isDark) SendSolidInkDark else SendSolidInkLight
                        else -> colors.bgSurfaceTonal
                    }
                    val actionIconColor = when {
                        isStreaming || canSend -> if (colors.isDark) SendSolidInkLight else Color.White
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
