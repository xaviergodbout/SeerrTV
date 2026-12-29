package app.seerrtv.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class EpisodeLengthsTest {
    private val server = MockWebServer()
    private val episode = Episode(episodeNumber = 14, airDate = "2013-09-15")

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun answer(body: String) = server.enqueue(MockResponse().setBody(body))
    private fun minutes(lengths: EpisodeLengths, of: Episode = episode) = runBlocking { lengths.minutes(81189, 5, of) }

    @Test fun `the length comes from the episode with the same number and day`() {
        val lengths = EpisodeLengths(server.url("/"))
        server.enqueue(MockResponse().setResponseCode(301).setHeader("Location", "/shows/169"))
        answer("""{"id":169,"name":"A show"}""")
        answer("""{"runtime":60,"airdate":"2013-09-16"}""")
        assertEquals(60, minutes(lengths))
        assertEquals("/lookup/shows?thetvdb=81189", server.takeRequest().path)
        server.takeRequest()
        assertEquals("/shows/169/episodebynumber?season=5&number=14", server.takeRequest().path)

        answer("""{"runtime":60,"airdate":"2013-10-20"}""")
        assertNull("another day is another episode", minutes(lengths))
    }

    @Test fun `no length when the show or the length is unknown`() {
        val lengths = EpisodeLengths(server.url("/"))
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(minutes(lengths))
        answer("""{"id":169}""")
        answer("""{"runtime":null,"airdate":"2013-09-15"}""")
        assertNull(minutes(lengths))
    }

    @Test fun `lengths read well`() = assertEquals(listOf("45 min", "1 h", "1 h 52 min"), listOf(45, 60, 112).map(::lengthText))
}
