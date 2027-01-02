package com.geminidesktop.android.ui.drawer

enum class DrawerChatFilter(
    val label: String,
    val description: String
) {
    ALL("全部", "显示所有历史对话"),
    PINNED("已固定", "仅显示已固定的对话"),
    WITH_FILES("含文件", "仅显示包含附件的对话"),
    STANDALONE("仅独立对话", "仅显示未归类到笔记本的对话")
}
