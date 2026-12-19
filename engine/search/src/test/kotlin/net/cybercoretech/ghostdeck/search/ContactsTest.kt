package net.cybercoretech.ghostdeck.search

import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AllowContactsSearch
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Dial
import net.cybercoretech.ghostdeck.model.Sms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsTest {
    private val mom = SearchContact(1, "Mom", listOf(ContactNumber("+1 555 0101", "Mobile"), ContactNumber("555 0102", "Work")))
    private val salah = SearchContact(2, "Mo Salah", listOf(ContactNumber("555 0111", "Mobile")))
    private val app = AppEntry(AppKey("com.mopidy", "com.mopidy.Main", 0), "Mopidy", ProfileKind.PERSONAL)
    private val access = SearchContext(nowMillis = 0, contactsAccess = true, webSearchAvailable = false)
    private val noAccess = access.copy(contactsAccess = false)

    private fun engine() = SearchEngine().apply { index(listOf(app), emptyList()); indexContacts(listOf(mom, salah)) }

    @Test fun callANumberNeedsNoAccess() {
        val rows = engine().search("call 555 0100", noAccess).filter { it.kind == ResultKind.CALL }
        assertEquals(1, rows.size)
        assertEquals(Dial("555 0100"), rows[0].action)
        assertEquals("Call 555 0100", rows[0].title)
    }

    @Test fun callWithoutContactsAccessOffersTheAllowRow() {
        val rows = engine().search("call mom", noAccess)
        assertEquals(1, rows.count { it.kind == ResultKind.PERMISSION })
        val allow = rows.first { it.kind == ResultKind.PERMISSION }
        assertEquals("Allow contacts search", allow.title)
        assertEquals(AllowContactsSearch, allow.action)
        assertTrue(rows.none { it.kind == ResultKind.CALL || it.kind == ResultKind.CONTACT })
        assertTrue(engine().search("text mom hi", noAccess).any { it.kind == ResultKind.PERMISSION })
        assertTrue(engine().search("mom", noAccess).none { it.kind == ResultKind.CONTACT })
    }

    @Test fun callListsEveryNumber() {
        val rows = engine().search("call mom", access).filter { it.kind == ResultKind.CALL }
        assertEquals(listOf("Call Mom", "Call Mom"), rows.map { it.title })
        assertEquals(listOf("Mobile · +1 555 0101", "Work · 555 0102"), rows.map { it.subtitle })
        assertEquals(listOf(Dial("+1 555 0101"), Dial("555 0102")), rows.map { it.action })
    }

    @Test fun textSplitsNameAndBody() {
        val momRow = engine().search("text mom I'm late", access).first { it.kind == ResultKind.SMS }
        assertEquals(Sms("+1 555 0101", "I'm late"), momRow.action)
        assertEquals("Text Mom: I'm late", momRow.title)
        val salahRow = engine().search("text mo salah hi", access).first { it.kind == ResultKind.SMS }
        assertEquals(Sms("555 0111", "hi"), salahRow.action)
        val bare = engine().search("text mom", access).first { it.kind == ResultKind.SMS }
        assertEquals("Text Mom", bare.title)
        assertEquals(Sms("+1 555 0101", ""), bare.action)
    }

    @Test fun textANumberNeedsNoAccess() {
        val row = engine().search("text 555 0100 hi", noAccess).first { it.kind == ResultKind.SMS }
        assertEquals(Sms("555 0100", "hi"), row.action)
    }

    @Test fun textBodyKeepsItsCase() {
        val row = engine().search("text MOM Running LATE, Sorry!", access).first { it.kind == ResultKind.SMS }
        assertEquals("Running LATE, Sorry!", (row.action as Sms).body)
    }

    @Test fun freeTextFindsContacts() {
        // "Mo Salah" also matches as a typo here; Task 4's ranking floor drops it under a strong match.
        val rows = engine().search("mom", access).filter { it.kind == ResultKind.CONTACT && it.title == "Mom" }
        assertEquals(2, rows.size)
        assertEquals("Mom", rows[0].title)
        assertEquals(Dial("+1 555 0101"), rows[0].action)
    }

    @Test fun rowIdsHoldNoNumbers() {
        val e = engine()
        val ids = listOf("call mom", "text mom hi", "mom", "mo").flatMap { q -> e.search(q, access).map { it.id } }
        val digits = listOf("0101", "0102", "0111", "555")
        assertTrue(ids.toString(), ids.none { id -> digits.any { it in id } })
    }

    @Test fun looksLikeNumberNeedsThreeDigits() {
        assertTrue(looksLikeNumber("+1 (555) 010-0.1"))
        assertTrue(!looksLikeNumber("55"))
        assertTrue(!looksLikeNumber("mom 555"))
    }
}
