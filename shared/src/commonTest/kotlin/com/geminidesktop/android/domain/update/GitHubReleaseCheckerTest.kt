package com.geminidesktop.android.domain.update

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GitHubReleaseCheckerTest {

    private class FakeStore(var state: UpdateCacheState = UpdateCacheState()) : UpdateStateStore {
        override suspend fun read(): UpdateCacheState = state
        override suspend fun write(state: UpdateCacheState) {
            this.state = state
        }
    }

    private class FakeHttpClient(
        private val handler: (url: String, headers: Map<String, String>) -> UpdateHttpResponse
    ) : UpdateHttpClient {
        var callCount: Int = 0
        var lastUrl: String? = null
        var lastHeaders: Map<String, String> = emptyMap()

        override suspend fun get(url: String, headers: Map<String, String>): UpdateHttpResponse {
            callCount++
            lastUrl = url
            lastHeaders = headers
            return handler(url, headers)
        }
    }

    private val sampleReleaseJson = """
        {
          "tag_name": "v1.5.0",
          "name": "v1.5.0 更新",
          "body": "### 新特性\n- 自动更新支持",
          "html_url": "https://github.com/lige55958/gemini-android/releases/tag/v1.5.0",
          "published_at": "2027-01-02T12:00:00Z",
          "draft": false,
          "prerelease": false,
          "assets": [
            {
              "name": "Gemini-iOS-v1.5.0.ipa",
              "browser_download_url": "https://github.com/lige55958/gemini-android/releases/download/v1.5.0/Gemini-iOS-v1.5.0.ipa",
              "size": 31000000
            },
            {
              "name": "gemini-android-v1.5.0-release.apk",
              "browser_download_url": "https://github.com/lige55958/gemini-android/releases/download/v1.5.0/gemini-android-v1.5.0-release.apk",
              "size": 24000000
            },
            {
              "name": "gemini-android-v1.5.0-release.apk.sha256",
              "browser_download_url": "https://github.com/lige55958/gemini-android/releases/download/v1.5.0/gemini-android-v1.5.0-release.apk.sha256",
              "size": 98
            }
          ]
        }
    """.trimIndent()

    @Test
    fun sendsAnonymousGithubHeadersAndCachesEtagFor304Reuse() = runBlocking {
        var now = 1_000_000L
        val store = FakeStore()
        var respond304 = false
        val http = FakeHttpClient { _, _ ->
            if (!respond304) {
                UpdateHttpResponse(
                    statusCode = 200,
                    body = sampleReleaseJson,
                    etag = "\"etag-150\""
                )
            } else {
                UpdateHttpResponse(statusCode = 304, body = "", etag = "\"etag-150\"")
            }
        }
        val checker = GitHubReleaseChecker(httpClient = http, stateStore = store, nowEpochMs = { now })

        val first = checker.checkForUpdates(currentVersion = "1.4.1", manual = false)
        assertIs<UpdateCheckResult.UpdateAvailable>(first)
        assertEquals("v1.5.0", first.release.tagName)
        assertEquals("gemini-android-v1.5.0-release.apk", first.release.apkAsset.name)
        assertEquals("gemini-android-v1.5.0-release.apk.sha256", first.release.sha256Asset?.name)
        assertEquals(UpdateConfig.ACCEPT_HEADER, http.lastHeaders["Accept"])
        assertTrue(http.lastHeaders["User-Agent"]?.contains("GeminiAndroid/1.4.1") == true)
        assertNull(http.lastHeaders["Authorization"])
        assertNull(http.lastHeaders["If-None-Match"])
        assertEquals("\"etag-150\"", store.state.etag)

        // Advance beyond 12 hours and respond with 304 Not Modified
        now += UpdateConfig.AUTO_CHECK_COOLDOWN_MS + 1_000L
        respond304 = true
        val second = checker.checkForUpdates(currentVersion = "1.4.1", manual = false)
        assertIs<UpdateCheckResult.UpdateAvailable>(second)
        assertEquals("\"etag-150\"", http.lastHeaders["If-None-Match"])
        assertEquals("v1.5.0", second.release.tagName)
        assertEquals(2, http.callCount)
    }

    @Test
    fun respects12HourCooldownForAutoCheckButBypassesForManualCheck() = runBlocking {
        var now = 5_000_000L
        val store = FakeStore()
        val http = FakeHttpClient { _, _ ->
            UpdateHttpResponse(statusCode = 200, body = sampleReleaseJson, etag = "\"e1\"")
        }
        val checker = GitHubReleaseChecker(httpClient = http, stateStore = store, nowEpochMs = { now })

        val first = checker.checkForUpdates(currentVersion = "1.4.1", manual = false)
        assertIs<UpdateCheckResult.UpdateAvailable>(first)
        assertEquals(1, http.callCount)

        // 2 hours later -> auto check should NOT call network
        now += 2L * 60L * 60L * 1000L
        val cooledDown = checker.checkForUpdates(currentVersion = "1.4.1", manual = false)
        assertIs<UpdateCheckResult.SkippedCooldown>(cooledDown)
        assertEquals(1, http.callCount)
        assertEquals("v1.5.0", cooledDown.cachedAvailableUpdate?.tagName)
        assertFalse(cooledDown.isIgnored)

        // Manual check inside 12 hours MUST hit network (with ETag)
        val manual = checker.checkForUpdates(currentVersion = "1.4.1", manual = true)
        assertIs<UpdateCheckResult.UpdateAvailable>(manual)
        assertEquals(2, http.callCount)
    }

    @Test
    fun ignoresVersionForAutoCheckUntilNewerReleaseArrivesAndManualOverridesIgnore() = runBlocking {
        var now = 10_000_000L
        val store = FakeStore()
        var remoteBody = sampleReleaseJson
        val http = FakeHttpClient { _, _ ->
            UpdateHttpResponse(statusCode = 200, body = remoteBody, etag = "\"e-ign\"")
        }
        val checker = GitHubReleaseChecker(httpClient = http, stateStore = store, nowEpochMs = { now })

        checker.ignoreVersion("v1.5.0")

        val autoIgnored = checker.checkForUpdates(currentVersion = "1.4.1", manual = false)
        assertIs<UpdateCheckResult.Ignored>(autoIgnored)

        // Manual check overrides ignore!
        val manual = checker.checkForUpdates(currentVersion = "1.4.1", manual = true)
        assertIs<UpdateCheckResult.UpdateAvailable>(manual)

        // Newer release v1.5.1 breaks through ignore on auto check
        now += UpdateConfig.AUTO_CHECK_COOLDOWN_MS + 1000L
        remoteBody = sampleReleaseJson.replace("v1.5.0", "v1.5.1")
        val autoNewer = checker.checkForUpdates(currentVersion = "1.4.1", manual = false)
        assertIs<UpdateCheckResult.UpdateAvailable>(autoNewer)
        assertEquals("v1.5.1", autoNewer.release.tagName)
    }

    @Test
    fun reportsUpToDateAndRateLimitWithBrowserFallback() = runBlocking {
        val store = FakeStore()
        val httpUpToDate = FakeHttpClient { _, _ ->
            UpdateHttpResponse(statusCode = 200, body = sampleReleaseJson, etag = "\"e2\"")
        }
        val checker1 = GitHubReleaseChecker(httpClient = httpUpToDate, stateStore = store)
        val upToDate = checker1.checkForUpdates(currentVersion = "1.5.0", manual = true)
        assertIs<UpdateCheckResult.UpToDate>(upToDate)

        val httpRateLimited = FakeHttpClient { _, _ ->
            UpdateHttpResponse(
                statusCode = 403,
                body = """{"message":"API rate limit exceeded"}""",
                rateLimitRemaining = 0
            )
        }
        val checker2 = GitHubReleaseChecker(httpClient = httpRateLimited, stateStore = FakeStore())
        val limited = checker2.checkForUpdates(currentVersion = "1.4.1", manual = true)
        assertIs<UpdateCheckResult.NetworkOrRateLimited>(limited)
        assertTrue(limited.isRateLimited)
        assertEquals(UpdateConfig.RELEASES_WEB_URL, limited.releasesWebUrl)
    }
}
