package com.expensetracker

import android.util.Log

/**
 * Minimal log wrapper (§9.7).
 *
 * In release builds [isDebug] is false, so every call is a no-op.
 * NEVER pass raw SMS bodies, account numbers, or personal data to these
 * methods — they would appear in logcat on debug builds.
 */
object AppLog {

    private var isDebug = false

    fun init(debugBuild: Boolean) {
        isDebug = debugBuild
    }

    fun d(tag: String, msg: String) {
        if (isDebug) Log.d(tag, msg)
    }

    fun i(tag: String, msg: String) {
        if (isDebug) Log.i(tag, msg)
    }

    fun w(tag: String, msg: String, tr: Throwable? = null) {
        if (isDebug) {
            if (tr != null) Log.w(tag, msg, tr) else Log.w(tag, msg)
        }
    }

    fun e(tag: String, msg: String, tr: Throwable? = null) {
        if (isDebug) {
            if (tr != null) Log.e(tag, msg, tr) else Log.e(tag, msg)
        }
    }
}
