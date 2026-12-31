package gr.apa.assistant

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import gr.apa.assistant.core.spokenRemoteId
import gr.apa.assistant.core.stationKey

private const val WATCH_MS = 500L
private const val UI_TRIES = 20 // at WATCH_MS: another app gets ten seconds to show what is pressed
private const val FAVOURITES = "Αγαπημένα"
private const val STATION_ID = "$TV:id/channel_name_textview"
private const val TV_LIST = "$TV:id/channel_recycler"
internal const val TV_PAUSE = "Παύση"
internal const val TV_PLAY = "Αναπαραγωγή"
private const val TV_SHOW = "Εμφάν." // starts the label of the button that brings up the player controls
private const val OWN_ID = "$REMOTE:id/own_addr"
private const val SYSTEM_UI = "com.android.systemui"
private const val ACCEPT_TRIES = 60 // at WATCH_MS: the helper has half a minute to send the request
private const val MAX_SCROLLS = 15
private const val BACK_AFTER = 5 // looks without the favourites tab
// shortcut: found by its label; add labels if Google's wording or another language shows up.
// Gemini shows the English one on a Greek device since Google's December 2026 update.
private val LIVE_BUTTONS = setOf("Άνοιγμα Gemini Live", "Open Gemini Live")
// The Gemini app is a shell: its screen belongs to the Google app. Nothing is pressed elsewhere.
private val LIVE_PACKAGES = setOf("com.google.android.apps.bard", "com.google.android.googlequicksearchbox")

// Presses buttons in other apps: TV, AnyDesk, Gemini and the dialer.
// idle: false once a call rings or runs, which ends a press quietly.
class OtherApps(private val app: ApaService, private val main: Handler, private val idle: () -> Boolean) {
    private var uiJob: Runnable? = null // presses in another app, still waiting for its screen

    // Runs step until it succeeds. A ring or call ends it quietly: its own event takes over.
    val pending get() = uiJob?.let(main::hasCallbacks) == true
    fun cancel() { uiJob?.let(main::removeCallbacks) }

    private fun onScreen(step: () -> Boolean, failed: () -> Unit, tries: Int = UI_TRIES, done: () -> Unit) {
        var left = tries
        val job = object : Runnable {
            override fun run() {
                if (!idle()) return
                if (step()) done()
                else if (--left > 0) { main.postDelayed(this, WATCH_MS); return }
                else failed()
            }
        }
        uiJob = job
        main.postDelayed(job, WATCH_MS)
    }

    private fun rootOf(packages: Set<String>): AccessibilityNodeInfo? {
        app.clearCache() // no events are subscribed, so cached nodes can be stale
        return app.rootInActiveWindow?.takeIf { it.packageName?.toString() in packages }
    }

    private fun click(found: AccessibilityNodeInfo?): Boolean {
        var node = found
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun stations(root: AccessibilityNodeInfo) =
        root.findAccessibilityNodeInfosByViewId(STATION_ID).filter { it.isVisibleToUser }

    // Leaving the TV player for home only shrinks it to a floating window that plays on: close it first.
    fun leaveApp() {
        val tv = rootOf(setOf(TV))
        if (tv != null && tv.findAccessibilityNodeInfosByViewId(TV_LIST).isEmpty()) {
            app.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            main.postDelayed({ if (idle()) app.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) }, 1000)
        } else {
            app.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }
    }

    fun tvPlayerShown(): Boolean =
        rootOf(setOf(TV))?.let { it.findAccessibilityNodeInfosByViewId(TV_LIST).isEmpty() } == true

    // The TV app ignores the media keys, so its own button is pressed. The other button means already done.
    private fun pressTvButton(wanted: String, already: String): Boolean {
        val root = rootOf(setOf(TV)) ?: return false
        fun labelled(match: (String) -> Boolean) =
            find(root) { n -> n.contentDescription?.toString()?.let(match) == true }
        labelled { it == wanted }?.let { return click(it) }
        if (labelled { it == already } != null) return true
        click(labelled { it.startsWith(TV_SHOW) })
        return false
    }

    fun tvButton(wanted: String, already: String, failed: () -> Unit, done: () -> Unit) = onScreen(
        { pressTvButton(wanted, already) },
        failed = {
            Log.w(TAG, "Cannot press the TV button")
            failed()
        },
    ) {
        Dlog.i(TAG, "TV button done: $wanted")
        done()
    }

    var remoteNumber: String? = null // as last read, ready to be said
        private set
    private var backs = 0
    private var misses = 0
    var noStations = false // the favourites tab is open and shows no station
        private set

    fun showStations(failed: () -> Unit, done: (List<String>) -> Unit) {
        backs = 0
        misses = 0
        onScreen(::showFavourites, failed) { readStations(done) }
    }

    fun forgetStations() { noStations = false }

    // The app may come back on its player: step back to the list, at most twice.
    private fun showFavourites(): Boolean {
        val root = rootOf(setOf(TV)) ?: return false
        val tab = find(root) { it.text?.toString() == FAVOURITES && it.isVisibleToUser }
        if (tab != null) {
            misses = 0
            if (!tab.isChecked) {
                click(tab)
                return false // confirmed on the next look
            }
            noStations = stations(root).isEmpty()
            return !noStations // the stations load after the tab
        }
        // A starting app has no tab yet either: only a screen that stays without one is left.
        if (++misses >= BACK_AFTER && backs < 2) {
            misses = 0
            backs++
            app.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
        return false
    }

    // All favourites, top to bottom. The list may be left scrolled, so it goes back to the top first.
    private fun readStations(done: (List<String>) -> Unit) {
        val names = linkedSetOf<String>()
        var scrolls = 0
        var up = true
        val read = { done(names.toList()) }
        onScreen(
            step = step@{
                val root = rootOf(setOf(TV)) ?: return@step false
                val list = root.findAccessibilityNodeInfosByViewId(TV_LIST).firstOrNull() ?: return@step false
                if (!up) names += stations(root).mapNotNull { it.text?.toString()?.ifBlank { null } }
                val direction = if (up) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                val end = !list.performAction(direction) || ++scrolls >= MAX_SCROLLS
                if (up && end) {
                    up = false
                    scrolls = 0
                    return@step false
                }
                !up && end
            },
            failed = read,
            tries = 2 * MAX_SCROLLS + UI_TRIES,
            done = read,
        )
    }

    fun playStation(name: String, missing: () -> Unit) {
        var scrolls = 0
        var up = true // first back to the top of the list
        onScreen(
            step = step@{
                val root = rootOf(setOf(TV)) ?: return@step false
                val wanted = stationKey(name)
                if (click(stations(root).firstOrNull { stationKey(it.text?.toString().orEmpty()) == wanted })) return@step true
                // By id: the category chips scroll too.
                val list = root.findAccessibilityNodeInfosByViewId(TV_LIST).firstOrNull() ?: return@step false
                val direction = if (up) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                if (!list.performAction(direction) || ++scrolls >= MAX_SCROLLS) { up = false; scrolls = 0 }
                false
            },
            failed = {
                val seen = rootOf(setOf(TV))?.let(::stations)?.map { it.text }
                Dlog.w(TAG, "Station not found, on screen: $seen")
                missing()
            },
            done = { Dlog.i(TAG, "Station pressed") },
        )
    }

    // Presses whatever of the three dialogs is showing; true once screen sharing has been started.
    var requestAccepted = false // AnyDesk's own accept button was pressed
        private set
    private var acceptSeen = "" // logged when it changes

    private fun pressAccept(): Boolean {
        val root = rootOf(setOf(REMOTE, SYSTEM_UI)) ?: return false
        fun byId(id: String) = root.findAccessibilityNodeInfosByViewId(id).firstOrNull()
        val ok = byId("android:id/button1")
        // Labels of buttons only: the dialogs hold the caller's number.
        val seen = "${root.packageName}, children ${root.childCount}, button ${ok?.text}"
        if (seen != acceptSeen) Dlog.i(TAG, "Accept sees: $seen".also { acceptSeen = seen })
        if (root.packageName?.toString() == SYSTEM_UI) {
            // Only AnyDesk's request: another app may ask to record too.
            return byId("android:id/alertTitle")?.text?.contains("AnyDesk") == true && click(ok)
        }
        val risk = byId("$REMOTE:id/local_scam_warning_dialog_agree_checkbox")
        // The warning's accept button stays disabled until its box is ticked. "Do not show again" is left alone.
        if (risk != null && !risk.isChecked) click(risk)
        else if (risk != null && ok?.isEnabled == true) click(ok)
        else if (byId("$REMOTE:id/dialog_accept_title_text") != null && click(ok)) requestAccepted = true
        return false
    }

    fun sharingPrompt() = rootOf(setOf(SYSTEM_UI)) != null

    fun forgetRequest() {
        requestAccepted = false
        acceptSeen = ""
    }

    fun acceptRemote(failed: () -> Unit, done: () -> Unit) = onScreen(::pressAccept, failed, ACCEPT_TRIES, done)

    fun readRemoteNumber(failed: () -> Unit, done: (String) -> Unit) = onScreen(
        step = {
            val shown = rootOf(setOf(REMOTE))?.findAccessibilityNodeInfosByViewId(OWN_ID)?.firstOrNull()?.text
            shown?.let { spokenRemoteId(it.toString()) }?.also { remoteNumber = it } != null
        },
        failed = failed,
    ) { remoteNumber?.let(done) }

    // Pressed only while the dialer shows exactly the number that was confirmed.
    // shortcut: the ids of Google's Phone app; add the tablet's dialer if it is another one.
    fun pressDialerCall(dialerApp: () -> String?, digits: String, done: () -> Unit) = onScreen(
        step = step@{
            val dialer = dialerApp() ?: return@step false
            val root = rootOf(setOf(dialer)) ?: return@step false
            fun byId(id: String) = root.findAccessibilityNodeInfosByViewId("$dialer:id/$id").firstOrNull()
            if (byId("digits")?.text?.filter { it.isDigit() }?.toString() != digits) return@step false
            byId("dialpad_voice_call_button")?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        },
        // DialWatch then says that the call was not made.
        failed = { Log.w(TAG, "Cannot press the dialer's call button") },
    ) {
        Dlog.i(TAG, "Dialer call button pressed")
        done()
    }

    fun startLive(failed: () -> Unit) = onScreen(
        step = ::pressLiveButton,
        failed = {
            Log.w(TAG, "Gemini Live button not found")
            failed()
        },
        done = { Dlog.i(TAG, "Gemini Live pressed") },
    )

    private fun pressLiveButton(): Boolean {
        val root = rootOf(LIVE_PACKAGES) ?: return false
        // Walked by hand: Gemini's screen does not answer findAccessibilityNodeInfosByText.
        return click(find(root) { it.contentDescription?.toString() in LIVE_BUTTONS && it.isVisibleToUser })
    }

    private fun find(node: AccessibilityNodeInfo, wanted: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? =
        if (wanted(node)) node
        else (0 until node.childCount).firstNotNullOfOrNull { i -> node.getChild(i)?.let { find(it, wanted) } }
}
