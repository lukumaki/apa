package gr.apa.assistant.core

enum class Status { OK, FIX, UNKNOWN }

enum class Group(val title: String) {
    START("Ξεκινήστε εδώ"),
    CRITICAL("Απαραίτητα: χωρίς αυτά το APA δεν λειτουργεί"),
    HELP("Σημαντικά: για την κλήση βοήθειας"),
    WAKE("Σημαντικά: για να ξυπνά σωστά το APA"),
    ACCESSIBILITY("Μέτρια: άλλες λειτουργίες προσβασιμότητας"),
    FEATURES("Δευτερεύοντα: για επιμέρους λειτουργίες"),
}

// In order of importance. help: what to do by hand, shown in the popup.
enum class Id(val group: Group, val label: String, val help: String) {
    PERMISSIONS(Group.START, "Επιβεβαίωση όλων των απαραίτητων αδειών",
        "Ανοίξτε τις ρυθμίσεις, μετά «Άδειες», και επιτρέψτε τις όλες. Αν κάποια είναι γκριζαρισμένη, πατήστε πρώτα τις τρεις τελείες και «Επιτρέπονται περιορισμένες ρυθμίσεις»."),
    NOTIFICATIONS(Group.START, "Πρόσβαση στις ειδοποιήσεις",
        "Ανοίξτε τις ρυθμίσεις, επιλέξτε APA και επιτρέψτε την πρόσβαση στις ειδοποιήσεις. Χρειάζεται για να σας τις διαβάζει.\n\nΑν ο διακόπτης είναι γκριζαρισμένος, κάντε πρώτα το «Περιορισμένες ρυθμίσεις επιτρεπτές»."),
    RESTRICTED(Group.CRITICAL, "Περιορισμένες ρυθμίσεις επιτρεπτές",
        "Χρειάζεται μόνο αν το APA εγκαταστάθηκε από αρχείο, από το Drive ή από πρόγραμμα περιήγησης.\n\n1. Δοκιμάστε να ανοίξετε το APA στην Προσβασιμότητα. Αν δείτε «Περιορισμένη ρύθμιση», πατήστε ΟΚ.\n2. Πατήστε εδώ «Άνοιγμα ρυθμίσεων», μετά τις τρεις τελείες πάνω δεξιά και «Επιτρέπονται περιορισμένες ρυθμίσεις».\n3. Ανοίξτε το APA στην Προσβασιμότητα."),
    ACCESSIBILITY(Group.CRITICAL, "Προσβασιμότητα APA ανοιχτή",
        "Ανοίξτε τις ρυθμίσεις, επιλέξτε APA και ενεργοποιήστε το."),
    MICROPHONE(Group.CRITICAL, "Μικρόφωνο επιτρεπτό",
        "Ανοίξτε τις ρυθμίσεις, μετά «Άδειες», και επιτρέψτε το μικρόφωνο. Αν το APA ακόμα δεν ακούει, σύρετε δύο φορές από την κορυφή της οθόνης και ενεργοποιήστε την πρόσβαση στο μικρόφωνο."),
    GREEK_VOICE(Group.CRITICAL, "Ελληνική φωνή εγκατεστημένη",
        "Εγκαταστήστε την ελληνική φωνή της Google (μετατροπή κειμένου σε ομιλία). Χωρίς αυτήν το APA κάνει μόνο «μπιπ»."),
    RECOGNIZER(Group.CRITICAL, "Αναγνώριση ελληνικής ομιλίας",
        "Εγκαταστήστε ή ενημερώστε τις «Υπηρεσίες ομιλίας της Google», κατεβάστε τα ελληνικά, ξυπνήστε το APA και πείτε μια εντολή. Γίνεται πράσινο μόλις σας καταλάβει μία φορά."),
    INTERNET(Group.CRITICAL, "Σύνδεση στο διαδίκτυο",
        "Συνδεθείτε σε Wi-Fi ή ανοίξτε τα δεδομένα κινητής."),
    VOLUME(Group.CRITICAL, "Ένταση πολυμέσων ακουστή",
        "Ανεβάστε την ένταση των πολυμέσων."),
    HELPER(Group.HELP, "Επαφή βοήθειας ορισμένη",
        "Επιλέξτε το άτομο που θα καλεί το APA όταν ζητηθεί βοήθεια."),
    SIM(Group.HELP, "Κάρτα SIM ενεργή",
        "Βάλτε κάρτα SIM, βεβαιωθείτε ότι είναι ενεργή και πληκτρολογήστε το PIN αν ζητηθεί."),
    AIRPLANE(Group.HELP, "Λειτουργία πτήσης κλειστή",
        "Κλείστε τη λειτουργία πτήσης."),
    CAMERA_GESTURE(Group.WAKE, "Το διπλό πάτημα δεν ανοίγει την κάμερα",
        "Ανοίξτε τις ρυθμίσεις, αναζητήστε «Κινήσεις» και κλείστε το άνοιγμα της κάμερας με διπλό πάτημα του κουμπιού λειτουργίας."),
    POWER_SHORTCUTS(Group.WAKE, "Καμία άλλη συντόμευση στο κουμπί λειτουργίας",
        "Ανοίξτε τις ρυθμίσεις και αναζητήστε «Κινήσεις». Κλείστε το πορτοφόλι, τον βοηθό ή όποια άλλη συντόμευση έχει το κουμπί λειτουργίας."),
    SCREEN_LOCK(Group.WAKE, "Κλείδωμα οθόνης: κανένα",
        "Ανοίξτε τις ρυθμίσεις, μετά «Κλείδωμα οθόνης», και επιλέξτε «Καμία». Και το απλό σύρσιμο εμποδίζει το APA."),
    WAKE_GESTURES(Group.WAKE, "Το άγγιγμα ή η ανύψωση δεν ανάβουν την οθόνη",
        "Το APA ξυπνά κάθε φορά που ανάβει η οθόνη. Ανοίξτε τις ρυθμίσεις και κλείστε το ξύπνημα με άγγιγμα, με ανύψωση και την οθόνη περιβάλλοντος."),
    BATTERY(Group.WAKE, "Μπαταρία χωρίς περιορισμούς",
        "Ανοίξτε τις ρυθμίσεις, μετά «Μπαταρία», και επιλέξτε «Χωρίς περιορισμούς»."),
    VOICE_ACCESS(Group.ACCESSIBILITY, "Voice Access κλειστό",
        "Το Voice Access κρατά το μικρόφωνο. Ανοίξτε τις ρυθμίσεις, επιλέξτε Voice Access και κλείστε το."),
    TALKBACK(Group.ACCESSIBILITY, "TalkBack κλειστό",
        "Το TalkBack μπορεί να μιλά πάνω από το APA. Ανοίξτε τις ρυθμίσεις, επιλέξτε TalkBack και κλείστε το."),
    TOUCH_FEATURES(Group.ACCESSIBILITY, "Επιλογή για ομιλία, Μεγέθυνση και συντομεύσεις κλειστές",
        "Ανοίξτε τις ρυθμίσεις και κλείστε την «Επιλογή για ομιλία», τη «Μεγέθυνση» και κάθε συντόμευση προσβασιμότητας εκτός από του APA."),
    LANGUAGE(Group.FEATURES, "Γλώσσα tablet: ελληνικά",
        "Ανοίξτε τις ρυθμίσεις και βάλτε τα ελληνικά πρώτα στη λίστα γλωσσών. Το APA βρίσκει το κουμπί του Gemini Live από το ελληνικό του όνομα."),
    GEMINI(Group.FEATURES, "Gemini εγκατεστημένο",
        "Εγκαταστήστε το Gemini και συνδεθείτε. Το APA δεν μπορεί να ελέγξει τη σύνδεση."),
    GREEK_TV(Group.FEATURES, "GreekTV εγκατεστημένο",
        "Εγκαταστήστε την εφαρμογή GreekTV και προσθέστε τα αγαπημένα κανάλια. Το APA δεν μπορεί να ελέγξει τα αγαπημένα."),
    ANYDESK(Group.FEATURES, "AnyDesk και το πρόσθετό του ενεργά",
        "Εγκαταστήστε το AnyDesk και το πρόσθετο «AnyDesk Control Service AD1», και ενεργοποιήστε το πρόσθετο στην Προσβασιμότητα."),
    AUTO_TIME(Group.FEATURES, "Αυτόματη ώρα ανοιχτή",
        "Ανοίξτε τις ρυθμίσεις, μετά «Ημερομηνία και ώρα», και ενεργοποιήστε την αυτόματη ώρα."),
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

// Spoken summary: only counts, the screen has the details.
fun checkSummary(checks: List<Check>): String {
    val bad = checks.count { it.state == Status.FIX }
    val unknown = checks.count { it.state == Status.UNKNOWN }
    val parts = listOfNotNull(
        "Χρειάζονται διόρθωση: $bad.".takeIf { bad > 0 },
        "Ελέγξτε με το χέρι: $unknown.".takeIf { unknown > 0 },
    )
    return if (parts.isEmpty()) "Όλοι οι έλεγχοι είναι εντάξει." else parts.joinToString(" ")
}
