@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.geminidesktop.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.geminidesktop.android.data.files.FileIngestionService
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppClock
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerEditedImage
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.math.min

private const val IOS_AVATAR_MAX_PX = 256.0

@Composable
actual fun rememberPlatformHostActions(
    fileIngestionService: FileIngestionService
): PlatformHostActions {
    val scope = rememberCoroutineScope()
    return remember(fileIngestionService, scope) {
        IosPlatformHostActions(
            fileIngestionService = fileIngestionService,
            scope = scope
        )
    }
}

@Stable
private class IosPlatformHostActions(
    private val fileIngestionService: FileIngestionService,
    private val scope: CoroutineScope
) : PlatformHostActions {

    // Retained strongly while an iOS modal picker is presented (UIKit delegates are weak).
    private var activeDelegate: NSObject? = null

    override fun pickAvatarImage(onResult: (avatarDataUrl: String?) -> Unit) {
        presentImagePicker(
            sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary,
            allowsEditing = true
        ) { image ->
            if (image == null) {
                onResult(null)
                return@presentImagePicker
            }
            scope.launch {
                val dataUrl = withContext(Dispatchers.Default) {
                    encodeIosAvatarDataUrl(image)
                }
                onResult(dataUrl)
            }
        }
    }

    override fun pickGalleryAttachments(onResult: (List<Attachment>, String?) -> Unit) {
        presentImagePicker(
            sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary,
            allowsEditing = false
        ) { image ->
            if (image == null) {
                onResult(emptyList(), null)
                return@presentImagePicker
            }
            ingestPickedUiImage(image, onResult)
        }
    }

    override fun captureCameraAttachment(onResult: (List<Attachment>, String?) -> Unit) {
        val cameraType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (!UIImagePickerController.isSourceTypeAvailable(cameraType)) {
            onResult(emptyList(), "当前设备不支持相机")
            return
        }
        presentImagePicker(
            sourceType = cameraType,
            allowsEditing = false
        ) { image ->
            if (image == null) {
                onResult(emptyList(), null)
                return@presentImagePicker
            }
            ingestPickedUiImage(image, onResult)
        }
    }

    override fun pickDocumentAttachments(onResult: (List<Attachment>, String?) -> Unit) {
        val contentTypes = listOfNotNull(UTType.typeWithIdentifier("public.item"))
        presentDocumentPicker(
            contentTypes = contentTypes,
            allowsMultipleSelection = true
        ) { urls ->
            if (urls.isEmpty()) {
                onResult(emptyList(), null)
                return@presentDocumentPicker
            }
            scope.launch {
                val ingested = mutableListOf<Attachment>()
                val errors = mutableListOf<String>()
                withContext(Dispatchers.IO) {
                    for (url in urls) {
                        val accessed = url.startAccessingSecurityScopedResource()
                        try {
                            val data = NSData.dataWithContentsOfURL(url)
                            val bytes = data?.let { nsDataToByteArray(it) }
                            val fileName = url.lastPathComponent?.takeIf { it.isNotBlank() }
                                ?: "file_${AppClock.nowEpochMillis()}"
                            if (bytes == null) {
                                errors += "无法读取文件：$fileName"
                            } else {
                                runCatching {
                                    fileIngestionService.ingestBytes(
                                        bytes = bytes,
                                        fileName = fileName
                                    )
                                }.onSuccess { ingested += it }
                                    .onFailure { err -> errors += err.message ?: "无法读取文件" }
                            }
                        } finally {
                            if (accessed) {
                                url.stopAccessingSecurityScopedResource()
                            }
                        }
                    }
                }
                onResult(ingested, errors.firstOrNull())
            }
        }
    }

    override fun exportBackupJson(
        suggestedFileName: String,
        produceJson: suspend () -> String,
        onResult: (Result<Unit>) -> Unit
    ) {
        scope.launch {
            val res = runCatching {
                val json = produceJson()
                val path = prepareTempExportPath(suggestedFileName)
                withContext(Dispatchers.IO) {
                    FileSystem.SYSTEM.write(path) { writeUtf8(json) }
                }
                presentActivitySheet(listOf(NSURL.fileURLWithPath(path.toString())))
            }
            onResult(res)
        }
    }

    override fun importBackupJson(onResult: (Result<String?>) -> Unit) {
        val contentTypes = listOfNotNull(
            UTType.typeWithIdentifier("public.json"),
            UTType.typeWithIdentifier("public.plain-text")
        )
        presentDocumentPicker(
            contentTypes = contentTypes,
            allowsMultipleSelection = false
        ) { urls ->
            val url = urls.firstOrNull()
            if (url == null) {
                onResult(Result.success(null))
                return@presentDocumentPicker
            }
            scope.launch {
                val res = runCatching {
                    withContext(Dispatchers.IO) {
                        val accessed = url.startAccessingSecurityScopedResource()
                        try {
                            val data = NSData.dataWithContentsOfURL(url)
                                ?: error("无法读取所选文件")
                            nsDataToByteArray(data).decodeToString()
                        } finally {
                            if (accessed) {
                                url.stopAccessingSecurityScopedResource()
                            }
                        }
                    }
                }
                onResult(res)
            }
        }
    }

    override fun shareText(title: String, text: String) {
        presentActivitySheet(listOf(text))
    }

    override fun shareOrOpenFile(path: Path, mimeType: String, chooserTitle: String) {
        if (!FileSystem.SYSTEM.exists(path)) return
        presentActivitySheet(listOf(NSURL.fileURLWithPath(path.toString())))
    }

    override fun exportTempTextFileAndShare(
        fileName: String,
        content: String,
        mimeType: String,
        chooserTitle: String,
        onError: (String) -> Unit
    ) {
        scope.launch {
            runCatching {
                val outPath = prepareTempExportPath(fileName)
                withContext(Dispatchers.IO) {
                    FileSystem.SYSTEM.write(outPath) { writeUtf8(content) }
                }
                presentActivitySheet(listOf(NSURL.fileURLWithPath(outPath.toString())))
            }.onFailure { err ->
                onError("分享失败: ${err.message ?: "未知错误"}")
            }
        }
    }

    override fun prepareTempExportPath(fileName: String): Path {
        val base = NSTemporaryDirectory().trimEnd('/')
        val dir = "$base/gemini_exports".toPath()
        FileSystem.SYSTEM.createDirectories(dir)
        return dir / fileName
    }

    override fun openExternalUrl(url: String): Boolean {
        val nsUrl = NSURL.URLWithString(url) ?: return false
        val app = UIApplication.sharedApplication
        if (!app.canOpenURL(nsUrl)) return false
        app.openURL(
            nsUrl,
            options = emptyMap<Any?, Any>(),
            completionHandler = null
        )
        return true
    }

    private fun ingestPickedUiImage(
        image: UIImage,
        onResult: (List<Attachment>, String?) -> Unit
    ) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val jpegData = UIImageJPEGRepresentation(image, 0.9)
                        ?: error("无法编码所选图片")
                    val bytes = nsDataToByteArray(jpegData)
                    fileIngestionService.ingestBytes(
                        bytes = bytes,
                        fileName = "photo_${AppClock.nowEpochMillis()}.jpg",
                        providedMimeType = "image/jpeg"
                    )
                }
            }
            result.onSuccess { attachment ->
                onResult(listOf(attachment), null)
            }.onFailure { err ->
                onResult(emptyList(), err.message ?: "无法读取图片")
            }
        }
    }

    private fun presentImagePicker(
        sourceType: UIImagePickerControllerSourceType,
        allowsEditing: Boolean,
        onPicked: (UIImage?) -> Unit
    ) {
        val presenter = topMostViewController()
        if (presenter == null) {
            onPicked(null)
            return
        }
        val delegate = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(
                picker: UIImagePickerController,
                didFinishPickingMediaWithInfo: Map<Any?, *>
            ) {
                val image = (didFinishPickingMediaWithInfo[UIImagePickerControllerEditedImage] as? UIImage)
                    ?: (didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)
                activeDelegate = null
                picker.dismissViewControllerAnimated(true) {
                    onPicked(image)
                }
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                activeDelegate = null
                picker.dismissViewControllerAnimated(true) {
                    onPicked(null)
                }
            }
        }
        activeDelegate = delegate
        val picker = UIImagePickerController().apply {
            this.sourceType = sourceType
            this.allowsEditing = allowsEditing
            this.delegate = delegate
        }
        presenter.presentViewController(picker, animated = true, completion = null)
    }

    private fun presentDocumentPicker(
        contentTypes: List<UTType>,
        allowsMultipleSelection: Boolean,
        onPicked: (List<NSURL>) -> Unit
    ) {
        val presenter = topMostViewController()
        if (presenter == null || contentTypes.isEmpty()) {
            onPicked(emptyList())
            return
        }
        val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(
                controller: UIDocumentPickerViewController,
                didPickDocumentsAtURLs: List<*>
            ) {
                activeDelegate = null
                val urls = didPickDocumentsAtURLs.filterIsInstance<NSURL>()
                onPicked(urls)
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                activeDelegate = null
                onPicked(emptyList())
            }
        }
        activeDelegate = delegate
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = contentTypes).apply {
            this.allowsMultipleSelection = allowsMultipleSelection
            this.delegate = delegate
        }
        presenter.presentViewController(picker, animated = true, completion = null)
    }

    private fun presentActivitySheet(items: List<Any>) {
        val presenter = topMostViewController() ?: return
        val sheet = UIActivityViewController(
            activityItems = items,
            applicationActivities = null
        )
        sheet.popoverPresentationController?.sourceView = presenter.view
        presenter.presentViewController(sheet, animated = true, completion = null)
    }
}

private fun topMostViewController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    while (true) {
        val presented = top.presentedViewController ?: break
        top = presented
    }
    return top
}

private fun encodeIosAvatarDataUrl(image: UIImage): String? {
    val origW = image.size.useContents { width }
    val origH = image.size.useContents { height }
    if (origW <= 0.0 || origH <= 0.0) return null

    val minSide = min(origW, origH)
    val targetSide = min(minSide, IOS_AVATAR_MAX_PX).coerceAtLeast(1.0)
    val scale = targetSide / minSide
    val drawW = origW * scale
    val drawH = origH * scale
    val drawX = (targetSide - drawW) / 2.0
    val drawY = (targetSide - drawH) / 2.0

    val format = UIGraphicsImageRendererFormat.defaultFormat().apply {
        this.scale = 1.0
    }
    val renderer = UIGraphicsImageRenderer(
        size = CGSizeMake(targetSide, targetSide),
        format = format
    )
    val cropped = renderer.imageWithActions { _ ->
        image.drawInRect(CGRectMake(drawX, drawY, drawW, drawH))
    }
    val jpegData = UIImageJPEGRepresentation(cropped, 0.9) ?: return null
    val bytes = nsDataToByteArray(jpegData)
    if (bytes.isEmpty()) return null
    return "data:image/jpeg;base64,${AppBase64.encodeToString(bytes)}"
}

private fun nsDataToByteArray(data: NSData): ByteArray {
    val len = data.length.toInt()
    if (len <= 0) return ByteArray(0)
    val src = data.bytes ?: return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), src, data.length)
    }
    return out
}
