package com.all18.nativeapp.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PostModelsTest {

    @Test
    fun generatedCountsAreDeterministicAndPositive() {
        val id = "video_12345"
        assertEquals(generateSharesCount(id), generateSharesCount(id))
        assertEquals(generateBookmarksCount(id), generateBookmarksCount(id))
        assertTrue(generateSharesCount(id) >= 45)
        assertTrue(generateBookmarksCount(id) >= 320)
    }

    @Test
    fun generatedCountsVaryAcrossIds() {
        val values = (1..20).map { generateSharesCount("id_$it") }.toSet()
        assertTrue(values.size > 1)
    }
}
