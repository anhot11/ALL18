package com.all18.nativeapp.core.native

import android.util.Log
import com.all18.nativeapp.core.model.AdultSite
import com.all18.nativeapp.core.model.VideoItem
import org.json.JSONArray

/**
 * JNI bridge to the Rust native core (rust/ -> liball18core.so).
 *
 * Heavy HTML parsing, stream extraction, photo scraping and directory search run in Rust.
 * Every helper degrades gracefully to the Kotlin implementation when the native library
 * is not present (e.g. unit tests or an APK built without the NDK step).
 */
object NativeCore {
    private const val TAG = "NativeCore"

    private val loaded: Boolean by lazy {
        try {
            System.loadLibrary("all18core")
            Log.i(TAG, "Rust native core loaded")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Rust native core unavailable: ${t.message}")
            false
        }
    }

    val isAvailable: Boolean get() = loaded

    external fun parseFeed(source: String, html: String, baseUrl: String): String
    external fun extractStream(source: String, html: String): String
    external fun parsePhotos(source: String, html: String): String
    external fun directoryInit(json: String): Int
    external fun directorySearch(query: String, group: String): String

    fun parseFeedSafe(source: String, html: String, baseUrl: String): List<VideoItem> {
        if (!loaded) return emptyList()
        return try {
            parseVideoItems(parseFeed(source, html, baseUrl))
        } catch (t: Throwable) {
            Log.w(TAG, "parseFeed failed for $source: ${t.message}")
            emptyList()
        }
    }

    fun extractStreamSafe(source: String, html: String): String {
        if (!loaded) return ""
        return try {
            extractStream(source, html) ?: ""
        } catch (t: Throwable) {
            Log.w(TAG, "extractStream failed for $source: ${t.message}")
            ""
        }
    }

    fun parsePhotosSafe(source: String, html: String): String? {
        if (!loaded) return null
        return try {
            parsePhotos(source, html)
        } catch (t: Throwable) {
            Log.w(TAG, "parsePhotos failed for $source: ${t.message}")
            null
        }
    }

    fun directoryInitSafe(json: String): Int {
        if (!loaded) return -1
        return try {
            directoryInit(json)
        } catch (t: Throwable) {
            Log.w(TAG, "directoryInit failed: ${t.message}")
            -1
        }
    }

    fun directorySearchSafe(query: String, group: String): List<AdultSite>? {
        if (!loaded) return null
        return try {
            parseSites(directorySearch(query, group))
        } catch (t: Throwable) {
            Log.w(TAG, "directorySearch failed: ${t.message}")
            null
        }
    }

    fun parseVideoItems(raw: String): List<VideoItem> {
        if (raw.isBlank()) return emptyList()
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
                    source = o.optString("source"),
                    quality = o.optString("quality"),
                    views = o.optString("views"),
                    isFavorite = o.optBoolean("isFavorite", false)
                )
            )
        }
        return list
    }

    fun parseSites(raw: String): List<AdultSite> {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        val list = ArrayList<AdultSite>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                AdultSite(
                    siteId = o.optString("siteId"),
                    name = o.optString("name"),
                    url = o.optString("url"),
                    reviewUrl = o.optString("reviewUrl"),
                    description = o.optString("description"),
                    categoryId = o.optString("categoryId"),
                    categoryTitle = o.optString("categoryTitle"),
                    type = o.optString("type")
                )
            )
        }
        return list
    }

    fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }
}
