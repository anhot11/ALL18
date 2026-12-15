package com.all18.nativeapp.core.native

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeCoreTest {

    @Test
    fun parsesVideoItemsJson() {
        val raw = """[
            {"id":"v1","title":"Title","thumbUrl":"https://cdn/t.jpg","pageUrl":"https://site/v1",
             "durationText":"10:00","durationSeconds":600,"author":"Author","source":"Pornhub",
             "quality":"HD","views":"1K","isFavorite":false}
        ]"""
        val items = NativeCore.parseVideoItems(raw)
        assertEquals(1, items.size)
        assertEquals("v1", items[0].id)
        assertEquals("Title", items[0].title)
        assertEquals(600, items[0].durationSeconds)
        assertEquals("Pornhub", items[0].source)
    }

    @Test
    fun parsesStringListJson() {
        val list = NativeCore.parseStringList("""["https://a/1.jpg","https://a/2.jpg"]""")
        assertEquals(2, list.size)
        assertTrue(list.contains("https://a/2.jpg"))
    }

    @Test
    fun handlesBlankJson() {
        assertTrue(NativeCore.parseVideoItems("").isEmpty())
        assertTrue(NativeCore.parseStringList(null).isEmpty())
    }
}
