package com.geminidesktop.android.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateCacheCleanerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cleansOldAndCurrentVersionApksAndPartFilesWhileKeepingNewerApks() {
        val updatesDir = tempFolder.newFolder("updates")
        val olderApk = File(updatesDir, "update-v1.3.9.apk").apply { writeText("old") }
        val currentApk = File(updatesDir, "update-v1.4.1.apk").apply { writeText("cur") }
        val newerApk = File(updatesDir, "update-v1.5.0.apk").apply { writeText("new") }
        val partFile = File(updatesDir, "update-v1.5.0.apk.part").apply { writeText("partial") }

        val removed = UpdateCacheCleaner.cleanObsoleteCaches(
            updatesDir = updatesDir,
            currentVersion = "1.4.1"
        )

        assertTrue(removed >= 3)
        assertFalse(olderApk.exists())
        assertFalse(currentApk.exists())
        assertFalse(partFile.exists())
        assertTrue(newerApk.exists())
    }
}
