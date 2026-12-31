# Claude UI 对齐、自定义模型名、无框可选公式与字号滑条 — 详细执行规划

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (recommended) or `superpowers:executing-plans` to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 严格对照同机 Claude Android 界面，完成顶部栏与全界面按钮尺寸对齐、自定义模型显示名、用户提示词长按菜单、无底框且支持原生框选复制 LaTeX 源码的限宽公式渲染、去除全部思考/响应秒数显示、输入框与用户气泡改短改粗、以及 14.5~17sp（步进 0.5）正文字号滑条。

**Architecture:** 全部改动保持在现有 Jetpack Compose + MVVM + `LocalRepository` 架构内，不引入新第三方依赖。模型自定义名称与字号滑条通过向后兼容的可空字段扩展 `ModelConfig` 与 `AppSettings`；块级/行内公式的原生选中与完整 LaTeX 复制通过在 `MarkdownRenderer` 的 `SelectionContainer` 内使用单字符私用区哨兵（PUA `U+E100 + idx`）的 `InlineTextContent`，并在外层同时代理 Compose 1.8 的 `LocalClipboard` 与 `LocalClipboardManager` 在复制时还原为 `$$...$$` / `$...$` 实现。

**Architecture Diagram:**

```mermaid
graph TD
    subgraph "UI Layer (Compose)"
        TopBar[TopChatBar.kt<br/>46dp buttons, 18.5sp model name, Claude icons]
        Picker[ModelPickerSheet.kt<br/>Inline model rename dialog]
        UserBubble[UserMessageBubble.kt<br/>Plump capsule + Long-press menu]
        Thinking[ThinkingPanel.kt & AssistantMessageCard.kt<br/>No seconds / no latency readout]
        Markdown[MarkdownRenderer.kt + LatexMathRenderer.kt<br/>Transparent selectable math + PUA clipboard proxy]
        Composer[FloatingComposer.kt & ScrollToBottomFab.kt<br/>Shorter/thicker 60dp capsule, 42dp FAB]
        Settings[AppearanceSettingsSection.kt & ProviderFormSheet.kt<br/>14.5~17sp Slider + Model rename]
    end

    subgraph "State & Domain"
        ChatVM[ChatViewModel.kt<br/>renameModel + effectiveDisplayName]
        SettingsVM[SettingsViewModel.kt<br/>updateBodyFontSizeSp]
        Models[ProviderModels.kt & SettingsModels.kt<br/>customDisplayName + bodyFontSizeSp]
        Theme[Theme.kt & Type.kt<br/>Dynamic bodyFontSizeSp typography]
    end

    TopBar --> ChatVM
    Picker --> ChatVM
    Settings --> SettingsVM
    ChatVM --> Models
    SettingsVM --> Models
    Models --> Theme
    Theme --> Markdown
```

**Tech Stack:** Kotlin 2.4, Jetpack Compose BOM `2025.05.00` (Compose 1.8 / Material 3), CommonMark, JLaTeXMath-Android (`ru.noties:jlatexmath-android:0.2.0`), kotlinx.serialization, JUnit 4.

---

## Global Constraints

- **向后兼容**：不得破坏旧版 `settings.json`、`providers.json`、备份 JSON 反序列化以及现有全部单元测试（`ViewModelsTest`、`StorageAndVaultTest`、`ScopeGuardrailTest`、`MarkdownMathPreprocessorTest` 等）。
- **禁止词红线**：严禁在 `app/src/main/` 源码字符串字面量中引入 `ScopeGuardrailTest` 禁止的 UI 文案（如 `任务模式`、`更多`、`Canvas` 字符串字面量等）。
- **保留特性**：
  - **不添加** Claude 最底部的 4 图标导航栏。
  - 顶部右上角双拼胶囊右侧按钮**保留为用户头像**（点击进入设置），其余顶部按钮与图标严格对齐 Claude。
  - 保留 `GeminiColorTokens.bgMathBlock` 字段（`CnSourcesCard` 仍在使用），仅在公式渲染中不再使用它。
  - 保留 `MessageVersion.thinkingDurationMs` 与 `responseDurationMs` 数据字段，仅移除 UI 渲染。
- **验证要求**：每个任务完成后运行对应单元测试；全部完成后运行 `./gradlew testDebugUnitTest` 与 `./gradlew assembleDebug` 确认 0 错误。

## Review Focus

1. **公式长按选词截断**：若 `appendInlineContent` 的 `alternateText` 直接放长 LaTeX（含 `$`、`\`、空格），Android `BreakIterator` 会按词边界只选中 `"$"`。必须使用单字符 PUA 哨兵 + `LocalClipboard`/`LocalClipboardManager` 双重代理还原。
2. **拉取模型覆盖自定义名称**：在 `ProviderFormSheet` 点击「拉取模型」合并远端列表时，必须保留已有模型的 `customDisplayName`。
3. **长按用户气泡与文本选择冲突**：`UserMessageBubble` 气泡上不能保留常驻 `SelectionContainer`，否则会吞掉 `combinedClickable(onLongClick)`；局部选词通过长按菜单中的「选择文本」对话框实现。
4. **旧字号配置迁移**：旧用户 `settings.json` 无 `bodyFontSizeSp` 字段时，需按 `SM -> 14.5f`、`MD -> 15.5f`、`LG -> 17.0f` 迁移，并把非 0.5 步进或越界值钳制对齐到 `[14.5f, 17.0f]`。
5. **超宽公式不溢出且不破坏选中手柄**：使用 `BoxWithConstraints` 计算 `maxDisplayWidth = minOf(maxWidth, 340.dp)`，超宽公式等比缩放至 `maxDisplayWidth` 内，避免 `horizontalScroll` 截断原生选中手柄。

---

### Task 1: 顶部栏、底色与全部按钮尺寸严格对齐 Claude

**Files:**
- Modify: `app/src/main/java/com/geminidesktop/android/ui/theme/Color.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/TopChatBar.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/ScrollToBottomFab.kt`

**Exact Spec (同机 Claude 截图像素换算):**
1. **`Color.kt`**：`LightGeminiColors.bgBackdrop` 由 `Color(0xFFF3F3F5)` 改为 `Color(0xFFEFEFEF)`（Claude 实测 RGB `239,239,239`）。
2. **`TopChatBar.kt`**：
   - 顶部栏外层 `Row` 的 padding 从 `padding(horizontal = 14.dp, vertical = 10.dp)` 改为 `padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)`，使顶部灰底区域在白色圆角卡片上方明显向下多延伸一截（状态栏以下总高 `74.dp`）。
   - **左上角两条横线按钮**：
     - 圆形按钮尺寸由 `42.dp` 改为 **`46.dp`**。
     - 内部 `Canvas` 尺寸 `18.dp × 14.dp`（居中）：
       - 上线：从 `x = 0f` 到 `x = 18.dp.toPx()`
       - 下线：从 `x = 0f` 到 `x = 11.dp.toPx()`（与上线左对齐）
       - 两线中心垂直间距：`gap = 8.5.dp.toPx()`
       - 线宽：`strokeWidth = 1.8.dp.toPx()`，`StrokeCap.Round`
   - **中间模型名触发区**：
     - 模型名称字号从 `16.sp, FontWeight.Medium` 调大为 **`18.5.sp, FontWeight.SemiBold`**。
     - 思考档位标签（`thinkingMode.shortLabel()`）调为 `13.5.sp`，右侧下拉箭头 `18.dp`。
   - **右上角双拼胶囊**：
     - 左右两半均为 **`width(46.dp).height(46.dp)`**，中间 `spacedBy(2.dp)`，外侧圆角 `23.dp`，内侧圆角 `5.dp`（总宽 `94.dp`）。
     - **左半「新建对话」图标**：移除 `Icons.Outlined.Edit`，新增私有 `@Composable private fun ClaudeNewChatIcon(tint: Color, modifier: Modifier = Modifier)`，用 `Canvas` 绘制 Claude 同款「右上开口圆角方框 + 右上斜插画笔」（`19.5.dp`，线宽 `1.8.dp`，`StrokeCap.Round` + `StrokeJoin.Round`）。
     - **右半「头像 -> 设置」**：保留 `UserAvatar`，`size` 由 `28.dp` 调为 **`30.dp`**，`fallbackFontSize = 13.5.sp`；`showNewChatButton == false` 时单圆按钮也改为 **`46.dp`** + `UserAvatar(size = 30.dp)`。
3. **`ScrollToBottomFab.kt`**：
   - 圆形按钮尺寸由 `38.dp` 改为 **`42.dp`**，内部向下箭头由 `18.dp` 改为 **`20.dp`**。

- [ ] **Step 1:** 按上述精确数值修改 `Color.kt`、`TopChatBar.kt`、`ScrollToBottomFab.kt`。
- [ ] **Step 2:** 运行 `./gradlew assembleDebug` 验证编译通过。

---

### Task 2: 支持自定义模型显示名称（ModelConfig + ModelPickerSheet + ProviderFormSheet）

**Files:**
- Modify: `app/src/main/java/com/geminidesktop/android/domain/model/ProviderModels.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/viewmodel/ChatViewModel.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/ModelPickerSheet.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/settings/ProviderFormSheet.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/GeminiApp.kt`
- Test: `app/src/test/java/com/geminidesktop/android/ViewModelsTest.kt`

**Interfaces:**
- `ModelConfig`:
  - 新增 `val customDisplayName: String? = null`
  - 新增只读属性 `val effectiveDisplayName: String get() = customDisplayName?.trim()?.takeIf { it.isNotEmpty() } ?: displayName.trim().ifEmpty { id }`
- `ChatViewModel`:
  - `ChatUiState.activeModelDisplayName` 改为优先读取 `model?.effectiveDisplayName`
  - 新增方法 `fun renameModel(providerId: String, modelId: String, customDisplayName: String?)`：更新对应 `ProviderConfig` 中目标 `ModelConfig` 的 `customDisplayName`（空白则置 `null` 恢复默认），通过 `repository.saveProvider(updated)` 持久化并刷新 `_uiState`。

- [ ] **Step 1: 编写单元测试（`ViewModelsTest.kt`）**
  - 测试 `ModelConfig.effectiveDisplayName`：无自定义名返回 `displayName`，有自定义名返回 `customDisplayName`，清空后回退到 `displayName`。
  - 测试 `ChatViewModel.renameModel(...)`：重命名后 `uiState.value.activeModelDisplayName` 立即更新为自定义名称且持久化到 `LocalRepository`；传 `null` 或空白恢复默认名称；真实发送用的 `activeModelId` 保持不变。
- [ ] **Step 2: 实现 `ProviderModels.kt` 与 `ChatViewModel.kt`**
- [ ] **Step 3: 实现 `ModelPickerSheet.kt` 与 `GeminiApp.kt`**
  - `ModelPickerSheet` 新增可选回调 `onRenameModel: ((providerId: String, modelId: String, customDisplayName: String?) -> Unit)? = null`。
  - `ModelPickerRow` 显示 `model.effectiveDisplayName`（若 `effectiveDisplayName != model.id`，下方可展示一行极轻的 `11.sp` `colors.textTertiary` 原始型号 `model.id`）；右侧在选中勾号旁增加 `Icons.Outlined.Edit` 轻量按钮，点击弹出「修改模型名称」`AlertDialog`（展示原始型号、输入新显示名、提供「恢复默认」「取消」「保存」按钮）。
  - `GeminiApp.kt` 中将 `onRenameModel = { pId, mId, customName -> viewModel.renameModel(pId, mId, customName) }` 接入 `ModelPickerSheet`。
- [ ] **Step 4: 实现 `ProviderFormSheet.kt`**
  - 在「拉取模型」合并逻辑中，保留 `existing.customDisplayName`（`m.copy(enabled = existing.enabled, defaultThinkingMode = existing.defaultThinkingMode, customDisplayName = existing.customDisplayName)`）。
  - 手动添加模型区域支持同时填写可选「显示名称（可选）」或添加后直接点行尾编辑按钮改名。
  - 模型列表中每一行均显示 `model.effectiveDisplayName`（不同时在下方显示 `model.id`），并增加 `Icons.Outlined.Edit` 按钮弹出同样的「修改模型名称」对话框。
- [ ] **Step 5: 运行单元测试**
  - Run: `./gradlew testDebugUnitTest --tests "com.geminidesktop.android.ViewModelsTest"`
  - Expected: PASS

---

### Task 3: 用户消息气泡改短改粗、移除下方铅笔、改为长按 Claude 浮层菜单

**Files:**
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/UserMessageBubble.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/ChatThread.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/GeminiApp.kt`

**Exact Spec:**
1. **气泡尺寸与圆角（「包括输入的胶囊，对照着也改短一点，粗一点」）**：
   - `UserBubbleShape = RoundedCornerShape(24.dp)`（原 `22.dp`）
   - `widthIn(max = 276.dp)`（原 `316.dp`，整体更短）
   - `padding(horizontal = 18.dp, vertical = 14.dp)`（原 `16.dp / 11.dp`，单行高度约 `50.dp`，严格对齐 Claude 实测 `50.3.dp`）
2. **移除气泡下方铅笔图标**：
   - 删除原 `if (showEdit) { IconButton(...) }` 分支；下方仅在 `message.versions.size > 1 && onSwitchVersion != null` 时渲染 `VersionSwitcher`。
3. **长按弹出 Claude 同款菜单（对齐截图 5）**：
   - 气泡外层移除 `SelectionContainer`，使用 `@OptIn(ExperimentalFoundationApi::class)` 的 `Modifier.combinedClickable(onClick = {}, onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); showMenu = true })`。
   - 用 `Box` 包裹气泡与 `DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.bgFloatingPill, shadowElevation = 8.dp)`：
     1. 顶部时间戳文本：`SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(version.createdAt))`，`13.sp`，`colors.textTertiary`，内边距 `horizontal = 16.dp, vertical = 10.dp`（不可点击）。
     2. `HorizontalDivider(color = colors.borderSubtle)`
     3. `复制消息`（`Icons.Outlined.ContentCopy`）：调用 `onCopyMessage?.invoke(version.content)` 或回退 `clipboardManager.setText(AnnotatedString(version.content))`。
     4. `选择文本`（`Icons.Outlined.TextFields`）：打开一个干净的 `AlertDialog`（标题「选择文本」，正文为 `SelectionContainer { Text(version.content, style = MaterialTheme.typography.bodyLarge) }`，支持自由拖选局部文字，底部「关闭」按钮）。
     5. `编辑`（`Icons.Outlined.Edit`，仅在 `onEditSubmit != null && !isStreaming` 时显示）：设置 `draftText = version.content; isEditing = true`，进入原有内联编辑模式。
4. `ChatThread.kt` 与 `GeminiApp.kt`：透传可选 `onCopyUserMessage` 回调（可复用 `已复制到剪贴板` Snackbar 提示）。

- [ ] **Step 1:** 修改 `UserMessageBubble.kt`、`ChatThread.kt`、`GeminiApp.kt`。
- [ ] **Step 2:** 运行 `./gradlew assembleDebug` 确认无编译错误。

---

### Task 4: 矩阵/块级公式无底框、无复制按钮、限宽两矩阵、支持原生框选复制 LaTeX

**Files:**
- Modify: `app/src/main/java/com/geminidesktop/android/ui/markdown/LatexMathRenderer.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/markdown/MarkdownRenderer.kt`
- Test: `app/src/test/java/com/geminidesktop/android/MarkdownMathPreprocessorTest.kt`

**Interfaces:**
- 在 `LatexMathRenderer.kt`（或同包）新增纯 Kotlin 可单测对象 `MathSelectionClipboardMapper`：
  - `const val PUA_START = 0xE100`
  - `fun sentinelForIndex(index: Int): Char`
  - `fun formatBlockCopyText(rawLatex: String): String = "$$${rawLatex.trim()}$$"`
  - `fun formatInlineCopyText(rawLatex: String): String = "$${rawLatex.trim()}$"`
  - `fun expandSentinels(text: String, sentinelToLatex: Map<Char, String>): String`

**Exact Spec:**
1. **去掉灰底框与独立复制按钮**：
   - 重写 `LatexBlockCard`（可保留原函数名减少调用方改动，新增可选参数 `copySentinel: Char? = null`）：
     - 彻底移除 `DisableSelection`、`Surface(color = colors.bgMathBlock, border = ...)`、`clickable`、以及右上角 `ContentCopy`/`Check` 图标。
     - 外层为透明 `BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center)`。
2. **宽度上限（最多两个矩阵宽度）**：
   - `val maxMathWidthDp = minOf(maxWidth, 340.dp)`（在 360dp 屏宽、左右 20dp 边距下为 `320.dp`，即 Claude 截图 1 两个 3×3 矩阵并排宽度）。
   - 计算 `rendered` 的目标绘制尺寸：
     - `val maxMathWidthPx = with(density) { maxMathWidthDp.toPx() }`
     - `val scale = if (rendered.widthPx > maxMathWidthPx) maxMathWidthPx / rendered.widthPx.toFloat() else 1f`
     - `val targetWidthPx = (rendered.widthPx * scale).coerceAtLeast(1f)`
     - `val targetHeightPx = (rendered.heightPx * scale).coerceAtLeast(1f)`
     - 转换为 `Placeholder` 的 `sp`：`with(density) { targetWidthPx.toSp() }` / `targetHeightPx.toSp()`（确保在任意系统 `fontScale` 下像素尺寸精确一致）。
3. **原生选中高亮 + 完整 LaTeX 复制**：
   - 渲染路径使用 `Text(text = annotated, inlineContent = mapOf(BLOCK_MATH_ID to InlineTextContent(Placeholder(...)) { Image(bitmap = rendered.bitmap, contentDescription = rawLatex, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())`。
   - `alternateText` 使用 `copySentinel?.toString() ?: formatBlockCopyText(rawLatex)`。
   - 渲染失败或流式未闭合时的 fallback `Text` 同样无底框、无边框、居中显示，直接参与 `SelectionContainer` 选中。
4. **`MarkdownRenderer.kt` 剪贴板代理**：
   - 在 `MarkdownRenderer` 内对当前 `blocks` 收集所有 `MathBlock` 与 `InlineMath` 的哨兵映射 `Map<Char, String>`（块级映射到 `$$...$$`，行内映射到 `$...$`）。
   - 在 `SelectionContainer` 外层使用 `CompositionLocalProvider` 同时代理：
     - `LocalClipboard`（Compose 1.8 `SelectionContainer` 主路径）：拦截 `setClipEntry(clipEntry)`，读取 `clipData.getItemAt(0)?.text`，若包含哨兵则调用 `MathSelectionClipboardMapper.expandSentinels(...)` 并构造新的 `ClipData.newPlainText(label, expanded).toClipEntry()` 交给原 `delegate`。
     - `LocalClipboardManager`（兼容旧路径）：拦截 `setText(annotatedString)`，同样展开哨兵后委托原 `delegate`。

- [ ] **Step 1: 编写单元测试（`MarkdownMathPreprocessorTest.kt`）**
  - 测试 `expandSentinels`：单独选中一个矩阵哨兵 -> 还原为 `$$U=\begin{pmatrix}1&2&3\\0&4&5\\0&0&6\end{pmatrix}$$`；混合中文 + 块级哨兵 + 行内哨兵 -> 全部准确还原；无哨兵文本原样返回。
- [ ] **Step 2: 实现 `MathSelectionClipboardMapper`、更新 `LatexMathRenderer.kt` 与 `MarkdownRenderer.kt`。**
- [ ] **Step 3: 运行单元测试**
  - Run: `./gradlew testDebugUnitTest --tests "com.geminidesktop.android.MarkdownMathPreprocessorTest"`
  - Expected: PASS

---

### Task 5: 去除全部思考秒数与输出结尾耗时显示

**Files:**
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/ThinkingPanel.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/AssistantMessageCard.kt`

**Exact Spec:**
1. **`ThinkingPanel.kt`**：
   - 删除实时计时器 `liveElapsedMs`、`delay(100L)` 循环及秒数拼接。
   - `headerLabel` 改为：`if (isThinking) "思考中..." else "已思考"`（保持 `thinkingDurationMs: Long? = null` 参数签名不变，避免破坏调用方）。
2. **`AssistantMessageCard.kt`**：
   - 删除底部操作栏右侧的 `responseDurationMs` 耗时 `Text(text = formatSeconds(latencyMs), ...)` 渲染块。

- [ ] **Step 1:** 修改 `ThinkingPanel.kt` 与 `AssistantMessageCard.kt`。
- [ ] **Step 2:** 运行 `./gradlew assembleDebug` 确认编译通过。

---

### Task 6: 底部输入框胶囊改短改粗 + 正文字号改为 14.5~17（步进 0.5）滑条

**Files:**
- Modify: `app/src/main/java/com/geminidesktop/android/ui/chat/FloatingComposer.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/GeminiApp.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/domain/model/SettingsModels.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/viewmodel/SettingsViewModel.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/settings/AppearanceSettingsSection.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/settings/SettingsScreen.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/theme/Theme.kt`
- Modify: `app/src/main/java/com/geminidesktop/android/ui/theme/Type.kt`
- Test: `app/src/test/java/com/geminidesktop/android/ViewModelsTest.kt`

**Exact Spec:**
1. **底部输入框胶囊（`FloatingComposer.kt` + `GeminiApp.kt`）**：
   - 外层水平边距从 `start = 14.dp, end = 14.dp` 增至 **`start = 20.dp, end = 20.dp`**（胶囊整体收短）；`bottom = 12.dp`。
   - 胶囊圆角 `composerShape = RoundedCornerShape(30.dp)`（原 `28.dp`）。
   - 内部 `Column` padding 由 `horizontal = 8.dp, vertical = 7.dp` 改为 **`horizontal = 10.dp, vertical = 10.dp`**，左右按钮保持 `40.dp` -> 单行高度 **`60.dp`**（明显更粗更饱满）。
   - `GeminiApp.kt` 中 `CnSearchChip` + `ScrollToBottomFab` 所在行水平边距同步改为 `start = 20.dp, end = 20.dp, bottom = 10.dp`，与收短后的输入胶囊左对齐。
2. **正文字号滑条（14.5 ~ 17，步进 0.5）**：
   - **`SettingsModels.kt`**：
     - 定义常量：`const val BODY_FONT_SIZE_MIN_SP = 14.5f`、`const val BODY_FONT_SIZE_MAX_SP = 17.0f`、`const val BODY_FONT_SIZE_STEP_SP = 0.5f`。
     - 提供 `fun snapBodyFontSizeSp(value: Float): Float`：将值钳制到 `[14.5f, 17.0f]` 并四舍五入到最近的 `0.5f` 步进。
     - `AppSettings` 新增 `val bodyFontSizeSp: Float? = null`，并提供 `fun effectiveBodyFontSizeSp(): Float`：若 `bodyFontSizeSp != null` 返回 `snapBodyFontSizeSp(bodyFontSizeSp)`，否则按旧 `fontSize` 映射（`SM -> 14.5f`、`MD -> 15.5f`、`LG -> 17.0f`）。
   - **`SettingsViewModel.kt`**：
     - 保留 `updateFontSize(fontSize: FontSizeScale)`（同时同步写入对应 `bodyFontSizeSp`）。
     - 新增 `fun updateBodyFontSizeSp(sp: Float)`：保存 `snapBodyFontSizeSp(sp)`，并同步近似枚举 `fontSize`（`<= 15.0f -> SM`，`<= 16.0f -> MD`，否则 `LG`）。
   - **`Type.kt` & `Theme.kt` & `GeminiApp.kt`**：
     - `geminiTypography(bodyFontSizeSp: Float)` 直接使用 `snapBodyFontSizeSp(bodyFontSizeSp)` 作为 `bodyLarge.fontSize`，`lineHeight = (chatBodySp * 1.6f).sp`（保留旧重载 `geminiTypography(scale: FontSizeScale)` 委托给新函数）。
     - `GeminiAndroidTheme` 新增 `bodyFontSizeSp: Float = 15.5f`，`GeminiApp.kt` 传入 `uiState.settings.effectiveBodyFontSizeSp()`。
   - **`AppearanceSettingsSection.kt` & `SettingsScreen.kt`**：
     - 将原 3 张字号卡片替换为 Material 3 `Slider`：
       - 标题行左侧「正文字号」，右侧实时显示当前值（如 `15.5sp` / `16sp`）。
       - `Slider(value = currentSp, onValueChange = { onBodyFontSizeChange(snapBodyFontSizeSp(it)) }, valueRange = 14.5f..17.0f, steps = 4)`（精准 6 档：`14.5 / 15.0 / 15.5 / 16.0 / 16.5 / 17.0`）。
       - 滑条下方展示 `14.5` ~ `17` 刻度标签，并附带一行实时预览卡片（使用当前 `currentSp.sp` 渲染示例中文与公式预览）。

- [ ] **Step 1: 编写单元测试（`ViewModelsTest.kt`）**
  - 测试 `snapBodyFontSizeSp`（边界 `< 14.5`、`> 17.0`、中间值 `15.3 -> 15.5`、`15.74 -> 15.5`、`15.75 -> 16.0`）。
  - 测试 `AppSettings.effectiveBodyFontSizeSp()` 旧数据迁移与 `SettingsViewModel.updateBodyFontSizeSp(16.5f)` 持久化。
- [ ] **Step 2: 实现 `FloatingComposer.kt`、`GeminiApp.kt`、`SettingsModels.kt`、`SettingsViewModel.kt`、`Type.kt`、`Theme.kt`、`AppearanceSettingsSection.kt`、`SettingsScreen.kt`。**
- [ ] **Step 3: 运行全量单元测试与编译验证**
  - Run: `./gradlew testDebugUnitTest`
  - Expected: ALL TESTS PASS (including `ScopeGuardrailTest`, `ViewModelsTest`, `MarkdownMathPreprocessorTest`, `StorageAndVaultTest`).
  - Run: `./gradlew assembleDebug`
  - Expected: BUILD SUCCESSFUL.
