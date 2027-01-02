package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import io.ktor.http.Url

/**
 * Multi-engine search result deduplication and fair interleaving.
 *
 * Aligns with `dsh-free-search` `lib/url_norm.js`, `lib/dedupe.js`, and `lib/search_quality.js`:
 * - Strips known tracking query params before exact-URL deduplication.
 * - Uses a lightweight 16-hash MinHash over normalized `title + snippet` (threshold 0.8) to drop syndicated copies.
 * - Round-robin interleaves engines so no single source dominates the top slots within the 1,500-char budget.
 */
object CnResultMerger {

    private const val NEAR_DUP_THRESHOLD = 0.8
    private const val MINHASH_SIZE = 16

    private val TRACKING_PARAMS = setOf(
        "gclid", "gclsrc", "dclid", "yclid",
        "fbclid", "igshid", "ttclid",
        "msclkid", "mc_cid", "mc_eid", "_gl",
        "spm", "spm_id_from", "vd_source",
        "share_medium", "share_source", "share_plat"
    )

    private val MINHASH_SEEDS: IntArray = IntArray(MINHASH_SIZE) { i ->
        ((i + 1).toLong() * 0x9E3779B1L).toInt()
    }

    private val URL_IN_TEXT_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val NON_CONTENT_REGEX = Regex("[\\s\\p{P}\\p{S}]+")

    fun merge(hits: List<CnSearchHit>): List<CnSearchHit> {
        if (hits.isEmpty()) return emptyList()

        // Step 1: exact URL dedupe + MinHash near-duplicate dedupe preserving original order.
        val deduped = ArrayList<CnSearchHit>(hits.size)
        val seenUrls = HashSet<String>()
        val signatures = ArrayList<IntArray>()

        for (hit in hits) {
            if (hit.title.isBlank() || hit.url.isBlank()) continue
            val normUrl = normalizeUrlForDedupe(hit.url)
            if (!seenUrls.add(normUrl)) continue

            val sig = minHash("${hit.title} ${hit.snippet}")
            if (sig != null && signatures.any { similarity(it, sig) >= NEAR_DUP_THRESHOLD }) {
                continue
            }
            if (sig != null) signatures.add(sig)
            deduped.add(hit)
        }

        if (deduped.size <= 1) return deduped

        // Step 2: round-robin interleave by engine while preserving per-engine rank order.
        val byEngine = LinkedHashMap<CnEngineId, ArrayList<CnSearchHit>>()
        deduped.forEach { hit ->
            byEngine.getOrPut(hit.engine) { ArrayList() }.add(hit)
        }

        val groups = byEngine.values.toList()
        val maxGroupSize = groups.maxOf { it.size }
        val interleaved = ArrayList<CnSearchHit>(deduped.size)
        for (round in 0 until maxGroupSize) {
            for (group in groups) {
                if (round < group.size) {
                    interleaved.add(group[round])
                }
            }
        }
        return interleaved
    }

    fun normalizeUrlForDedupe(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val uri = Url(trimmed)
            val scheme = uri.protocol.name.lowercase()
            val host = uri.host.lowercase()
            if (host.isEmpty()) return trimmed.lowercase().trimEnd('/')
            val portPart = if (uri.specifiedPort > 0 &&
                !((scheme == "http" && uri.specifiedPort == 80) || (scheme == "https" && uri.specifiedPort == 443))
            ) {
                ":${uri.specifiedPort}"
            } else {
                ""
            }
            val path = uri.encodedPath.trimEnd('/')
            val filteredQuery = uri.encodedQuery.takeIf { it.isNotEmpty() }?.let { query ->
                query.split('&')
                    .filter { pair ->
                        if (pair.isEmpty()) return@filter false
                        val key = pair.substringBefore('=').lowercase()
                        key !in TRACKING_PARAMS && !key.startsWith("utm_")
                    }
                    .joinToString("&")
                    .takeIf { it.isNotEmpty() }
            }
            buildString {
                append(scheme).append("://").append(host).append(portPart).append(path)
                if (filteredQuery != null) append('?').append(filteredQuery)
            }
        }.getOrElse {
            trimmed.lowercase().trimEnd('/')
        }
    }

    private fun minHash(text: String): IntArray? {
        val normalized = URL_IN_TEXT_REGEX.replace(text.lowercase(), " ")
            .replace(NON_CONTENT_REGEX, "")
        if (normalized.isEmpty()) return null

        val shingleSize = if (normalized.length >= 6) 3 else normalized.length
        val shingles = HashSet<String>()
        for (i in 0..(normalized.length - shingleSize)) {
            shingles.add(normalized.substring(i, i + shingleSize))
        }
        if (shingles.isEmpty()) return null

        return IntArray(MINHASH_SIZE) { idx ->
            val seed = MINHASH_SEEDS[idx]
            var minVal = Long.MAX_VALUE
            for (shingle in shingles) {
                val h = fnv1a32(shingle, seed).toLong() and 0xFFFFFFFFL
                if (h < minVal) minVal = h
            }
            minVal.toInt()
        }
    }

    private fun fnv1a32(text: String, seed: Int): Int {
        var hash = (0x811C9DC5.toInt() xor seed)
        for (i in 0 until text.length) {
            hash = hash xor text[i].code
            hash *= 16777619
        }
        return hash
    }

    private fun similarity(a: IntArray, b: IntArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var same = 0
        for (i in a.indices) {
            if (a[i] == b[i]) same++
        }
        return same.toDouble() / a.size
    }
}
