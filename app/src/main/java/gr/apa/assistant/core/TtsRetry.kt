package gr.apa.assistant.core

// What to do when an utterance cannot be spoken. Each utterance gets one new engine, never a loop.
class TtsRetry {
    enum class Step { Restart, Wait, GiveUp } // Wait: a new engine is already starting

    private val retried = mutableSetOf<String>()

    fun failed(id: String, starting: Boolean) = when {
        !retried.add(id) -> Step.GiveUp
        starting -> Step.Wait
        else -> Step.Restart
    }

    fun forget(id: String) {
        retried.remove(id)
    }

    fun clear() = retried.clear()
}
