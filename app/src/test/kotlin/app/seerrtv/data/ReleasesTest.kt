package app.seerrtv.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ReleasesTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var releases: Releases

    @Before fun start() {
        server.start()
        releases = Releases(server.url("/latest"))
    }
    @After fun stop() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun look(current: String) = runBlocking { releases.newerThan(current) }

    @Test fun `versions compare by number`() {
        listOf("v1.4.1" to "1.4.0", "1.10.0" to "1.9.9", "v2" to "1.9", "1.4.0.1" to "1.4.0").forEach { (new, old) ->
            assertTrue("$new after $old", isNewer(new, old))
            assertFalse("$old after $new", isNewer(old, new))
        }
        assertFalse(isNewer("v1.4", "1.4.0"))
        listOf("nightly", "", "v1.5.0-beta", "99999999999.0").forEach { assertFalse(it, isNewer(it, "1.4.0")) }
    }

    @Test fun `a newer release with an APK is an update`() {
        val body = """{"tag_name":"v1.5.0","draft":false,"assets":[
            {"name":"source.zip","size":9,"browser_download_url":"https://x/source.zip"},
            {"name":"SeerrTV-1.5.0.apk","size":2163282,"digest":"sha256:f6d8","state":"uploaded","browser_download_url":"https://x/a.apk"}]}"""
        answer(body)
        assertEquals(Update("1.5.0", "https://x/a.apk", 2163282, "f6d8"), look("1.4.0"))
        answer(body)
        assertNull(look("1.5.0"))
    }

    @Test fun `nothing to get without an APK or a release`() {
        answer("""{"tag_name":"v1.5.0","assets":[]}""")
        assertNull(look("1.4.0"))
        answer("{}", 404)
        assertNull(look("1.4.0"))
        answer("{}", 403)
        assertThrows(IOException::class.java) { look("1.4.0") }
        answer("<html>")
        assertThrows(IOException::class.java) { look("1.4.0") }
    }

    @Test fun `only an undamaged download is kept`() {
        val sha = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824" // hello
        val file = File(folder.root, "a.apk")
        fun get(size: Long = 5, sha256: String? = sha) =
            runBlocking { releases.download(Update("1", server.url("/a.apk").toString(), size, sha256), file) { } }
        answer("hullo")
        assertThrows(IOException::class.java) { get() }
        answer("hell")
        assertThrows(IOException::class.java) { get(sha256 = null) }
        assertEquals(emptyList<String>(), folder.root.list()!!.toList())
        answer("hello")
        get()
        assertEquals("hello", file.readText())
        get()
        assertEquals("what is there already isn’t downloaded again", 3, server.requestCount)
    }
}
