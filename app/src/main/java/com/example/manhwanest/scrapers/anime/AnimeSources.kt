package com.example.manhwanest.scrapers.anime

import com.example.manhwanest.scrapers.BaseAnimeParser
import com.example.manhwanest.scrapers.BaseSources
import com.example.manhwanest.scrapers.ParserEntry

/** Anime providers available in MangaNest. */
class AnimeSources : BaseSources<BaseAnimeParser>() {
    override val sources: List<ParserEntry<BaseAnimeParser>> = listOf(
        ParserEntry("Anizone") { Anizone() },
        ParserEntry("KickAssAnime") { KickAssAnime() },
        ParserEntry("Anikoto") { Anikoto() }
    )
}
