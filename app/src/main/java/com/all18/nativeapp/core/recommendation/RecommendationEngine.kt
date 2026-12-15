package com.all18.nativeapp.core.recommendation

import com.all18.nativeapp.core.model.VideoItem
import com.all18.nativeapp.core.util.QualityFilter
import kotlin.math.abs
import kotlin.math.sqrt

enum class FeedbackEvent(val weight: Double) {
    VIEW(1.0),
    LIKE(4.0),
    SAVE(2.5),
    SEARCH(2.0)
}

data class UserProfile(
    val userId: String,
    val sourceWeights: Map<String, Double> = emptyMap(),
    val authorWeights: Map<String, Double> = emptyMap(),
    val tokenWeights: Map<String, Double> = emptyMap(),
    val categoryWeights: Map<String, Double> = emptyMap(),
    val durationPreference: Double = 0.0,
    val durationSamples: Int = 0,
    val viewCount: Int = 0,
    val likeCount: Int = 0,
    val lastUpdated: Long = 0L,
    val seenIds: Set<String> = emptySet()
)

/**
 * Personalized recommendation engine.
 *
 * - Builds a per-user profile from views, likes, saves and searches.
 * - Ranks candidates by source/author/token/category affinity, quality, freshness and duration.
 * - Adds deterministic per-user exploration jitter so different users get different cold-start feeds.
 * - Greedy diversity pass avoids consecutive same-source items and near-duplicate titles.
 */
object RecommendationEngine {
    private const val DECAY = 0.985
    private const val MAX_WEIGHT = 30.0
    private const val MAX_SEEN = 3000

    fun normalizeTokens(title: String): Set<String> {
        val cleaned = title
            .replace(Regex("(?i)\\[.*?\\]|\\(.*?\\)|720p|1080p|4k|60fps|\\bhd\\b|full hd"), " ")
            .replace(Regex("(?i)\\b(pornhub|xvideos|xnxx|eporner|youporn|redtube|justporn|porn300|porntrex|xhamster|porn\\.com|redgifs|tnaflix|sunporno|youjizz)\\b"), " ")
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .lowercase()
        return cleaned.split(Regex("\\s+"))
            .filter { it.length > 2 }
            .toSet()
    }

    fun updateProfile(
        profile: UserProfile,
        video: VideoItem,
        event: FeedbackEvent,
        category: String = "",
        now: Long = System.currentTimeMillis()
    ): UserProfile {
        val w = event.weight
        val source = video.source.lowercase()
        val author = video.author.lowercase()
        val tokens = normalizeTokens(video.title)

        val sources = decay(profile.sourceWeights).toMutableMap()
        sources[source] = ((sources[source] ?: 0.0) + w).coerceAtMost(MAX_WEIGHT)

        val authors = decay(profile.authorWeights).toMutableMap()
        if (author.isNotBlank()) {
            authors[author] = ((authors[author] ?: 0.0) + w * 1.2).coerceAtMost(MAX_WEIGHT)
        }

        val tokenWeights = decay(profile.tokenWeights).toMutableMap()
        if (tokens.isNotEmpty()) {
            val perToken = w * 0.8 / sqrt(tokens.size.toDouble())
            for (token in tokens) {
                tokenWeights[token] = ((tokenWeights[token] ?: 0.0) + perToken).coerceAtMost(MAX_WEIGHT)
            }
        }

        val categories = decay(profile.categoryWeights).toMutableMap()
        if (category.isNotBlank()) {
            val key = category.lowercase()
            categories[key] = ((categories[key] ?: 0.0) + w * 0.7).coerceAtMost(MAX_WEIGHT)
        }

        val durationSamples = if (video.durationSeconds > 0) profile.durationSamples + 1 else profile.durationSamples
        val durationPreference = if (video.durationSeconds > 0) {
            val n = profile.durationSamples
            (profile.durationPreference * n + video.durationSeconds) / (n + 1)
        } else {
            profile.durationPreference
        }

        val seen = LinkedHashSet(profile.seenIds)
        seen.remove(video.id)
        seen.add(video.id)
        while (seen.size > MAX_SEEN) {
            seen.remove(seen.first())
        }

        return profile.copy(
            sourceWeights = sources,
            authorWeights = authors,
            tokenWeights = tokenWeights,
            categoryWeights = categories,
            durationPreference = durationPreference,
            durationSamples = durationSamples,
            viewCount = profile.viewCount + if (event == FeedbackEvent.VIEW) 1 else 0,
            likeCount = profile.likeCount + if (event == FeedbackEvent.LIKE) 1 else 0,
            lastUpdated = now,
            seenIds = seen
        )
    }

    fun updateProfileForSearch(
        profile: UserProfile,
        query: String,
        source: String = "",
        category: String = "",
        now: Long = System.currentTimeMillis()
    ): UserProfile {
        val tokens = normalizeTokens(query)
        val tokenWeights = decay(profile.tokenWeights).toMutableMap()
        if (tokens.isNotEmpty()) {
            val perToken = FeedbackEvent.SEARCH.weight * 0.8 / sqrt(tokens.size.toDouble())
            for (token in tokens) {
                tokenWeights[token] = ((tokenWeights[token] ?: 0.0) + perToken).coerceAtMost(MAX_WEIGHT)
            }
        }
        val sources = decay(profile.sourceWeights).toMutableMap()
        if (source.isNotBlank() && !source.equals("Todas", ignoreCase = true)) {
            val key = source.lowercase()
            sources[key] = ((sources[key] ?: 0.0) + FeedbackEvent.SEARCH.weight * 0.5).coerceAtMost(MAX_WEIGHT)
        }
        val categories = decay(profile.categoryWeights).toMutableMap()
        if (category.isNotBlank() && !category.equals("Todos", ignoreCase = true)) {
            val key = category.lowercase()
            categories[key] = ((categories[key] ?: 0.0) + FeedbackEvent.SEARCH.weight * 0.5).coerceAtMost(MAX_WEIGHT)
        }
        return profile.copy(
            sourceWeights = sources,
            tokenWeights = tokenWeights,
            categoryWeights = categories,
            lastUpdated = now
        )
    }

    fun score(
        video: VideoItem,
        profile: UserProfile,
        category: String,
        seen: Set<String>,
        jitter: Double
    ): Double {
        val source = video.source.lowercase()
        val author = video.author.lowercase()
        val tokens = normalizeTokens(video.title)
        val sourceW = profile.sourceWeights[source] ?: 0.0
        val authorW = profile.authorWeights[author] ?: 0.0
        val categoryW = profile.categoryWeights[category.lowercase()] ?: 0.0
        val tokenW = if (tokens.isEmpty()) 0.0 else {
            tokens.sumOf { profile.tokenWeights[it] ?: 0.0 } / sqrt(tokens.size.toDouble())
        }
        val qualityBonus = when (QualityFilter.qualityRank(video)) {
            4 -> 1.8
            3 -> 1.4
            2 -> 0.9
            1 -> 0.2
            else -> 0.0
        }
        val unseenBonus = if (seen.contains(video.id)) -2.5 else 1.0
        val durationBonus = if (profile.durationSamples >= 3 && video.durationSeconds > 0) {
            -(abs(video.durationSeconds - profile.durationPreference) / 1800.0).coerceAtMost(1.0)
        } else 0.0
        return 1.0 + sourceW * 0.8 + authorW * 1.2 + categoryW * 0.6 + tokenW * 0.9 +
            qualityBonus + unseenBonus + durationBonus + jitter
    }

    fun rank(
        videos: List<VideoItem>,
        profile: UserProfile,
        seen: Set<String> = emptySet(),
        category: String = "",
        cycleSeed: Int = 0,
        limit: Int = Int.MAX_VALUE
    ): List<VideoItem> {
        if (videos.isEmpty()) return emptyList()
        val unique = LinkedHashMap<String, VideoItem>()
        for (v in videos) {
            if (!unique.containsKey(v.id)) unique[v.id] = v
        }
        val candidates = unique.values.toMutableList()
        val tokensById = candidates.associate { it.id to normalizeTokens(it.title) }
        val baseScores = candidates.associate {
            it.id to score(it, profile, category, seen, jitterFor(profile.userId, it.id, cycleSeed))
        }.toMutableMap()

        val selected = ArrayList<VideoItem>(minOf(limit, candidates.size))
        val recentSources = ArrayDeque<String>()
        val selectedTokens = mutableListOf<Set<String>>()
        val tokenIndex = mutableMapOf<String, MutableList<Int>>()

        while (selected.size < limit && candidates.isNotEmpty()) {
            var bestIdx = 0
            var bestScore = Double.NEGATIVE_INFINITY
            for (i in candidates.indices) {
                val v = candidates[i]
                var s = baseScores[v.id] ?: 0.0
                val src = v.source.lowercase()
                if (recentSources.isNotEmpty()) {
                    if (recentSources.last() == src) s -= 3.0
                    else if (src in recentSources) s -= 1.2
                }
                val tokens = tokensById[v.id] ?: emptySet()
                if (tokens.size >= 3 && selectedTokens.isNotEmpty()) {
                    val candidateIndices = HashSet<Int>()
                    for (t in tokens) tokenIndex[t]?.let { candidateIndices.addAll(it) }
                    var maxSim = 0.0
                    for (idx in candidateIndices) {
                        val sel = selectedTokens[idx]
                        val inter = tokens.count { it in sel }
                        val minSize = minOf(tokens.size, sel.size)
                        if (minSize > 0) maxSim = maxOf(maxSim, inter.toDouble() / minSize)
                    }
                    s -= maxSim * 1.5
                }
                if (s > bestScore) {
                    bestScore = s
                    bestIdx = i
                }
            }
            val chosen = candidates.removeAt(bestIdx)
            selected.add(chosen)
            val src = chosen.source.lowercase()
            recentSources.addLast(src)
            while (recentSources.size > 2) recentSources.removeFirst()
            val tokens = tokensById[chosen.id] ?: emptySet()
            if (tokens.size >= 3) {
                val idx = selectedTokens.size
                selectedTokens.add(tokens)
                for (t in tokens) tokenIndex.getOrPut(t) { mutableListOf() }.add(idx)
            }
        }
        return selected
    }

    private fun decay(map: Map<String, Double>): Map<String, Double> =
        map.mapValues { it.value * DECAY }

    private fun jitterFor(userId: String, videoId: String, cycleSeed: Int): Double {
        val h = "$userId|$videoId|$cycleSeed".hashCode()
        val r = ((h and 0x7fffffff) % 1000) / 1000.0
        return (r - 0.5) * 0.7
    }
}
