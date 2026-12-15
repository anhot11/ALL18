package com.all18.nativeapp.core.repository

import android.content.Context
import android.content.SharedPreferences
import com.all18.nativeapp.core.model.TikTokItem
import com.all18.nativeapp.core.model.VideoItem
import com.all18.nativeapp.core.model.XPostItem
import com.all18.nativeapp.core.recommendation.RecommendationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Repositorio centralizado para el perfil del usuario: Likes, Guardados e Historial.
 * Persiste en SharedPreferences para sobrevivir al cierre de la app.
 */
object UserLibraryRepository {
    private const val PREFS_NAME = "all18_user_library"
    private const val KEY_LIKED = "liked_videos"
    private const val KEY_SAVED = "saved_videos"
    private const val KEY_HISTORY = "history_videos"

    private var prefs: SharedPreferences? = null

    private val _likedVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val likedVideos: StateFlow<List<VideoItem>> = _likedVideos.asStateFlow()

    private val _savedVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val savedVideos: StateFlow<List<VideoItem>> = _savedVideos.asStateFlow()

    private val _historyVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val historyVideos: StateFlow<List<VideoItem>> = _historyVideos.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _likedVideos.value = readList(KEY_LIKED)
        _savedVideos.value = readList(KEY_SAVED)
        _historyVideos.value = readList(KEY_HISTORY)
    }

    private fun readList(key: String): List<VideoItem> {
        val raw = prefs?.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<VideoItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                list.add(
                    VideoItem(
                        id = id,
                        title = o.optString("title"),
                        thumbUrl = o.optString("thumbUrl"),
                        pageUrl = o.optString("pageUrl"),
                        durationText = o.optString("durationText"),
                        durationSeconds = o.optInt("durationSeconds", 0),
                        author = o.optString("author", "All18"),
                        source = o.optString("source", "XVideos"),
                        quality = o.optString("quality", "HD"),
                        views = o.optString("views"),
                        isFavorite = o.optBoolean("isFavorite", false)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeList(key: String, list: List<VideoItem>) {
        val p = prefs ?: return
        val arr = JSONArray()
        for (v in list) {
            arr.put(
                JSONObject()
                    .put("id", v.id)
                    .put("title", v.title)
                    .put("thumbUrl", v.thumbUrl)
                    .put("pageUrl", v.pageUrl)
                    .put("durationText", v.durationText)
                    .put("durationSeconds", v.durationSeconds)
                    .put("author", v.author)
                    .put("source", v.source)
                    .put("quality", v.quality)
                    .put("views", v.views)
                    .put("isFavorite", v.isFavorite)
            )
        }
        p.edit().putString(key, arr.toString()).apply()
    }

    private fun persistLiked() = writeList(KEY_LIKED, _likedVideos.value)
    private fun persistSaved() = writeList(KEY_SAVED, _savedVideos.value)
    private fun persistHistory() = writeList(KEY_HISTORY, _historyVideos.value)

    fun setVideoLiked(video: VideoItem, isLiked: Boolean) {
        val current = _likedVideos.value.toMutableList()
        val index = current.indexOfFirst { it.id == video.id }
        if (isLiked) {
            if (index == -1) {
                current.add(0, video.copy(isFavorite = true))
                RecommendationRepository.recordLike(video)
            }
        } else {
            if (index != -1) {
                current.removeAt(index)
            }
        }
        _likedVideos.value = current
        persistLiked()
    }

    fun setVideoSaved(video: VideoItem, isSaved: Boolean) {
        val current = _savedVideos.value.toMutableList()
        val index = current.indexOfFirst { it.id == video.id }
        if (isSaved) {
            if (index == -1) {
                current.add(0, video)
                RecommendationRepository.recordSave(video)
            }
        } else {
            if (index != -1) {
                current.removeAt(index)
            }
        }
        _savedVideos.value = current
        persistSaved()
    }

    fun toggleLikeVideo(video: VideoItem) {
        setVideoLiked(video, !isVideoLiked(video.id))
    }

    fun toggleSaveVideo(video: VideoItem) {
        setVideoSaved(video, !isVideoSaved(video.id))
    }

    fun addToHistory(video: VideoItem) {
        val current = _historyVideos.value.toMutableList()
        current.removeAll { it.id == video.id }
        current.add(0, video)
        _historyVideos.value = if (current.size > 80) current.take(80) else current
        persistHistory()
        RecommendationRepository.recordView(video)
    }

    fun removeHistoryVideo(video: VideoItem) {
        val current = _historyVideos.value.toMutableList()
        current.removeAll { it.id == video.id }
        _historyVideos.value = current
        persistHistory()
    }

    fun clearHistory() {
        _historyVideos.value = emptyList()
        persistHistory()
    }

    fun clearSaved() {
        _savedVideos.value = emptyList()
        persistSaved()
    }

    fun clearLiked() {
        _likedVideos.value = emptyList()
        persistLiked()
    }

    fun isVideoLiked(id: String): Boolean = _likedVideos.value.any { it.id == id }
    fun isVideoSaved(id: String): Boolean = _savedVideos.value.any { it.id == id }

    fun registerTikTokLike(item: TikTokItem) {
        val video = VideoItem(
            id = item.id,
            title = if (item.description.isNotEmpty()) item.description else item.title,
            thumbUrl = item.thumbUrl,
            pageUrl = item.pageUrl,
            durationText = "Short",
            author = item.authorName,
            source = "TikTok",
            isFavorite = true
        )
        toggleLikeVideo(video)
    }

    fun registerTikTokSave(item: TikTokItem) {
        val video = VideoItem(
            id = item.id,
            title = if (item.description.isNotEmpty()) item.description else item.title,
            thumbUrl = item.thumbUrl,
            pageUrl = item.pageUrl,
            durationText = "Short",
            author = item.authorName,
            source = "TikTok"
        )
        toggleSaveVideo(video)
    }

    fun registerPostLike(post: XPostItem) {
        val photoThumb = post.images.firstOrNull() ?: post.authorAvatarUrl
        val postUrl = post.videoItem?.pageUrl?.takeIf { it.isNotBlank() }
            ?: "https://x.com/${post.authorHandle.removePrefix("@")}/status/${post.id}"
        val video = post.videoItem ?: VideoItem(
            id = post.id,
            title = post.content.take(80).ifBlank { "Foto de ${post.authorName}" },
            thumbUrl = photoThumb,
            pageUrl = postUrl,
            durationText = if (post.images.isNotEmpty()) "𝕏 Foto" else "𝕏 Post",
            author = post.authorName,
            source = "𝕏",
            isFavorite = post.isLiked
        )
        setVideoLiked(video, post.isLiked)
    }

    fun registerPostSave(post: XPostItem) {
        val photoThumb = post.images.firstOrNull() ?: post.authorAvatarUrl
        val postUrl = post.videoItem?.pageUrl?.takeIf { it.isNotBlank() }
            ?: "https://x.com/${post.authorHandle.removePrefix("@")}/status/${post.id}"
        val video = post.videoItem ?: VideoItem(
            id = post.id,
            title = post.content.take(80).ifBlank { "Foto de ${post.authorName}" },
            thumbUrl = photoThumb,
            pageUrl = postUrl,
            durationText = if (post.images.isNotEmpty()) "𝕏 Foto" else "𝕏 Post",
            author = post.authorName,
            source = "𝕏"
        )
        setVideoSaved(video, post.isBookmarked)
    }
}
