package app.seerrtv.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SeerrApiTest {
    private val server = MockWebServer()
    private val store = object : KeyValueStore {
        val values = HashMap<String, String>()
        override fun get(key: String) = values[key]
        override fun set(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun api() = SeerrApi(server.url("/"), store)
    private fun answer(body: String, code: Int = 200, vararg cookies: String) = server.enqueue(
        MockResponse().setResponseCode(code).setBody(body).apply { cookies.forEach { addHeader("Set-Cookie", it) } },
    )

    @Test fun `the session outlives the app`() = runBlocking {
        answer("""{"id":3,"displayName":"Sam","permissions":32}""", 200, "connect.sid=s%3Aabc; Path=/; Expires=Fri, 31 Dec 2100 00:00:00 GMT; HttpOnly")
        answer("""{"id":3,"displayName":"Sam"}""")
        api().signInLocal("sam@example.com", "secret")
        server.takeRequest()

        assertEquals("Sam", api().me().name) // A second client, as after a restart.
        assertEquals("connect.sid=s%3Aabc", server.takeRequest().getHeader("Cookie"))
    }

    @Test fun `signing out forgets the session even when the server is gone`() = runBlocking {
        answer("""{"id":3}""", 200, "connect.sid=abc; Path=/; Expires=Fri, 31 Dec 2100 00:00:00 GMT")
        val api = api()
        api.signInLocal("a", "b")
        answer("""{"message":"no"}""", 500)
        try {
            api.signOut()
            fail()
        } catch (_: ApiException) {
        }
        assertNull(store["cookies"])
    }

    @Test fun `the CSRF token is echoed`() = runBlocking {
        answer("{}", 200, "XSRF-TOKEN=tok; Path=/")
        answer("""{"id":3}""")
        val api = api()
        api.publicSettings()
        api.signInLocal("a", "b")
        server.takeRequest()
        assertEquals("tok", server.takeRequest().getHeader("X-XSRF-TOKEN"))
    }

    @Test fun `search text is encoded the way Seerr accepts`() = runBlocking {
        answer("""{"page":1,"totalPages":1,"results":[]}""")
        api().search("fast & furious: été")
        assertEquals("/api/v1/search?query=fast%20%26%20furious%3A%20%C3%A9t%C3%A9&page=1", server.takeRequest().path)
    }

    @Test fun `a series request names its seasons`() = runBlocking {
        answer("""{"id":9,"status":1,"type":"tv"}""", 201)
        api().createRequest(RequestBody("tv", 42, tvdbId = 7, seasons = listOf(1, 2)))
        val sent = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("[1,2]", sent["seasons"].toString())
        assertEquals("7", sent["tvdbId"].toString())
        assertFalse("nulls must be left out", "serverId" in sent)
    }

    @Test fun `answer 202 means nothing was requested`() = runBlocking {
        answer("""{"message":"No seasons available to request"}""", 202)
        try {
            api().createRequest(RequestBody("tv", 42))
            fail()
        } catch (e: ApiException) {
            assertEquals("No seasons available to request", e.message)
        }
    }

    @Test fun `unknown and missing fields are fine`() = runBlocking {
        answer("""{"page":1,"totalPages":2,"results":[{"id":1,"mediaType":"tv","name":"X","posterPath":null,"mediaInfo":null,"new":{}},{"id":2,"mediaType":"person","name":"P"}]}""")
        val page = api().results("discover/trending")
        assertEquals(listOf("X"), page.results.mapNotNull { it.toMediaItem()?.title })
    }

    @Test fun `addresses people type`() {
        fun first(text: String) = SeerrApi.candidates(text).first().toString()
        assertEquals("http://192.168.1.5:5055/", first("192.168.1.5"))
        assertEquals("http://192.168.1.5:8080/", first("192.168.1.5:8080"))
        assertEquals("http://nas:5055/", first("nas"))
        assertEquals("https://seerr.example.com/", first(" seerr.example.com/ "))
        assertEquals("https://example.com/seerr", first("https://example.com/seerr/"))
        assertEquals("http://nas.local:5055/", first("nas.local"))
        assertTrue(SeerrApi.candidates("").isEmpty())
    }
}
