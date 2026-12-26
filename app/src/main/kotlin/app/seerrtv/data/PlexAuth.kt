package app.seerrtv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class PlexPin(val id: Long, val code: String, val authToken: String? = null, val expiresIn: Int = 900)

/** Signs in to Plex with the four-character code that people enter at plex.tv/link. */
class PlexAuth(private val clientId: String, private val base: String = "https://plex.tv") {

    private val http = OkHttpClient()

    suspend fun createPin(): PlexPin =
        send(request("/api/v2/pins").post(ByteArray(0).toRequestBody(null)).build())

    /** Waits until the code is entered. Returns null when it expires first. */
    suspend fun awaitToken(pin: PlexPin, intervalMillis: Long = 2000): String? {
        val deadline = System.currentTimeMillis() + pin.expiresIn * 1000L
        while (System.currentTimeMillis() < deadline) {
            delay(intervalMillis)
            val now = try {
                send(request("/api/v2/pins/${pin.id}").build())
            } catch (e: ApiException) {
                if (e.status == 404) return null else continue
            } catch (e: java.io.IOException) {
                continue // A dropped connection should not end the sign-in.
            }
            now.authToken?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    private fun request(path: String) = Request.Builder().url(base + path)
        .header("Accept", "application/json")
        .header("X-Plex-Product", "Seerr")
        .header("X-Plex-Client-Identifier", clientId)
        .header("X-Plex-Device-Name", "SeerrTV")
        .header("X-Plex-Platform", "Android TV")

    private suspend fun send(request: Request): PlexPin {
        val response = http.newCall(request).await()
        return withContext(Dispatchers.IO) {
            response.use {
                if (!it.isSuccessful) throw ApiException(it.code, "Plex answered with error ${it.code}.")
                SeerrJson.decodeFromString(PlexPin.serializer(), it.body?.string().orEmpty())
            }
        }
    }
}
