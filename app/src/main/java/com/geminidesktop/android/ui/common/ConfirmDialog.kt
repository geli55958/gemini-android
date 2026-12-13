package com.geminidesktop.android.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.ui.theme.GeminiTheme

/**
 * Material 3 confirmation dialog for destructive or high-impact actions
 * (delete conversation, delete notebook, clear all data).
 *
 * Supports optional danger styling ([destructive]) and an optional typed-confirmation
 * guard ([requireConfirmText]) that disables confirmation until the user types the exact phrase.
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmText: String = "确认",
    cancelText: String = "取消",
    destructive: Boolean = false,
    requireConfirmText: String? = null
) {
    val colors = GeminiTheme.colors
    var typedText by remember(requireConfirmText) { mutableStateOf("") }
    val canConfirm = requireConfirmText.isNullOrEmpty() || typedText.trim() == requireConfirmText.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.bgSurfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )

                if (!requireConfirmText.isNullOrEmpty()) {
                    OutlinedTextField(
                        value = typedText,
                        onValueChange = { typedText = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        placeholder = {
                            Text(
                                text = "请输入「$requireConfirmText」以确认",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textTertiary
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = if (destructive) colors.statusDanger else colors.accentPrimary,
                            unfocusedBorderColor = colors.borderDefault,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            cursorColor = if (destructive) colors.statusDanger else colors.accentPrimary
                        )
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = cancelText,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary
                )
            }
        },
        confirmButton = {
            if (destructive) {
                val dangerOnColor = if (colors.isDark) Color(0xFF601410) else Color.White
                Button(
                    onClick = onConfirm,
                    enabled = canConfirm,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.statusDanger,
                        contentColor = dangerOnColor,
                        disabledContainerColor = colors.statusDanger.copy(alpha = 0.32f),
                        disabledContentColor = dangerOnColor.copy(alpha = 0.6f)
                    )
                ) {
                    Text(
                        text = confirmText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                TextButton(
                    onClick = onConfirm,
                    enabled = canConfirm
                ) {
                    Text(
                        text = confirmText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (canConfirm) colors.accentPrimary else colors.textTertiary
                    )
                }
            }
        }
    )
}
