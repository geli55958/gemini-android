package com.geminidesktop.android.viewmodel

import okio.Path.Companion.toPath
import java.io.File

/**
 * Android/JVM convenience overload preserving `exportNotebookZip(File)` for existing callers/tests.
 */
suspend fun NotebookViewModel.exportNotebookZip(
    outputFile: File,
    notebookId: String? = null
): Result<File> = exportNotebookZip(outputFile.absolutePath.toPath(), notebookId).map { outputFile }
