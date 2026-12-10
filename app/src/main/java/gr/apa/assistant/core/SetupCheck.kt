package gr.apa.assistant.core

enum class Status { OK, FIX, UNKNOWN }

enum class Group(val title: String) {
    START("Start here"),
    CRITICAL("Critical: APA does not work at all"),
    HELP("High: the help call fails"),
    WAKE("High: waking APA is unreliable"),
    ACCESSIBILITY("Medium: other accessibility features"),
    FEATURES("Lower: one feature fails"),
}

// In order of importance. help: what to do by hand, shown in the popup.
enum class Id(val group: Group, val label: String, val help: String) {
    PERMISSIONS(Group.START, "All permissions given",
        "Open settings, then Permissions, and allow every one. If one is greyed out, first tap the three dots and \"Allow restricted settings\"."),
    NOTIFICATIONS(Group.START, "Notification access for APA",
        "Open settings, choose APA and allow notification access. Used to read notifications.\n\nIf the switch is greyed out, follow \"Restricted settings allowed\" first."),
    RESTRICTED(Group.CRITICAL, "Restricted settings allowed",
        "Needed only if APA was installed from Files, Drive or a browser.\n\n1. Try to turn APA on in accessibility settings. If it says \"Restricted setting\", tap OK.\n2. Open settings here, tap the three dots at the top right, then \"Allow restricted settings\".\n3. Turn APA on in accessibility settings."),
    ACCESSIBILITY(Group.CRITICAL, "APA accessibility on",
        "Open settings, choose APA and turn it on."),
    MICROPHONE(Group.CRITICAL, "Microphone allowed",
        "Open settings, then Permissions, and allow the microphone. If APA still cannot hear, swipe down twice from the top of the screen and turn on \"Mic access\"."),
    GREEK_VOICE(Group.CRITICAL, "Greek speaking voice installed",
        "Install the Greek voice of Google text-to-speech. Without it APA only beeps."),
    RECOGNIZER(Group.CRITICAL, "Greek speech recognizer",
        "Install or update \"Speech Services by Google\", download its Greek language, then wake APA and say a command. This turns green after APA has understood you once."),
    INTERNET(Group.CRITICAL, "Internet connected",
        "Connect to Wi-Fi or turn on mobile data."),
    VOLUME(Group.CRITICAL, "Media volume audible",
        "Raise the media volume."),
    HELPER(Group.HELP, "Help contact chosen",
        "Choose the person APA calls when help is asked for."),
    SIM(Group.HELP, "SIM active",
        "Insert a SIM card and make sure it is turned on, with any PIN entered."),
    AIRPLANE(Group.HELP, "Airplane mode off",
        "Turn airplane mode off."),
    CAMERA_GESTURE(Group.WAKE, "Double press power does not open the camera",
        "Open settings, search for \"Gestures\", and turn off opening the camera by pressing power twice."),
    POWER_SHORTCUTS(Group.WAKE, "No other power button shortcuts",
        "Open settings, search for \"power button\" and \"Gestures\". Turn off wallet, assistant or any other shortcut on the power button."),
    SCREEN_LOCK(Group.WAKE, "Screen lock set to None",
        "Open settings, then Screen lock, and choose \"None\". Swipe also blocks APA."),
    WAKE_GESTURES(Group.WAKE, "Tap and lift do not wake the screen",
        "APA wakes whenever the screen lights up. Open settings, search for \"wake\", and turn off tap to wake, lift to wake and ambient display."),
    BATTERY(Group.WAKE, "Battery use unrestricted",
        "Open settings, then Battery, and choose \"Unrestricted\"."),
    VOICE_ACCESS(Group.ACCESSIBILITY, "Voice Access off",
        "Voice Access takes the microphone. Open settings, choose Voice Access and turn it off."),
    TALKBACK(Group.ACCESSIBILITY, "TalkBack off",
        "TalkBack may talk over APA. Open settings, choose TalkBack and turn it off."),
    TOUCH_FEATURES(Group.ACCESSIBILITY, "Select to Speak, Magnification and shortcuts off",
        "Open settings and turn off Select to Speak, Magnification and any accessibility shortcut other than APA."),
    LANGUAGE(Group.FEATURES, "Tablet language is Greek",
        "Open settings and put Greek first in the language list. APA finds the Gemini Live button by its Greek name."),
    GEMINI(Group.FEATURES, "Gemini installed",
        "Install Gemini and sign in. APA cannot check the sign-in."),
    GREEK_TV(Group.FEATURES, "GreekTV installed",
        "Install the GreekTV app and add the favourite stations. APA cannot check the favourites."),
    ANYDESK(Group.FEATURES, "AnyDesk and its plugin on",
        "Install AnyDesk and the \"AnyDesk Control Service AD1\" plugin, then turn the plugin on in accessibility settings."),
    AUTO_TIME(Group.FEATURES, "Automatic time on",
        "Open settings, then Date and time, and turn on automatic time."),
}

data class Check(val id: Id, val state: Status)

enum class Greek { WORKS, REFUSED }

// The support lists can miss Greek that works, so only a device without any recognizer fails.
// A language pack that still has to be downloaded does not count as working.
fun greekRecognition(anyRecognizer: Boolean, workedBefore: Boolean, listed: List<Support>): Greek? = when {
    !anyRecognizer -> Greek.REFUSED
    workedBefore || listed.any { it.onDevice || it.online } -> Greek.WORKS
    else -> null
}

// What was read from the device. null: could not be read, or not known yet.
data class Facts(
    val services: String? = null, // enabled accessibility services, colon separated
    val restrictedPassed: Boolean? = null, // something only possible after restricted settings were allowed
    val permissions: Boolean? = null,
    val mic: Boolean? = null, // APA's permission only: Android hides the system-wide mic switch from apps
    val greekVoice: Boolean? = null,
    val greek: Greek? = null,
    val internet: Boolean? = null,
    val volume: Boolean? = null,
    val helper: Boolean? = null,
    val sim: Boolean? = null,
    val airplaneOff: Boolean? = null,
    val cameraGestureOff: Boolean? = null,
    val secureLock: Boolean? = null, // PIN, pattern or password
    val wakeGestures: List<Int?> = emptyList(), // 1 is on
    val batteryUnrestricted: Boolean? = null,
    val magnification: Int? = null,
    val buttonTargets: String? = null, // what the accessibility button and shortcut start
    val notificationAccess: Boolean? = null,
    val greekLanguage: Boolean? = null,
    val geminiInstalled: Boolean? = null,
    val tvInstalled: Boolean? = null,
    val anydeskInstalled: Boolean? = null,
    val autoTime: Boolean? = null,
)

private const val OWN = "gr.apa.assistant/"

private fun ok(good: Boolean?) = when (good) {
    true -> Status.OK
    false -> Status.FIX
    null -> Status.UNKNOWN
}

fun checks(f: Facts): List<Check> {
    val services = f.services
    fun off(name: String) = ok(services?.let { !it.contains(name, ignoreCase = true) })
    return Id.entries.map { id ->
        Check(id, when (id) {
            // Not readable: only proven by something it would have blocked.
            Id.RESTRICTED -> if (f.restrictedPassed == true) Status.OK else Status.UNKNOWN
            Id.ACCESSIBILITY -> ok(services?.contains(OWN))
            Id.PERMISSIONS -> ok(f.permissions)
            Id.MICROPHONE -> ok(f.mic)
            Id.POWER_SHORTCUTS -> Status.UNKNOWN
            Id.GREEK_VOICE -> ok(f.greekVoice)
            Id.RECOGNIZER -> ok(f.greek?.let { it == Greek.WORKS })
            Id.INTERNET -> ok(f.internet)
            Id.VOLUME -> ok(f.volume)
            Id.HELPER -> ok(f.helper)
            Id.SIM -> ok(f.sim)
            Id.AIRPLANE -> ok(f.airplaneOff)
            Id.CAMERA_GESTURE -> ok(f.cameraGestureOff)
            // A swipe lock cannot be told from none.
            Id.SCREEN_LOCK -> if (f.secureLock == true) Status.FIX else Status.UNKNOWN
            // Devices have their own gestures too, so none found is not proof.
            Id.WAKE_GESTURES -> if (1 in f.wakeGestures) Status.FIX else Status.UNKNOWN
            Id.BATTERY -> ok(f.batteryUnrestricted)
            Id.VOICE_ACCESS -> off("voiceaccess")
            Id.TALKBACK -> off("TalkBackService")
            Id.TOUCH_FEATURES -> {
                val others = f.buttonTargets?.split(':')?.any { it.isNotBlank() && !it.startsWith(OWN) }
                when {
                    services?.contains("SelectToSpeak") == true || f.magnification == 1 || others == true -> Status.FIX
                    services == null || f.magnification == null || others == null -> Status.UNKNOWN
                    else -> Status.OK
                }
            }
            Id.NOTIFICATIONS -> ok(f.notificationAccess)
            Id.LANGUAGE -> ok(f.greekLanguage)
            Id.GEMINI -> ok(f.geminiInstalled)
            Id.GREEK_TV -> ok(f.tvInstalled)
            Id.ANYDESK -> ok(f.anydeskInstalled?.let { installed ->
                installed && services?.contains("com.anydesk.adcontrol") == true
            })
            Id.AUTO_TIME -> ok(f.autoTime)
        })
    }
}

// Spoken in Greek while the screen is still in English: only counts.
fun checkSummary(checks: List<Check>): String {
    val bad = checks.count { it.state == Status.FIX }
    val unknown = checks.count { it.state == Status.UNKNOWN }
    val parts = listOfNotNull(
        "Χρειάζονται διόρθωση: $bad.".takeIf { bad > 0 },
        "Ελέγξτε με το χέρι: $unknown.".takeIf { unknown > 0 },
    )
    return if (parts.isEmpty()) "Όλοι οι έλεγχοι είναι εντάξει." else parts.joinToString(" ")
}
