package app.seerrtv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A version of the app on GitHub that is newer than this one. */
data class Update(val version: String, val url: String, val size: Long, val sha256: String?)

/**
 * The app's own releases on GitHub. GitHub sees a plain visit to a public page, with nothing about the viewer or their
 * server. Drafts and pre-releases don't count.
 */
class Releases(
    private val latest: HttpUrl = "https://api.github.com/repos/xaviergodbout/SeerrTV/releases/latest".toHttpUrl(),
) {
    @Serializable
    private data class Release(@SerialName("tag_name") val tag: String = "", val assets: List<Asset> = emptyList())

    @Serializable
    private data class Asset(
        val name: String = "",
        val size: Long = 0,
        val digest: String? = null,
        val state: String = "uploaded",
        @SerialName("browser_download_url") val url: String = "",
    )

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    /** The newest release if it is newer than [current] and has an APK, else null. */
    suspend fun newerThan(current: String): Update? {
        val request = Request.Builder().url(latest).header("Accept", "application/vnd.github+json").build()
        val response = http.newCall(request).await()
        return withContext(Dispatchers.IO) {
            response.use {
                if (it.code == 404) return@use null // Nothing has been released.
                if (!it.isSuccessful) throw IOException("GitHub answered ${it.code}")
                val release = try {
                    SeerrJson.decodeFromString(Release.serializer(), it.body.string())
                } catch (e: SerializationException) {
                    throw IOException(e)
                }
                val apk = release.assets.firstOrNull { file -> file.name.endsWith(".apk", ignoreCase = true) && file.state == "uploaded" }
                if (apk == null || !isNewer(release.tag, current)) return@use null
                Update(release.tag.trimStart('v', 'V'), apk.url, apk.size, apk.digest?.substringAfter("sha256:", "")?.ifEmpty { null })
            }
        }
    }

    /** Puts the update's APK in [file], unless it is there already. A damaged download is thrown away. */
    suspend fun download(update: Update, file: File, onProgress: (Float) -> Unit) {
        if (withContext(Dispatchers.IO) { file.exists() && matches(update, file.length(), sha256(file)) }) return
        val response = http.newCall(Request.Builder().url(update.url).build()).await()
        withContext(Dispatchers.IO) {
            val part = File.createTempFile("update", ".part", file.parentFile) // Its own, in case an earlier download is still stopping.
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var done = 0L
                response.use {
                    if (!it.isSuccessful) throw IOException("GitHub answered ${it.code}")
                    val input = it.body.byteStream()
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            ensureActive()
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            done += count
                            if (update.size > 0) onProgress((done.toFloat() / update.size).coerceAtMost(1f))
                        }
                    }
                }
                if (!matches(update, done, digest.digest().hex())) throw IOException("The download was damaged")
                file.delete()
                if (!part.renameTo(file)) throw IOException("The download can't be kept")
            } finally {
                part.delete()
            }
        }
    }

    private fun matches(update: Update, size: Long, sha256: String) =
        (update.size <= 0 || size == update.size) && (update.sha256 == null || update.sha256.equals(sha256, ignoreCase = true))

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().hex()
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}

private val VERSION = Regex("""[vV]?(\d+(?:\.\d+)*)""")

/** Compares versions such as `v1.10.0` and `1.9.2` number by number. Anything that isn't a version is never newer. */
fun isNewer(tag: String, current: String): Boolean {
    fun numbers(text: String) = VERSION.matchEntire(text.trim())?.groupValues?.get(1)?.split('.')?.map { it.toIntOrNull() ?: return null }
    val new = numbers(tag) ?: return false
    val old = numbers(current) ?: return false
    for (i in 0 until maxOf(new.size, old.size)) {
        val difference = (new.getOrNull(i) ?: 0) - (old.getOrNull(i) ?: 0)
        if (difference != 0) return difference > 0
    }
    return false
}
