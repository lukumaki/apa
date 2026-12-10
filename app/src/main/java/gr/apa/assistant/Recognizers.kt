package gr.apa.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import gr.apa.assistant.core.Support
import gr.apa.assistant.core.bestGreek
import gr.apa.assistant.core.tryOrder

// Finds which recognition service takes Greek on this device, so no manufacturer's package is hardcoded.
// The support lists are not always complete (the emulator's Speech Services lists no Greek yet still
// recognizes it), so the other services are tried in turn when one fails with a language error.
// shortcut: no retry on the list timeout, only on a later language error; upgrade if lists prove reliable.
object Recognizers {
    @Volatile var greek: String? = null // a service whose lists show Greek; null when none does
        private set
    @Volatile var table: List<Support> = emptyList() // for the setup check and the share report
        private set
    @Volatile var saved: String? = null // the service that last gave a result; kept across restarts
        private set
    private var order: List<String> = emptyList() // services to try, best first
    private var index = 0
    private val main = Handler(Looper.getMainLooper())
    private const val WAIT_MS = 5_000L
    private const val PREFS = "recognizers"
    private const val KEY_WORKED = "worked"

    // The service at the front of the order is the one the next listen uses.
    fun current(): String? = order.getOrNull(index)

    // Called after a listen gave a result: that service is tried first from now on.
    fun worked(context: Context) {
        val name = current() ?: return
        saved = name
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_WORKED, name).apply()
    }

    fun create(context: Context): SpeechRecognizer =
        order.getOrNull(index)?.let { SpeechRecognizer.createSpeechRecognizer(context, ComponentName.unflattenFromString(it)) }
            ?: SpeechRecognizer.createSpeechRecognizer(context)

    // The next service after a language error on the current one.
    fun rotate() {
        if (order.isEmpty()) return
        index = (index + 1) % order.size
        Log.i(TAG, "Recognizer now ${order[index]}")
    }

    // Asks each service about Greek. A service that never answers counts as not supporting it.
    fun discover(context: Context) {
        val services = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name).flattenToString() }
        if (services.isEmpty()) return finish(services, emptyList(), "none installed")
        val default = Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
        Log.i(TAG, "Recognizers found: $services default=$default")
        saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_WORKED, null)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "el-GR")
        val found = mutableListOf<Support>()
        var answered = 0
        var finished = false
        fun answer(s: Support?, name: String, reason: String) {
            if (finished) return
            Log.i(TAG, "Recognizer $name: $reason")
            s?.let(found::add)
            answered++
            if (answered == services.size) {
                finished = true
                main.removeCallbacksAndMessages(null)
                finish(services, found, "all answered")
            }
        }
        main.postDelayed({ if (!finished) { finished = true; finish(services, found, "timed out") } }, WAIT_MS)
        services.forEach { name ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context, ComponentName.unflattenFromString(name))
            recognizer.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(r: RecognitionSupport) {
                    recognizer.destroy()
                    val onDevice = r.installedOnDeviceLanguages.any { it.startsWith("el") }
                    val supportedOnDevice = r.supportedOnDeviceLanguages.any { it.startsWith("el") }
                    val pending = r.pendingOnDeviceLanguages.any { it.startsWith("el") }
                    val online = r.onlineLanguages.any { it.startsWith("el") }
                    val s = Support(
                        service = name,
                        isDefault = name == default,
                        onDevice = onDevice,
                        online = online,
                        installable = (supportedOnDevice || pending) && !onDevice,
                    )
                    answer(s, name, "device=${r.installedOnDeviceLanguages} online=${r.onlineLanguages} supported=${r.supportedOnDeviceLanguages} pending=${r.pendingOnDeviceLanguages}")
                }

                override fun onError(error: Int) {
                    recognizer.destroy()
                    answer(null, name, "error $error")
                }
            })
        }
    }

    // Best listed first, then the rest; the order rotate() walks through.
    private fun finish(services: List<String>, found: List<Support>, why: String) {
        table = found
        greek = bestGreek(found)
        // A service that answered without Greek goes last; one that never answered is tried first.
        val refusers = found.filterNot { it.supported }.map { it.service }
        order = tryOrder(services, saved, greek, refusers)
        index = 0
        Log.i(TAG, "Greek recognizer: $greek, order=$order ($why)")
    }
}
