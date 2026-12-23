package gr.apa.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.TelephonyManager
import android.util.Log
import gr.apa.assistant.core.Caller
import gr.apa.assistant.core.Event

// Android sends this twice per change, with and without the number. Only a ringing number is used:
// what is announced or ended follows the real call state.
class CallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION") // the only way a normal app gets the number
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        Dlog.i(TAG, "Phone state broadcast: $state")
        ApaService.instance?.phoneBroadcast(number?.takeIf { state == TelephonyManager.EXTRA_STATE_RINGING })
            ?: Log.w(TAG, "Service is not running")
    }
}

// The manifest lets only the system send here. The text is only ever read aloud.
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        // All parts of a long message come in one broadcast.
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        if (parts.isEmpty()) return Unit.also { Log.w(TAG, "SMS broadcast without a message") }
        Dlog.i(TAG, "SMS received, parts: ${parts.size}")
        val from = parts.first().displayOriginatingAddress.orEmpty()
        val body = parts.joinToString("") { it.displayMessageBody.orEmpty() }
        ApaService.instance?.handle(Event.Sms(Caller(Phone(context).nameFor(from), from), body))
            ?: Log.w(TAG, "Service is not running")
    }
}
