package app.seerrtv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * How long each episode lasts, which Seerr doesn't pass on. It comes from TVmaze's free public list and is only looked up
 * when someone opens an episode. TVmaze is told the series' public number and nothing about the viewer or their server.
 */
class EpisodeLengths(private val baseUrl: HttpUrl = "https://api.tvmaze.com/".toHttpUrl()) {

    @Serializable
    private data class Show(val id: Int)

    @Serializable
    private data class Entry(val runtime: Int? = null, val airdate: String? = null)

    private val http by lazy { OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build() }
    private val shows = HashMap<Int, Int>()

    /** Minutes, or null when TVmaze doesn't know, can't be reached, or numbers its episodes in another way. */
    suspend fun minutes(tvdbId: Int, season: Int, episode: Episode): Int? = try {
        val show = shows[tvdbId]
            ?: get(Show.serializer(), "lookup/shows", "thetvdb" to "$tvdbId").id.also { shows[tvdbId] = it }
        val found = get(Entry.serializer(), "shows/$show/episodebynumber", "season" to "$season", "number" to "${episode.episodeNumber}")
        // The same number can mean another episode there. The day it aired tells, give or take a time zone.
        found.runtime?.takeIf { it > 0 && daysApart(found.airdate, episode.airDate)?.let { days -> days <= 1 } == true }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private suspend fun <T> get(type: kotlinx.serialization.KSerializer<T>, path: String, vararg query: Pair<String, String>): T {
        val url = baseUrl.newBuilder().addPathSegments(path).apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val response = http.newCall(Request.Builder().url(url).build()).await()
        return withContext(Dispatchers.IO) {
            response.use {
                if (!it.isSuccessful) throw IOException("TVmaze answered ${it.code}")
                SeerrJson.decodeFromString(type, it.body.string())
            }
        }
    }
}
