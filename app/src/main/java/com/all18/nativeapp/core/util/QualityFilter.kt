package com.all18.nativeapp.core.util

import com.all18.nativeapp.core.model.VideoItem

/**
 * Quality helpers used by the feed filter and recommendation scoring.
 */
object QualityFilter {
    const val ALL = "Todos"
    const val HD = "HD"
    const val FHD = "1080p"
    const val UHD = "4K"

    val options = listOf(ALL, HD, FHD, UHD)

    fun is4k(video: VideoItem): Boolean {
        val q = video.quality.lowercase()
        return q.contains("4k") || q.contains("2160") || q.contains("uhd")
    }

    fun is1080p(video: VideoItem): Boolean {
        val q = video.quality.lowercase()
        return is4k(video) || q.contains("1080") || q.contains("fhd")
    }

    fun isHd(video: VideoItem): Boolean {
        val q = video.quality.lowercase()
        return is1080p(video) || q.contains("720") || q.contains("hd")
    }

    fun matches(video: VideoItem, filter: String): Boolean = when (filter) {
        ALL -> true
        HD -> isHd(video)
        FHD -> is1080p(video)
        UHD -> is4k(video)
        else -> true
    }

    fun filter(items: List<VideoItem>, filter: String): List<VideoItem> {
        if (filter == ALL) return items
        val filtered = items.filter { matches(it, filter) }
        // Never show an empty feed if the source simply lacks quality metadata.
        return if (filtered.isNotEmpty()) filtered else items
    }

    fun qualityRank(video: VideoItem): Int = when {
        is4k(video) -> 4
        is1080p(video) -> 3
        isHd(video) -> 2
        video.quality.isNotBlank() -> 1
        else -> 0
    }
}
