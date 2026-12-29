package app.seerrtv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeTest {
    private val hit = SearchResult(1, "tv", genreIds = listOf(16, 18), originalLanguage = "ja", voteCount = 1000)
    private val niche = hit.copy(voteCount = 999)

    @Test fun `anime is animation from Japan`() {
        assertTrue(hit.isAnime)
        assertTrue(SearchResult(1, "tv", genreIds = listOf(16), originalLanguage = "en", originCountry = listOf("JP")).isAnime)
        assertFalse("a live action film from Japan", SearchResult(1, genreIds = listOf(18), originalLanguage = "ja").isAnime)
        assertFalse("animation from elsewhere", SearchResult(1, genreIds = listOf(16), originalLanguage = "en", originCountry = listOf("US")).isAnime)
    }

    @Test fun `each choice shows what it says`() {
        val other = SearchResult(2, genreIds = listOf(16), originalLanguage = "en")
        assertEquals(listOf(true, true, true), listOf(hit, niche, other).map(AnimeChoice.ALL::shows))
        assertEquals(listOf(true, false, true), listOf(hit, niche, other).map(AnimeChoice.LIMITED::shows))
        assertEquals(listOf(false, false, true), listOf(hit, niche, other).map(AnimeChoice.HIDDEN::shows))
    }

    @Test fun `without a saved choice everything shows`() {
        assertEquals(AnimeChoice.ALL, AnimeChoice.of(null))
        assertEquals(AnimeChoice.HIDDEN, AnimeChoice.of("hidden"))
    }

    @Test fun `the sharpest trailer comes first`() {
        fun video(key: String, size: Int, type: String = "Trailer") = RelatedVideo(key = key, site = "YouTube", type = type, size = size)
        val videos = listOf(video("a", 480), video("b", 1080), video("t", 2160, "Teaser"), video("c", 2160), video("d", 720))
        assertEquals(listOf("b", "c", "d", "a"), MediaDetails(1, relatedVideos = videos).trailers)
    }
}
