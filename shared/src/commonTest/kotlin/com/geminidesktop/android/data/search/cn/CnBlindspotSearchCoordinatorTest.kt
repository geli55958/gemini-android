package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.EngineFailureClass
import com.geminidesktop.android.domain.util.AppClock
import com.geminidesktop.android.domain.util.PlatformLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CnBlindspotSearchCoordinatorTest {

    private class FakeProvider(
        override val id: CnEngineId,
        override val defaultLimit: Int = 3,
        private val action: suspend (String, Int) -> ProviderResult
    ) : CnSearchProvider {
        private val lock = PlatformLock()
        private var count = 0
        val callCount: Int get() = lock.withLock { count }

        override suspend fun search(query: String, limit: Int): ProviderResult {
            lock.withLock { count++ }
            return action(query, limit)
        }
    }

    private fun hit(engine: CnEngineId, idx: Int, url: String = "https://${engine.wire}.example.com/$idx"): CnSearchHit =
        CnSearchHit(
            engine = engine,
            title = "${engine.label}测试标题$idx",
            url = url,
            snippet = "${engine.label}第${idx}条结构化摘要内容，包含事实信息。",
            sourceName = "${engine.label}源$idx",
            publishedHint = "2026-12-10"
        )

    @Test
    fun concurrentMainTrioMergesDedupesAndSkipsBingWhenAtLeast3Hits() = runTest {
        withContext(Dispatchers.Default) {
            val wechat = FakeProvider(CnEngineId.WECHAT) { _, _ ->
                delay(80)
                ProviderResult.Success(
                    listOf(
                        hit(CnEngineId.WECHAT, 1, "https://shared.example.com/post/1?utm_source=wx"),
                        hit(CnEngineId.WECHAT, 2)
                    )
                )
            }
            val bili = FakeProvider(CnEngineId.BILIBILI) { _, _ ->
                delay(80)
                ProviderResult.Success(
                    listOf(
                        hit(CnEngineId.BILIBILI, 1, "https://shared.example.com/post/1"),
                        hit(CnEngineId.BILIBILI, 2)
                    )
                )
            }
            val toutiao = FakeProvider(CnEngineId.TOUTIAO) { _, _ ->
                delay(80)
                ProviderResult.Success(listOf(hit(CnEngineId.TOUTIAO, 1)))
            }
            val bing = FakeProvider(CnEngineId.BING, defaultLimit = 4) { _, _ ->
                ProviderResult.Success(listOf(hit(CnEngineId.BING, 1)))
            }

            val coordinator = CnBlindspotSearchCoordinator(
                mainProviders = listOf(wechat, bili, toutiao),
                fallbackProvider = bing
            )

            val start = AppClock.nowEpochMillis()
            val bundle = coordinator.search("请问帮我查一下小米SU7最新评测吗？")
            val elapsed = AppClock.nowEpochMillis() - start

            assertEquals("小米SU7最新评测", bundle.query)
            assertEquals(4, bundle.items.size)
            assertTrue(elapsed < 600L, "Expected concurrent execution, took ${elapsed}ms")
            assertEquals(0, bing.callCount)
            val block = bundle.contextBlock
            assertNotNull(block)
            assertTrue(block.length <= SearchContextFormatter.MAX_CONTEXT_CHARS)
            assertTrue(block.startsWith("<cn_search_context>"))
        }
    }

    @Test
    fun perSourceTimeoutAndOuterHardTimeoutPreserveFastPartialResults() = runTest {
        withContext(Dispatchers.Default) {
            val fastWechat = FakeProvider(CnEngineId.WECHAT) { _, _ ->
                delay(30)
                ProviderResult.Success(listOf(hit(CnEngineId.WECHAT, 1), hit(CnEngineId.WECHAT, 2)))
            }
            val fastBili = FakeProvider(CnEngineId.BILIBILI) { _, _ ->
                delay(40)
                ProviderResult.Success(listOf(hit(CnEngineId.BILIBILI, 1)))
            }
            val slowToutiao = FakeProvider(CnEngineId.TOUTIAO) { _, _ ->
                delay(5_000)
                ProviderResult.Success(listOf(hit(CnEngineId.TOUTIAO, 1)))
            }

            val perSourceCoordinator = CnBlindspotSearchCoordinator(
                mainProviders = listOf(fastWechat, fastBili, slowToutiao),
                fallbackProvider = null,
                perSourceTimeoutMs = 150L,
                totalTimeoutMs = 1_000L
            )
            val resA = perSourceCoordinator.search("测试部分超时")
            assertEquals(3, resA.items.size)
            val toutiaoOutcomeA = resA.outcomes.first { it.engine == CnEngineId.TOUTIAO }
            assertEquals(EngineFailureClass.TRANSIENT, toutiaoOutcomeA.failureClass)

            val hardCapCoordinator = CnBlindspotSearchCoordinator(
                mainProviders = listOf(fastWechat, fastBili, slowToutiao),
                fallbackProvider = null,
                perSourceTimeoutMs = 2_000L,
                totalTimeoutMs = 1_000L
            )
            val start = AppClock.nowEpochMillis()
            val resB = hardCapCoordinator.search("测试外层硬超时", totalTimeoutMsOverride = 1_000L)
            val elapsed = AppClock.nowEpochMillis() - start
            assertTrue(elapsed < 1_800L, "Outer hard timeout should return quickly, took ${elapsed}ms")
            assertEquals(3, resB.items.size)
            assertNotNull(resB.contextBlock)
        }
    }

    @Test
    fun botWallRecordsCooldownAndSkipsCoolingProviderOnSecondSearch() = runTest {
        var now = 1_000_000L
        val cooldown = CooldownStore(clock = { now })

        val blockedWechat = FakeProvider(CnEngineId.WECHAT) { _, _ ->
            ProviderResult.BotWall("wechat antispider")
        }
        val healthyBili = FakeProvider(CnEngineId.BILIBILI) { _, _ ->
            ProviderResult.Success(listOf(hit(CnEngineId.BILIBILI, 1), hit(CnEngineId.BILIBILI, 2), hit(CnEngineId.BILIBILI, 3)))
        }

        val coordinator = CnBlindspotSearchCoordinator(
            mainProviders = listOf(blockedWechat, healthyBili),
            fallbackProvider = null,
            cooldownStore = cooldown,
            clock = { now }
        )

        val first = coordinator.search("第一次查询")
        assertEquals(1, blockedWechat.callCount)
        assertEquals(EngineFailureClass.BOT_WALL, first.outcomes.first { it.engine == CnEngineId.WECHAT }.failureClass)
        assertTrue(cooldown.isCoolingDown(CnEngineId.WECHAT))

        now += 10_000L
        val second = coordinator.search("第二次查询")
        assertEquals(1, blockedWechat.callCount)
        assertEquals(2, healthyBili.callCount)
        assertEquals(EngineFailureClass.COOLDOWN, second.outcomes.first { it.engine == CnEngineId.WECHAT }.failureClass)
        assertEquals(3, second.items.size)
    }

    @Test
    fun triggersBingFallbackOnlyWhenMainHitsBelow3AndBudgetRemains() = runTest {
        val wechat = FakeProvider(CnEngineId.WECHAT) { _, _ ->
            ProviderResult.Success(listOf(hit(CnEngineId.WECHAT, 1)))
        }
        val bili = FakeProvider(CnEngineId.BILIBILI) { _, _ ->
            ProviderResult.Success(listOf(hit(CnEngineId.BILIBILI, 1)))
        }
        val toutiao = FakeProvider(CnEngineId.TOUTIAO) { _, _ ->
            ProviderResult.Success(emptyList())
        }
        val bing = FakeProvider(CnEngineId.BING, defaultLimit = 4) { _, _ ->
            ProviderResult.Success(listOf(hit(CnEngineId.BING, 1), hit(CnEngineId.BING, 2)))
        }

        val coordinator = CnBlindspotSearchCoordinator(
            mainProviders = listOf(wechat, bili, toutiao),
            fallbackProvider = bing
        )

        val bundle = coordinator.search("冷门技术词条")
        assertEquals(1, bing.callCount)
        assertEquals(4, bundle.items.size)
        assertTrue(bundle.items.any { it.engine == CnEngineId.BING })
        assertNotNull(bundle.contextBlock)
    }

    @Test
    fun failsOpenWithEmptyBundleWhenAllProvidersFailOrThrow() = runTest {
        val throwingWechat = FakeProvider(CnEngineId.WECHAT) { _, _ ->
            throw IllegalStateException("unexpected dom crash")
        }
        val botWallBili = FakeProvider(CnEngineId.BILIBILI) { _, _ ->
            ProviderResult.BotWall("bilibili -352")
        }
        val errorToutiao = FakeProvider(CnEngineId.TOUTIAO) { _, _ ->
            ProviderResult.Error(EngineFailureClass.TRANSIENT, "socket reset")
        }
        val errorBing = FakeProvider(CnEngineId.BING, defaultLimit = 4) { _, _ ->
            throw RuntimeException("bing down")
        }

        val coordinator = CnBlindspotSearchCoordinator(
            mainProviders = listOf(throwingWechat, botWallBili, errorToutiao),
            fallbackProvider = errorBing
        )

        val bundle = coordinator.search("全部失败场景")
        assertTrue(bundle.isEmpty)
        assertEquals(emptyList<CnSearchHit>(), bundle.items)
        assertNull(bundle.contextBlock)
        assertEquals(4, bundle.outcomes.size)

        val emptyInput = coordinator.search("   ```code```  ")
        assertTrue(emptyInput.isEmpty)
        assertNull(emptyInput.contextBlock)
    }

    @Test
    fun respectsPerCallEnabledEnginesOverrideAndResetHook() = runTest {
        var resetCalls = 0
        val wechat = FakeProvider(CnEngineId.WECHAT) { _, _ ->
            ProviderResult.BotWall("antispider")
        }
        val bili = FakeProvider(CnEngineId.BILIBILI) { _, _ ->
            ProviderResult.Success(listOf(hit(CnEngineId.BILIBILI, 1)))
        }
        val coordinator = CnBlindspotSearchCoordinator(
            mainProviders = listOf(wechat, bili),
            fallbackProvider = null,
            onResetHook = { resetCalls++ }
        )

        val bundle = coordinator.search("指定引擎", enabledEngines = setOf(CnEngineId.BILIBILI))
        assertEquals(0, wechat.callCount)
        assertEquals(1, bili.callCount)
        assertEquals(1, bundle.items.size)

        coordinator.cooldownStore.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "blocked")
        assertTrue(coordinator.cooldownStore.isCoolingDown(CnEngineId.WECHAT))
        coordinator.resetRuntimeState()
        assertEquals(1, resetCalls)
        assertTrue(!coordinator.cooldownStore.isCoolingDown(CnEngineId.WECHAT))
    }
}
