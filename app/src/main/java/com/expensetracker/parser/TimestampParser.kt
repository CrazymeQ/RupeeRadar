package com.expensetracker.parser

import java.util.Calendar
import java.util.Locale

/**
 * Tries to extract a transaction date from SMS body text.
 *
 * Indian bank SMS use several date formats; we try them in order of
 * specificity (most precise first) and return the first successful parse.
 *
 * When only a date (no time) is found in the body, we preserve the
 * time-of-day from [receivedAt] so displayed times reflect when the
 * SMS actually arrived rather than defaulting to a hardcoded noon.
 *
 * Returns null if no date pattern is found — the caller falls back to
 * [receivedAt] directly.
 *
 * No Android imports — pure JVM, unit-testable.
 */
object TimestampParser {

    // Month abbreviations for patterns like "15-Nov-23"
    private val MONTHS = mapOf(
        "jan" to 1,  "feb" to 2,  "mar" to 3,  "apr" to 4,
        "may" to 5,  "jun" to 6,  "jul" to 7,  "aug" to 8,
        "sep" to 9,  "oct" to 10, "nov" to 11, "dec" to 12
    )

    // ── Regex patterns in priority order ─────────────────────────────────────

    /** 15-Nov-23 / 15-Nov-2023 / 15/Nov/23 */
    private val DMY_ALPHA = Regex("""(?i)\b(\d{1,2})[-/]([A-Za-z]{3})[-/](\d{2,4})\b""")

    /** 15-11-23 / 14-11-2023 / 15/11/2023 / 14/11/23 */
    private val DMY_NUM   = Regex("""\b(\d{1,2})[-/](\d{1,2})[-/](\d{2,4})\b""")

    /** 15 Nov 2023 / 15 Nov 23 */
    private val DMY_SPACE = Regex("""(?i)\b(\d{1,2})\s+([A-Za-z]{3})\s+(\d{2,4})\b""")

    /** Nov 15 (no year — assume current year) */
    private val MY_ALPHA  = Regex("""(?i)\b([A-Za-z]{3})\s+(\d{1,2})\b""")

    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Returns the parsed date combined with [receivedAt]'s time-of-day, or null.
     * Used for display (`occurredAt`).
     */
    fun parse(body: String, receivedAt: Long): Long? {
        return tryDmyAlpha(body, receivedAt)
            ?: tryDmyNum(body, receivedAt)
            ?: tryDmySpace(body, receivedAt)
            ?: tryMyAlpha(body, receivedAt)
    }

    /**
     * Returns start-of-day (midnight) for the date found in [body], or null.
     * Used for hash computation — stable regardless of when the SMS/notification arrived.
     */
    fun parseStartOfDay(body: String): Long? {
        return tryDmyAlphaDay(body)
            ?: tryDmyNumDay(body)
            ?: tryDmySpaceDay(body)
            ?: tryMyAlphaDay(body)
    }

    private fun tryDmyAlpha(body: String, receivedAt: Long): Long? {
        val m     = DMY_ALPHA.find(body) ?: return null
        val day   = m.groupValues[1].toIntOrNull() ?: return null
        val month = MONTHS[m.groupValues[2].lowercase()] ?: return null
        val year  = normaliseYear(m.groupValues[3].toIntOrNull() ?: return null)
        return buildEpoch(year, month, day, receivedAt)
    }

    private fun tryDmyNum(body: String, receivedAt: Long): Long? {
        val m     = DMY_NUM.find(body) ?: return null
        val day   = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val year  = normaliseYear(m.groupValues[3].toIntOrNull() ?: return null)
        if (month > 12 || day > 31) return null
        return buildEpoch(year, month, day, receivedAt)
    }

    private fun tryDmySpace(body: String, receivedAt: Long): Long? {
        val m     = DMY_SPACE.find(body) ?: return null
        val day   = m.groupValues[1].toIntOrNull() ?: return null
        val month = MONTHS[m.groupValues[2].lowercase()] ?: return null
        val year  = normaliseYear(m.groupValues[3].toIntOrNull() ?: return null)
        return buildEpoch(year, month, day, receivedAt)
    }

    private fun tryMyAlpha(body: String, receivedAt: Long): Long? {
        val m     = MY_ALPHA.find(body) ?: return null
        val month = MONTHS[m.groupValues[1].lowercase()] ?: return null
        val day   = m.groupValues[2].toIntOrNull() ?: return null
        val year  = Calendar.getInstance().get(Calendar.YEAR)
        return buildEpoch(year, month, day, receivedAt)
    }

    /** Expand 2-digit years: 23 → 2023. */
    private fun normaliseYear(y: Int): Int = when {
        y >= 100 -> y
        y >= 70  -> 1900 + y
        else     -> 2000 + y
    }

    /**
     * Build an epoch millis for the given date, preserving the hour/minute
     * from [receivedAt] so the displayed time reflects when the message arrived.
     */
    private fun buildEpoch(year: Int, month: Int, day: Int, receivedAt: Long): Long? {
        if (day < 1 || day > 31 || month < 1 || month > 12) return null
        return try {
            val recv = Calendar.getInstance().apply { timeInMillis = receivedAt }
            val cal  = Calendar.getInstance()
            cal.set(year, month - 1, day,
                recv.get(Calendar.HOUR_OF_DAY),
                recv.get(Calendar.MINUTE),
                recv.get(Calendar.SECOND))
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }

    /** Midnight of the given date — stable anchor for hash computation. */
    private fun buildStartOfDay(year: Int, month: Int, day: Int): Long? {
        if (day < 1 || day > 31 || month < 1 || month > 12) return null
        return try {
            val cal = Calendar.getInstance()
            cal.set(year, month - 1, day, 0, 0, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }

    // ── Start-of-day variants (for hash stability) ────────────────────────────

    private fun tryDmyAlphaDay(body: String): Long? {
        val m     = DMY_ALPHA.find(body) ?: return null
        val day   = m.groupValues[1].toIntOrNull() ?: return null
        val month = MONTHS[m.groupValues[2].lowercase()] ?: return null
        val year  = normaliseYear(m.groupValues[3].toIntOrNull() ?: return null)
        return buildStartOfDay(year, month, day)
    }

    private fun tryDmyNumDay(body: String): Long? {
        val m     = DMY_NUM.find(body) ?: return null
        val day   = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val year  = normaliseYear(m.groupValues[3].toIntOrNull() ?: return null)
        if (month > 12 || day > 31) return null
        return buildStartOfDay(year, month, day)
    }

    private fun tryDmySpaceDay(body: String): Long? {
        val m     = DMY_SPACE.find(body) ?: return null
        val day   = m.groupValues[1].toIntOrNull() ?: return null
        val month = MONTHS[m.groupValues[2].lowercase()] ?: return null
        val year  = normaliseYear(m.groupValues[3].toIntOrNull() ?: return null)
        return buildStartOfDay(year, month, day)
    }

    private fun tryMyAlphaDay(body: String): Long? {
        val m     = MY_ALPHA.find(body) ?: return null
        val month = MONTHS[m.groupValues[1].lowercase()] ?: return null
        val day   = m.groupValues[2].toIntOrNull() ?: return null
        val year  = Calendar.getInstance().get(Calendar.YEAR)
        return buildStartOfDay(year, month, day)
    }
}
