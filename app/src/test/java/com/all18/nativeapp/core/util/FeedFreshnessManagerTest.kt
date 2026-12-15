package com.all18.nativeapp.core.util

import com.all18.nativeapp.core.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedFreshnessManagerTest {

    private fun video(id: String, source: String, title: String) = VideoItem(
        id = id,
        title = title,
        thumbUrl = "",
        pageUrl = "https://example.com/$id",
        source = source
    )

    @Test
    fun normalizeTitleStripsBrandsQualityAndPunctuation() {
        val tokens = FeedFreshnessManager.normalizeTitle("Pornhub [HD] Big-Tits 1080p Compilation!")
        assertTrue(tokens.contains("big"))
        assertTrue(tokens.contains("tits"))
        assertTrue(tokens.contains("compilation"))
        assertFalse(tokens.contains("pornhub"))
        assertFalse(tokens.contains("1080p"))
        assertFalse(tokens.contains("hd"))
    }

    @Test
    fun interweaveDeduplicatesIdsAndSimilarTitles() {
        val a = listOf(
            video("a1", "Pornhub", "Amazing beach vacation with friends"),
            video("a2", "Pornhub", "Amazing beach vacation with friends"), // duplicate title
            video("a3", "Pornhub", "Completely different clip about cooking")
        )
        val b = listOf(
            video("b1", "XVideos", "Amazing beach vacation with friends"), // cross-source duplicate
            video("b2", "XVideos", "Another unique title for testing")
        )
        val result = FeedFreshnessManager.interweaveDiverse(listOf(a, b), cycleSeed = 42)
        val ids = result.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertFalse(ids.contains("a2"))
        assertTrue(ids.contains("a1"))
        assertTrue(ids.contains("a3"))
        assertTrue(ids.contains("b2"))
    }

    @Test
    fun interweaveAvoidsConsecutiveSameSourceWhenPossible() {
        val wordsA = listOf("one", "two", "three", "four", "five")
        val wordsB = listOf("six", "seven", "eight", "nine", "ten")
        val a = wordsA.mapIndexed { i, w -> video("a${i + 1}", "Pornhub", "Alpha clip $w") }
        val b = wordsB.mapIndexed { i, w -> video("b${i + 1}", "XVideos", "Beta movie $w") }
        val result = FeedFreshnessManager.interweaveDiverse(listOf(a, b), cycleSeed = 7)
        assertEquals(10, result.size)
        for (i in 1 until result.size) {
            assertTrue(
                "Consecutive same source at $i: ${result[i - 1].source}",
                result[i - 1].source != result[i].source
            )
        }
    }

    @Test
    fun effectivePageStaysInValidRange() {
        repeat(20) {
            FeedFreshnessManager.nextReloadCycle()
            val page = FeedFreshnessManager.getEffectivePage("Pornhub", 1)
            assertTrue("page=$page", page in 1..6)
        }
        val base = FeedFreshnessManager.getEffectivePage("Pornhub", 3)
        assertTrue("base=$base", base in 3..5)
    }

    @Test
    fun seenTrackingWorks() {
        val id = "seen_test_${System.nanoTime()}"
        assertFalse(FeedFreshnessManager.isSeen(id))
        FeedFreshnessManager.markSeen(id)
        assertTrue(FeedFreshnessManager.isSeen(id))
        FeedFreshnessManager.markAllSeen(listOf("$id-1", "$id-2"))
        assertTrue(FeedFreshnessManager.isSeen("$id-1"))
        assertTrue(FeedFreshnessManager.isSeen("$id-2"))
    }

    @Test
    fun seenSetEvictsOldestBeyondCapacity() {
        val prefix = "lru_${System.nanoTime()}_"
        for (i in 0 until 3005) {
            FeedFreshnessManager.markSeen("$prefix$i")
        }
        assertFalse(FeedFreshnessManager.isSeen("${prefix}0"))
        assertTrue(FeedFreshnessManager.isSeen("${prefix}3004"))
    }

    @Test
    fun interweavePrioritizesUnseenItems() {
        val seenId = "unseen_test_seen_${System.nanoTime()}"
        FeedFreshnessManager.markSeen(seenId)
        val list = listOf(
            video(seenId, "Pornhub", "Seen clip alpha one"),
            video("${seenId}_new", "Pornhub", "Fresh clip beta two")
        )
        val result = FeedFreshnessManager.interweaveDiverse(listOf(list), cycleSeed = 3)
        assertEquals(2, result.size)
        assertEquals("${seenId}_new", result.first().id)
    }

    @Test
    fun interweaveHandlesThreeSourcesWithoutClustering() {
        val sources = listOf("Pornhub", "XVideos", "TNAFlix")
        val lists = sources.mapIndexed { sIdx, src ->
            (1..4).map { i ->
                video("s${sIdx}_$i", src, "${src.lowercase()} alpha${'a' + sIdx}${'a' + i} beta${'b' + i} gamma${'c' + i}")
            }
        }
        val result = FeedFreshnessManager.interweaveDiverse(lists, cycleSeed = 11)
        assertEquals(12, result.size)
        for (i in 1 until result.size) {
            assertTrue(
                "Consecutive same source at $i: ${result[i - 1].source}",
                result[i - 1].source != result[i].source
            )
        }
    }

    @Test
    fun interweaveKeepsDistinctTitles() {
        val list = listOf(
            video("d1", "Pornhub", "Completely different cooking video"),
            video("d2", "XVideos", "Another unrelated beach clip"),
            video("d3", "TNAFlix", "Third unique movie scene")
        )
        val result = FeedFreshnessManager.interweaveDiverse(listOf(list), cycleSeed = 5)
        assertEquals(3, result.size)
    }
}
