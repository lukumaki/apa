package gr.apa.assistant

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import gr.apa.assistant.core.HELP_WAIT_MS
import gr.apa.assistant.core.Event
import gr.apa.assistant.core.TtsRetry
import gr.apa.assistant.core.speechParts
import java.util.Locale

const val TAG = "APA"
private const val TONE_MS = 200
private const val LISTENING = "Ακούω"
// Watchdog allowance per utterance, well above normal speech even for digit by digit SMS.
private const val SPEECH_BASE_MS = 15_000L
private const val SPEECH_CHAR_MS = 200L

// Speaking and listening. Main thread only. After stop() no earlier callback is ever called.
class Voice(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val tones by lazy { ToneGenerator(AudioManager.STREAM_MUSIC, ToneGenerator.MAX_VOLUME) }

    private var generation = 0 // bumped by stop(); older callbacks are dropped
    private var nextId = 0
    private var speechDeadline = 0L // when everything queued so far should have been spoken
    private val after = mutableMapOf<String, () -> Unit>()
    private val unspoken = mutableListOf<Pair<String, String>>() // id and text, until TTS is ready
    private var ready: Boolean? = null // null while TTS starts
    private var recognizer: SpeechRecognizer? = null
    private var timer: Handler? = null

    val speaking get() = after.isNotEmpty()

    private val retry = TtsRetry()
    private var engine = 0 // callbacks of replaced or shut down engines are dropped
    private var tts = newEngine()

    // shortcut: one new engine per utterance and no backoff; while the engine or Greek voice stays broken,
    // every utterance costs a restart and then a beep. Text a dying engine had already accepted is not
    // repeated. Revisit either if the tablet shows it.
    private fun newEngine(): TextToSpeech {
        val mine = ++engine
        // Posted: the callback may come from inside the constructor, before tts is assigned.
        return TextToSpeech(context) { status -> main.post { if (mine == engine) started(status) } }
    }

    private fun restart() {
        Log.w(TAG, "Restarting TTS")
        ready = null
        val old = tts
        tts = newEngine()
        runCatching { old.shutdown() }.onFailure { Log.e(TAG, "Cannot shut down old TTS", it) }
    }

    private fun started(status: Int) {
        val mine = engine
        val language = if (status == TextToSpeech.SUCCESS) tts.setLanguage(Locale.forLanguageTag("el-GR")) else null
        ready = language != null && language >= TextToSpeech.LANG_AVAILABLE
        Dlog.i(TAG, "TTS init status=$status el-GR=$language ready=$ready")
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) {
                main.post { if (mine == engine) done(id) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String) {
                main.post {
                    if (mine != engine) return@post
                    if (id in after) {
                        Log.e(TAG, "TTS failed on utterance $id")
                        beep(ToneGenerator.TONE_PROP_NACK)
                    }
                    main.postDelayed({ done(id) }, TONE_MS * 2L)
                }
            }
        })
        unspoken.toList().also { unspoken.clear() }.forEach { speak(it.first, it.second) }
    }

    fun say(text: String, then: () -> Unit) {
        Dlog.i(TAG, "Say: ${text.replace(Regex("\\d"), "#")}") // numbers and codes stay out of the log
        val id = (nextId++).toString()
        val queuedUntil = if (after.isEmpty()) 0 else speechDeadline
        speechDeadline = maxOf(SystemClock.uptimeMillis(), queuedUntil) + SPEECH_BASE_MS + SPEECH_CHAR_MS * text.length
        after[id] = then
        main.postAtTime({ overdue(id) }, speechDeadline)
        if (ready == null) unspoken += id to text else speak(id, text)
    }

    // The TTS engine may never report back; the chain must not stall silently.
    private fun overdue(id: String) {
        if (id !in after) return
        Log.e(TAG, "TTS never finished utterance $id")
        // An engine that never answered counts as failed, so the next utterance replaces it.
        if (unspoken.removeAll { it.first == id } && ready == null) ready = false
        tts.stop() // the microphone must not open over late speech
        beep(ToneGenerator.TONE_PROP_NACK)
        main.postDelayed({ done(id) }, TONE_MS * 2L)
    }

    private fun speak(id: String, text: String) {
        if (ready == true && queue(id, text)) return
        val step = retry.failed(id, starting = ready == null)
        if (step != TtsRetry.Step.GiveUp) {
            unspoken += id to text // queued before restart(), spoken by started()
            if (step == TtsRetry.Step.Restart) restart()
            return
        }
        Log.e(TAG, "Cannot speak: no Greek voice or TTS engine")
        beep(ToneGenerator.TONE_PROP_NACK)
        main.postDelayed({ done(id) }, TONE_MS * 2L)
    }

    // Only the last part carries the id, so done() runs once, after everything was said.
    private fun queue(id: String, text: String): Boolean {
        val parts = speechParts(text)
        return parts.withIndex().all { (i, part) ->
            val last = i == parts.lastIndex
            tts.speak(part.text, TextToSpeech.QUEUE_ADD, null, if (last) id else "$id.$i") == TextToSpeech.SUCCESS &&
                (last || tts.playSilentUtterance(part.pauseAfterMs, TextToSpeech.QUEUE_ADD, "$id.$i.pause") == TextToSpeech.SUCCESS)
        }
    }

    private fun done(id: String) {
        retry.forget(id)
        after.remove(id)?.invoke()
    }

    fun beep(tone: Int = ToneGenerator.TONE_PROP_BEEP) {
        runCatching { tones.startTone(tone, TONE_MS) }.onFailure { Log.e(TAG, "Cannot play tone", it) }
    }

    // result gets Heard, HeardNothing (silence or nothing usable) or ListenFailed (the recognizer broke).
    fun listen(timeoutMs: Long, result: (Event) -> Unit) {
        release()
        val mine = ++generation
        // The microphone opens only after the word, so APA does not hear itself.
        say(LISTENING) { if (mine == generation) openMicrophone(timeoutMs, result) }
    }

    private fun openMicrophone(timeoutMs: Long, result: (Event) -> Unit, retry: Boolean = true) {
        release()
        val mine = ++generation // a replaced listen can never deliver
        val begun = SystemClock.uptimeMillis()
        val clock = Handler(Looper.getMainLooper()).also { timer = it }
        var finished = false
        var heardReady = false
        var speechBegun = false

        fun finish(text: String?, failed: Boolean = false) {
            if (finished || mine != generation) {
                Dlog.i(TAG, "Dropped result of an old listen")
                return
            }
            finished = true
            release()
            // An early failure must not cut the help countdown short.
            val wait = if (text != null) 0 else begun + minOf(timeoutMs, HELP_WAIT_MS) - SystemClock.uptimeMillis()
            val event = when {
                failed -> Event.ListenFailed
                text == null -> Event.HeardNothing
                else -> Event.Heard(text)
            }
            main.postDelayed({ if (mine == generation) result(event) }, maxOf(wait, 0))
        }

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.e(TAG, "No speech recognizer available")
            beep(ToneGenerator.TONE_PROP_NACK)
            finish(null, failed = true)
            return
        }
        // Speech that has started gets a little longer, so a late "stop" is not cut off.
        val expire = Runnable {
            if (!heardReady) {
                Log.e(TAG, "Recognizer never became ready")
                beep(ToneGenerator.TONE_PROP_NACK)
            }
            // A recognizer that never became ready did not listen at all.
            if (!speechBegun) finish(null, failed = !heardReady)
            else clock.postDelayed({
                recognizer?.stopListening()
                clock.postDelayed({ finish(null) }, 3000)
            }, 2000)
        }
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Dlog.i(TAG, "Recognizer ready for speech")
                if (finished || mine != generation) return
                heardReady = true
                clock.removeCallbacks(expire)
                clock.postDelayed(expire, timeoutMs)
            }

            override fun onBeginningOfSpeech() {
                speechBegun = true
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.ifBlank { null }
                Dlog.i(TAG, "Recognizer result: $text")
                if (text != null) Recognizers.worked(context)
                finish(text)
            }

            override fun onError(error: Int) {
                Log.w(TAG, "Recognizer error $error")
                if (finished || mine != generation) return
                val networkError = error == SpeechRecognizer.ERROR_NETWORK ||
                    error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                // Offline without a Greek model the emulator reports a language error, not a network one.
                val languageError = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                // That service does not take Greek: try the next one at once, once.
                if (languageError) {
                    Recognizers.rotate()
                    if (retry) return openMicrophone(timeoutMs, result, retry = false)
                }
                when {
                    (networkError || languageError) && !online() -> {
                        release()
                        say("Δεν υπάρχει σύνδεση.") { finish(null, failed = true) }
                    }
                    languageError -> say("Δεν μπορώ να ακούσω ελληνικά σε αυτή τη συσκευή.") { finish(null, failed = true) }
                    // Speech was heard but not matched, or nobody spoke: silence.
                    error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(null)
                    // Anything else did not listen: a network error on a validated line (seen on a cold first listen) too.
                    else -> {
                        beep(ToneGenerator.TONE_PROP_NACK)
                        finish(null, failed = true)
                    }
                }
            }

            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "el-GR")
        if (!online()) intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        Dlog.i(TAG, "Listening start, ${timeoutMs} ms, online=${online()}")
        recognizer = Recognizers.create(context).apply {
            setRecognitionListener(listener)
            startListening(intent)
        }
        clock.postDelayed(expire, timeoutMs)
    }

    private fun online(): Boolean {
        val net = context.getSystemService(ConnectivityManager::class.java)
        return net.getNetworkCapabilities(net.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    fun stop() {
        generation++
        after.clear()
        unspoken.clear()
        retry.clear()
        tts.stop()
        if (recognizer != null) Dlog.i(TAG, "Listening cancelled")
        release()
    }

    private fun release() {
        timer?.removeCallbacksAndMessages(null)
        timer = null
        recognizer?.destroy()
        recognizer = null
    }

    fun shutdown() {
        stop()
        main.removeCallbacksAndMessages(null)
        engine++ // a start still on its way must not reach a dead service
        tts.shutdown()
        // A never used generator is created here, and creating it can throw.
        runCatching { tones.release() }.onFailure { Log.e(TAG, "Cannot release tones", it) }
    }
}
