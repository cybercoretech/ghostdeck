package net.cybercoretech.ghostdeck.commandbar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.search.ContactNumber
import net.cybercoretech.ghostdeck.search.SearchContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidContactsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test fun contactsWithoutPermissionAreEmpty() {
        val contacts = AndroidContacts(app)
        assertFalse(contacts.granted())
        assertTrue(contacts.contacts(force = true).isEmpty())
    }

    @Test fun groupPhonesMergesOneContactAndDuplicateNumbers() {
        val rows = listOf(
            PhoneRow(1, "Mom", "555-0100", "Mobile"),
            PhoneRow(1, "Mom", "555 0100", "Mobile"),
            PhoneRow(1, "Mom", "(555) 0199", "Work"),
            PhoneRow(2, "Bob", "555 0111", "Home"),
        )
        assertEquals(
            listOf(
                SearchContact(1, "Mom", listOf(ContactNumber("555-0100", "Mobile"), ContactNumber("(555) 0199", "Work"))),
                SearchContact(2, "Bob", listOf(ContactNumber("555 0111", "Home"))),
            ),
            groupPhones(rows),
        )
    }
}
