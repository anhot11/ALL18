package com.all18.nativeapp.core.recommendation

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.all18.nativeapp.core.model.VideoItem
import com.all18.nativeapp.core.util.FeedFreshnessManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persists the per-user recommendation profile and exposes ranking/feedback helpers.
 */
object RecommendationRepository {
    private const val TAG = "RecommendationRepository"
    private const val PREFS = "all18_recommendation"
    private const val KEY_PROFILE = "profile"

    private var prefs: SharedPreferences? = null
    @Volatile
    private var profile: UserProfile? = null

    fun init(context: Context) {
        if (prefs != null && profile != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        profile = loadProfile() ?: UserProfile(userId = UUID.randomUUID().toString())
    }

    fun getProfile(): UserProfile = profile ?: UserProfile(userId = "local")

    fun recordView(video: VideoItem, category: String = "") {
        update { RecommendationEngine.updateProfile(it, video, FeedbackEvent.VIEW, category) }
    }

    fun recordLike(video: VideoItem, category: String = "") {
        update { RecommendationEngine.updateProfile(it, video, FeedbackEvent.LIKE, category) }
    }

    fun recordSave(video: VideoItem, category: String = "") {
        update { RecommendationEngine.updateProfile(it, video, FeedbackEvent.SAVE, category) }
    }

    fun recordSearch(query: String, source: String = "", category: String = "") {
        if (query.isBlank()) return
        update { RecommendationEngine.updateProfileForSearch(it, query, source, category) }
    }

    fun rank(videos: List<VideoItem>, category: String = "", cycleSeed: Int = FeedFreshnessManager.currentCycle()): List<VideoItem> {
        val p = getProfile()
        val seen = p.seenIds + FeedFreshnessManager.getSeenIds()
        return RecommendationEngine.rank(videos, p, seen, category, cycleSeed)
    }

    fun reset(context: Context) {
        val p = UserProfile(userId = UUID.randomUUID().toString())
        profile = p
        saveProfile(p)
    }

    private fun update(transform: (UserProfile) -> UserProfile) {
        synchronized(this) {
            val updated = transform(getProfile())
            profile = updated
            saveProfile(updated)
        }
    }

    private fun saveProfile(p: UserProfile) {
        val prefs = prefs ?: return
        try {
            val o = JSONObject()
                .put("userId", p.userId)
                .put("sourceWeights", mapToJson(p.sourceWeights))
                .put("authorWeights", mapToJson(p.authorWeights))
                .put("tokenWeights", mapToJson(p.tokenWeights))
                .put("categoryWeights", mapToJson(p.categoryWeights))
                .put("durationPreference", p.durationPreference)
                .put("durationSamples", p.durationSamples)
                .put("viewCount", p.viewCount)
                .put("likeCount", p.likeCount)
                .put("lastUpdated", p.lastUpdated)
                .put("seenIds", JSONArray(p.seenIds.toList()))
            prefs.edit().putString(KEY_PROFILE, o.toString()).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Could not save profile: ${e.message}")
        }
    }

    private fun loadProfile(): UserProfile? {
        val prefs = prefs ?: return null
        val raw = prefs.getString(KEY_PROFILE, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val userId = o.optString("userId").ifEmpty { UUID.randomUUID().toString() }
            val seen = LinkedHashSet<String>()
            val seenArr = o.optJSONArray("seenIds")
            if (seenArr != null) {
                for (i in 0 until seenArr.length()) {
                    val id = seenArr.optString(i)
                    if (id.isNotEmpty()) seen.add(id)
                }
            }
            UserProfile(
                userId = userId,
                sourceWeights = jsonToMap(o.optJSONObject("sourceWeights")),
                authorWeights = jsonToMap(o.optJSONObject("authorWeights")),
                tokenWeights = jsonToMap(o.optJSONObject("tokenWeights")),
                categoryWeights = jsonToMap(o.optJSONObject("categoryWeights")),
                durationPreference = o.optDouble("durationPreference", 0.0),
                durationSamples = o.optInt("durationSamples", 0),
                viewCount = o.optInt("viewCount", 0),
                likeCount = o.optInt("likeCount", 0),
                lastUpdated = o.optLong("lastUpdated", 0L),
                seenIds = seen
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not load profile: ${e.message}")
            null
        }
    }

    private fun mapToJson(map: Map<String, Double>): JSONObject {
        val o = JSONObject()
        for ((k, v) in map) o.put(k, v)
        return o
    }

    private fun jsonToMap(o: JSONObject?): Map<String, Double> {
        if (o == null) return emptyMap()
        val map = HashMap<String, Double>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = o.optDouble(k, 0.0)
        }
        return map
    }
}
