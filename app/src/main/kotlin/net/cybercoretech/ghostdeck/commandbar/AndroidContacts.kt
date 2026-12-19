package net.cybercoretech.ghostdeck.commandbar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.Log
import net.cybercoretech.ghostdeck.search.ContactNumber
import net.cybercoretech.ghostdeck.search.SearchContact

/** How long the contact list is reused before the bar re-reads it on open, like shortcuts. */
private const val REFRESH_MS = 5 * 60_000L
private val NUMBER_NOISE = Regex("""[\s\-.()]""")

/** One phone row of the contacts provider. */
data class PhoneRow(val contactId: Long, val name: String, val number: String, val label: String)

/** One contact per id, in first-seen order; numbers that only differ by spaces, dashes, dots or parentheses collapse to one. */
fun groupPhones(rows: List<PhoneRow>): List<SearchContact> =
    rows.groupBy { it.contactId }.map { (id, phones) ->
        val numbers = phones.distinctBy { it.number.replace(NUMBER_NOISE, "") }.map { ContactNumber(it.number, it.label) }
        SearchContact(id, phones.first().name, numbers)
    }

/**
 * Contacts with phone numbers for the Command Bar (design §5.6, opt-in READ_CONTACTS). Read into memory only,
 * never written anywhere. Without the permission it returns nothing. One provider query, so call it off the main thread.
 */
class AndroidContacts(private val context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private var cached: List<SearchContact>? = null
    private var readAt = 0L

    fun granted(): Boolean = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun contacts(force: Boolean = false): List<SearchContact> {
        if (!granted()) {
            cached = null
            return emptyList()
        }
        val now = clock()
        cached?.let { if (!force && now - readAt < REFRESH_MS) return it }
        val fresh = try {
            groupPhones(query())
        } catch (e: SecurityException) {
            Log.w("Ghostdeck", "contacts refused", e)
            emptyList()
        }
        cached = fresh
        readAt = now
        return fresh
    }

    private fun query(): List<PhoneRow> {
        val projection = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME_PRIMARY, Phone.NUMBER, Phone.TYPE, Phone.LABEL)
        val rows = ArrayList<PhoneRow>()
        context.contentResolver.query(Phone.CONTENT_URI, projection, null, null, "${Phone.DISPLAY_NAME_PRIMARY} ASC")?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                val number = c.getString(2) ?: continue
                val label = Phone.getTypeLabel(context.resources, c.getInt(3), c.getString(4)).toString()
                rows += PhoneRow(c.getLong(0), name, number, label)
            }
        }
        return rows
    }
}
