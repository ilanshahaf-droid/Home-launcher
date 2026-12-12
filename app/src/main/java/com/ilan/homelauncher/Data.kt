package com.ilan.homelauncher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract

data class Ev(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val where: String)
data class Person(val id: Long, val lookup: String, val name: String, val phone: String?)

/** Calendar events and contact search, straight from the phone's providers */
object Data {
    fun has(c: Context, perm: String) = c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    /** Events from now until the end of the coming [days] days (all-day events of today included) */
    fun events(c: Context, max: Int = 30, days: Int = 7): List<Ev> {
        if (!has(c, Manifest.permission.READ_CALENDAR)) return emptyList()
        val now = System.currentTimeMillis()
        val cal = java.util.Calendar.getInstance().apply {
            add(java.util.Calendar.DAY_OF_YEAR, days)
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
        }
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - 86_400_000L); ContentUris.appendId(it, cal.timeInMillis)
        }.build()
        val out = mutableListOf<Ev>()
        runCatching {
            c.contentResolver.query(uri, arrayOf(
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.VISIBLE),
                null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { cur ->
                while (cur.moveToNext()) {
                    if (cur.getInt(6) == 0) continue
                    val allDay = cur.getInt(4) == 1
                    var b = cur.getLong(2); var e = cur.getLong(3)
                    if (allDay) { // all-day instances are in UTC
                        val tz = java.util.TimeZone.getDefault()
                        b -= tz.getOffset(b); e -= tz.getOffset(e)
                    }
                    if (e <= now) continue
                    out += Ev(cur.getLong(0), cur.getString(1) ?: "(ללא כותרת)", b, e, allDay, cur.getString(5) ?: "")
                }
            }
        }
        return out.distinctBy { it.id to it.begin }.take(max)
    }

    fun openEvent(c: Context, ev: Ev) = runCatching {
        c.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ev.begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, ev.end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openCalendar(c: Context) = runCatching {
        val u = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
        c.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(u, System.currentTimeMillis())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun people(c: Context, q: String, max: Int = 6): List<Person> {
        if (q.isBlank() || !has(c, Manifest.permission.READ_CONTACTS)) return emptyList()
        val out = mutableListOf<Person>()
        runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(q))
            c.contentResolver.query(uri, arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null)?.use { cur ->
                while (cur.moveToNext() && out.size < max * 3) {
                    out += Person(cur.getLong(0), cur.getString(1) ?: "", cur.getString(2) ?: "", cur.getString(3))
                }
            }
        }
        return out.distinctBy { it.id }.take(max)
    }

    fun openPerson(c: Context, p: Person) = runCatching {
        val u = ContactsContract.Contacts.getLookupUri(p.id, p.lookup)
        val i = Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // prefer Ilan's own contacts app when it can show the contact
        val own = Intent(i).setPackage("com.ilan.contacts")
        if (own.resolveActivity(c.packageManager) != null) c.startActivity(own) else c.startActivity(i)
    }

    fun call(c: Context, number: String) = runCatching {
        val act = if (has(c, Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        c.startActivity(Intent(act, Uri.parse("tel:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
