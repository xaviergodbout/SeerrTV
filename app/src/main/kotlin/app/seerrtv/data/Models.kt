package app.seerrtv.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Seerr's MediaStatus values. */
object MediaStatus {
    const val UNKNOWN = 1
    const val PENDING = 2
    const val PROCESSING = 3
    const val PARTIALLY_AVAILABLE = 4
    const val AVAILABLE = 5
    const val BLOCKLISTED = 6
    const val DELETED = 7
}

/** Seerr's MediaRequestStatus values. */
object RequestStatus {
    const val PENDING = 1
    const val APPROVED = 2
    const val DECLINED = 3
    const val FAILED = 4
    const val COMPLETED = 5
}

object MediaServer {
    const val PLEX = 1
    const val JELLYFIN = 2
    const val EMBY = 3
}

@Serializable
data class PublicSettings(
    val initialized: Boolean = true,
    val applicationTitle: String = "Seerr",
    val localLogin: Boolean = true,
    val mediaServerLogin: Boolean = true,
    val movie4kEnabled: Boolean = false,
    val series4kEnabled: Boolean = false,
    val mediaServerType: Int = 4,
    val partialRequestsEnabled: Boolean = true,
    val enableSpecialEpisodes: Boolean = false,
    val cacheImages: Boolean = false,
    val hideAvailable: Boolean = false,
    val hideRequested: Boolean = false,
    val hideBlocklisted: Boolean = false,
    val plexClientIdentifier: String = "",
    val jellyfinServerName: String? = null,
)

@Serializable
data class ServerStatus(val version: String = "")

@Serializable
data class User(
    val id: Int,
    val email: String? = null,
    val displayName: String? = null,
    val username: String? = null,
    val plexUsername: String? = null,
    val jellyfinUsername: String? = null,
    val permissions: Long = 0,
    val avatar: String? = null,
    val requestCount: Int = 0,
) {
    val name: String
        get() = listOf(displayName, username, plexUsername, jellyfinUsername, email)
            .firstOrNull { !it.isNullOrBlank() } ?: "User $id"

    /** True when the user is an admin or holds at least one of [permission]. */
    fun can(vararg permission: Long): Boolean =
        permissions and Permission.ADMIN != 0L || permission.any { permissions and it != 0L }

    fun canRequest(type: MediaType, is4k: Boolean): Boolean = when {
        type == MediaType.MOVIE && is4k -> can(Permission.REQUEST_4K, Permission.REQUEST_4K_MOVIE)
        type == MediaType.MOVIE -> can(Permission.REQUEST, Permission.REQUEST_MOVIE)
        is4k -> can(Permission.REQUEST_4K, Permission.REQUEST_4K_TV)
        else -> can(Permission.REQUEST, Permission.REQUEST_TV)
    }
}

object Permission {
    const val ADMIN = 2L
    const val MANAGE_REQUESTS = 16L
    const val REQUEST = 32L
    const val REQUEST_4K = 1024L
    const val REQUEST_4K_MOVIE = 2048L
    const val REQUEST_4K_TV = 4096L
    const val REQUEST_ADVANCED = 8192L
    const val REQUEST_MOVIE = 262144L
    const val REQUEST_TV = 524288L
}

enum class MediaType(val wire: String) {
    MOVIE("movie"), TV("tv");

    companion object {
        fun of(wire: String?): MediaType? = values().firstOrNull { it.wire == wire }
    }
}

@Serializable
data class SeasonStatus(
    val seasonNumber: Int,
    val status: Int = MediaStatus.UNKNOWN,
    val status4k: Int = MediaStatus.UNKNOWN,
)

@Serializable
data class MediaInfo(
    val id: Int = 0,
    val tmdbId: Int = 0,
    val tvdbId: Int? = null,
    val mediaType: String? = null,
    val status: Int = MediaStatus.UNKNOWN,
    val status4k: Int = MediaStatus.UNKNOWN,
    val requests: List<MediaRequest> = emptyList(),
    val seasons: List<SeasonStatus> = emptyList(),
    val hasActiveRequest: Boolean = false,
) {
    fun status(is4k: Boolean) = if (is4k) status4k else status
}

@Serializable
data class SeasonRequest(val seasonNumber: Int, val status: Int = RequestStatus.PENDING)

@Serializable
data class MediaRequest(
    val id: Int,
    val status: Int = RequestStatus.PENDING,
    val type: String? = null,
    val media: MediaInfo? = null,
    val createdAt: String? = null,
    val requestedBy: User? = null,
    val seasons: List<SeasonRequest> = emptyList(),
    val is4k: Boolean = false,
) {
    /** Declined and completed requests don't stop a new one, as on the server. */
    val isActive get() = status != RequestStatus.DECLINED && status != RequestStatus.COMPLETED
}

/** One entry of a discover or search page: a movie, a series, a person or a collection. */
@Serializable
data class SearchResult(
    val id: Int,
    val mediaType: String = "movie",
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val profilePath: String? = null,
    val voteAverage: Double = 0.0,
    val releaseDate: String? = null,
    val firstAirDate: String? = null,
    val genreIds: List<Int> = emptyList(),
    val mediaInfo: MediaInfo? = null,
    // Present on person credits.
    val character: String? = null,
    val job: String? = null,
    val voteCount: Int = 0,
    val originalLanguage: String? = null,
    val originCountry: List<String> = emptyList(),
)

@Serializable
data class Page<T>(
    val page: Int = 1,
    val totalPages: Int = 1,
    val totalResults: Int = 0,
    val results: List<T> = emptyList(),
)

@Serializable
data class PageInfo(val page: Int = 1, val pages: Int = 1, val results: Int = 0)

@Serializable
data class Paged<T>(val pageInfo: PageInfo = PageInfo(), val results: List<T> = emptyList())

@Serializable
data class Genre(val id: Int, val name: String = "", val backdrops: List<String> = emptyList())

@Serializable
data class WatchlistItem(val tmdbId: Int, val mediaType: String? = null, val type: String? = null, val title: String? = null)

@Serializable
data class DiscoverSlider(
    val id: Int = 0,
    val type: Int,
    val title: String? = null,
    val enabled: Boolean = true,
    val order: Int = 0,
    val data: String? = null,
)

@Serializable
data class CastMember(val id: Int, val name: String = "", val character: String? = null, val profilePath: String? = null)

@Serializable
data class CrewMember(val id: Int, val name: String = "", val job: String? = null)

@Serializable
data class Credits(val cast: List<CastMember> = emptyList(), val crew: List<CrewMember> = emptyList())

@Serializable
data class RelatedVideo(
    val url: String? = null,
    val key: String? = null,
    val site: String? = null,
    val type: String? = null,
    /** The height of the picture, such as 1080. */
    val size: Int = 0,
)

@Serializable
data class ExternalIds(val tvdbId: Int? = null, val imdbId: String? = null)

@Serializable
data class Season(
    val id: Int = 0,
    val seasonNumber: Int,
    val name: String? = null,
    val episodeCount: Int = 0,
    val airDate: String? = null,
    // Only when one season is asked for by itself.
    val episodes: List<Episode> = emptyList(),
)

@Serializable
data class Episode(
    val id: Int = 0,
    val episodeNumber: Int,
    val name: String? = null,
    val airDate: String? = null,
    val overview: String? = null,
    val stillPath: String? = null,
    val voteAverage: Double = 0.0,
) {
    val displayName get() = name?.ifBlank { null } ?: "Episode $episodeNumber"
}

@Serializable
data class ReleaseDate(val certification: String? = null)

@Serializable
data class CountryRelease(
    @SerialName("iso_3166_1") val country: String? = null,
    val rating: String? = null,
    @SerialName("release_dates") val releaseDates: List<ReleaseDate> = emptyList(),
)

@Serializable
data class CountryReleases(val results: List<CountryRelease> = emptyList())

@Serializable
data class CollectionRef(val id: Int, val name: String = "")

@Serializable
data class Collection(
    val id: Int,
    val name: String = "",
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val parts: List<SearchResult> = emptyList(),
)

/** Movie and series details. Fields that only one of the two has are left at their defaults. */
@Serializable
data class MediaDetails(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val tagline: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val voteAverage: Double = 0.0,
    val releaseDate: String? = null,
    val firstAirDate: String? = null,
    val runtime: Int? = null,
    val episodeRunTime: List<Int> = emptyList(),
    val numberOfSeasons: Int = 0,
    val status: String? = null,
    val genres: List<Genre> = emptyList(),
    val credits: Credits = Credits(),
    val createdBy: List<CrewMember> = emptyList(),
    val relatedVideos: List<RelatedVideo> = emptyList(),
    val releases: CountryReleases? = null,
    val contentRatings: CountryReleases? = null,
    val seasons: List<Season> = emptyList(),
    val externalIds: ExternalIds = ExternalIds(),
    val collection: CollectionRef? = null,
    val mediaInfo: MediaInfo? = null,
) {
    val displayTitle get() = title ?: name ?: ""
    val year get() = (releaseDate ?: firstAirDate)?.take(4)?.takeIf { it.length == 4 }

    val certification: String?
        get() {
            val all = (releases ?: contentRatings)?.results.orEmpty()
            val local = all.firstOrNull { it.country == "US" } ?: return null
            return (local.rating ?: local.releaseDates.firstNotNullOfOrNull { d -> d.certification?.takeIf { it.isNotBlank() } })
                ?.takeIf { it.isNotBlank() }
        }

    /** YouTube ids of the trailers, the sharpest first. The others step in when YouTube won't play one. */
    val trailers: List<String>
        get() = relatedVideos
            .filter { it.type == "Trailer" && it.site == "YouTube" }
            // Past full HD a TV app gains nothing, so from there on TMDB's own order stands.
            .sortedByDescending { it.size.coerceAtMost(1080) }
            .mapNotNull { it.key }.distinct()
}

@Serializable
data class PersonDetails(
    val id: Int,
    val name: String = "",
    val biography: String? = null,
    val birthday: String? = null,
    val placeOfBirth: String? = null,
    val knownForDepartment: String? = null,
    val profilePath: String? = null,
)

@Serializable
data class CombinedCredits(val cast: List<SearchResult> = emptyList(), val crew: List<SearchResult> = emptyList())

@Serializable
data class QuotaStatus(
    val days: Int? = null,
    val limit: Int? = null,
    val used: Int = 0,
    val remaining: Int? = null,
    val restricted: Boolean = false,
)

@Serializable
data class Quota(val movie: QuotaStatus = QuotaStatus(), val tv: QuotaStatus = QuotaStatus())

@Serializable
data class ServiceServer(
    val id: Int,
    val name: String = "",
    val is4k: Boolean = false,
    val isDefault: Boolean = false,
    val activeProfileId: Int? = null,
    val activeDirectory: String? = null,
)

@Serializable
data class QualityProfile(val id: Int, val name: String = "")

@Serializable
data class RootFolder(val id: Int = 0, val path: String)

@Serializable
data class ServiceDetails(
    val server: ServiceServer,
    val profiles: List<QualityProfile> = emptyList(),
    val rootFolders: List<RootFolder> = emptyList(),
)

@Serializable
data class RequestBody(
    val mediaType: String,
    val mediaId: Int,
    val tvdbId: Int? = null,
    val seasons: List<Int>? = null,
    val is4k: Boolean = false,
    val serverId: Int? = null,
    val profileId: Int? = null,
    val rootFolder: String? = null,
)

@Serializable
data class QuickConnect(val code: String, val secret: String)

/** What a card needs, whichever endpoint it came from. */
data class MediaItem(
    val id: Int,
    val type: MediaType,
    val title: String,
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val rating: Double = 0.0,
    val year: String? = null,
    val status: Int = MediaStatus.UNKNOWN,
    val genreIds: List<Int> = emptyList(),
    val caption: String? = null,
) {
    val key get() = "${type.wire}-$id"
}

data class PersonItem(val id: Int, val name: String, val role: String?, val profilePath: String?)

fun SearchResult.toMediaItem(): MediaItem? {
    val type = MediaType.of(mediaType) ?: return null
    val label = title ?: name ?: return null
    return MediaItem(
        id = id, type = type, title = label, overview = overview.orEmpty(),
        posterPath = posterPath, backdropPath = backdropPath, rating = voteAverage,
        year = (releaseDate ?: firstAirDate)?.take(4)?.takeIf { it.length == 4 },
        status = mediaInfo?.status ?: MediaStatus.UNKNOWN, genreIds = genreIds,
        caption = character?.takeIf { it.isNotBlank() } ?: job,
    )
}

fun MediaDetails.toMediaItem(type: MediaType, status: Int? = null) = MediaItem(
    id = id, type = type, title = displayTitle, overview = overview.orEmpty(),
    posterPath = posterPath, backdropPath = backdropPath, rating = voteAverage, year = year,
    status = status ?: mediaInfo?.status ?: MediaStatus.UNKNOWN, genreIds = genres.map { it.id },
)
