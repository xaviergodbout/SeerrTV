package app.seerrtv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(val status: Int, message: String) : IOException(message)

val SeerrJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}

/** Runs the call without blocking and cancels it with the coroutine. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isCancelled) response.close() else cont.resume(response)
        }
    })
}

/** Client for the parts of Seerr's `/api/v1` that the app uses. */
class SeerrApi(val baseUrl: HttpUrl, store: KeyValueStore, private val apiKey: String? = null) {

    private val cookies = PersistentCookieJar(store)
    private val http = OkHttpClient.Builder()
        .cookieJar(cookies)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    // --- Server and sign-in ---

    suspend fun status(): ServerStatus = get("status")
    suspend fun publicSettings(): PublicSettings = get("settings/public")
    suspend fun me(): User = get("auth/me")

    suspend fun signInLocal(email: String, password: String): User =
        post("auth/local", buildJsonObject { put("email", email); put("password", password) })

    suspend fun signInMediaServer(username: String, password: String): User =
        post("auth/jellyfin", buildJsonObject { put("username", username); put("password", password) })

    suspend fun signInPlex(token: String): User =
        post("auth/plex", buildJsonObject { put("authToken", token) })

    suspend fun startQuickConnect(): QuickConnect =
        post("auth/jellyfin/quickconnect/initiate", buildJsonObject { })

    suspend fun isQuickConnectApproved(secret: String): Boolean =
        get<JsonObject>("auth/jellyfin/quickconnect/check", "secret" to secret)["authenticated"]
            ?.jsonPrimitive?.contentOrNull == "true"

    suspend fun signInQuickConnect(secret: String): User =
        post("auth/jellyfin/quickconnect/authenticate", buildJsonObject { put("secret", secret) })

    suspend fun signOut() {
        try {
            send(request("auth/logout").post(EMPTY))
        } finally {
            cookies.clear()
        }
    }

    // --- Browsing ---

    suspend fun sliders(): List<DiscoverSlider> = get("settings/discover")

    /** Any endpoint that answers with a page of movies and series, such as `discover/trending`. */
    suspend fun results(path: String, page: Int = 1, vararg query: Pair<String, String>): Page<SearchResult> =
        get(path, "page" to "$page", *query)

    suspend fun search(text: String, page: Int = 1): Page<SearchResult> =
        get("search", "query" to text, "page" to "$page")

    suspend fun genreSlider(type: MediaType): List<Genre> = get("discover/genreslider/${type.wire}")
    suspend fun genres(type: MediaType): List<Genre> = get("genres/${type.wire}")
    suspend fun watchlist(): Page<WatchlistItem> = get("discover/watchlist", "page" to "1")

    suspend fun recentlyAdded(): Paged<MediaInfo> =
        get("media", "filter" to "allavailable", "take" to "20", "sort" to "mediaAdded")

    suspend fun details(type: MediaType, id: Int): MediaDetails = get("${type.wire}/$id")
    suspend fun season(tvId: Int, number: Int): Season = get("tv/$tvId/season/$number")
    suspend fun recommendations(type: MediaType, id: Int): Page<SearchResult> = get("${type.wire}/$id/recommendations")
    suspend fun similar(type: MediaType, id: Int): Page<SearchResult> = get("${type.wire}/$id/similar")
    suspend fun collection(id: Int): Collection = get("collection/$id")
    suspend fun person(id: Int): PersonDetails = get("person/$id")
    suspend fun credits(personId: Int): CombinedCredits = get("person/$personId/combined_credits")

    // --- Requests ---

    suspend fun requests(filter: String, take: Int, skip: Int): Paged<MediaRequest> =
        get("request", "filter" to filter, "take" to "$take", "skip" to "$skip", "sort" to "added")

    suspend fun createRequest(body: RequestBody): MediaRequest {
        val json = SeerrJson.encodeToString(RequestBody.serializer(), body)
        val response = send(request("request").post(json.toRequestBody(JSON)))
        // Seerr answers 202 with only a message when there was nothing left to request.
        if (response.first == 202) throw ApiException(202, errorMessage(response.second) ?: "There is nothing left to request.")
        return decode(serializer(), response.second)
    }

    suspend fun setRequestStatus(id: Int, approve: Boolean): MediaRequest =
        post("request/$id/${if (approve) "approve" else "decline"}", buildJsonObject { })

    suspend fun deleteRequest(id: Int) {
        send(request("request/$id").delete())
    }

    suspend fun quota(userId: Int): Quota = get("user/$userId/quota")

    suspend fun services(type: MediaType): List<ServiceServer> = get("service/${serviceName(type)}")
    suspend fun service(type: MediaType, id: Int): ServiceDetails = get("service/${serviceName(type)}/$id")

    private fun serviceName(type: MediaType) = if (type == MediaType.MOVIE) "radarr" else "sonarr"

    // --- Plumbing ---

    private suspend inline fun <reified T> get(path: String, vararg query: Pair<String, String>): T =
        decode(serializer(), send(request(path, *query)).second)

    private suspend inline fun <reified T> post(path: String, body: JsonObject): T =
        decode(serializer(), send(request(path).post(body.toString().toRequestBody(JSON))).second)

    private suspend fun <T> decode(serializer: KSerializer<T>, text: String): T = withContext(Dispatchers.Default) {
        try {
            SeerrJson.decodeFromString(serializer, text)
        } catch (e: IllegalArgumentException) {
            throw ApiException(0, "The server sent an answer this app doesn’t understand.")
        }
    }

    private fun request(path: String, vararg query: Pair<String, String>): Request.Builder {
        val url = baseUrl.newBuilder().addPathSegments("api/v1/$path").apply {
            // Seerr's API validator rejects "+" for spaces, so encode the values fully.
            query.forEach { (k, v) -> addEncodedQueryParameter(k, encode(v)) }
        }.build()
        return Request.Builder().url(url).header("Accept", "application/json").apply {
            if (apiKey != null) header("X-Api-Key", apiKey)
            cookies.csrfToken(url)?.let { header("X-XSRF-TOKEN", it) }
        }
    }

    private suspend fun send(builder: Request.Builder): Pair<Int, String> {
        val response = http.newCall(builder.build()).await()
        return withContext(Dispatchers.IO) {
            response.use {
                val text = it.body?.string().orEmpty()
                if (!it.isSuccessful) {
                    throw ApiException(it.code, errorMessage(text) ?: "The server answered with error ${it.code}.")
                }
                it.code to text
            }
        }
    }

    private fun errorMessage(text: String): String? = try {
        val json = SeerrJson.parseToJsonElement(text).jsonObject
        (json["message"] ?: json["error"])?.jsonPrimitive?.contentOrNull
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        private val JSON = "application/json".toMediaType()
        private val EMPTY = ByteArray(0).toRequestBody(null)

        internal fun encode(value: String): String =
            java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        /**
         * The addresses worth trying for what someone typed. "192.168.1.5" becomes http on Seerr's default port
         * first; a domain name is tried over https first.
         */
        fun candidates(input: String): List<HttpUrl> {
            val text = input.trim().trimEnd('/').removeSuffix("/api/v1")
            if (text.isEmpty()) return emptyList()
            if (text.startsWith("http://", true) || text.startsWith("https://", true)) {
                val url = text.toHttpUrlOrNull() ?: return emptyList()
                val hasPort = Regex("^https?://[^/]+:\\d+", RegexOption.IGNORE_CASE).containsMatchIn(text)
                return if (hasPort) listOf(url) else listOf(url, url.newBuilder().port(5055).build())
            }
            val host = text.substringBefore('/')
            val hasPort = Regex(":\\d+$").containsMatchIn(host)
            val isLocal = Regex("^[\\d.]+(:\\d+)?$").matches(host) || '.' !in host || host.substringBefore(':').endsWith(".local")
            val rest = text.removePrefix(host)
            val options = when {
                hasPort && isLocal -> listOf("http://$text", "https://$text")
                hasPort -> listOf("https://$text", "http://$text")
                isLocal -> listOf("http://$host:5055$rest", "http://$text", "https://$text")
                else -> listOf("https://$text", "http://$text", "http://$host:5055$rest")
            }
            return options.mapNotNull { it.toHttpUrlOrNull() }
        }
    }
}
