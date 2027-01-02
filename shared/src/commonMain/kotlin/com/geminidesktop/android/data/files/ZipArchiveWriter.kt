package com.geminidesktop.android.data.files

import com.geminidesktop.android.data.files.parsers.buildZipArchiveBytes
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * Pure-Kotlin representation of a UTF-8 text entry inside an exported ZIP archive.
 */
data class ZipTextEntry(
    val path: String,
    val content: String
)

/**
 * Cross-platform ZIP writer abstraction backed by Okio [Path] + [buildZipArchiveBytes].
 */
interface ZipArchiveWriter {
    fun writeTextEntriesToPath(outputPath: Path, entries: List<ZipTextEntry>)
}

object DefaultZipArchiveWriter : ZipArchiveWriter {
    override fun writeTextEntriesToPath(outputPath: Path, entries: List<ZipTextEntry>) {
        val fs = FileSystem.SYSTEM
        outputPath.parent?.let { parent ->
            if (!fs.exists(parent)) fs.createDirectories(parent)
        }
        val bytes = buildZipArchiveBytes(entries)
        fs.write(outputPath) {
            write(bytes)
        }
    }
}
