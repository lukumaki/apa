package gr.apa.assistant

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneRow
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import gr.apa.assistant.core.HELPER_SLOTS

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
