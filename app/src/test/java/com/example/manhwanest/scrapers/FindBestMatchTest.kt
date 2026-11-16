package com.example.manhwanest.scrapers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FindBestMatchTest {

    private fun show(name: String, vararg other: String) =
        ShowResponse(name = name, link = name, coverUrl = "", otherNames = other.toList())

    @Test
    fun tokenSortIgnoresWordOrder() {
        assertEquals(100, tokenSortRatio("shingeki no kyojin", "kyojin no shingeki"))
    }

    @Test
    fun picksCandidateMatchingAnySynonym() {
        val a = show("Totally Different")
        val b = show("Attack on Titan")
        val target = AnilistTitles(listOf("Shingeki no Kyojin", "Attack on Titan"))
        assertEquals(b, findBestMatch(target, listOf(a, b)))
    }

    @Test
    fun usesCandidateOtherNames() {
        val a = show("Unrelated")
        val b = show("Some Site Title", "Shingeki no Kyojin")
        val target = AnilistTitles(listOf("Shingeki no Kyojin"))
        assertEquals(b, findBestMatch(target, listOf(a, b)))
    }

    @Test
    fun noThresholdBestOfBadSetStillWins() {
        val a = show("zzzz")
        val b = show("abcd")
        assertEquals(b, findBestMatch(AnilistTitles(listOf("abce")), listOf(a, b)))
    }

    @Test
    fun emptyInputsReturnNull() {
        assertNull(findBestMatch(AnilistTitles(listOf("x")), emptyList()))
        assertNull(findBestMatch(AnilistTitles(emptyList()), listOf(show("x"))))
    }
}
