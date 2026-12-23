package gr.apa.assistant

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import gr.apa.assistant.core.healthWarning

private const val JOB_ID = 1
private const val PERIOD_MS = 15 * 60 * 1000L
private const val GIVE_UP_MS = 30_000L

// Warns aloud when APA cannot work. A force-stopped app cannot: Android drops its jobs.
class HealthJob : JobService() {
    companion object {
        private var speaker: Voice? = null

        // The service is about to listen: its microphone must not hear "ζητήστε βοήθεια".
        fun hush() {
            speaker?.stop()
        }

        // Scheduling again would restart the period, so a pending job is left alone.
        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, HealthJob::class.java))
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) Log.e(TAG, "Cannot schedule the health check")
        }
    }

    private val main = Handler(Looper.getMainLooper())

    override fun onStartJob(params: JobParameters): Boolean {
        val service = ApaService.instance
        val missing = Phone(this).missingPermissions()
        Dlog.i(TAG, "Health check: service running=${service != null}, missing=$missing")
        val warning = healthWarning(service != null, missing) ?: return false
        // A running service speaks it itself: a second voice could be heard by its microphone.
        if (service != null) return false.also { service.warn(warning) }
        val mode = getSystemService(AudioManager::class.java).mode
        // Nor over a ringtone: the caller matters more, and the job comes round again.
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
        ) return false
        // shortcut: spoken at media volume and not checked for being audible; revisit after the tablet test.
        val voice = Voice(this).also { speaker = it }
        val finish = Runnable {
            release()
            jobFinished(params, false)
        }
        main.postDelayed(finish, GIVE_UP_MS)
        voice.say(warning) {
            main.removeCallbacks(finish)
            finish.run()
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        release()
        return false
    }

    private fun release() {
        main.removeCallbacksAndMessages(null)
        speaker?.shutdown()
        speaker = null
    }
}
