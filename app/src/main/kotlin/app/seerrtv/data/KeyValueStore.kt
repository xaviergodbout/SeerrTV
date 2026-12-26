package app.seerrtv.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/** Small persistent string storage. The Android version is backed by private SharedPreferences. */
interface KeyValueStore {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String?)
}

/** Keeps Seerr's session cookie between launches. Seerr renews it on every call, so it lasts 30 days from last use. */
class PersistentCookieJar(private val store: KeyValueStore) : CookieJar {

    private var cookies: List<Cookie> = store[KEY].orEmpty().split('\n').mapNotNull { line ->
        val (url, text) = line.split('\t', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        url.toUrl()?.let { Cookie.parse(it, text) }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return cookies.filter { it.expiresAt > now && it.matches(url) }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val replaced = cookies.map { it.name }.toSet()
        this.cookies = this.cookies.filterNot { it.name in replaced } + cookies
        val origin = url.newBuilder().encodedPath("/").query(null).build()
        store[KEY] = this.cookies.joinToString("\n") { "$origin\t$it" }
    }

    /** The token that Seerr wants echoed in a header when its CSRF protection is on. */
    fun csrfToken(url: HttpUrl): String? = loadForRequest(url).firstOrNull { it.name == "XSRF-TOKEN" }?.value

    @Synchronized
    fun clear() {
        cookies = emptyList()
        store[KEY] = null
    }

    private fun String.toUrl(): HttpUrl? = with(HttpUrl.Companion) { toHttpUrlOrNull() }

    companion object {
        const val KEY = "cookies"
    }
}
