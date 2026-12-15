package com.all18.nativeapp.core.recommendation

import com.all18.nativeapp.core.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationEngineTest {

    private fun video(
        id: String,
        source: String = "Pornhub",
        title: String = "Unique title $id",
        author: String = "Author $id",
        quality: String = "HD",
        duration: Int = 600
    ) = VideoItem(
        id = id,
        title = title,
        thumbUrl = "",
        pageUrl = "https://example.com/$id",
        durationText = "10:00",
        durationSeconds = duration,
        author = author,
        source = source,
        quality = quality
    )

    @Test
    fun coldStartDifferentUsersGetDifferentOrder() {
        val videos = (1..12).map { i ->
            val source = listOf("Pornhub", "XVideos", "TNAFlix")[i % 3]
            video("v$i", source, "Unique clip alpha${'a' + i} beta${'b' + i} gamma${'c' + i}")
        }
        val userA = UserProfile(userId = "user-A")
        val userB = UserProfile(userId = "user-B")
        val orderA = RecommendationEngine.rank(videos, userA, cycleSeed = 1).map { it.id }
        val orderB = RecommendationEngine.rank(videos, userB, cycleSeed = 1).map { it.id }
        assertEquals(12, orderA.size)
        assertEquals(12, orderB.size)
        assertTrue("Different users should get different cold-start order", orderA != orderB)
    }

    @Test
    fun likedTokensAndSourceRankMatchingContentHigher() {
        val liked = video("liked", "Pornhub", "cooking pasta recipe", "Chef")
        val similar = video("similar", "Pornhub", "cooking pasta recipe", "Chef")
        val unrelated = video("unrelated", "XVideos", "racing cars speedway", "Driver")
        val profile = RecommendationEngine.updateProfile(
            UserProfile(userId = "u1"),
            liked,
            FeedbackEvent.LIKE,
            category = "Latinas"
        )
        assertTrue(profile.tokenWeights.containsKey("cooking"))
        assertTrue(profile.sourceWeights["pornhub"]!! > 0.0)
        assertTrue(profile.authorWeights["chef"]!! > 0.0)
        assertTrue(profile.categoryWeights["latinas"]!! > 0.0)

        val ranked = RecommendationEngine.rank(
            listOf(unrelated, similar),
            profile,
            seen = emptySet(),
            category = "Latinas",
            cycleSeed = 2
        )
        assertEquals("similar", ranked.first().id)
    }

    @Test
    fun seenVideosRankLowerThanUnseen() {
        val a = video("seen_a", "Pornhub", "alpha unique clip one")
        val b = video("unseen_b", "Pornhub", "beta unique clip two")
        val profile = UserProfile(userId = "u2")
        val ranked = RecommendationEngine.rank(
            listOf(a, b),
            profile,
            seen = setOf("seen_a"),
            cycleSeed = 3
        )
        assertEquals("unseen_b", ranked.first().id)
    }

    @Test
    fun diversityAvoidsConsecutiveSameSource() {
        val sources = listOf("Pornhub", "XVideos", "TNAFlix")
        val videos = sources.flatMapIndexed { sIdx, src ->
            (1..4).map { i ->
                video(
                    "s${sIdx}_$i",
                    src,
                    "${src.lowercase()} alpha${'a' + sIdx}${'a' + i} beta${'b' + i} gamma${'c' + i}"
                )
            }
        }
        val ranked = RecommendationEngine.rank(videos, UserProfile(userId = "u3"), cycleSeed = 4)
        assertEquals(12, ranked.size)
        for (i in 1 until ranked.size) {
            assertTrue(
                "Consecutive same source at $i: ${ranked[i - 1].source}",
                ranked[i - 1].source != ranked[i].source
            )
        }
    }

    @Test
    fun searchUpdateAddsTokensSourceAndCategory() {
        val profile = RecommendationEngine.updateProfileForSearch(
            UserProfile(userId = "u4"),
            query = "cooking pasta",
            source = "Pornhub",
            category = "Latinas"
        )
        assertTrue(profile.tokenWeights.containsKey("cooking"))
        assertTrue(profile.tokenWeights.containsKey("pasta"))
        assertTrue(profile.sourceWeights["pornhub"]!! > 0.0)
        assertTrue(profile.categoryWeights["latinas"]!! > 0.0)
    }

    @Test
    fun weightsAreDecayedAndCapped() {
        var profile = UserProfile(userId = "u5")
        val v = video("cap", "Pornhub", "cooking pasta recipe", "Chef")
        repeat(60) {
            profile = RecommendationEngine.updateProfile(profile, v, FeedbackEvent.LIKE)
        }
        assertTrue(profile.sourceWeights.values.all { it <= 30.0 })
        assertTrue(profile.tokenWeights.values.all { it <= 30.0 })
        assertTrue(profile.authorWeights.values.all { it <= 30.0 })
        assertTrue(profile.seenIds.contains("cap"))
        assertEquals(60, profile.likeCount)
    }

    @Test
    fun normalizeTokensStripsBrandsAndQuality() {
        val tokens = RecommendationEngine.normalizeTokens("Pornhub [HD] Cooking-Pasta 1080p Recipe!")
        assertTrue(tokens.contains("cooking"))
        assertTrue(tokens.contains("pasta"))
        assertTrue(tokens.contains("recipe"))
        assertFalse(tokens.contains("pornhub"))
        assertFalse(tokens.contains("1080p"))
    }

    @Test
    fun higherQualityRanksAboveLowerQuality() {
        val uhd = video("uhd", "Pornhub", "alpha unique clip one", quality = "4K")
        val fhd = video("fhd", "Pornhub", "beta unique clip two", quality = "1080p")
        val hd = video("hd", "Pornhub", "gamma unique clip three", quality = "720p")
        val sd = video("sd", "Pornhub", "delta unique clip four", quality = "")
        val ranked = RecommendationEngine.rank(
            listOf(sd, hd, fhd, uhd),
            UserProfile(userId = "quality-user"),
            cycleSeed = 9
        )
        assertEquals("uhd", ranked.first().id)
        assertTrue(ranked.indexOfFirst { it.id == "fhd" } < ranked.indexOfFirst { it.id == "sd" })
    }
}
