package com.all18.nativeapp.core.vault

import java.net.URI

/**
 * Minimal HLS (m3u8) parser used by the Vault downloader.
 * Pure Kotlin so it can be unit-tested on the JVM.
 */
object VaultHlsParser {
    data class Variant(val url: String, val bandwidth: Int)

    data class MediaPlaylist(
        val segments: List<String>,
        val mapUrl: String? = null,
        val keyUrl: String? = null,
        val keyIv: String? = null,
        val mediaSequence: Int = 0
    )

    fun resolveUrl(baseUrl: String, ref: String): String {
        val r = ref.trim()
        if (r.startsWith("http://") || r.startsWith("https://")) return r
        return try {
            URI(baseUrl).resolve(r).toString()
        } catch (_: Exception) {
            r
        }
    }

    fun isMaster(playlist: String): Boolean = playlist.contains("#EXT-X-STREAM-INF")

    fun parseMaster(playlist: String, baseUrl: String): List<Variant> {
        val lines = playlist.lines()
        val variants = mutableListOf<Variant>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                var j = i + 1
                while (j < lines.size && (lines[j].isBlank() || lines[j].trim().startsWith("#"))) j++
                if (j < lines.size) {
                    variants.add(Variant(resolveUrl(baseUrl, lines[j].trim()), bw))
                    i = j
                }
            }
            i++
        }
        return variants
    }

    fun parseMedia(playlist: String, baseUrl: String): MediaPlaylist {
        val lines = playlist.lines()
        val segments = mutableListOf<String>()
        var mapUrl: String? = null
        var keyUrl: String? = null
        var keyIv: String? = null
        var mediaSequence = 0
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSequence = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                    if (uri != null) mapUrl = resolveUrl(baseUrl, uri)
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = Regex("METHOD=([^,]+)").find(line)?.groupValues?.get(1)?.trim()
                    if (method.equals("AES-128", ignoreCase = true)) {
                        val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                        if (uri != null) keyUrl = resolveUrl(baseUrl, uri)
                        keyIv = Regex("IV=0x([0-9A-Fa-f]+)").find(line)?.groupValues?.get(1)
                    }
                }
                !line.startsWith("#") -> segments.add(resolveUrl(baseUrl, line))
            }
        }
        return MediaPlaylist(segments, mapUrl, keyUrl, keyIv, mediaSequence)
    }
}
