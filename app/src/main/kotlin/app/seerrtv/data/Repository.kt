package app.seerrtv.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

/** Everything that belongs to one signed-in user on one server. */
class Session(val api: SeerrApi, val settings: PublicSettings, val user: User) {

    private val detailsCache = object : LinkedHashMap<String, MediaDetails>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaDetails>) = size > 200
    }
    private val lookups = Semaphore(6)

    /** Statuses that changed while the app is open, so that every card shows the new one at once. */
    val statusChanges = mutableStateMapOf<String, Int>()

    /** What the viewer chose under Settings. Lists that are already loaded don't follow by themselves. */
    @Volatile
    var anime = AnimeChoice.ALL

    val episodeLengths = EpisodeLengths()

    fun statusOf(item: MediaItem): Int = statusChanges[item.key] ?: item.status

    suspend fun details(type: MediaType, id: Int, fresh: Boolean = false): MediaDetails {
        val key = "${type.wire}-$id"
        if (!fresh) synchronized(detailsCache) { detailsCache[key] }?.let { return it }
        val details = lookups.withPermit { api.details(type, id) }
        synchronized(detailsCache) { detailsCache[key] = details }
        if (fresh) statusChanges[key] = details.mediaInfo?.status ?: MediaStatus.UNKNOWN
        return details
    }

    /** Fills in titles and artwork for endpoints that only return ids. Titles that can't be loaded are left out. */
    suspend fun hydrate(refs: List<Triple<MediaType, Int, Int?>>): List<MediaItem> = coroutineScope {
        refs.distinctBy { it.first to it.second }.map { (type, id, status) ->
            async {
                try {
                    details(type, id).toMediaItem(type, status)
                } catch (_: IOException) {
                    null
                }
            }
        }.awaitAll().filterNotNull()
    }

    fun isVisible(result: SearchResult): Boolean {
        if (!anime.shows(result)) return false
        val info = result.mediaInfo ?: return true
        return when {
            settings.hideBlocklisted && info.status == MediaStatus.BLOCKLISTED -> false
            settings.hideAvailable && info.status in MediaStatus.PARTIALLY_AVAILABLE..MediaStatus.AVAILABLE -> false
            settings.hideRequested && info.hasActiveRequest -> false
            else -> true
        }
    }

    /** TMDB image address, through the server's own cache when that is turned on. */
    fun image(path: String?, size: String): String? = when {
        path.isNullOrBlank() -> null
        path.startsWith("http") -> path
        settings.cacheImages ->
            api.baseUrl.newBuilder().addPathSegments("imageproxy/tmdb/t/p/$size$path".replace("//", "/")).build().toString()
        else -> "https://image.tmdb.org/t/p/$size$path"
    }
}

/** A list that loads page by page as the viewer gets close to its end. */
class PagedList<T : Any>(
    private val keyOf: (T) -> Any,
    private val load: suspend (page: Int) -> Pair<List<T>, Boolean>,
) {
    val items = mutableStateListOf<T>()
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var finished by mutableStateOf(false)
        private set
    private var page = 0
    private val seen = HashSet<Any>()

    suspend fun loadMore() {
        if (loading || finished) return
        loading = true
        error = null
        try {
            // A page can be emptied by what is hidden, so go on until something shows.
            var added = 0
            var tries = 0
            while (added == 0 && !finished && tries++ < 8) {
                val (next, hasMore) = load(page + 1)
                page++
                val fresh = next.filter { seen.add(keyOf(it)) }
                items.addAll(fresh)
                added = fresh.size
                finished = !hasMore
            }
            // Nothing in this many pages: more would only keep the viewer waiting.
            if (added == 0) finished = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            error = e.friendlyMessage()
        } finally {
            loading = false
        }
    }
}

fun Session.mediaList(path: String, vararg query: Pair<String, String>) = PagedList<MediaItem>({ it.key }) { page ->
    val result = api.results(path, page, *query)
    result.results.filter(::isVisible).mapNotNull { it.toMediaItem() } to (page < result.totalPages)
}

fun Throwable.friendlyMessage(): String = when (this) {
    is ApiException -> if (status == 403 || status == 401) "Seerr says this account isn’t allowed to do that." else message.orEmpty()
    is java.net.SocketTimeoutException -> "The server took too long to answer."
    is java.net.UnknownHostException -> "That address couldn’t be found."
    is java.net.ConnectException -> "The server can’t be reached. Is it running?"
    is javax.net.ssl.SSLException -> "A secure connection couldn’t be made."
    else -> "Something went wrong with the connection."
}
