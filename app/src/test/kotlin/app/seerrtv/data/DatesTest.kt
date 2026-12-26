package app.seerrtv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class DatesTest {
    @Test
    fun `dates that are missing or broken`() {
        listOf(null, "", "soon", "2025-13-40").forEach { assertNull(dayText(it, Locale.US)) }
        assertEquals("No date yet", airText("", "2026-12-26", Locale.US))
    }

    @Test
    fun `episodes say whether they are still to come`() {
        assertEquals("Mar 4, 2025", airText("2025-03-04", "2026-12-26", Locale.US))
        assertEquals("Dec 26, 2026", airText("2026-12-26", "2026-12-26", Locale.US))
        assertEquals("Airs Jan 2, 2027", airText("2027-01-02", "2026-12-26", Locale.US))
    }
}
