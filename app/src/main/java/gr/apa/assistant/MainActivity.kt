package gr.apa.assistant

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneRow
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import gr.apa.assistant.core.Check
import gr.apa.assistant.core.HELPER_SLOTS
import gr.apa.assistant.core.checkSummary

// Some phones store the double-press camera switch under this name. Not in the public API.
private const val CAMERA_GESTURE = "camera_double_tap_power_gesture_disabled"

// Setup screen for a sighted helper. The request code of a contact pick is its helper slot.
class MainActivity : Activity() {
    private val phone = Phone(this)
    private lateinit var status: TextView
    private lateinit var helperTexts: List<TextView>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        fun text() = TextView(this).apply { textSize = 18f }.also(page::addView)
        fun button(label: String, click: () -> Unit) = page.addView(Button(this).apply {
            text = label
            setOnClickListener { click() }
        })

        status = text()
        button("Δώστε όλες τις άδειες") {
            requestPermissions(NEEDED_PERMISSIONS.map { it.first }.toTypedArray(), 0)
        }
        button("Ρυθμίσεις εφαρμογής (για άδεια που δεν δίνεται)") {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        button("Ρυθμίσεις προσβασιμότητας (ενεργοποίηση APA)") {
            open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        button("Έλεγχος ρυθμίσεων") { runSetupCheck(results) }
        page.addView(results)
        helperTexts = List(HELPER_SLOTS) { slot ->
            val shown = text()
            button("Επιλογή επαφής βοήθειας ${slot + 1}") {
                open(Intent(Intent.ACTION_PICK, PhoneRow.CONTENT_URI), slot)
            }
            button("Αφαίρεση επαφής βοήθειας ${slot + 1}") {
                phone.setHelperNumber(slot, null)
                refresh()
            }
            shown
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true // targetSdk 36 draws under the system bars otherwise
            addView(page)
        })
        HealthJob.schedule(this)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // Each failed item gets a button that opens its settings page. The Greek result needs a few seconds.
    private fun runSetupCheck(results: LinearLayout) {
        results.removeAllViews()
        Recognizers.discover(this)
        Handler(Looper.getMainLooper()).postDelayed({ showChecks(results) }, 5_500)
    }

    private fun showChecks(results: LinearLayout) {
        val accessibility = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val checks = listOf(
            Check("Προσβασιμότητα APA ανοιχτή", accessibility.contains(packageName)) to Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Check("Προσβασιμότητα AnyDesk ανοιχτή", accessibility.contains(REMOTE)) to Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Check("Λειτουργία πτήσης κλειστή", Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 0) to
                Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
            Check("Αυτόματη ώρα ανοιχτή", Settings.Global.getInt(contentResolver, Settings.Global.AUTO_TIME, 0) == 1) to
                Intent(Settings.ACTION_DATE_SETTINGS),
            Check("SIM ενεργή", getSystemService(TelephonyManager::class.java).simState == TelephonyManager.SIM_STATE_READY) to
                Intent(Settings.ACTION_SETTINGS),
            Check("Όλες οι άδειες δοσμένες", phone.missingPermissions().isEmpty()) to
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            Check("Αναγνώριση ελληνικών ενεργή", Recognizers.greek != null) to Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Check("Κάμερα με διπλό πάτημα κλειστή", Settings.Secure.getInt(contentResolver, CAMERA_GESTURE, 0) == 1) to
                Intent(Settings.ACTION_SETTINGS),
        )
        checks.forEach { (check, settings) ->
            results.addView(TextView(this).apply { textSize = 18f; text = (if (check.ok) "Εντάξει: " else "Χρειάζεται: ") + check.label })
            if (!check.ok) results.addView(Button(this).apply {
                text = "Άνοιγμα: ${check.label}"
                setOnClickListener { open(settings) }
            })
        }
        results.addView(Button(this).apply {
            text = "Κοινοποίηση αναφοράς"
            setOnClickListener { shareReport(checks.map { it.first }) }
        })
        val voice = Voice(this)
        voice.say(checkSummary(checks.map { it.first })) { voice.shutdown() }
    }

    // Device and app facts only: no contacts, numbers, transcripts or serial. The person chooses where to send it.
    private fun shareReport(checks: List<Check>) {
        val text = buildString {
            appendLine("APA setup report")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Build: ${Build.FINGERPRINT}")
            appendLine("Android: ${Build.VERSION.RELEASE}")
            appendLine("APA: ${packageManager.getPackageInfo(packageName, 0).versionName}")
            checks.forEach { appendLine((if (it.ok) "OK: " else "FIX: ") + it.label) }
            appendLine("Recognizers for Greek:")
            Recognizers.table.forEach {
                appendLine("${it.service} default=${it.isDefault} device=${it.onDevice} online=${it.online} installable=${it.installable}")
            }
            appendLine("Chosen: ${Recognizers.greek}")
        }
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Κοινοποίηση αναφοράς"))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) =
        refresh()

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null || requestCode !in 0 until HELPER_SLOTS) return
        // The picker grants reading this one row, even without READ_CONTACTS.
        val number = runCatching {
            contentResolver.query(uri, arrayOf(PhoneRow.NUMBER), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        if (number.isNullOrBlank()) return toast("Δεν διαβάστηκε αριθμός.")
        phone.setHelperNumber(requestCode, number)
        refresh()
    }

    private fun refresh() {
        val missing = phone.missingPermissions()
        status.text = buildString {
            // The service may need a moment after being switched on.
            appendLine(if (ApaService.instance != null) "Ο βοηθός είναι ενεργός." else "Ο βοηθός είναι ΚΛΕΙΣΤΟΣ.")
            NEEDED_PERMISSIONS.forEach { (permission, label) ->
                appendLine("$label: ${if (permission in missing) "ΛΕΙΠΕΙ" else "εντάξει"}")
            }
            if (missing.isNotEmpty()) {
                append("Αν μια άδεια δεν δίνεται: Ρυθμίσεις εφαρμογής, μενού με τρεις τελείες, ")
                append("«Να επιτρέπονται οι περιορισμένες ρυθμίσεις», και μετά Άδειες.")
            }
        }
        helperTexts.forEachIndexed { slot, view ->
            val number = phone.helperNumber(slot)
            val shown = number?.let { n -> phone.nameFor(n)?.let { "$it, $n" } ?: n } ?: "δεν έχει οριστεί"
            view.text = "Επαφή βοήθειας ${slot + 1}: $shown"
        }
    }

    private fun open(intent: Intent, requestCode: Int = -1) {
        try {
            startActivityForResult(intent, requestCode)
        } catch (e: ActivityNotFoundException) {
            toast("Δεν υπάρχει εφαρμογή για αυτό.")
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
