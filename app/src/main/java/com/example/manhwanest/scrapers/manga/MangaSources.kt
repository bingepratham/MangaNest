package com.example.manhwanest.scrapers.manga

import com.example.manhwanest.scrapers.BaseMangaParser
import com.example.manhwanest.scrapers.BaseSources
import com.example.manhwanest.scrapers.ParserEntry

/** Manga providers ported in the first Saikou migration batch. */
class MangaSources : BaseSources<BaseMangaParser>() {
    override val sources: List<ParserEntry<BaseMangaParser>> = listOf(
        ParserEntry("WeebCentral") { WeebCentral() },
        ParserEntry("MangaRead") { MangaRead() },
        ParserEntry("Manhwa18") { Manhwa18() },
        ParserEntry("MangaK") { MangaK() }
    )
}
