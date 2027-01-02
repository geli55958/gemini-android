package com.geminidesktop.android

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Scope guardrail test: scans all `.kt` and `.xml` files under `app/src/main/`
 * and asserts ZERO banned UI string literals are present.
 *
 * Note: specifically checks string literals (and XML text/attributes) rather than
 * Compose's `Canvas(...)` composable identifier.
 */
class ScopeGuardrailTest {

    private val bannedLiterals = listOf(
        "任务模式",
        "对话 | 任务",
        "聊天 | 任务",
        "内容库",
        "已排定",
        "已安排",
        "学生",
        "更多",
        "生成图片",
        "生成视频",
        "创作音乐",
        "Canvas",
        "共享屏幕"
    )

    private val kotlinStringLiteralRegex = Regex("""\"\"\"[\s\S]*?\"\"\"|\"(?:\\.|[^\"\\\r\n])*\" """)

    private fun resolveSourceDirs(): List<File> {
        val appDir = listOf(File("src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main from working dir: ${File(".").absolutePath}")
        val sharedDir = listOf(
            File("../shared/src/commonMain"),
            File("shared/src/commonMain")
        ).firstOrNull { it.isDirectory }
        return listOfNotNull(appDir, sharedDir)
    }

    @Test
    fun mainSources_containZeroBannedUiStringLiterals() {
        val sourceDirs = resolveSourceDirs()
        val sourceFiles = sourceDirs.flatMap { dir ->
            dir.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
                .map { dir to it }
                .toList()
        }

        assertTrue("Expected to scan at least 1 source file across ${sourceDirs.map { it.absolutePath }}", sourceFiles.isNotEmpty())

        val violations = mutableListOf<String>()
        val ktLiteralPattern = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\r\\n])*\"")

        for ((rootDir, file) in sourceFiles) {
            val content = file.readText(Charsets.UTF_8)
            val relativePath = file.relativeTo(rootDir).path.replace('\\', '/')

            if (file.extension == "kt") {
                for (match in ktLiteralPattern.findAll(content)) {
                    val literal = match.value
                    for (banned in bannedLiterals) {
                        if (literal.contains(banned)) {
                            val line = content.substring(0, match.range.first).count { it == '\n' } + 1
                            violations += "$relativePath:$line contains banned literal \"$banned\" in $literal"
                        }
                    }
                }
            } else {
                // XML files: check full text (string resources, labels, etc.)
                content.lines().forEachIndexed { idx, lineText ->
                    for (banned in bannedLiterals) {
                        if (lineText.contains(banned)) {
                            violations += "$relativePath:${idx + 1} contains banned text \"$banned\""
                        }
                    }
                }
            }
        }

        assertTrue(
            "Found ${violations.size} banned UI string literal violation(s):\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }
}
