package gr.apa.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.provider.CallLog.Calls
import android.provider.ContactsContract.CommonDataKinds
import android.provider.ContactsContract.PhoneLookup
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import android.view.KeyEvent
import gr.apa.assistant.ava.Contact
import gr.apa.assistant.core.Caller
import gr.apa.assistant.core.HELPER_SLOTS
import gr.apa.assistant.core.Missed
import gr.apa.assistant.core.PhoneRow
import gr.apa.assistant.core.contact
import gr.apa.assistant.core.grouped
import gr.apa.assistant.core.helperContacts
import gr.apa.assistant.core.spokenTime
import java.time.ZonedDateTime

private const val MAX_MISSED = 50 // shortcut: older missed calls are never read; raise if 50 can pile up unread
private const val PREFS = "apa"
const val GEMINI = "com.google.android.apps.bard"
const val TV = "gr.greektv.app"
const val REMOTE = "com.anydesk.anydeskandroid"

// Every permission APA asks the user for, with its name on the setup screen.
val NEEDED_PERMISSIONS = listOf(
    Manifest.permission.RECORD_AUDIO to "Μικρόφωνο",
    Manifest.permission.READ_CONTACTS to "Επαφές",
    Manifest.permission.CALL_PHONE to "Τηλεφωνικές κλήσεις",
    Manifest.permission.ANSWER_PHONE_CALLS to "Απάντηση κλήσεων",
    Manifest.permission.READ_PHONE_STATE to "Κατάσταση τηλεφώνου",
    Manifest.permission.READ_CALL_LOG to "Ιστορικό κλήσεων (χωρίς αυτό κάθε καλών είναι άγνωστος)",
    Manifest.permission.RECEIVE_SMS to "Λήψη SMS",
)

private val GREEK_WITH_CODE = Regex("30(2\\d{9}|69\\d{8}|[89]0\\d{8})")

// Digits for the phone to dial, or null if the text is not a plain number. Service codes (* #), pauses (, ;) and
// letters are refused: a spoken or stored name must never dial a code such as call forwarding.
fun dialDigits(number: String): String? {
    val s = number.trim()
    if (s.any { it !in "+0123456789 -.()" } || s.count { it == '+' } > (if (s.startsWith("+")) 1 else 0)) return null
    val digits = s.filter { it.isDigit() }
    // "30 210…" is Greece's code saved without the +; dialed without it, the network would not read it as one.
    val plus = s.startsWith("+") || GREEK_WITH_CODE.matches(digits)
    return if (digits.length in 3..20) (if (plus) "+" else "") + digits else null
}

// True if a stored contact number has the shape of a phone number. People keep ID numbers and PINs as contacts,
// and those must never be offered for a call: Greek 10-digit (2, 69, 80, 90), international (+ or 00),
// or a short service number (1xx, 1xxxx).
// shortcut: 4-digit service numbers are refused, as they look like PINs; add them by exact value if needed.
private val PHONE_SHAPE = Regex("2\\d{9}|69\\d{8}|[89]0\\d{8}|(\\+|00)\\d{8,15}|1\\d{2}|1\\d{4}")

fun isPhoneNumber(number: String): Boolean = dialDigits(number)?.let(PHONE_SHAPE::matches) ?: false

// Everything is read fresh on each request. Main thread only.
// contacts() and missed() throw when they cannot read (SecurityException without permission):
// an empty list means "none".
class Phone(private val context: Context) {
    // Default number first, else the oldest.
    fun contacts(): List<Contact> = read(
        Manifest.permission.READ_CONTACTS,
        CommonDataKinds.Phone.CONTENT_URI,
        arrayOf(
            CommonDataKinds.Phone.CONTACT_ID, CommonDataKinds.Phone.DISPLAY_NAME,
            CommonDataKinds.Phone.NUMBER, CommonDataKinds.Phone.TYPE,
        ),
        null,
        "${CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC, ${CommonDataKinds.Phone.IS_PRIMARY} DESC, ${CommonDataKinds.Phone._ID}",
    ) { rows ->
        grouped(generateSequence { if (rows.moveToNext()) rows else null }
            .mapNotNull {
                val name = it.getString(1) ?: return@mapNotNull null
                val number = it.getString(2)?.takeIf(::isPhoneNumber) ?: return@mapNotNull null
                PhoneRow(it.getLong(0), name, number, it.getInt(3))
            }
            .toList())
    }

    // null also without permission: the number is then spoken instead.
    fun nameFor(number: String): String? {
        if (number.isBlank()) return null
        return try {
            read(
                Manifest.permission.READ_CONTACTS,
                Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(PhoneLookup.DISPLAY_NAME),
            ) { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: RuntimeException) {
            null // read() has logged it
        }
    }

    // The last missed calls, newest first.
    fun missed(): List<Missed> = read(
        Manifest.permission.READ_CALL_LOG,
        Calls.CONTENT_URI,
        arrayOf(Calls.NUMBER, Calls.DATE),
        "${Calls.TYPE} = ${Calls.MISSED_TYPE}",
        "${Calls.DATE} DESC",
    ) { rows ->
        val now = ZonedDateTime.now()
        generateSequence { if (rows.moveToNext()) rows else null }
            .take(MAX_MISSED)
            .map {
                val number = it.getString(0).orEmpty()
                val date = it.getLong(1)
                Missed(Caller(nameFor(number), number), spokenTime(date, now), date)
            }
            .toList()
    }

    // Android's state over all calls (TelephonyManager.CALL_STATE_*), null if it cannot be read.
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun callState(): Int? = if (!has(Manifest.permission.READ_PHONE_STATE)) null else try {
        context.getSystemService(TelephonyManager::class.java).callState
    } catch (e: RuntimeException) {
        Log.w(TAG, "Cannot read the call state: ${e.javaClass.simpleName}")
        null
    }

    // true means Android took the request, not that the call connected.
    fun dial(number: String): Boolean {
        val digits = dialDigits(number) ?: return false
        return act(Manifest.permission.CALL_PHONE) {
            telecom().placeCall(Uri.fromParts("tel", digits, null), null)
            true
        }
    }

    // Android will not place these for APA: it opens the dialer with the number instead.
    fun isEmergency(number: String): Boolean = try {
        context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number)
    } catch (e: RuntimeException) {
        Log.w(TAG, "Cannot check for an emergency number: ${e.javaClass.simpleName}")
        false
    }

    fun dialer(): String? = telecom().systemDialerPackage

    @Suppress("DEPRECATION") // the only way for a service to turn the screen on
    fun wakeScreen() = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "apa:emergency")
        .acquire(20_000)

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun answer(): Boolean = act(Manifest.permission.ANSWER_PHONE_CALLS) {
        telecom().acceptRingingCall()
        true
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun reject(): Boolean = act(Manifest.permission.ANSWER_PHONE_CALLS) { telecom().endCall() }

    fun openAssistant(): Boolean = openApp(GEMINI)

    fun openTv(): Boolean = openApp(TV)

    fun openRemote(): Boolean = openApp(REMOTE)

    // Pause only: unlike play/pause it can never start something.
    fun pauseMedia() = mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)

    fun playMedia() = mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)

    private fun mediaKey(code: Int) {
        val audio = context.getSystemService(AudioManager::class.java)
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            audio.dispatchMediaKeyEvent(KeyEvent(action, code))
        }
    }

    // For stop: a player that loses the sound for good does not start again by itself.
    fun stopMedia() {
        val audio = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).build()
        audio.requestAudioFocus(focus)
        pauseMedia()
        audio.abandonAudioFocusRequest(focus)
    }

    private fun openApp(name: String): Boolean = try {
        val intent = context.packageManager.getLaunchIntentForPackage(name)
        if (intent != null) context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        intent != null
    } catch (e: RuntimeException) {
        Log.w(TAG, "Cannot open an app: ${e.javaClass.simpleName}")
        false
    }

    fun has(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun missingPermissions(): List<String> = NEEDED_PERMISSIONS.map { it.first }.filterNot(::has)

    // slot: 0 until HELPER_SLOTS. Slot order is the order help calls them.
    fun helperNumber(slot: Int): String? = prefs().getString("helper$slot", null)

    fun setHelperNumber(slot: Int, number: String?) = prefs().edit().putString("helper$slot", number).apply()

    // Newest missed call already read aloud (epoch ms); 0 means none yet.
    fun missedSeen(): Long = prefs().getLong("missedSeen", 0L)

    fun setMissedSeen(date: Long) = prefs().edit().putLong("missedSeen", date).apply()

    fun helpers(): List<Contact> = helperContacts(List(HELPER_SLOTS, ::helperNumber), ::nameFor)

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun telecom() = context.getSystemService(TelecomManager::class.java)

    private fun act(permission: String, action: () -> Boolean): Boolean {
        if (!has(permission)) return false
        return try {
            action()
        } catch (e: RuntimeException) {
            // The class only: the message may hold the number.
            Log.w(TAG, "Phone action failed: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun <T> read(
        permission: String,
        uri: Uri,
        columns: Array<String>,
        where: String? = null,
        order: String? = null,
        rows: (Cursor) -> T,
    ): T {
        // Checked first: a provider may answer a refused read with no rows.
        if (!has(permission)) throw SecurityException(permission)
        return try {
            val cursor = context.contentResolver.query(uri, columns, where, null, order)
            checkNotNull(cursor) { "No answer from the provider" }.use(rows)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot read: ${e.javaClass.simpleName}")
            throw e
        }
    }
}
