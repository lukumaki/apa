package gr.apa.assistant

import android.app.Notification
import android.service.notification.NotificationListenerService
import gr.apa.assistant.core.Notice

private const val MAX_NOTICES = 5

// Read only when asked. The user switches it on under "notification access".
class Notices : NotificationListenerService() {
    companion object {
        private var instance: Notices? = null

        // Newest first. Throws without access: an empty list means "none".
        fun read(): List<Notice> {
            val listener = instance ?: throw SecurityException("notification access")
            return listener.activeNotifications.orEmpty()
                // Running services and group headers are not news.
                .filter { it.packageName != listener.packageName }
                .filter { it.notification.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY) == 0 }
                .sortedByDescending { it.postTime }
                .mapNotNull { n ->
                    val extras = n.notification.extras
                    val text = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT)
                        .mapNotNull { extras.getCharSequence(it)?.toString()?.ifBlank { null } }
                        .joinToString(". ")
                    if (text.isEmpty()) null else Notice(listener.appName(n.packageName), text)
                }
                .distinct()
                .take(MAX_NOTICES)
        }
    }

    private fun appName(name: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString()
    } catch (e: Exception) {
        "άγνωστη εφαρμογή"
    }

    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
    }
}
