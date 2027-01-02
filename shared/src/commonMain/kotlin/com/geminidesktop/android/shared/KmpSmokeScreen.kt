package com.geminidesktop.android.shared

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geminidesktop.android.domain.protocol.SseParser
import com.geminidesktop.android.domain.protocol.ThinkTagParser
import com.geminidesktop.android.domain.protocol.UrlNormalizer
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppIdGenerator
import com.geminidesktop.android.domain.util.LenientJsonParser
import com.geminidesktop.android.domain.util.NumberFormatting
import com.geminidesktop.android.domain.util.optString

private data class SmokeCheckItem(
    val title: String,
    val detail: String,
    val passed: Boolean
)

private fun runSharedSmokeChecks(runId: Int): List<SmokeCheckItem> {
    val uuid = AppIdGenerator.randomUuid()
    val uuidOk = uuid.length == 36 && uuid.count { it == '-' } == 4

    val sample = "Gemini KMP #$runId 中文"
    val b64RoundTrip = AppBase64.decode(AppBase64.encodeToString(sample.encodeToByteArray())).decodeToString()
    val b64Ok = b64RoundTrip == sample

    val formattedSize = NumberFormatting.formatFileSize(1_572_864L)
    val formatOk = formattedSize == "1.5 MB" && NumberFormatting.formatDecimal(0.75f, 2) == "0.75"

    val parsedJson = LenientJsonParser.parseObjectOrNull("""{"status":"ok","engine":"kmp"}""")
    val jsonOk = parsedJson?.optString("status") == "ok"

    val normalizedUrl = UrlNormalizer.normalizeOpenAiBaseUrl("https://api.example.com/v1/")
    val urlOk = normalizedUrl == "https://api.example.com/v1"

    val thinkParser = ThinkTagParser()
    val thinkEvents = listOf(thinkParser.feed("<think>reasoning</think>final"), thinkParser.flush())
    val thinkText = thinkEvents.joinToString("") { it.thinkingDelta }
    val contentText = thinkEvents.joinToString("") { it.textDelta }
    val thinkOk = thinkText == "reasoning" && contentText == "final"

    val sseParser = SseParser()
    val ssePayloads = sseParser.feed("data: {\"ok\":true}\n\n") + sseParser.flush()
    val sseOk = ssePayloads.size == 1 && ssePayloads.first().data == """{"ok":true}"""

    return listOf(
        SmokeCheckItem("AppIdGenerator (kotlin.uuid)", uuid.take(18) + "...", uuidOk),
        SmokeCheckItem("AppBase64 (UTF-8 编解码)", b64RoundTrip, b64Ok),
        SmokeCheckItem("NumberFormatting (纯 Kotlin)", formattedSize, formatOk),
        SmokeCheckItem("LenientJsonParser (kotlinx.serialization)", parsedJson?.optString("engine").orEmpty(), jsonOk),
        SmokeCheckItem("UrlNormalizer (协议规范化)", normalizedUrl, urlOk),
        SmokeCheckItem("ThinkTagParser (思考标签流)", "$thinkText -> $contentText", thinkOk),
        SmokeCheckItem("SseParser (SSE 事件分帧)", ssePayloads.firstOrNull()?.data.orEmpty(), sseOk)
    )
}

/**
 * Phase 1A Walking Skeleton smoke-test screen rendered inside Compose Multiplatform
 * (used by `MainViewController()` on iOS to validate end-to-end KMP + Skiko + unsigned IPA).
 */
@Composable
fun KmpSmokeScreen(
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val colorScheme = remember(isDark) {
        if (isDark) {
            darkColorScheme(
                primary = Color(0xFF8AB4F8),
                background = Color(0xFF131314),
                surface = Color(0xFF1E1F20),
                onBackground = Color(0xFFE3E3E3),
                onSurface = Color(0xFFE3E3E3)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF1A73E8),
                background = Color(0xFFFDFBF7),
                surface = Color(0xFFF3EFE6),
                onBackground = Color(0xFF1F1F1F),
                onSurface = Color(0xFF1F1F1F)
            )
        }
    }

    var runCount by remember { mutableIntStateOf(1) }
    val platform = remember { currentPlatformName() }
    val checks = remember(runCount) { runSharedSmokeChecks(runCount) }
    val allPassed = checks.all { it.passed }

    MaterialTheme(colorScheme = colorScheme) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Gemini KMP Walking Skeleton",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (allPassed) "Status: ALL SHARED CHECKS PASSED" else "Status: CHECK FAILED",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (allPassed) Color(0xFF1E8E3E) else Color(0xFFD93025)
                        )
                        Text(
                            text = "Platform: $platform",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Phase 1A · Compose Multiplatform + Shared.framework (Static)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = ":shared 模块实时自检 (#$runCount)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        checks.forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                    )
                                }
                                Text(
                                    text = if (item.passed) "PASS" else "FAIL",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (item.passed) Color(0xFF1E8E3E) else Color(0xFFD93025)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { runCount++ },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "重新运行 :shared 自检 (第 ${runCount + 1} 次)")
                }
            }
        }
    }
}
