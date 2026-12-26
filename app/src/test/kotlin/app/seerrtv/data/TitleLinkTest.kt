package app.seerrtv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleLinkTest {
    @Test fun `movies and series`() {
        assertEquals(TitleLink(MediaType.MOVIE, 603), TitleLink.parse("seerrtv://movie/603"))
        assertEquals(TitleLink(MediaType.TV, 82596), TitleLink.parse("seerrtv://tv/82596"))
        assertEquals(TitleLink(MediaType.TV, 82596), TitleLink.parse("seerrtv://tv/82596/"))
    }

    @Test fun `anything else is no title`() {
        listOf(
            "seerrtv://movie", "seerrtv://movie/", "seerrtv://movie/abc", "seerrtv://movie/0", "seerrtv://movie/-5",
            "seerrtv://movie/99999999999", "seerrtv://movie/603/cast", "seerrtv://person/603", "https://movie/603", "",
        ).forEach { assertNull(it, TitleLink.parse(it)) }
    }
}
