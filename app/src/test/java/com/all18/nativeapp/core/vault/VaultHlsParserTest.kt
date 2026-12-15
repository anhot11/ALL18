package com.all18.nativeapp.core.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultHlsParserTest {

    @Test
    fun detectsMasterPlaylist() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2500000\nhigh.m3u8\n"
        assertTrue(VaultHlsParser.isMaster(master))
        val variants = VaultHlsParser.parseMaster(master, "https://cdn.example.com/video/master.m3u8")
        assertEquals(2, variants.size)
        assertEquals("https://cdn.example.com/video/high.m3u8", variants.maxByOrNull { it.bandwidth }!!.url)
        assertEquals(2500000, variants.maxByOrNull { it.bandwidth }!!.bandwidth)
    }

    @Test
    fun parsesMediaPlaylistWithMapAndKey() {
        val media = """#EXTM3U
#EXT-X-VERSION:7
#EXT-X-TARGETDURATION:6
#EXT-X-MEDIA-SEQUENCE:10
#EXT-X-MAP:URI="init.mp4"
#EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x0000000000000000000000000000000A
#EXTINF:6.0,
seg0.m4s
#EXTINF:6.0,
https://other.cdn/seg1.m4s
#EXT-X-ENDLIST
"""
        val parsed = VaultHlsParser.parseMedia(media, "https://cdn.example.com/video/media.m3u8")
        assertEquals(2, parsed.segments.size)
        assertEquals("https://cdn.example.com/video/seg0.m4s", parsed.segments[0])
        assertEquals("https://other.cdn/seg1.m4s", parsed.segments[1])
        assertEquals("https://cdn.example.com/video/init.mp4", parsed.mapUrl)
        assertEquals("https://cdn.example.com/video/key.bin", parsed.keyUrl)
        assertEquals("0000000000000000000000000000000A", parsed.keyIv)
        assertEquals(10, parsed.mediaSequence)
    }

    @Test
    fun parsesPlainTsPlaylist() {
        val media = "#EXTM3U\n#EXTINF:4.0,\nseg0.ts\n#EXTINF:4.0,\nseg1.ts\n#EXT-X-ENDLIST\n"
        val parsed = VaultHlsParser.parseMedia(media, "https://cdn.example.com/path/playlist.m3u8")
        assertFalse(VaultHlsParser.isMaster(media))
        assertEquals(2, parsed.segments.size)
        assertNull(parsed.mapUrl)
        assertNull(parsed.keyUrl)
        assertEquals("https://cdn.example.com/path/seg0.ts", parsed.segments[0])
    }

    @Test
    fun resolvesRelativeAndAbsoluteUrls() {
        assertEquals(
            "https://cdn.example.com/a/b/seg.ts",
            VaultHlsParser.resolveUrl("https://cdn.example.com/a/b/playlist.m3u8", "seg.ts")
        )
        assertEquals(
            "https://other.com/x.ts",
            VaultHlsParser.resolveUrl("https://cdn.example.com/a/playlist.m3u8", "https://other.com/x.ts")
        )
    }
}
