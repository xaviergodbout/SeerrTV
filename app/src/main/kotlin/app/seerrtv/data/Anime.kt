package app.seerrtv.data

/** How much anime the viewer wants to come across while browsing. */
enum class AnimeChoice(val saved: String, val label: String, val detail: String) {
    ALL("all", "Show all", "Anime shows like everything else."),
    LIMITED("limited", "Only the big hits", "Only anime with at least 1,000 ratings on TMDB, where Seerr gets its titles."),
    HIDDEN("hidden", "Hide", "No anime while browsing. A search by name still finds it, and what you requested or added still shows.");

    fun shows(result: SearchResult): Boolean = when (this) {
        ALL -> true
        LIMITED -> !result.isAnime || result.voteCount >= HIT_VOTES
        HIDDEN -> !result.isAnime
    }

    companion object {
        /** TMDB counts votes for the whole world and not by country, so this stands in for "well known in America". */
        const val HIT_VOTES = 1000

        fun of(saved: String?) = entries.firstOrNull { it.saved == saved } ?: ALL
    }
}

private const val ANIMATION = 16

/** TMDB has no mark for anime on its lists, so it is animation made in Japanese or in Japan. */
val SearchResult.isAnime: Boolean
    get() = ANIMATION in genreIds && (originalLanguage == "ja" || "JP" in originCountry)
