package com.example.manhwanest.scrapers

import com.example.manhwanest.scrapers.anime.AnimeSources
import com.example.manhwanest.scrapers.manga.MangaSources
import org.junit.Assert.assertEquals
import org.junit.Test

class ParserRegistryTest {

    @Test
    fun animeProvidersAreRegistered() {
        assertEquals(listOf("Anizone", "KickAssAnime", "Anikoto"), AnimeSources().names)
    }

    @Test
    fun mangaProvidersAreRegistered() {
        assertEquals(
            listOf("WeebCentral", "MangaRead", "Manhwa18", "MangaK"),
            MangaSources().names
        )
    }
}
