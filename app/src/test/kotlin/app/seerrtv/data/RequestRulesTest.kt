package app.seerrtv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestRulesTest {
    private val settings = PublicSettings()

    private fun movie(info: MediaInfo?) = MediaDetails(1, title = "M", mediaInfo = info)
    private fun canRequest(info: MediaInfo?, is4k: Boolean = false) = RequestRules.canRequest(movie(info), MediaType.MOVIE, is4k, settings)

    @Test fun `a movie can be requested until it is asked for or available`() {
        assertTrue(canRequest(null))
        assertTrue(canRequest(MediaInfo(status = MediaStatus.DELETED)))
        assertFalse(canRequest(MediaInfo(status = MediaStatus.AVAILABLE)))
        assertFalse(canRequest(MediaInfo(status = MediaStatus.BLOCKLISTED)))
        assertFalse(canRequest(MediaInfo(requests = listOf(MediaRequest(1, RequestStatus.PENDING)))))
        assertTrue(canRequest(MediaInfo(requests = listOf(MediaRequest(1, RequestStatus.DECLINED)))))
    }

    @Test fun `4K is separate from the normal version`() {
        assertTrue(canRequest(MediaInfo(status = MediaStatus.AVAILABLE), is4k = true))
        assertFalse(canRequest(MediaInfo(status4k = MediaStatus.PROCESSING), is4k = true))
    }

    @Test fun `each season has its own state`() {
        val show = MediaDetails(
            1, name = "S",
            seasons = (0..4).map { Season(seasonNumber = it, episodeCount = if (it == 4) 0 else 8) },
            mediaInfo = MediaInfo(
                seasons = listOf(SeasonStatus(1, MediaStatus.AVAILABLE)),
                requests = listOf(
                    MediaRequest(1, RequestStatus.PENDING, seasons = listOf(SeasonRequest(2))),
                    MediaRequest(2, RequestStatus.DECLINED, seasons = listOf(SeasonRequest(3))),
                ),
            ),
        )
        val states = RequestRules.seasonOptions(show, false, settings).associate { it.season.seasonNumber to it.state }
        assertEquals(mapOf(1 to SeasonState.AVAILABLE, 2 to SeasonState.REQUESTED, 3 to SeasonState.REQUESTABLE), states)
        assertTrue(0 in RequestRules.seasonOptions(show, false, settings.copy(enableSpecialEpisodes = true)).map { it.season.seasonNumber })
    }

    @Test fun `permissions`() {
        val viewer = User(1, permissions = Permission.REQUEST_MOVIE)
        assertTrue(viewer.canRequest(MediaType.MOVIE, false))
        assertFalse(viewer.canRequest(MediaType.TV, false))
        assertFalse(viewer.canRequest(MediaType.MOVIE, true))
        assertTrue(User(1, permissions = Permission.ADMIN).canRequest(MediaType.TV, true))
    }
}
