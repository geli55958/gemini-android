package com.geminidesktop.android.ui.common

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.geminidesktop.android.data.files.FileIngestionService
import com.geminidesktop.android.data.files.ingestUri
import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.min

private const val DEFAULT_AVATAR_SIZE_PX = 256
private const val MAX_AVATAR_DECODED_BYTES = 2 * 1024 * 1024
private const val MAX_AVATAR_SIDE_PX = 4096
private const val AVATAR_JPEG_QUALITY = 90

private class AndroidHostCallbackHolder {
    var onAvatarResult: ((String?) -> Unit)? = null
    var onAttachmentResult: ((List<Attachment>, String?) -> Unit)? = null
    var pendingCameraUri: Uri? = null
    var onExportProduceJson: (suspend () -> String)? = null
    var onExportResult: ((Result<Unit>) -> Unit)? = null
    var onImportResult: ((Result<String?>) -> Unit)? = null
}

@Composable
actual fun rememberPlatformHostActions(
    fileIngestionService: FileIngestionService
): PlatformHostActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val holder = remember { AndroidHostCallbackHolder() }
    val authority = remember(context) { "${context.packageName}.fileprovider" }

    fun handleAvatarUri(uri: Uri?) {
        val cb = holder.onAvatarResult
        holder.onAvatarResult = null
        if (cb == null) return
        if (uri == null) {
            cb(null)
            return
        }
        scope.launch {
            val encoded = withContext(Dispatchers.IO) {
                encodeAvatarFromUriAndroid(context.contentResolver, uri)
            }
            cb(encoded)
        }
    }

    fun handleAttachmentUris(uris: List<Uri>) {
        val cb = holder.onAttachmentResult
        holder.onAttachmentResult = null
        if (cb == null) return
        if (uris.isEmpty()) {
            cb(emptyList(), null)
            return
        }
        scope.launch {
            val ingested = mutableListOf<Attachment>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching {
                        fileIngestionService.ingestUri(context.contentResolver, uri)
                    }.onSuccess { ingested += it }
                        .onFailure { err -> errors += err.message ?: "无法读取文件" }
                }
            }
            cb(ingested, errors.firstOrNull())
        }
    }

    val avatarPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> handleAvatarUri(uri) }

    val avatarFallbackPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> handleAvatarUri(uri) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris -> handleAttachmentUris(uris) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = holder.pendingCameraUri
        holder.pendingCameraUri = null
        if (success && uri != null) {
            handleAttachmentUris(listOf(uri))
        } else {
            val cb = holder.onAttachmentResult
            holder.onAttachmentResult = null
            cb?.invoke(emptyList(), null)
        }
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> handleAttachmentUris(uris) }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val produce = holder.onExportProduceJson
        val cb = holder.onExportResult
        holder.onExportProduceJson = null
        holder.onExportResult = null
        if (uri == null || produce == null || cb == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = runCatching {
                val json = produce()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(StandardCharsets.UTF_8))
                    } ?: error("无法打开目标文件")
                }
            }
            cb(res)
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cb = holder.onImportResult
        holder.onImportResult = null
        if (cb == null) return@rememberLauncherForActivityResult
        if (uri == null) {
            cb(Result.success(null))
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val res = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(StandardCharsets.UTF_8).readText()
                    } ?: error("无法读取所选文件")
                }
            }
            cb(res)
        }
    }

    return remember(context, scope, authority) {
        AndroidPlatformHostActions(
            context = context,
            scope = scope,
            authority = authority,
            holder = holder,
            launchAvatarPicker = {
                runCatching {
                    avatarPhotoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }.onFailure {
                    runCatching {
                        avatarFallbackPicker.launch("image/*")
                    }.onFailure {
                        val cb = holder.onAvatarResult
                        holder.onAvatarResult = null
                        cb?.invoke(null)
                    }
                }
            },
            launchGallery = {
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
            },
            launchCamera = { uri ->
                cameraLauncher.launch(uri)
            },
            launchDocuments = {
                documentLauncher.launch(arrayOf("*/*"))
            },
            launchBackupExport = { suggested ->
                backupExportLauncher.launch(suggested)
            },
            launchBackupImport = {
                backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        )
    }
}

@Stable
private class AndroidPlatformHostActions(
    private val context: Context,
    private val scope: CoroutineScope,
    private val authority: String,
    private val holder: AndroidHostCallbackHolder,
    private val launchAvatarPicker: () -> Unit,
    private val launchGallery: () -> Unit,
    private val launchCamera: (Uri) -> Unit,
    private val launchDocuments: () -> Unit,
    private val launchBackupExport: (String) -> Unit,
    private val launchBackupImport: () -> Unit
) : PlatformHostActions {

    override fun pickAvatarImage(onResult: (avatarDataUrl: String?) -> Unit) {
        holder.onAvatarResult = onResult
        launchAvatarPicker()
    }

    override fun pickGalleryAttachments(onResult: (List<Attachment>, String?) -> Unit) {
        holder.onAttachmentResult = onResult
        runCatching { launchGallery() }.onFailure { err ->
            holder.onAttachmentResult = null
            onResult(emptyList(), "无法打开相册: ${err.message ?: "未知错误"}")
        }
    }

    override fun captureCameraAttachment(onResult: (List<Attachment>, String?) -> Unit) {
        holder.onAttachmentResult = onResult
        runCatching {
            val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(cameraDir, "capture_${AppClock.nowEpochMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, authority, photoFile)
            holder.pendingCameraUri = uri
            launchCamera(uri)
        }.onFailure { err ->
            holder.pendingCameraUri = null
            holder.onAttachmentResult = null
            onResult(emptyList(), "无法启动相机: ${err.message ?: "未知错误"}")
        }
    }

    override fun pickDocumentAttachments(onResult: (List<Attachment>, String?) -> Unit) {
        holder.onAttachmentResult = onResult
        runCatching { launchDocuments() }.onFailure { err ->
            holder.onAttachmentResult = null
            onResult(emptyList(), "无法打开文件选择器: ${err.message ?: "未知错误"}")
        }
    }

    override fun exportBackupJson(
        suggestedFileName: String,
        produceJson: suspend () -> String,
        onResult: (Result<Unit>) -> Unit
    ) {
        holder.onExportProduceJson = produceJson
        holder.onExportResult = onResult
        runCatching { launchBackupExport(suggestedFileName) }.onFailure { err ->
            holder.onExportProduceJson = null
            holder.onExportResult = null
            onResult(Result.failure(err))
        }
    }

    override fun importBackupJson(onResult: (Result<String?>) -> Unit) {
        holder.onImportResult = onResult
        runCatching { launchBackupImport() }.onFailure { err ->
            holder.onImportResult = null
            onResult(Result.failure(err))
        }
    }

    override fun shareText(title: String, text: String) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, "分享内容").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    override fun shareOrOpenFile(path: Path, mimeType: String, chooserTitle: String) {
        runCatching {
            val file = File(path.toString())
            if (!file.exists()) return
            val uri = FileProvider.getUriForFile(context, authority, file)
            val isShareAction = chooserTitle.contains("分享") || chooserTitle.contains("导出")
            val intent = if (isShareAction) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mimeType.ifBlank { "*/*" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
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
                val outFile = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    File(dir, fileName).apply {
                        writeText(content, Charsets.UTF_8)
                    }
                }
                shareOrOpenFile(outFile.absolutePath.toPath(), mimeType, chooserTitle)
            }.onFailure { err ->
                onError("分享失败: ${err.message ?: "未知错误"}")
            }
        }
    }

    override fun prepareTempExportPath(fileName: String): Path {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        return File(dir, fileName).absolutePath.toPath()
    }

    override fun openExternalUrl(url: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private fun encodeAvatarFromUriAndroid(
    contentResolver: ContentResolver,
    uri: Uri,
    maxSizePx: Int = DEFAULT_AVATAR_SIZE_PX
): String? {
    if (maxSizePx <= 0) return null
    return runCatching {
        val orientation = runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        val minSide = min(bounds.outWidth, bounds.outHeight)
        val maxSide = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (minSide / (sampleSize * 2) >= maxSizePx) sampleSize *= 2
        while (maxSide / sampleSize > MAX_AVATAR_SIDE_PX) sampleSize *= 2

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inJustDecodeBounds = false
        }
        val decoded = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return@runCatching null

        var oriented: Bitmap = decoded
        var cropped: Bitmap = decoded
        var finalBitmap: Bitmap = decoded
        try {
            oriented = applyExifOrientationAndroid(decoded, orientation)
            val side = min(oriented.width, oriented.height)
            if (side <= 0) return@runCatching null
            val left = (oriented.width - side) / 2
            val top = (oriented.height - side) / 2
            cropped = if (left == 0 && top == 0 && oriented.width == side && oriented.height == side) {
                oriented
            } else {
                Bitmap.createBitmap(oriented, left, top, side, side)
            }
            finalBitmap = if (side > maxSizePx) {
                Bitmap.createScaledBitmap(cropped, maxSizePx, maxSizePx, true)
            } else {
                cropped
            }
            val preserveAlpha = hasTransparentPixelAndroid(finalBitmap)
            val out = ByteArrayOutputStream()
            val (format, quality, mimeType) = if (preserveAlpha) {
                Triple(Bitmap.CompressFormat.PNG, 100, "image/png")
            } else {
                Triple(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, "image/jpeg")
            }
            if (!finalBitmap.compress(format, quality, out)) return@runCatching null
            val bytes = out.toByteArray()
            if (bytes.isEmpty() || bytes.size > MAX_AVATAR_DECODED_BYTES) return@runCatching null
            "data:$mimeType;base64,${AppBase64.encodeToString(bytes)}"
        } finally {
            if (finalBitmap !== cropped && finalBitmap !== oriented && finalBitmap !== decoded) finalBitmap.recycle()
            if (cropped !== oriented && cropped !== decoded) cropped.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
        }
    }.getOrNull()
}

private fun applyExifOrientationAndroid(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

private fun hasTransparentPixelAndroid(bitmap: Bitmap): Boolean {
    if (!bitmap.hasAlpha()) return false
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return false
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    for (pixel in pixels) {
        if ((pixel ushr 24) < 255) return true
    }
    return false
}
