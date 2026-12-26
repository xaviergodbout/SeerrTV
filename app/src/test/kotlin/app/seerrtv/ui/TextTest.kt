package app.seerrtv.ui

import app.seerrtv.data.QuotaStatus
import app.seerrtv.ui.screens.ago
import app.seerrtv.ui.screens.quotaText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextTest {
    private val now = 1_800_000_000_000 // 2027-01-15T08:00:00Z

    @Test fun `request ages`() {
        assertEquals("just now", ago("2027-01-15T07:59:40.000Z", now))
        assertEquals("1 hour ago", ago("2027-01-15T07:00:00.000Z", now))
        assertEquals("3 days ago", ago("2027-01-12T07:00:00.000Z", now))
        assertNull(ago("yesterday", now))
    }

    @Test fun `quotas`() {
        assertNull(quotaText(QuotaStatus(used = 4)))
        assertEquals("6 of 10 requests left in this 7-day period.", quotaText(QuotaStatus(days = 7, limit = 10, used = 4)))
    }
}
