package io.github.temenossavant.lattice.core.importers

/** RFC 4180 CSV reader (quoted fields, embedded commas/newlines, "" escapes). Also accepts ; and tab. */
object Csv {
    fun parse(text: String): List<List<String>> {
        val src = text.removePrefix("﻿")
        val firstLine = src.substringBefore('\n')
        val delim = listOf(',', ';', '\t').maxBy { d -> firstLine.count { it == d } }
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < src.length) {
            val c = src[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < src.length && src[i + 1] == '"') { field.append('"'); i++ } else inQuotes = false
                } else field.append(c)
            } else when (c) {
                '"' -> inQuotes = true
                delim -> { row.add(field.toString()); field.setLength(0) }
                '\r' -> {}
                '\n' -> { row.add(field.toString()); field.setLength(0); rows.add(row); row = mutableListOf() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}
