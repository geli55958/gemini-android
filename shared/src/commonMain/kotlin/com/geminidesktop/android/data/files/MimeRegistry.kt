package com.geminidesktop.android.data.files

import com.geminidesktop.android.domain.model.AttachmentKind

/**
 * Maps file extensions and MIME types to [AttachmentKind], canonical MIME types,
 * syntax-highlighting language identifiers, and executable-file safety checks.
 */
object MimeRegistry {

    val BLOCKED_EXECUTABLE_EXTENSIONS: Set<String> = setOf(
        "exe", "msi", "msp", "mst", "bat", "cmd", "com", "scr", "pif",
        "dll", "sys", "drv", "cpl", "lnk", "apk", "aab", "dex", "so",
        "dmg", "pkg", "deb", "rpm", "appimage", "elf", "vbs", "vbe",
        "wsf", "wsh", "hta", "jar"
    )

    private val IMAGE_EXTENSIONS: Map<String, String> = mapOf(
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "ico" to "image/x-icon",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        "avif" to "image/avif"
    )

    private val AUDIO_EXTENSIONS: Map<String, String> = mapOf(
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "flac" to "audio/flac",
        "wma" to "audio/x-ms-wma",
        "amr" to "audio/amr"
    )

    private val VIDEO_EXTENSIONS: Map<String, String> = mapOf(
        "mp4" to "video/mp4",
        "mov" to "video/quicktime",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "avi" to "video/x-msvideo",
        "m4v" to "video/x-m4v",
        "3gp" to "video/3gpp",
        "mpeg" to "video/mpeg",
        "mpg" to "video/mpeg"
    )

    private val ARCHIVE_EXTENSIONS: Map<String, String> = mapOf(
        "zip" to "application/zip",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "tgz" to "application/gzip",
        "7z" to "application/x-7z-compressed",
        "rar" to "application/vnd.rar"
    )

    private val CODE_LANGUAGE_MAP: Map<String, String> = mapOf(
        "kt" to "kotlin",
        "kts" to "kotlin",
        "java" to "java",
        "py" to "python",
        "pyw" to "python",
        "js" to "javascript",
        "mjs" to "javascript",
        "cjs" to "javascript",
        "jsx" to "jsx",
        "ts" to "typescript",
        "mts" to "typescript",
        "cts" to "typescript",
        "tsx" to "tsx",
        "c" to "c",
        "h" to "c",
        "cpp" to "cpp",
        "cc" to "cpp",
        "cxx" to "cpp",
        "hpp" to "cpp",
        "hh" to "cpp",
        "cs" to "csharp",
        "go" to "go",
        "rs" to "rust",
        "swift" to "swift",
        "m" to "objective-c",
        "mm" to "objective-cpp",
        "rb" to "ruby",
        "php" to "php",
        "dart" to "dart",
        "scala" to "scala",
        "groovy" to "groovy",
        "gradle" to "groovy",
        "lua" to "lua",
        "r" to "r",
        "pl" to "perl",
        "sh" to "bash",
        "bash" to "bash",
        "zsh" to "bash",
        "fish" to "fish",
        "ps1" to "powershell",
        "sql" to "sql",
        "html" to "html",
        "htm" to "html",
        "css" to "css",
        "scss" to "scss",
        "sass" to "sass",
        "less" to "less",
        "xml" to "xml",
        "svg" to "xml",
        "json" to "json",
        "jsonc" to "json",
        "jsonl" to "json",
        "yaml" to "yaml",
        "yml" to "yaml",
        "toml" to "toml",
        "ini" to "ini",
        "cfg" to "ini",
        "conf" to "ini",
        "properties" to "properties",
        "env" to "dotenv",
        "dockerfile" to "dockerfile",
        "makefile" to "makefile",
        "cmake" to "cmake",
        "proto" to "protobuf",
        "graphql" to "graphql",
        "gql" to "graphql",
        "vue" to "vue",
        "svelte" to "svelte",
        "tf" to "hcl",
        "hcl" to "hcl"
    )

    private val TEXT_EXTENSIONS: Map<String, String> = mapOf(
        "txt" to "text/plain",
        "md" to "text/markdown",
        "markdown" to "text/markdown",
        "rst" to "text/x-rst",
        "log" to "text/plain",
        "rtf" to "application/rtf",
        "tex" to "application/x-tex",
        "org" to "text/plain",
        "adoc" to "text/asciidoc",
        "srt" to "application/x-subrip",
        "vtt" to "text/vtt",
        "ics" to "text/calendar",
        "diff" to "text/x-diff",
        "patch" to "text/x-diff"
    )

    private val CODE_MIME_OVERRIDES: Map<String, String> = mapOf(
        "json" to "application/json",
        "jsonc" to "application/json",
        "jsonl" to "application/x-ndjson",
        "xml" to "application/xml",
        "svg" to "image/svg+xml",
        "html" to "text/html",
        "htm" to "text/html",
        "css" to "text/css",
        "js" to "text/javascript",
        "mjs" to "text/javascript",
        "ts" to "text/typescript",
        "yaml" to "application/x-yaml",
        "yml" to "application/x-yaml",
        "toml" to "application/toml",
        "sql" to "application/sql",
        "sh" to "text/x-shellscript",
        "py" to "text/x-python",
        "kt" to "text/x-kotlin",
        "java" to "text/x-java-source"
    )

    fun extractExtension(fileName: String): String {
        val baseName = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
        if (baseName.isEmpty()) return ""
        val lower = baseName.lowercase()
        if (lower == "dockerfile" || lower == "makefile") return lower
        val dotIndex = baseName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == baseName.lastIndex) return ""
        return baseName.substring(dotIndex + 1).lowercase()
    }

    fun isBlockedExecutableExtension(extensionOrFileName: String): Boolean {
        val ext = if ('.' in extensionOrFileName || '/' in extensionOrFileName || '\\' in extensionOrFileName) {
            extractExtension(extensionOrFileName)
        } else {
            extensionOrFileName.trim().lowercase()
        }
        return ext in BLOCKED_EXECUTABLE_EXTENSIONS
    }

    fun resolveLanguage(extension: String): String? {
        val ext = extension.trim().lowercase()
        return CODE_LANGUAGE_MAP[ext]
    }

    fun isTextOrCodeExtension(extension: String): Boolean {
        val ext = extension.trim().lowercase()
        return ext in CODE_LANGUAGE_MAP || ext in TEXT_EXTENSIONS || ext == "csv" || ext == "tsv"
    }

    fun resolveMimeType(extension: String, providedMimeType: String? = null): String {
        val ext = extension.trim().lowercase()
        val normalizedProvided = providedMimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() && it != "application/octet-stream" }

        when (ext) {
            "pdf" -> return "application/pdf"
            "docx" -> return "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xlsx" -> return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "pptx" -> return "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "csv" -> return "text/csv"
            "tsv" -> return "text/tab-separated-values"
        }

        IMAGE_EXTENSIONS[ext]?.let { return it }
        AUDIO_EXTENSIONS[ext]?.let { return it }
        VIDEO_EXTENSIONS[ext]?.let { return it }
        ARCHIVE_EXTENSIONS[ext]?.let { return it }
        TEXT_EXTENSIONS[ext]?.let { return it }
        CODE_MIME_OVERRIDES[ext]?.let { return it }
        if (ext in CODE_LANGUAGE_MAP) return normalizedProvided ?: "text/plain"

        return normalizedProvided ?: "application/octet-stream"
    }

    fun resolveKind(extension: String, mimeType: String? = null): AttachmentKind {
        val ext = extension.trim().lowercase()
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()

        // Extension-first classification (most reliable across Android SAF providers)
        when {
            ext == "pdf" -> return AttachmentKind.PDF
            ext == "docx" -> return AttachmentKind.DOCX
            ext == "xlsx" || ext == "csv" || ext == "tsv" -> return AttachmentKind.SPREADSHEET
            ext == "pptx" -> return AttachmentKind.PRESENTATION
            ext in IMAGE_EXTENSIONS -> return AttachmentKind.IMAGE
            ext in AUDIO_EXTENSIONS -> return AttachmentKind.AUDIO
            ext in VIDEO_EXTENSIONS -> return AttachmentKind.VIDEO
            ext in ARCHIVE_EXTENSIONS -> return AttachmentKind.ARCHIVE
            ext in CODE_LANGUAGE_MAP -> return AttachmentKind.CODE
            ext in TEXT_EXTENSIONS -> return AttachmentKind.TEXT
        }

        // MIME fallback when extension is missing or unrecognized
        return when {
            mime == "application/pdf" -> AttachmentKind.PDF
            mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> AttachmentKind.DOCX
            mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ||
                mime == "text/csv" ||
                mime == "text/tab-separated-values" -> AttachmentKind.SPREADSHEET
            mime == "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> AttachmentKind.PRESENTATION
            mime.startsWith("image/") -> AttachmentKind.IMAGE
            mime.startsWith("audio/") -> AttachmentKind.AUDIO
            mime.startsWith("video/") -> AttachmentKind.VIDEO
            mime == "application/zip" || mime == "application/x-zip-compressed" -> AttachmentKind.ARCHIVE
            mime == "application/json" || mime == "application/xml" || mime == "text/javascript" -> AttachmentKind.CODE
            mime.startsWith("text/") -> AttachmentKind.TEXT
            else -> AttachmentKind.UNKNOWN
        }
    }
}
