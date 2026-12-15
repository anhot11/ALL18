package com.all18.nativeapp.core.vault

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.all18.nativeapp.core.model.VideoItem
import com.all18.nativeapp.core.network.AppNetworkClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class VaultItem(
    val id: String,
    val title: String,
    val type: String, // "video" | "photo"
    val fileName: String,
    val path: String,
    val thumbUrl: String = "",
    val source: String = "",
    val pageUrl: String = "",
    val sizeBytes: Long = 0L,
    val timestamp: Long = 0L
)

/**
 * Local Vault: downloads videos (direct MP4 or HLS m3u8) and photos into app storage,
 * keeps metadata in SharedPreferences and exposes reactive lists for the Vault UI.
 */
object VaultRepository {
    private const val TAG = "VaultRepository"
    private const val PREFS_NAME = "all18_vault"
    private const val KEY_VIDEOS = "vault_videos"
    private const val KEY_PHOTOS = "vault_photos"

    private var prefs: SharedPreferences? = null
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _videos = MutableStateFlow<List<VaultItem>>(emptyList())
    val videos: StateFlow<List<VaultItem>> = _videos.asStateFlow()

    private val _photos = MutableStateFlow<List<VaultItem>>(emptyList())
    val photos: StateFlow<List<VaultItem>> = _photos.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _videos.value = readItems(KEY_VIDEOS)
        _photos.value = readItems(KEY_PHOTOS)
    }

    private fun videosDir(context: Context): File =
        File(context.applicationContext.filesDir, "vault/videos").apply { mkdirs() }

    private fun photosDir(context: Context): File =
        File(context.applicationContext.filesDir, "vault/photos").apply { mkdirs() }

    private fun readItems(key: String): List<VaultItem> {
        val raw = prefs?.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<VaultItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val path = o.optString("path")
                if (path.isEmpty() || !File(path).exists()) continue
                list.add(
                    VaultItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        type = o.optString("type"),
                        fileName = o.optString("fileName"),
                        path = path,
                        thumbUrl = o.optString("thumbUrl"),
                        source = o.optString("source"),
                        pageUrl = o.optString("pageUrl"),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        timestamp = o.optLong("timestamp", 0L)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeItems(key: String, items: List<VaultItem>) {
        val p = prefs ?: return
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("type", item.type)
                    .put("fileName", item.fileName)
                    .put("path", item.path)
                    .put("thumbUrl", item.thumbUrl)
                    .put("source", item.source)
                    .put("pageUrl", item.pageUrl)
                    .put("sizeBytes", item.sizeBytes)
                    .put("timestamp", item.timestamp)
            )
        }
        p.edit().putString(key, arr.toString()).apply()
    }

    private fun persist() {
        writeItems(KEY_VIDEOS, _videos.value)
        writeItems(KEY_PHOTOS, _photos.value)
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifEmpty { "item" }

    private fun setProgress(id: String, value: Float) {
        _progress.value = _progress.value + (id to value)
    }

    private fun clearProgress(id: String) {
        _progress.value = _progress.value - id
    }

    fun isVideoDownloaded(id: String): Boolean = _videos.value.any { it.id == id }
    fun isPhotoDownloaded(url: String): Boolean = _photos.value.any { it.id == photoId(url) }
    fun getVideo(id: String): VaultItem? = _videos.value.firstOrNull { it.id == id }

    private fun photoId(url: String): String = "photo_${url.hashCode()}"

    fun totalSizeBytes(): Long = _videos.value.sumOf { it.sizeBytes } + _photos.value.sumOf { it.sizeBytes }

    /** Fire-and-forget download that survives screen navigation. */
    fun enqueueVideoDownload(context: Context, video: VideoItem, streamUrl: String) {
        if (isVideoDownloaded(video.id) || _progress.value.containsKey(video.id)) return
        Log.d(TAG, "Enqueue video ${video.id} source=${video.source} url=${streamUrl.take(120)}")
        val appContext = context.applicationContext
        downloadScope.launch {
            val result = downloadVideo(appContext, video, streamUrl)
            Log.d(TAG, "Video ${video.id} result=${result.isSuccess} err=${result.exceptionOrNull()?.message}")
        }
    }

    /** Fire-and-forget photo download that survives screen navigation. */
    fun enqueuePhotoDownload(
        context: Context,
        url: String,
        title: String,
        source: String = "",
        pageUrl: String = ""
    ) {
        if (isPhotoDownloaded(url) || _progress.value.containsKey(photoId(url))) return
        val appContext = context.applicationContext
        downloadScope.launch {
            downloadPhoto(appContext, url, title, source, pageUrl)
        }
    }

    suspend fun downloadVideo(
        context: Context,
        video: VideoItem,
        streamUrl: String,
        onProgress: (Float) -> Unit = {}
    ): Result<VaultItem> = withContext(Dispatchers.IO) {
        if (isVideoDownloaded(video.id)) {
            return@withContext Result.success(_videos.value.first { it.id == video.id })
        }
        if (streamUrl.isBlank()) {
            return@withContext Result.failure(IOException("Stream URL vacía"))
        }
        val dir = videosDir(context)
        val tempFile = File(dir, "${sanitize(video.id)}.part")
        val isHls = streamUrl.contains(".m3u8", ignoreCase = true)
        Log.d(TAG, "Download start ${video.id} hls=$isHls")
        try {
            setProgress(video.id, 0f)
            val isFmp4 = if (isHls) {
                downloadHls(streamUrl, tempFile) { p ->
                    setProgress(video.id, p)
                    onProgress(p)
                }
            } else {
                downloadDirect(streamUrl, tempFile) { p ->
                    setProgress(video.id, p)
                    onProgress(p)
                }
                false
            }
            val ext = if (isHls) { if (isFmp4) ".mp4" else ".ts" } else ".mp4"
            val fileName = "${sanitize(video.id)}_${sanitize(video.title)}$ext"
            val finalFile = File(dir, fileName)
            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            val item = VaultItem(
                id = video.id,
                title = video.title,
                type = "video",
                fileName = fileName,
                path = finalFile.absolutePath,
                thumbUrl = video.thumbUrl,
                source = video.source,
                pageUrl = video.pageUrl,
                sizeBytes = finalFile.length(),
                timestamp = System.currentTimeMillis()
            )
            _videos.value = listOf(item) + _videos.value.filter { it.id != item.id }
            persist()
            setProgress(video.id, 1f)
            Log.d(TAG, "Download complete ${video.id} bytes=${finalFile.length()}")
            Result.success(item)
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading video ${video.id}: ${e.message}", e)
            tempFile.delete()
            Result.failure(e)
        } finally {
            clearProgress(video.id)
        }
    }

    suspend fun downloadPhoto(
        context: Context,
        url: String,
        title: String,
        source: String = "",
        pageUrl: String = "",
        onProgress: (Float) -> Unit = {}
    ): Result<VaultItem> = withContext(Dispatchers.IO) {
        val id = photoId(url)
        if (isPhotoDownloaded(url)) {
            return@withContext Result.success(_photos.value.first { it.id == id })
        }
        if (url.isBlank()) return@withContext Result.failure(IOException("URL vacía"))
        val dir = photosDir(context)
        val tempFile = File(dir, "$id.part")
        try {
            setProgress(id, 0f)
            val ext = extensionFor(url, ".jpg")
            downloadDirect(url, tempFile) { p ->
                setProgress(id, p)
                onProgress(p)
            }
            val fileName = "${sanitize(id)}_${sanitize(title)}$ext"
            val finalFile = File(dir, fileName)
            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            val item = VaultItem(
                id = id,
                title = title.ifBlank { "Foto" },
                type = "photo",
                fileName = fileName,
                path = finalFile.absolutePath,
                thumbUrl = url,
                source = source,
                pageUrl = pageUrl,
                sizeBytes = finalFile.length(),
                timestamp = System.currentTimeMillis()
            )
            _photos.value = listOf(item) + _photos.value.filter { it.id != item.id }
            persist()
            setProgress(id, 1f)
            Result.success(item)
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading photo $url: ${e.message}", e)
            tempFile.delete()
            Result.failure(e)
        } finally {
            clearProgress(id)
        }
    }

    fun delete(context: Context, item: VaultItem) {
        try {
            File(item.path).delete()
        } catch (_: Exception) {}
        if (item.type == "photo") {
            _photos.value = _photos.value.filter { it.id != item.id }
        } else {
            _videos.value = _videos.value.filter { it.id != item.id }
        }
        persist()
    }

    fun clearAll(context: Context) {
        try {
            videosDir(context).listFiles()?.forEach { it.delete() }
            photosDir(context).listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {}
        _videos.value = emptyList()
        _photos.value = emptyList()
        persist()
    }

    private fun extensionFor(url: String, fallback: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in listOf("jpg", "jpeg", "png", "webp", "gif")) ".$ext" else fallback
    }

    private fun fetchText(url: String): String {
        val req = Request.Builder().url(url).build()
        AppNetworkClient.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            return resp.body?.string() ?: throw IOException("Empty body for $url")
        }
    }

    private fun fetchBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).build()
        AppNetworkClient.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            return resp.body?.bytes() ?: throw IOException("Empty body for $url")
        }
    }

    private fun downloadDirect(url: String, dest: File, onProgress: (Float) -> Unit) {
        val req = Request.Builder().url(url).build()
        AppNetworkClient.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            val body = resp.body ?: throw IOException("Empty body for $url")
            val total = body.contentLength()
            body.byteStream().use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var readTotal = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        if (total > 0) onProgress((readTotal.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
    }

    /** Returns true when the HLS playlist uses fMP4 segments (EXT-X-MAP). */
    private suspend fun downloadHls(url: String, dest: File, onProgress: (Float) -> Unit): Boolean {
        var playlistUrl = url
        var playlist = fetchText(url)
        if (VaultHlsParser.isMaster(playlist)) {
            val variants = VaultHlsParser.parseMaster(playlist, url)
            if (variants.isNotEmpty()) {
                playlistUrl = variants.maxByOrNull { it.bandwidth }!!.url
                playlist = fetchText(playlistUrl)
            }
        }
        val media = VaultHlsParser.parseMedia(playlist, playlistUrl)
        if (media.segments.isEmpty()) throw IOException("HLS playlist sin segmentos")
        val keyBytes = media.keyUrl?.let { fetchBytes(it) }
        val totalSteps = media.segments.size + (if (media.mapUrl != null) 1 else 0)
        var done = 0
        dest.outputStream().use { out ->
            if (media.mapUrl != null) {
                out.write(fetchBytes(media.mapUrl))
                done++
                onProgress(done.toFloat() / totalSteps)
            }
            // Download segments in small parallel batches while writing them in order.
            val batchSize = 4
            var segIndex = 0
            while (segIndex < media.segments.size) {
                val end = minOf(segIndex + batchSize, media.segments.size)
                val batch = media.segments.subList(segIndex, end)
                val downloaded = coroutineScope {
                    batch.map { segUrl -> async(Dispatchers.IO) { fetchBytes(segUrl) } }.awaitAll()
                }
                downloaded.forEachIndexed { offset, rawBytes ->
                    var bytes = rawBytes
                    if (keyBytes != null) {
                        val iv = parseIv(media.keyIv, media.mediaSequence + segIndex + offset)
                        bytes = decryptAes128(bytes, keyBytes, iv)
                    }
                    out.write(bytes)
                    done++
                    onProgress(done.toFloat() / totalSteps)
                }
                segIndex = end
            }
        }
        return media.mapUrl != null
    }

    private fun parseIv(hex: String?, sequence: Int): ByteArray {
        if (!hex.isNullOrBlank()) {
            val clean = hex.removePrefix("0x").removePrefix("0X")
            val padded = clean.padStart(32, '0').takeLast(32)
            return ByteArray(16) { i -> padded.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }
        val iv = ByteArray(16)
        var seq = sequence.toLong()
        for (i in 15 downTo 8) {
            iv[i] = (seq and 0xFF).toByte()
            seq = seq shr 8
        }
        return iv
    }

    private fun decryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            cipher.doFinal(data)
        } catch (_: Exception) {
            data
        }
    }
}
