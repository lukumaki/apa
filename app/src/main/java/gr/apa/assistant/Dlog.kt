package gr.apa.assistant

import android.util.Log

// Debug-only log. Release builds write nothing here, so spoken words and contact names stay out of logcat.
// Errors stay on Log: they carry no user text.
object Dlog {
    fun d(tag: String, msg: String): Int = if (BuildConfig.DEBUG) Log.d(tag, msg) else 0
    fun i(tag: String, msg: String): Int = if (BuildConfig.DEBUG) Log.i(tag, msg) else 0
    fun w(tag: String, msg: String): Int = if (BuildConfig.DEBUG) Log.w(tag, msg) else 0
}
