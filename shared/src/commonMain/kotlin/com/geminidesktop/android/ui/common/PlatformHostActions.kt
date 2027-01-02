package com.geminidesktop.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.geminidesktop.android.data.files.FileIngestionService
import com.geminidesktop.android.domain.model.Attachment
import okio.Path
import okio.Path.Companion.toPath

/**
 * Cross-platform host actions bridging Android (`ActivityResultContracts`, `FileProvider`,
 * `Intent`) and iOS (`UIImagePickerController`, `UIDocumentPickerViewController`,
 * `UIActivityViewController`, `UIApplication`) into `:shared/commonMain` Compose UI.
 */
@Stable
interface PlatformHostActions {
    fun pickAvatarImage(onResult: (avatarDataUrl: String?) -> Unit)

    fun pickGalleryAttachments(onResult: (attachments: List<Attachment>, errorMessage: String?) -> Unit)

    fun captureCameraAttachment(onResult: (attachments: List<Attachment>, errorMessage: String?) -> Unit)

    fun pickDocumentAttachments(onResult: (attachments: List<Attachment>, errorMessage: String?) -> Unit)

    fun exportBackupJson(
        suggestedFileName: String,
        produceJson: suspend () -> String,
        onResult: (Result<Unit>) -> Unit
    )

    fun importBackupJson(onResult: (Result<String?>) -> Unit)

    fun shareText(title: String, text: String)

    fun shareOrOpenFile(path: Path, mimeType: String, chooserTitle: String)

    fun exportTempTextFileAndShare(
        fileName: String,
        content: String,
        mimeType: String,
        chooserTitle: String,
        onError: (String) -> Unit
    )

    fun prepareTempExportPath(fileName: String): Path

    fun openExternalUrl(url: String): Boolean
}

object NoOpPlatformHostActions : PlatformHostActions {
    override fun pickAvatarImage(onResult: (avatarDataUrl: String?) -> Unit) = onResult(null)
    override fun pickGalleryAttachments(onResult: (List<Attachment>, String?) -> Unit) = onResult(emptyList(), null)
    override fun captureCameraAttachment(onResult: (List<Attachment>, String?) -> Unit) = onResult(emptyList(), null)
    override fun pickDocumentAttachments(onResult: (List<Attachment>, String?) -> Unit) = onResult(emptyList(), null)
    override fun exportBackupJson(
        suggestedFileName: String,
        produceJson: suspend () -> String,
        onResult: (Result<Unit>) -> Unit
    ) = onResult(Result.failure(UnsupportedOperationException("Host export unavailable")))

    override fun importBackupJson(onResult: (Result<String?>) -> Unit) = onResult(Result.success(null))
    override fun shareText(title: String, text: String) = Unit
    override fun shareOrOpenFile(path: Path, mimeType: String, chooserTitle: String) = Unit
    override fun exportTempTextFileAndShare(
        fileName: String,
        content: String,
        mimeType: String,
        chooserTitle: String,
        onError: (String) -> Unit
    ) = onError("当前宿主不支持导出分享")

    override fun prepareTempExportPath(fileName: String): Path = "/tmp/$fileName".toPath()
    override fun openExternalUrl(url: String): Boolean = false
}

val LocalPlatformHostActions = staticCompositionLocalOf<PlatformHostActions> { NoOpPlatformHostActions }

@Composable
expect fun rememberPlatformHostActions(
    fileIngestionService: FileIngestionService
): PlatformHostActions
