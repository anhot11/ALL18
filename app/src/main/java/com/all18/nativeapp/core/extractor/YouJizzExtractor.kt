package com.all18.nativeapp.core.extractor

import android.util.Log
import com.all18.nativeapp.core.model.VideoItem
import com.all18.nativeapp.core.native.NativeCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

object YouJizzExtractor : VideoExtractor {
    override val sourceName: String = "YouJizz"
    private const val TAG = "YouJizzExtractor"
    private const val BASE_URL = "https://www.youjizz.com"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val streamCache = ConcurrentHashMap<String, String>()

    override suspend fun getFeed(page: Int, category: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val url = when (category.lowercase()) {
            "populares", "popular", "best" -> if (page <= 1) "$BASE_URL/most-popular/1.html" else "$BASE_URL/most-popular/$page.html"
            else -> if (page <= 1) "$BASE_URL/most-popular/1.html" else "$BASE_URL/most-popular/$page.html"
        }
        Log.d(TAG, "Fetching YouJizz feed: $url")
        fetchAndParse(url)
    }

    override suspend fun search(query: String, page: Int): List<VideoItem> = withContext(Dispatchers.IO) {
        val encoded = try {
            URLEncoder.encode(query.trim(), "UTF-8")
        } catch (_: Exception) {
            query.trim().replace(" ", "+")
        }
        val url = if (page <= 1) "$BASE_URL/search?q=$encoded" else "$BASE_URL/search?q=$encoded&page=$page"
        fetchAndParse(url)
    }

    private fun fetchAndParse(url: String): List<VideoItem> {
        val list = mutableListOf<VideoItem>()
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .header("Referer", "$BASE_URL/")
                .build()
            val resp = client.newCall(req).execute()
            val html = resp.body?.string() ?: return emptyList()

            val nativeItems = NativeCore.parseFeedSafe("YouJizz", html, BASE_URL)
            if (nativeItems.isNotEmpty()) {
                Log.d(TAG, "Parsed ${nativeItems.size} videos from $url (Rust)")
                return nativeItems
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching YouJizz: ${e.message}", e)
        }
        return list
    }

    override suspend fun extractStreamUrl(video: VideoItem): String = withContext(Dispatchers.IO) {
        streamCache[video.id]?.let { return@withContext it }
        try {
            val req = Request.Builder()
                .url(video.pageUrl)
                .header("User-Agent", UA)
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .header("Referer", "$BASE_URL/")
                .build()
            val resp = client.newCall(req).execute()
            val html = resp.body?.string() ?: return@withContext ""

            val nativeStream = NativeCore.extractStreamSafe("YouJizz", html)
            if (nativeStream.isNotEmpty()) {
                streamCache[video.id] = nativeStream
                return@withContext nativeStream
            }

            val matcher = Pattern.compile("\"quality\"\\s*:\\s*\"(\\d+)\"\\s*,\\s*\"filename\"\\s*:\\s*\"([^\"]+)\"").matcher(html)
            var bestQuality = -1
            var bestUrl = ""
            while (matcher.find()) {
                val q = matcher.group(1)?.toIntOrNull() ?: 0
                var u = (matcher.group(2) ?: "").replace("\\/", "/")
                if (u.startsWith("//")) u = "https:$u"
                if (q > bestQuality && u.isNotEmpty()) {
                    bestQuality = q
                    bestUrl = u
                }
            }
            if (bestUrl.isNotEmpty()) {
                streamCache[video.id] = bestUrl
                return@withContext bestUrl
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error extracting YouJizz stream for ${video.id}: ${e.message}", e)
        }
        return@withContext ""
    }
}
