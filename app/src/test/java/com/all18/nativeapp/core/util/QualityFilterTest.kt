package com.all18.nativeapp.core.util

import com.all18.nativeapp.core.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityFilterTest {

    private fun video(id: String, quality: String) = VideoItem(
        id = id,
        title = "Title $id",
        thumbUrl = "",
        pageUrl = "https://example.com/$id",
        quality = quality
    )

    @Test
    fun detectsQualityLevels() {
        assertTrue(QualityFilter.is4k(video("a", "4K")))
        assertTrue(QualityFilter.is4k(video("b", "2160p")))
        assertTrue(QualityFilter.is1080p(video("c", "1080p")))
        assertTrue(QualityFilter.is1080p(video("d", "4K")))
        assertTrue(QualityFilter.isHd(video("e", "720p")))
        assertTrue(QualityFilter.isHd(video("f", "HD")))
        assertFalse(QualityFilter.isHd(video("g", "")))
        assertFalse(QualityFilter.is1080p(video("h", "720p")))
    }

    @Test
    fun filtersByRequestedQuality() {
        val items = listOf(
            video("4k", "4K"),
            video("1080", "1080p"),
            video("720", "720p"),
            video("sd", "")
        )
        assertEquals(4, QualityFilter.filter(items, QualityFilter.ALL).size)
        assertEquals(3, QualityFilter.filter(items, QualityFilter.HD).size)
        assertEquals(2, QualityFilter.filter(items, QualityFilter.FHD).size)
        assertEquals(1, QualityFilter.filter(items, QualityFilter.UHD).size)
    }

    @Test
    fun fallsBackToAllWhenNoQualityMetadata() {
        val items = listOf(video("a", ""), video("b", ""))
        assertEquals(2, QualityFilter.filter(items, QualityFilter.HD).size)
    }

    @Test
    fun qualityRankOrdersBestFirst() {
        assertTrue(QualityFilter.qualityRank(video("a", "4K")) > QualityFilter.qualityRank(video("b", "1080p")))
        assertTrue(QualityFilter.qualityRank(video("b", "1080p")) > QualityFilter.qualityRank(video("c", "720p")))
        assertTrue(QualityFilter.qualityRank(video("c", "720p")) > QualityFilter.qualityRank(video("d", "")))
    }
}
