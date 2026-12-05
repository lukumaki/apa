package gr.apa.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import gr.apa.assistant.core.Event

// Debug builds only: lets adb inject what the recognizer "heard".
class DebugHeardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra("text") ?: return
        Log.i(TAG, "Debug heard: $text")
        ApaService.instance?.handle(Event.Heard(text)) ?: Log.w(TAG, "Service is not running")
    }
}
