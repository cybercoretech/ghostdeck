package net.cybercoretech.ghostdeck.home

import net.cybercoretech.ghostdeck.model.BadgeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationBadgeTest {
    @Test fun badgeTextCapsAt99Plus() {
        assertEquals("99+", badgeText(100))
        assertEquals("99", badgeText(99))
    }

    @Test fun badgeTalkBackSingularAndPlural() {
        assertEquals("Gmail, 1 notification", badgeTalkBack("Gmail", BadgeStyle.NUMERIC, 1))
        assertEquals("Gmail, 2 notifications", badgeTalkBack("Gmail", BadgeStyle.NUMERIC, 2))
    }

    @Test fun dotTalkBackHasNoNumber() {
        val spoken = badgeTalkBack("Gmail", BadgeStyle.DOT, 5)
        assertEquals("Gmail, has notifications", spoken)
        assertTrue("a dot never speaks the count", spoken!!.none { it.isDigit() })
    }

    @Test fun offTalkBackIsNull() {
        assertNull(badgeTalkBack("Gmail", BadgeStyle.OFF, 5))
    }

    @Test fun countTagKeepsTheBadgeOrder() {
        assertEquals("badge-count-ia", countTag("badge-ia"))
    }

    @Test fun countTagAppendsForOtherPrefixes() {
        assertEquals("drawer-badge-com.foo-0-count", countTag("drawer-badge-com.foo-0"))
    }
}
