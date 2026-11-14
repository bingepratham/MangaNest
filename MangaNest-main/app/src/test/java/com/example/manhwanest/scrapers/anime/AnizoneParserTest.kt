package com.example.manhwanest.scrapers.anime

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AnizoneParserTest {

    @Test
    fun extractsAndParsesAlpineJsonArgument() {
        val source = """items: JSON.parse('{"slug":"one-piece","title":"One Piece"}'), nextCursor: 'cursor-2'"""

        val raw = Anizone.extractJsonArgument(source, "items")
        assertNotNull(raw)

        val parsed = Anizone.parseAlpineJson(raw!!) as JsonObject
        assertEquals("one-piece", parsed["slug"]?.jsonPrimitive?.content)
        assertEquals("One Piece", parsed["title"]?.jsonPrimitive?.content)
    }

    @Test
    fun returnsNullWhenJsonParseArgumentIsMissing() {
        assertNull(Anizone.extractJsonArgument("items: []", "items"))
    }

    @Test
    fun parsesEscapedSlashInPayload() {
        val parsed = Anizone.parseAlpineJson("""{"image":"https:\/\/cdn.example.test\/cover.webp"}""")
            as JsonObject

        assertEquals(
            "https://cdn.example.test/cover.webp",
            parsed["image"]?.jsonPrimitive?.content
        )
    }
}
