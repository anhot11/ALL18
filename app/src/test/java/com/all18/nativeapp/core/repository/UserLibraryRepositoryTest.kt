package com.all18.nativeapp.core.repository

import com.all18.nativeapp.core.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserLibraryRepositoryTest {

    private fun video(id: String) = VideoItem(
        id = id,
        title = "Title $id",
        thumbUrl = "",
        pageUrl = "https://example.com/$id"
    )

    @Test
    fun likeAndSaveToggle() {
        val v = video("lib_test_1")
        UserLibraryRepository.setVideoLiked(v, true)
        assertTrue(UserLibraryRepository.isVideoLiked(v.id))
        UserLibraryRepository.toggleLikeVideo(v)
        assertFalse(UserLibraryRepository.isVideoLiked(v.id))

        UserLibraryRepository.setVideoSaved(v, true)
        assertTrue(UserLibraryRepository.isVideoSaved(v.id))
        UserLibraryRepository.setVideoSaved(v, false)
        assertFalse(UserLibraryRepository.isVideoSaved(v.id))
    }

    @Test
    fun historyKeepsMostRecentAndCapsAt80() {
        UserLibraryRepository.clearHistory()
        for (i in 1..90) {
            UserLibraryRepository.addToHistory(video("hist_$i"))
        }
        val history = UserLibraryRepository.historyVideos.value
        assertEquals(80, history.size)
        assertEquals("hist_90", history.first().id)
        assertFalse(history.any { it.id == "hist_1" })
    }
}
