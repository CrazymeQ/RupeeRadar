package com.expensetracker.data.importer

/**
 * Minimal CSV reader (quotes, escaped "" quotes, commas / semicolons / tabs).
 * Bank statements often start with a few lines of account info: the header is
 * the first row with ≥ 3 non-empty cells that contains a date-like column name.
 * Pure Kotlin.
 */
data class CsvTable(val header: List<String>, val rows: List<List<String>>) {

    companion object {
        private val DATE_HEADER = Regex("""(?i)\b(date|txn\s*date|value\s*date|transaction\s*date|posting\s*date)\b""")

        fun parse(text: String): CsvTable {
            val lines = text.removePrefix("﻿").lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) return CsvTable(emptyList(), emptyList())
            val delimiter = listOf(',', ';', '\t').maxBy { d -> lines.take(20).sumOf { l -> l.count { it == d } } }
            val all = lines.map { split(it, delimiter) }
            val headerAt = all.indexOfFirst { r -> r.count { it.isNotBlank() } >= 3 && r.any { DATE_HEADER.containsMatchIn(it) } }
                .takeIf { it >= 0 } ?: 0
            val header = all[headerAt].map { it.trim() }
            val rows = all.drop(headerAt + 1).filter { r -> r.count { it.isNotBlank() } >= 2 }
                .map { r -> List(header.size) { i -> r.getOrElse(i) { "" }.trim() } }
            return CsvTable(header, rows)
        }

        fun split(line: String, d: Char): List<String> {
            val out = mutableListOf<String>(); val cur = StringBuilder(); var quoted = false; var i = 0
            while (i < line.length) {
                val c = line[i]
                when {
                    c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                    c == '"' -> quoted = !quoted
                    c == d && !quoted -> { out += cur.toString(); cur.clear() }
                    else -> cur.append(c)
                }
                i++
            }
            out += cur.toString()
            return out
        }
    }
}
