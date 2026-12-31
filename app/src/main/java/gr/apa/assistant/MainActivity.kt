package gr.apa.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionService
import android.speech.tts.TextToSpeech
import android.telephony.TelephonyManager
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneRow
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import gr.apa.assistant.core.Check
import gr.apa.assistant.core.Facts
import gr.apa.assistant.core.Group
import gr.apa.assistant.core.Id
import gr.apa.assistant.core.MENU
import gr.apa.assistant.core.Status
import gr.apa.assistant.core.checkSummary
import gr.apa.assistant.core.checks
import gr.apa.assistant.core.greekRecognition
import java.util.Locale

// Some phones store the double-press camera switch under this name. Not in the public API.
private const val CAMERA_GESTURE = "camera_double_tap_power_gesture_disabled"
private const val PICK_HELPER = 1
private const val ASK_PERMISSIONS = 2
private const val RECOGNIZER_WAIT_MS = 5_500L
private val BACKGROUND = Color.parseColor("#101216")
private val CARD = Color.parseColor("#1D2027")
private val TEXT = Color.parseColor("#F5F6F8")
private val MUTED = Color.parseColor("#B8BEC9")
private val ACCENT = Color.parseColor("#8AB4F8")
private val SECONDARY = Color.parseColor("#353A45")
private val GOOD = Color.parseColor("#6DD58C")
private val OFF = Color.parseColor("#FF6B6B")

// Setup screen for a sighted helper.
class MainActivity : Activity() {
    private val phone = Phone(this)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var page: LinearLayout
    private var tts: TextToSpeech? = null
    private var greekVoice: Boolean? = null // null until the speech engine has answered
    private val expanded = mutableSetOf<Group>() // cards showing their ready rows too

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(BACKGROUND)
            fitsSystemWindows = true // targetSdk 36 draws under the system bars otherwise
            addView(page)
        })
        HealthJob.schedule(this)
        findRecognizers()
    }

    // Coming back from Settings rechecks.
    override fun onResume() {
        super.onResume()
        render()
        askVoice()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        tts?.shutdown()
        super.onDestroy()
    }

    // The recognition services answer after a few seconds.
    private fun findRecognizers() {
        Recognizers.discover(this)
        main.postDelayed(::render, RECOGNIZER_WAIT_MS)
    }

    // A new engine each time: a voice may just have been installed.
    private fun askVoice() {
        tts?.shutdown()
        tts = TextToSpeech(this) { status ->
            main.post {
                greekVoice = status == TextToSpeech.SUCCESS &&
                    (tts?.isLanguageAvailable(Locale.forLanguageTag("el-GR")) ?: -1) >= TextToSpeech.LANG_AVAILABLE
                render()
            }
        }
    }

    // "" when unset, null when Android does not let the app read it.
    private fun secure(key: String): String? = runCatching { Settings.Secure.getString(contentResolver, key).orEmpty() }.getOrNull()
    private fun global(key: String): String? = runCatching { Settings.Global.getString(contentResolver, key).orEmpty() }.getOrNull()

    private fun facts(): Facts {
        val services = secure(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val button = secure("accessibility_button_targets")
        val shortcut = secure("accessibility_shortcut_target_service")
        val audio = getSystemService(AudioManager::class.java)
        val network = getSystemService(ConnectivityManager::class.java)
        val recognizers = packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        fun installed(name: String) = packageManager.getLaunchIntentForPackage(name) != null
        return Facts(
            services = services,
            // Permissions prove nothing: a from-file install can get them all and still have accessibility blocked.
            restrictedPassed = services?.contains("$packageName/") == true,
            permissions = phone.missingPermissions().isEmpty(),
            mic = phone.has(Manifest.permission.RECORD_AUDIO),
            greekVoice = greekVoice,
            greek = greekRecognition(recognizers.isNotEmpty(), Recognizers.saved != null, Recognizers.table),
            internet = network.getNetworkCapabilities(network.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 10 >= audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 3,
            helper = phone.helperNumber(0)?.let(::dialDigits) != null,
            sim = getSystemService(TelephonyManager::class.java).simState == TelephonyManager.SIM_STATE_READY,
            airplaneOff = global(Settings.Global.AIRPLANE_MODE_ON)?.let { it != "1" },
            cameraGestureOff = secure(CAMERA_GESTURE)?.let { it == "1" },
            secureLock = getSystemService(KeyguardManager::class.java).isDeviceSecure,
            wakeGestures = listOf(
                secure("double_tap_to_wake"), secure("wake_gesture_enabled"),
                global("ambient_touch_to_wake"), global("ambient_tilt_to_wake"),
            ).map { it?.toIntOrNull() },
            batteryUnrestricted = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            magnification = secure("accessibility_display_magnification_enabled")?.let { it.toIntOrNull() ?: 0 },
            buttonTargets = if (button == null || shortcut == null) null else "$button:$shortcut",
            notificationAccess = getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(notices()),
            greekLanguage = Resources.getSystem().configuration.locales[0].language == "el",
            geminiInstalled = installed(GEMINI),
            tvInstalled = installed(TV),
            anydeskInstalled = installed(REMOTE),
            autoTime = global(Settings.Global.AUTO_TIME)?.let { it == "1" },
        )
    }

    private fun render() {
        val checks = checks(facts())
        page.removeAllViews()
        centered(text("Προσωπικός Βοηθός Προσβασιμότητας", 28f, bold = true))
        val on = ApaService.instance != null
        centered(text(if (on) "Ο βοηθός είναι ενεργός." else "Ο βοηθός είναι ΚΛΕΙΣΤΟΣ.", color = if (on) TEXT else OFF))
        val ready = checks.count { it.state == Status.OK }
        text("Εκκρεμότητες: έτοιμα $ready από ${checks.size}", 22f, bold = true).setPadding(0, dp(20), 0, dp(4))
        page.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = checks.size
            progress = ready
            progressTintList = ColorStateList.valueOf(GOOD)
            scaleY = 2.5f
        })
        text("✅  Η ρύθμιση επιβεβαιώθηκε\n❌  Διορθώνεται αυτόματα\n❔  Ελέγξτε το με το χέρι", color = MUTED)
            .setPadding(0, dp(8), 0, 0)
        checks.groupBy { it.id.group }.forEach { (group, items) -> card(group, items) }
        helpContactCard()
        button("Έλεγχος ξανά", primary = true) {
            findRecognizers()
            askVoice()
            render()
            val voice = Voice(this)
            voice.say(checkSummary(checks(facts()))) { voice.shutdown() }
        }
        button("Κοινοποίηση αναφοράς") { shareReport(checks(facts())) }
    }

    // A card with its title centered on a coloured band.
    private fun titledCard(title: String, band: Int): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD)
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        page.addView(card, spaced(dp(16)))
        card.addView(label(title, 21f, bold = true, color = BACKGROUND).apply {
            gravity = Gravity.CENTER
            background = rounded(band)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isAccessibilityHeading = true
        }, spaced(0).apply { bottomMargin = dp(8) })
        return card
    }

    private fun helpContactCard() {
        val card = titledCard("Επαφή βοήθειας", ACCENT)
        val helper = phone.helperNumber(0)?.let { n -> phone.nameFor(n)?.let { "$it, $n" } ?: n } ?: "Δεν έχει οριστεί"
        card.addView(centered(label(helper)))
        card.addView(styled("Αλλαγή επαφής", primary = false) { pickHelper() }, spaced(dp(8)))
        card.addView(styled("Αφαίρεση επαφής", primary = false) {
            phone.setHelperNumber(0, null)
            render()
        }, spaced(dp(8)))
    }

    // One group. Problems always show; ready rows are folded into one line.
    private fun card(group: Group, items: List<Check>) {
        // Warmer for the more serious groups. The words in the title say the same without colour.
        val card = titledCard(group.title, Color.parseColor(when (group) {
            Group.START -> "#6DD58C"
            Group.CRITICAL -> "#F28B82"
            Group.HELP, Group.WAKE -> "#FDBA74"
            Group.ACCESSIBILITY -> "#FDE293"
            Group.FEATURES -> "#8AB4F8"
        }))
        val (ready, open) = items.partition { it.state == Status.OK }
        open.forEach { row(card, it) }
        if (group == Group.START) {
            card.addView(styled("Κεντρικό μενού: οι φωνητικές εντολές", primary = false) { showMenu() }, spaced(dp(8)))
        }
        if (ready.isEmpty()) return
        val shown = group in expanded
        card.addView(label("✅  Έτοιμα: ${ready.size}   ${if (shown) "▲ απόκρυψη" else "▼ εμφάνιση"}", color = GOOD).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener {
                if (!expanded.remove(group)) expanded.add(group)
                render()
            }
        })
        if (shown) ready.forEach { row(card, it) }
    }

    private fun row(card: LinearLayout, check: Check) {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
        }
        val fix = automatic(check)
        // The mark says who can act: the app (Fix) or the person (How to).
        val mark = when {
            check.state == Status.OK -> "✅"
            fix != null -> "❌"
            else -> "❔"
        }
        row.addView(label("$mark  ${check.id.label}"),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (check.state != Status.OK) {
            val name = if (fix != null) "Διόρθωση" else "Οδηγίες"
            row.addView(styled(name, primary = fix != null) { fix?.invoke() ?: explain(check.id) }.apply {
                contentDescription = "$name: ${check.id.label}"
            }, LinearLayout.LayoutParams(dp(130), dp(48)))
        }
        card.addView(row)
    }

    // What the app can do by itself, or in one confirming tap. null: only the person can.
    private fun automatic(check: Check): (() -> Unit)? {
        if (check.state != Status.FIX) return null
        return when (check.id) {
            Id.PERMISSIONS -> ({ requestPermissions(phone.missingPermissions().toTypedArray(), ASK_PERMISSIONS) })
            Id.MICROPHONE -> ({ requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), ASK_PERMISSIONS) })
            Id.VOLUME -> ({
                val audio = getSystemService(AudioManager::class.java)
                val level = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 7 / 10
                // Refused in some do-not-disturb modes.
                runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI) }
                    .onFailure { explain(Id.VOLUME) }
                render()
            })
            Id.BATTERY -> ({ open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri())) })
            Id.HELPER -> ({ pickHelper() })
            Id.GREEK_VOICE -> ({ open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) })
            Id.GEMINI -> ({ store(GEMINI) })
            Id.GREEK_TV -> ({ store(TV) })
            Id.ANYDESK -> if (packageManager.getLaunchIntentForPackage(REMOTE) == null) ({ store(REMOTE) }) else null
            else -> null
        }
    }

    private fun settingsFor(id: Id): Intent? = when (id) {
        Id.RESTRICTED, Id.PERMISSIONS, Id.MICROPHONE -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())
        Id.ACCESSIBILITY, Id.VOICE_ACCESS, Id.TALKBACK, Id.TOUCH_FEATURES, Id.ANYDESK ->
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        Id.RECOGNIZER -> Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        Id.INTERNET -> Intent(Settings.ACTION_WIFI_SETTINGS)
        Id.VOLUME -> Intent(Settings.ACTION_SOUND_SETTINGS)
        Id.AIRPLANE -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        Id.SCREEN_LOCK -> Intent(Settings.ACTION_SECURITY_SETTINGS)
        Id.WAKE_GESTURES -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
        Id.SIM, Id.CAMERA_GESTURE, Id.POWER_SHORTCUTS -> Intent(Settings.ACTION_SETTINGS)
        Id.BATTERY -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())
        Id.NOTIFICATIONS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, notices().flattenToString())
        Id.LANGUAGE -> Intent(Settings.ACTION_LOCALE_SETTINGS)
        Id.AUTO_TIME -> Intent(Settings.ACTION_DATE_SETTINGS)
        Id.GREEK_VOICE, Id.HELPER, Id.GEMINI, Id.GREEK_TV -> null
    }

    private fun showMenu() {
        // A single line break is only a spoken pause, not a new line on screen.
        val onScreen = MENU.replace(Regex("(?<!\n)\n(?!\n)"), " ")
        AlertDialog.Builder(this).setTitle("Κεντρικό μενού").setMessage(onScreen).setPositiveButton("Κλείσιμο", null).show()
    }

    private fun explain(id: Id) {
        val dialog = AlertDialog.Builder(this).setTitle(id.label).setMessage(id.help).setNegativeButton("Κλείσιμο", null)
        settingsFor(id)?.let { intent -> dialog.setPositiveButton("Άνοιγμα ρυθμίσεων") { _, _ -> open(intent) } }
        dialog.show()
    }

    private fun notices() = ComponentName(this, Notices::class.java)

    private fun packageUri() = Uri.fromParts("package", packageName, null)

    private fun store(name: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$name")))

    private fun pickHelper() = open(Intent(Intent.ACTION_PICK, PhoneRow.CONTENT_URI), PICK_HELPER)

    // Device and app facts only: no contacts, numbers, transcripts or serial. The person chooses where to send it.
    private fun shareReport(checks: List<Check>) {
        val text = buildString {
            appendLine("APA setup report")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Build: ${Build.FINGERPRINT}")
            appendLine("Android: ${Build.VERSION.RELEASE}")
            appendLine("APA: ${packageManager.getPackageInfo(packageName, 0).versionName}")
            checks.forEach { appendLine("${it.state}: ${it.id.label}") }
            appendLine("Recognizers for Greek:")
            Recognizers.table.forEach {
                appendLine("${it.service} default=${it.isDefault} device=${it.onDevice} online=${it.online} installable=${it.installable}")
            }
            appendLine("Chosen: ${Recognizers.greek}")
        }
        open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Κοινοποίηση αναφοράς"))
    }

    // Android stops showing the question after two refusals, or while restricted settings block it.
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        render()
        val missing = phone.missingPermissions()
        if (requestCode == ASK_PERMISSIONS && missing.any { !shouldShowRequestPermissionRationale(it) }) {
            explain(Id.PERMISSIONS)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null || requestCode != PICK_HELPER) return
        // The picker grants reading this one row, even without READ_CONTACTS.
        val number = runCatching {
            contentResolver.query(uri, arrayOf(PhoneRow.NUMBER), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        if (number.isNullOrBlank()) return toast("Δεν διαβάστηκε αριθμός.")
        if (dialDigits(number) == null) return toast("Ο αριθμός έχει χαρακτήρες που δεν καλούνται. Διορθώστε τον στις επαφές.")
        phone.setHelperNumber(0, number)
        render()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    private fun spaced(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = top }

    private fun label(value: String, size: Float = 18f, bold: Boolean = false, color: Int = TEXT) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun text(value: String, size: Float = 18f, bold: Boolean = false, color: Int = TEXT) =
        label(value, size, bold, color).also(page::addView)

    private fun centered(view: TextView) = view.apply {
        gravity = Gravity.CENTER
        layoutParams = spaced(0)
    }

    private fun styled(name: String, primary: Boolean, click: () -> Unit) = Button(this).apply {
        text = name
        isAllCaps = false
        textSize = 16f
        setTextColor(if (primary) BACKGROUND else TEXT)
        background = rounded(if (primary) ACCENT else SECONDARY)
        stateListAnimator = null
        setOnClickListener { click() }
    }

    private fun button(name: String, primary: Boolean = false, click: () -> Unit) =
        page.addView(styled(name, primary, click), spaced(dp(8)))

    private fun open(intent: Intent, requestCode: Int = -1) {
        try {
            startActivityForResult(intent, requestCode)
        } catch (e: ActivityNotFoundException) {
            toast("Το tablet δεν έχει τέτοια οθόνη ρυθμίσεων.")
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
