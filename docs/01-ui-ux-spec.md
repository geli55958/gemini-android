# Gemini Android (Clean-Room Edition) — UI/UX & Visual Design Specification

> **Document Owner:** `android-ui-architect`  
> **Target Deliverable:** `docs/01-ui-ux-spec.md`  
> **Platform:** Android 10–15 (`minSdk 29`, `targetSdk 35`) — Kotlin + Jetpack Compose + Material Design 3 (MD3)  
> **Design Basis:** Clean-room pixel-level visual audit of the 7 user-provided 2026 Gemini Android reference screenshots, aligned with Material Design 3 surface, typography, edge-to-edge inset, and motion principles. Zero proprietary assets, APKs, or source code are referenced or copied.

---

## 0. Strict Scope Compliance Matrix

This specification enforces a **zero-tolerance functional boundary**. Every screen reproduces the exact 2026 Gemini Android visual DNA while completely omitting all out-of-scope modules.

| Category | Strictly Included (MUST Implement) | Strictly Excluded (MUST NOT Exist Anywhere in UI) |
| :--- | :--- | :--- |
| **Core Chat (`对话`)** | Home empty state, streaming chat, collapsible `思考过程` (Thinking), Markdown + Code syntax highlighting + LaTeX math, message edit / regenerate / `< 1 / N >` version branching, share / pin / rename / add-to-notebook / delete / filter history | `聊天 \| 任务`, `对话 \| 任务`, `任务模式` toggle pill above composer, agentic task execution views |
| **Navigation Drawer** | Full-screen Push/Slide Drawer: `Gemini` header + Search (`🔍`) + Close (`✕`), `笔记本` section (`+ 新建笔记本` + notebook list), `全部` section + Filter (`▽`) + chat history list, bottom-left `⚙️` Settings circle + bottom-right `#2B7DE9` `✎ 对话` FAB | `内容库` / `库`, `已排定` / `已安排`, `学生`, `更多` |
| **Multi-Format File Input** | `+` Attach `ModalBottomSheet` (`相册` / `相机` / `文件` 3 tonal cards + `粘贴长文本片段`), horizontal attachment chip strip above composer, click-to-preview `ModalBottomSheet` (Images, PDF, Word, Excel, PPT, Code/Text, Audio, Video) | `生成图片`, `生成视频`, `创作音乐`, `Canvas`, `共享屏幕`, voice dictation (microphone button), Gemini Live waveform button |
| **Notebooks (`笔记本`)** | 3-Tab `HorizontalPager` Notebook Workspace (`来源` \| `对话` \| `笔记`) on phones + adaptive split (`>=840dp`) on tablets; Sources management, scoped chats with inline `[1]` citations, Markdown notes + promote note to source | Google Workspace / Drive pickers, Audio Overview podcast generator, Studio slide/web generators |
| **Connectivity, Search & Settings** | Direct API connection (Gemini Native + OpenAI-Compatible), Global Search (5 scopes: `全部` / `对话` / `消息` / `笔记本` / `来源/笔记`), 6-section Settings (`API 配置`, `外观`, `个人资料`, `生成默认参数`, `数据与存储`, `关于与隐私`) | Google Account OAuth sign-in, subscription/billing paywalls, third-party Workspace extensions/plugins |

---

## 1. Pixel-Level Visual Audit of the 7 Android Reference Screenshots

All measurements below are calibrated to a standard `412dp × 915dp` (`xxhdpi` / `xxxhdpi`) Android viewport with `enableEdgeToEdge()` active.

### 1.1 Screenshot 3 — Home Empty State (Light Default)

| Region | Audited Visual Spec | Clean-Room Scope Adjustment |
| :--- | :--- | :--- |
| **Canvas & Ambient Glow** | Top 55% pure `#FFFFFF` / `#F7F8FA` transitioning seamlessly into a signature **bottom sky-blue radial ambient glow** (`#C5E3FB` core at bottom-center → `#D2E9FD` → `#E2F0FD` → `#FFFFFF` feather) wrapping behind the floating composer. | Exact 1:1 reproduction via Compose `drawBehind` multi-layer `Brush.radialGradient`. |
| **Top App Bar** | Height `56dp` below `statusBarsPadding()`, horizontal padding `12dp`. Left: minimalist **2-line `=` drawer icon** (`48dp` touch target; two `20dp × 1.8dp` horizontal strokes separated by `6dp`, `#1F1F1F`). Next to it: **`Model 档位 ∨`** selector pill (e.g., `Gemini 2.5 Pro ∨`, `18sp` `#1F1F1F` model name + `15sp` `#747775` tier/chevron). Right: dotted-circle new-chat icon (`48dp` target) + `34dp` circular user avatar (taps to open Settings). | Keep exact layout; model label binds to active configured API model + thinking tier. |
| **Center Hero** | Vertically centered at ~42% viewport height. `44dp` 4-color **`GeminiStar`** centered above a `18dp` spacer, followed by the 2-line greeting (`{displayName}，今天有什么安排？`, `28sp`, `FontWeight.Normal`, `lineHeight = 36sp`, `#1F1F1F`, centered, horizontal padding `32dp`). | Greeting uses local profile `displayName` (default `你好，今天有什么安排？` when unset). |
| **Above Composer** | Reference shows `聊天 \| 任务` segmented pill above composer. | **STRICTLY REMOVED.** Direct clean air above the floating composer pill. |
| **Floating Composer Pill** | `RoundedCornerShape(32.dp)`, `minHeight = 64dp`, horizontal margin `16dp`, bottom margin `12dp` above `navigationBarsPadding()`, `#FFFFFF` fill, `1dp` `Color(0x0F0F172A)` border, soft blue-tinted ambient shadow (`elevation = 8dp`, ambient/spot tint `#3882D6`). Inside: left `+` (`44dp` target, `22dp` stroke) → `BasicTextField` (`问问 Gemini`, `16sp`, `#5F6368` placeholder, `#1F1F1F` text, `maxLines = 6`) → right action button. | **Mic & Gemini Live waveform STRICTLY REMOVED.** Right slot holds a single `40dp` circular **Send** button (`#0B57D0` active, `#E8EAED` disabled when empty; morphs to `#1F1F1F` **Stop** square during streaming). |

#### Clean-Room 4-Color `GeminiStar` Compose Geometry
Rendered via `Canvas` using a single unified 4-point concave astroid cubic Bézier path (`24 × 24` normalized coordinates) clipped over four overlapping radial gradients — **Top = Red (`#EA4335`)**, **Left = Yellow (`#FBBC04`)**, **Bottom = Green (`#34A853`)**, **Right/Core = Blue (`#3186FF` / `#4285F4`)**:
- Path: `M 12,1 C 12.35,7.35 16.65,11.65 23,12 C 16.65,12.35 12.35,16.65 12,23 C 11.65,16.65 7.35,12.35 1,12 C 7.35,11.65 11.65,7.35 12,1 Z`
- Supports optional slow `360°` rotation (`2400ms`, linear) while streaming/thinking.

### 1.2 Screenshot 5 — Home with IME Keyboard Open

- Applying `Modifier.imePadding()` on the bottom composer container lifts the `32dp`-radius pill smoothly above the soft keyboard with a `10dp` bottom clearance.
- The bottom sky-blue radial ambient glow anchors to the bottom of the `imePadding()`-adjusted viewport so the luminous blue halo remains visible directly behind the lifted composer.
- The center hero (`GeminiStar` + greeting) smoothly compresses/re-centers in the remaining space above the composer (`Modifier.weight(1f)` with `Arrangement.Center`).

### 1.3 Screenshot 6 — Full-Screen Navigation Drawer

| Region | Audited Visual Spec | Clean-Room Scope Adjustment |
| :--- | :--- | :--- |
| **Container** | Full-screen (`100%` width × `100%` height) `#FFFFFF` (Dark `#1E1F20`) surface. | Exact 1:1. |
| **Header Bar** | Height `56dp` below `statusBarsPadding()`, horizontal padding `20dp`. Left: `Gemini` wordmark (`22sp`, `FontWeight.Medium`, `#1F1F1F`). Right: Search (`🔍`) and Close (`✕`) `48dp` icon buttons (`22dp` stroke, `#1F1F1F`). | Exact 1:1. |
| **Top Utility Links** | Reference shows `内容库`, `已排定`, `学生`, `更多`. | **STRICTLY REMOVED.** Drawer content starts immediately with `笔记本`. |
| **`笔记本` Section** | Section label `笔记本` (`13sp`, `FontWeight.Medium`, `#747775`, top padding `12dp`, bottom `4dp`, horizontal `20dp`). First row: `+` icon + `新建笔记本` (`52dp` height, `16sp`, `#1F1F1F`). Followed by notebook rows: outlined book icon (`22dp`) + title (`16sp`, single-line ellipsis), full-pill `RoundedCornerShape(28.dp)` press/active highlight (`#F1F2F4` / `#E8F0FE`). | Exact 1:1. |
| **`全部` Section** | Section header row (`top = 20dp`, `bottom = 4dp`, horizontal `20dp`): left `全部` (`13sp`, `#747775`), right Filter (`▽`) `40dp` icon button (cycles/opens filter: `全部` / `已固定` / `未归类`). Below: chat history rows (`52dp` height, horizontal `20dp`, `16sp`, `#1F1F1F`, pin indicator if pinned). Bottom `88dp` content padding + vertical fade scrim (`#00FFFFFF` → `#FFFFFFFF`). | Exact 1:1. |
| **Bottom Floating Bar** | Anchored above `navigationBarsPadding()` with `16dp` horizontal and `14dp` bottom padding. Left: **`52dp` circular `⚙️` Settings button** (`#FFFFFF` / Dark `#282A2C`, `shadowElevation = 4dp`, `24dp` gear icon). Right: **`#2B7DE9` solid pill FAB `✎ 对话`** (`height = 52dp`, `RoundedCornerShape(26.dp)`, horizontal padding `20dp`, white edit-pencil icon + `8dp` gap + `对话` `15sp` `FontWeight.Medium`, `shadowElevation = 4dp`). | Exact 1:1. |

### 1.4 Screenshot 7 — Push/Slide Drawer Mid-Gesture Transition

- **Signature Push/Slide Architecture (NO Dark Scrim Overlay):** Swiping right from the left edge (or tapping `=`) translates the active Home/Chat screen to the right (`translationX = progress * screenWidth`), revealing the full-screen drawer underneath.
- The drawer applies a subtle horizontal parallax (`translationX = -0.20f * (1f - progress) * screenWidth`) while the pushed main screen carries a subtle `1dp` `#ECEEF2` left border + soft `8dp` shadow along its left edge.
- Swiping left anywhere on the open drawer (or tapping `✕` / system Back) smoothly pushes the main screen back to `0f`.

### 1.5 Screenshot 4 — `+` Attach `ModalBottomSheet`

- Material 3 `ModalBottomSheet` with `RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)`, `#FFFFFF` (Dark `#1E1F20`) container, centered `36dp × 4dp` drag handle (`#747775`).
- **Top 3-Card Row:** Horizontal padding `16dp`, `10dp` spacing between **3 equal-width `22dp`-radius tonal cards** (`height = 96dp`, `#F1F2F4` Light / `#282A2C` Dark):
  1. **`相册`** — Photo-plus icon (`24dp`) + `相册` (`14sp`, `FontWeight.Medium`) → launches Android Photo Picker (`PickMultipleVisualMedia`).
  2. **`相机`** — Camera icon (`24dp`) + `相机` (`14sp`, `FontWeight.Medium`) → launches `TakePicture` with `FileProvider` URI.
  3. **`文件`** — Paperclip icon (`24dp`) + `文件` (`14sp`, `FontWeight.Medium`) → launches SAF `OpenMultipleDocuments` (`*/*`).
- **Bottom Action Row (Scope-Cleaned):** All 4 excluded creative rows (`生成图片`, `生成视频`, `创作音乐`, `Canvas`) are **strictly removed**. Replaced by one clean in-scope row (`height = 60dp`, horizontal padding `20dp`):
  - **`粘贴长文本片段`** — Clipboard/document icon + title `粘贴长文本片段` (`16sp`, `#1F1F1F`) + subtitle `将剪贴板或大段文本作为附件输入` (`13sp`, `#5F6368`).

### 1.6 Screenshots 1 & 2 — Notebook & Chat Long-Press Bottom Sheets

Both sheets trigger on `combinedClickable(onLongClick = ...)` with `HapticFeedbackType.LongPress`, highlighting the target row in a `RoundedCornerShape(28.dp)` `#E8EAED` (Dark `#333537`) pill behind the sheet scrim (`rgba(0, 0, 0, 0.32)`). Sheet geometry: `28dp` top corners, `36dp × 4dp` drag handle, `56dp` row height, `24dp` leading icon, `16sp` `#1F1F1F` label.

| Screenshot 1: Notebook Long-Press Sheet | Screenshot 2: Chat Long-Press Sheet |
| :--- | :--- |
| 1. `在 Gemini Notebook 中打开` (Notebook arch icon) | 1. `分享对话内容` (Share icon → Android `ACTION_SEND` Markdown) |
| 2. `固定` / `取消固定` (Pin icon) | 2. `固定` / `取消固定` (Pin icon) |
| 3. `重命名` (Edit pencil icon → inline dialog) | 3. `重命名` (Edit pencil icon → inline dialog) |
| 4. `删除` (Trash icon → confirmation dialog) | 4. `添加到笔记本` (Book icon → Notebook picker sheet) |
| — | 5. `删除` (Trash icon → confirmation dialog) |

---

## 2. Light & Official Gemini Dark MD3 Color Tokens & Typography

Theme mode supports `Light` (default, 1:1 with screenshots), `Dark` (Official Gemini Dark), and `Follow System`, exposed via `MaterialTheme.colorScheme` + `LocalGeminiColors`.

### 2.1 Semantic Color Token Table

| Token | Light Theme (Default) | Official Gemini Dark | Semantic Usage |
| :--- | :--- | :--- | :--- |
| `bgCanvas` | `#FFFFFF` / `#F7F8FA` | `#131314` | Home & active chat backdrop |
| `bgDrawer` | `#FFFFFF` | `#1E1F20` | Full-screen Push/Slide Drawer surface |
| `bgSurface` | `#FFFFFF` | `#1E1F20` | Composer pill, bottom sheets, cards, dialogs |
| `bgSurfaceElevated` | `#FFFFFF` | `#282A2C` | Dropdown menus, floating buttons, scroll-to-bottom pill |
| `bgSurfaceTonal` | `#F1F2F4` | `#282A2C` | Attach sheet 3 cards, attachment chips, code header |
| `bgSurfacePressed` | `#E8EAED` | `#333537` | Long-pressed row pill highlight, ripple/hover fill |
| `bgSurfaceActive` | `#E8F0FE` | `#004A77` | Active selected notebook/chat tint, citation chip |
| `bgUserBubble` | `#EDF2FA` | `#282A2C` | User message bubble fill |
| `bgThinking` | `#F4F7FC` | `#1A1B1E` | Collapsible `思考过程` expanded surface |
| `bgCode` | `#F5F7FA` | `#1A1B1D` | Code block body background |
| `bgInlineCode` | `#EEF1F6` | `#2C2E30` | Inline `` `code` `` span background |
| `textPrimary` | `#1F1F1F` | `#E3E3E3` | Headings, chat body, drawer items |
| `textSecondary` | `#5F6368` | `#C4C7C5` | Placeholders, thinking text, subtitles |
| `textTertiary` | `#747775` | `#8E918F` | Section headers (`笔记本`, `全部`), timestamps, chevrons |
| `accentPrimary` | `#0B57D0` | `#A8C7FA` | Active send button, links, active tab indicator, checkboxes |
| `accentFab` | `#2B7DE9` | `#2B7DE9` | Drawer bottom-right `✎ 对话` FAB fill (white content) |
| `borderSubtle` | `#ECEEF2` | `#2C2E30` | Dividers, pushed drawer edge, table hairlines |
| `borderDefault` | `#DDE1E7` | `#3C4043` | Outlined inputs, composer border, card strokes |
| `statusSuccess` | `#188038` | `#81C995` | API connected, copied check, parsed source |
| `statusWarning` | `#B06000` | `#FDD663` | Context window warning, partial parse |
| `statusDanger` | `#C5221F` | `#F28B82` | Delete confirmation, API error banner, parse failure |
| `glowBottomCore` | `#C5E3FB` (88% alpha) | `#3186FF` (20% alpha) | Home bottom sky-blue / midnight-blue ambient glow core |
| `glowBottomMid` | `#E2F0FD` (56% alpha) | `#1C4EA6` (11% alpha) | Home bottom ambient glow mid ring |
| `glowBottomEdge` | `#FFFFFF` (0% alpha) | `#131314` (0% alpha) | Home bottom ambient glow outer feather |

### 2.2 Code Syntax Highlighting Tokens (GitHub Dark Default / Light)

| Token Type | Light Theme | Dark Theme (GitHub Dark Default) |
| :--- | :--- | :--- |
| Keyword (`fun`, `val`, `return`) | `#CF222E` | `#FF7B72` |
| String / Char | `#0A3069` | `#A5D6FF` |
| Function / Method | `#8250DF` | `#D2A8FF` |
| Number / Constant | `#0550AE` | `#79C0FF` |
| Type / Class | `#953800` | `#FFA657` |
| Comment | `#6E7781` | `#8B949E` |
| Plain Text | `#1F2328` | `#E6EDF3` |

### 2.3 File Category Badge Palette (8 Categories)

| Category | Extensions | Light BG / Icon | Dark BG / Icon |
| :--- | :--- | :--- | :--- |
| **Image** | `.png .jpg .jpeg .webp .gif .heic` | `#EEF1F6` / `#1A73E8` (live `44dp` thumb) | `#282A2C` / `#8AB4F8` |
| **PDF** | `.pdf` | `#FCE8E6` / `#D93025` | `#3B2423` / `#F28B82` |
| **Word** | `.docx .doc .rtf` | `#E8F0FE` / `#1A73E8` | `#1D2C44` / `#8AB4F8` |
| **Spreadsheet** | `.xlsx .xls .csv .tsv` | `#E6F4EA` / `#188038` | `#1D3225` / `#81C995` |
| **Presentation** | `.pptx` | `#FEF7E0` / `#E37400` | `#3B311B` / `#FDD663` |
| **Code / Text** | `.kt .java .py .ts .js .c .cpp .md .txt .json .xml` | `#EDE7F6` / `#5E35B1` | `#2D233D` / `#C58AF9` |
| **Audio** | `.mp3 .wav .m4a .ogg .flac` | `#F3E8FD` / `#9334E6` | `#32213F` / `#D7AEFB` |
| **Video** | `.mp4 .mov .webm .mkv` | `#E4F7FB` / `#007B83` | `#1B3338` / `#78D9EC` |

### 2.4 Android Typography Scale (Chinese + Latin Harmony)

Uses system `FontFamily.SansSerif` (Android `Roboto` + `Noto Sans CJK SC`) and `FontFamily.Monospace` for code.

| Role | Size (`sp`) | Weight | Line Height (`sp`) | Usage |
| :--- | :--- | :--- | :--- | :--- |
| `displayGreeting` | `28sp` | `Normal (400)` | `36sp` | Home greeting (`今天有什么安排？`) |
| `brandWordmark` | `22sp` | `Medium (500)` | `28sp` | Drawer `Gemini` header |
| `topBarTitle` | `18sp` | `Medium (500)` | `24sp` | Model selector, Notebook title, Settings title |
| `sectionTitle` | `15sp` | `SemiBold (600)` | `22sp` | Settings group headers, Sheet titles |
| `chatBody` | `16sp` | `Normal (400)` | `26sp` | Assistant Markdown & user bubbles (scalable: `14` / `16` / `18sp`) |
| `drawerItem` | `16sp` | `Normal (400)` / `Medium (500)` | `22sp` | Drawer notebooks, chats, bottom sheet rows |
| `labelControl` | `14sp` | `Medium (500)` | `20sp` | Attach cards, tabs, filter chips, buttons |
| `sectionLabel` | `13sp` | `Medium (500)` | `18sp` | Drawer `笔记本`, `全部` labels |
| `microMeta` | `12sp` | `Normal (400)` | `16sp` | File size, timestamps, thinking duration, citation `[1]` |
| `codeBlock` | `13sp` | `Normal (400)` | `20sp` | Monospace code blocks |

---

## 3. Screen-by-Screen Detailed Specification

### 3.1 Home Empty State (`HomeScreen`)
- Full edge-to-edge layout (`statusBarsPadding()` at top, `navigationBarsPadding()` + `imePadding()` at bottom).
- Top bar (`=`, `Model 档位 ∨`, New Chat icon, Avatar) + Center Hero (`GeminiStar` + Greeting) + Bottom Floating `32dp` Composer Pill over the sky-blue radial ambient glow.
- Tapping `Model 档位 ∨` opens a compact `ModalBottomSheet` listing configured models grouped by provider + Thinking Effort selector (`关` / `低` / `中` / `高`).
- If no API key is configured yet, tapping Send shows a non-intrusive inline banner above the composer: `请先在设置中配置 API 密钥` with a one-tap `去配置` button.

### 3.2 Full-Screen Push/Slide Navigation Drawer (`PushSlideDrawer`)
- Custom Compose layout (`Box` + `AnchoredDraggableState` / `pointerInput` horizontal drag) implementing the Push/Slide transition audited in Screenshot 7.
- Supports tapping `=` to open, tapping `✕` or swiping left to close, and `PredictiveBackHandler` on Android 14+.
- Tapping `🔍` transitions to `GlobalSearchScreen`; tapping `⚙️` transitions to `SettingsScreen`; tapping `✎ 对话` starts a fresh chat and closes the drawer.

### 3.3 Active Chat Screen (`ChatScreen`)
- **Top Bar:** Same `=` drawer button and `Model 档位 ∨` selector; right side shows `New Chat` button and overflow menu (`分享`, `添加到笔记本`, `清空对话`).
- **Message List (`LazyColumn`):**
  - **User Bubble:** Right-aligned, max width `82%`, `RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp)`, `bgUserBubble`, `12dp 16dp` padding. Attached files render as compact thumbnails/chips directly above the bubble.
  - **Assistant Turn:** Full width (`16dp` horizontal padding), leading `24dp` `GeminiStar` (animates while streaming).
  - **Collapsible `思考过程` (`ThinkingBlock`):** Compact rounded card (`16dp` radius, `bgThinking`, `3dp` left `accentPrimary` accent bar). Header shows `思考过程 · 4.2s` (or `正在思考...` with subtle shimmer) + expand/collapse chevron. Collapsed by default after streaming completes.
  - **Rich Markdown + Code + Math:** Headings, lists, blockquotes, horizontal-scrollable GFM tables, syntax-highlighted code blocks (`bgCode`, `14dp` radius, header bar with language label + `复制` button with haptic check), and LaTeX math rendering (`$...$` inline / `$$...$$` block).
  - **Message Action Bar (below completed reply):** Copy, Regenerate, Edit (on user turns), Save to Notebook (`存为笔记`), and `< 1 / N >` version switcher when edited/regenerated branches exist.
- **Floating Scroll-to-Bottom Pill:** Circular `40dp` elevated button (`↓`) appears above composer when user scrolls up away from the latest token.
- **Docked Composer:** Same `32dp`-radius floating pill with `imePadding()`, plus a horizontal `LazyRow` of removable attachment chips (`48dp` height) rendered inside the top of the pill whenever files/snippets are queued.

### 3.4 Multi-Format File UX & Preview Sheet (`AttachmentPreviewSheet`)
- **Queued Chips:** Each attached item shows its category badge (or `40dp` live image thumbnail), filename (ellipsis), file size, parse status (`解析中...` spinner / `已就绪` / error retry), and `✕` remove button.
- **Click-to-Preview `ModalBottomSheet`:** Tapping any queued chip or sent message attachment opens a tall `ModalBottomSheet` (`skipPartiallyExpanded = true`):
  - **Image:** Pinch-to-zoom & pan viewer (`detectTransformGestures`).
  - **PDF / Word / Excel / PPT / Code / Text:** Header with filename, size, and `复制文本` button; body renders extracted structured text/tables or syntax-highlighted code.
  - **Audio / Video:** Media metadata card (duration, codec, size) + inline playback controls.

### 3.5 Notebook Workspace (`NotebookScreen`)
- **Top Bar:** Back (`←`), Notebook emoji/icon + editable title, and `指令` (Custom System Instructions) icon button.
- **Phone Layout (`<840dp`):** Material 3 `PrimaryTabRow` with 3 tabs driving a `HorizontalPager`:
  1. **`来源` (Sources):** `+ 添加来源` tonal button (reuses `+` Attach Sheet: `相册`/`相机`/`文件`/`粘贴长文本片段`), active source count summary (`已启用 3 / 5 个来源`), source cards with checkbox toggle (controls RAG/context inclusion), type badge, token estimate, tap-to-preview, and delete.
  2. **`对话` (Scoped Chat):** Top compact context bar showing active sources (`基于 3 个来源` + quick chat switcher dropdown for multiple threads in this notebook), full `ChatScreen` message stream with inline clickable **`[1]` citation chips** (tapping scrolls to/opens the cited source), and `存为笔记` action on assistant replies.
  3. **`笔记` (Notes):** `+ 新建笔记` FAB/button, grid/list of Markdown note cards; tapping opens full-screen Markdown editor with Preview toggle and **`转为来源`** (promotes a note into the `来源` tab).
- **Tablet / Foldable Layout (`>=840dp`, `WindowWidthSizeClass.Expanded`):** Adaptive split-pane showing `来源` (`300dp` left rail) alongside `对话` (center) and collapsible `笔记` (`320dp` right rail).

### 3.6 Global Search (`GlobalSearchScreen`)
- Full-screen search view with auto-focused `SearchBar` input (`搜索对话、笔记本、来源与笔记...`), clear button, and back button.
- **5-Scope Horizontal Filter Chips:** `全部` | `对话` | `消息` | `笔记本` | `来源/笔记`.
- Powered by Room FTS5 instant search; results display category icon, title, highlighted matching snippet (`SpanStyle` bold + `bgSurfaceActive`), timestamp, and tap-to-jump directly to the target chat/message/notebook/source.

### 3.7 6-Section Settings (`SettingsScreen`)
Clean grouped MD3 list (`LazyColumn`) with 6 clearly structured sections:
1. **`API 配置`:** Provider switcher (`Gemini Native` / `OpenAI 兼容`), Base URL, masked API Key (`EncryptedSharedPreferences`), `测试连接` button with latency & status pill, `拉取模型列表` + active model & tier selector.
2. **`外观`:** Theme segmented control (`浅色` / `深色` / `跟随系统`), chat font size slider (`小 14sp` / `标准 16sp` / `大 18sp`).
3. **`个人资料`:** Local display name (updates Home greeting) + local avatar picker (Photo Picker).
4. **`生成默认参数`:** Temperature (`0.0–2.0`), Top-P (`0.0–1.0`), Max Output Tokens, Default System Prompt, Default Thinking Budget.
5. **`数据与存储`:** `导出全部数据 (JSON)`, `导入备份 (JSON)`, storage usage breakdown (attachments cache), `清理缓存`.
6. **`关于与隐私`:** App version, clean-room local-first privacy statement (zero telemetry, direct-to-API), open-source licenses.

---

## 4. Motion, Gestures & Haptic Feedback Spec

| Interaction | Motion / Physics Spec | Haptic Feedback |
| :--- | :--- | :--- |
| **Push/Slide Drawer** | `spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)` (`translationX` 1:1 with finger drag, `0.20x` drawer parallax) | Subtle tick on snap open/close |
| **IME Keyboard Lift** | Synchronized `imePadding()` frame-by-frame with Android `WindowInsetsAnimation` | None |
| **`ModalBottomSheet` (`+` Attach / Long-Press)** | MD3 Emphasized Decelerate (`300ms` enter, `220ms` exit) | `HapticFeedbackType.LongPress` on long-press trigger |
| **Thinking Block Expand/Collapse** | `AnimatedVisibility(enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut())` | None |
| **Send / Stop / Copy** | `AnimatedContent` icon crossfade + scale (`180ms`) | `HapticFeedbackType.TextHandleMove` on Send/Copy |
| **Destructive Delete** | Confirmation `AlertDialog` with `#C5221F` / `#F28B82` confirm button | `HapticFeedbackType.LongPress` on confirm |
| **Notebook `HorizontalPager` Tabs** | Smooth pager swipe synced with `PrimaryTabRow` indicator | Subtle tick on page settle |

---

## 5. Visual Audit Checklist (8 Emulator Screenshots for Phase 6 Gate)

Before Phase 6 sign-off, capture and visually audit all **8** screenshots on an Android Emulator (`Pixel 7 / API 35`, `1080×2400`):

1. **`01_home_light.png`** — Home Empty State (Light): verify `#FFFFFF` canvas, bottom sky-blue radial glow (`#C5E3FB`→`#FFFFFF`), 2-line `=` icon, `Model 档位 ∨`, 4-color `GeminiStar`, greeting, `32dp` floating composer pill, **ZERO `聊天 | 任务`**, **ZERO mic/Live waveform**.
2. **`02_home_dark.png`** — Home Empty State (Official Gemini Dark): verify `#131314` canvas, midnight-blue bottom glow, `#1E1F20` composer pill, `#E3E3E3` text contrast.
3. **`03_drawer_fullscreen.png`** — Full-Screen Navigation Drawer: verify `Gemini` + `🔍` + `✕`, `笔记本` (`+ 新建笔记本` + list), `全部` + `▽` + chats, bottom-left `⚙️` circle + bottom-right `#2B7DE9` `✎ 对话` FAB, **ZERO `内容库`/`已排定`/`学生`/`更多`**.
4. **`04_attach_sheet.png`** — `+` Attach `ModalBottomSheet`: verify 3 `22dp`-radius tonal cards (`相册` / `相机` / `文件`) + `粘贴长文本片段`, **ZERO `生成图片`/`生成视频`/`创作音乐`/`Canvas`**.
5. **`05_longpress_sheets.png`** — Notebook & Chat Long-Press Bottom Sheets: verify pill highlight on pressed row and exact 4-item (Notebook) / 5-item (Chat) action lists.
6. **`06_active_chat.png`** — Active Chat with Streaming/Markdown/Thinking/Attachment: verify user bubble, `GeminiStar`, collapsible `思考过程`, syntax-highlighted code block, attachment chip, and `imePadding()` composer clearance.
7. **`07_notebook_workspace.png`** — 3-Tab Notebook Workspace (`来源` | `对话` | `笔记`): verify `HorizontalPager` tabs, source checkboxes, scoped chat with `[1]` citation chip, and notes tab.
8. **`08_search_and_settings.png`** — Global Search (5 scopes) & 6-Section Settings (`API 配置` visible): verify clean MD3 grouping, zero Google OAuth / billing / Workspace UI.
