package app.seerrtv.data

enum class SeasonState { REQUESTABLE, REQUESTED, PARTIAL, AVAILABLE }

data class SeasonOption(val season: Season, val state: SeasonState)

/** The rules Seerr applies on the server, mirrored here so that the app only offers what would be accepted. */
object RequestRules {

    /** Whether a new request for this title could succeed, leaving permissions aside. */
    fun canRequest(details: MediaDetails, type: MediaType, is4k: Boolean, settings: PublicSettings): Boolean {
        val info = details.mediaInfo
        if (info != null && info.status == MediaStatus.BLOCKLISTED) return false
        if (type == MediaType.TV) {
            return seasonOptions(details, is4k, settings).any { it.state == SeasonState.REQUESTABLE }
        }
        if (info == null) return true
        val open = info.status(is4k) == MediaStatus.UNKNOWN || info.status(is4k) == MediaStatus.DELETED
        return open && info.requests.none { it.is4k == is4k && it.isActive }
    }

    fun seasonOptions(details: MediaDetails, is4k: Boolean, settings: PublicSettings): List<SeasonOption> {
        val info = details.mediaInfo
        return details.seasons
            .filter { it.episodeCount > 0 && (it.seasonNumber > 0 || settings.enableSpecialEpisodes) }
            .map { season ->
                val known = info?.seasons?.firstOrNull { it.seasonNumber == season.seasonNumber }
                val requested = info?.requests.orEmpty().any { r ->
                    r.is4k == is4k && r.isActive &&
                        r.seasons.any { it.seasonNumber == season.seasonNumber && it.status != RequestStatus.DECLINED }
                }
                SeasonOption(
                    season,
                    when (if (is4k) known?.status4k else known?.status) {
                        MediaStatus.AVAILABLE -> SeasonState.AVAILABLE
                        MediaStatus.PARTIALLY_AVAILABLE -> SeasonState.PARTIAL
                        MediaStatus.PENDING, MediaStatus.PROCESSING -> SeasonState.REQUESTED
                        else -> if (requested) SeasonState.REQUESTED else SeasonState.REQUESTABLE
                    },
                )
            }
    }
}
