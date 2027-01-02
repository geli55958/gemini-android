package com.geminidesktop.android.data.files

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin representation of a UTF-8 text entry inside an exported ZIP archive.
 */
data class ZipTextEntry(
    val path: String,
    val content: String
)

/**
 * Platform-swappable ZIP writer abstraction decoupling `NotebookViewModel` from `java.util.zip`.
 */
interface ZipArchiveWriter {
    fun writeTextEntriesToFile(outputFile: File, entries: List<ZipTextEntry>)
}

/**
 * Default JVM/Android ZIP writer implementation using [ZipOutputStream].
 */
object JvmZipArchiveWriter : ZipArchiveWriter {
    override fun writeTextEntriesToFile(outputFile: File, entries: List<ZipTextEntry>) {
        outputFile.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            for (entry in entries) {
                zos.putNextEntry(ZipEntry(entry.path))
                zos.write(entry.content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }
}
