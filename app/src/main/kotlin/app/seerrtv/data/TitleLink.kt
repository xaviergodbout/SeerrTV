package app.seerrtv.data

/** A title that another app asks to see, as seerrtv://movie/603 or seerrtv://tv/82596. The number is the TMDB id. */
data class TitleLink(val type: MediaType, val id: Int) {
    companion object {
        const val SCHEME = "seerrtv"
        private val Address = Regex("$SCHEME://(movie|tv)/([0-9]+)/?")

        fun parse(address: String): TitleLink? {
            val (type, number) = Address.matchEntire(address)?.destructured ?: return null
            val id = number.toIntOrNull()?.takeIf { it > 0 } ?: return null
            return MediaType.of(type)?.let { TitleLink(it, id) }
        }
    }
}
