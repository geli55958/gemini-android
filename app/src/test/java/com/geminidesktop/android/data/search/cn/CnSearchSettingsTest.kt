package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.data.storage.BlobStore
import com.geminidesktop.android.data.storage.InMemorySecretVault
import com.geminidesktop.android.data.storage.LocalRepository
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.CnSearchSettings
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CnSearchSettingsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultsToOffModeAllFourEnginesEnabledAnd2500MsTimeout() {
        val settings = CnSearchSettings()

        assertEquals(CnSearchMode.OFF, settings.mode)
        assertEquals(CnEngineId.DEFAULT_ALL.toSet(), settings.enabledEngineSet)
        CnEngineId.entries.forEach { engine ->
            assertTrue("Expected $engine enabled by default", settings.isEngineEnabled(engine))
        }
        assertEquals(CnBlindspotSearchCoordinator.DEFAULT_TOTAL_TIMEOUT_MS, settings.timeoutMs)
    }

    @Test
    fun persistsModeEngineTogglesAndEmptyEngineListInLocalRepository() = runTest {
        val root = tempFolder.newFolder("cn_settings_repo")
        val repo = LocalRepository(root, InMemorySecretVault(), BlobStore(root))

        repo.updateSettings { s ->
            s.copy(
                cnSearch = s.cnSearch
                    .copy(mode = CnSearchMode.AUTO, timeoutMs = 4_000L)
                    .withEngineEnabled(CnEngineId.TOUTIAO, false)
                    .withEngineEnabled(CnEngineId.BING, false)
            )
        }

        val reloaded = repo.getSettings().cnSearch
        assertEquals(CnSearchMode.AUTO, reloaded.mode)
        assertEquals(4_000L, reloaded.timeoutMs)
        assertTrue(reloaded.isEngineEnabled(CnEngineId.WECHAT))
        assertTrue(reloaded.isEngineEnabled(CnEngineId.BILIBILI))
        assertFalse(reloaded.isEngineEnabled(CnEngineId.TOUTIAO))
        assertFalse(reloaded.isEngineEnabled(CnEngineId.BING))
        assertEquals(setOf(CnEngineId.BILIBILI, CnEngineId.WECHAT), reloaded.enabledEngineSet)

        // Turning off all 4 engines must persist an empty list rather than reverting to defaults.
        repo.updateSettings { s ->
            s.copy(
                cnSearch = s.cnSearch
                    .copy(mode = CnSearchMode.FORCE, timeoutMs = 99_000L)
                    .withEngineEnabled(CnEngineId.WECHAT, false)
                    .withEngineEnabled(CnEngineId.BILIBILI, false)
            )
        }

        val allOff = repo.getSettings().cnSearch
        assertEquals(CnSearchMode.ALWAYS, allOff.mode)
        assertTrue(allOff.enabledEngines.isEmpty())
        assertEquals(CnSearchSettings.MAX_TIMEOUT_MS, allOff.normalizedTimeoutMs)
    }
}
