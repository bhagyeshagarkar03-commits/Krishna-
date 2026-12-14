package com.example.printing

import com.example.model.PageRangeMode

object PageRangeParser {

    sealed interface ParseResult {
        data class Valid(val zeroBasedIndices: List<Int>) : ParseResult
        data class Invalid(val reason: String) : ParseResult
    }

    fun resolvePages(
        totalPages: Int,
        mode: PageRangeMode,
        rangeText: String
    ): ParseResult {
        if (totalPages <= 0) return ParseResult.Invalid("Document has no printable pages.")
        if (mode == PageRangeMode.ALL_PAGES) {
            return ParseResult.Valid((0 until totalPages).toList())
        }
        return parseCustomRange(rangeText, totalPages)
    }

    /**
     * Parses expressions such as "1", "1-3", "1, 3, 5-7" into sorted distinct 0-based indices.
     */
    fun parseCustomRange(rangeText: String, totalPages: Int): ParseResult {
        if (totalPages <= 0) return ParseResult.Invalid("Document has 0 pages.")
        val cleaned = rangeText.trim()
        if (cleaned.isEmpty()) {
            return ParseResult.Invalid("Enter page numbers or ranges (e.g. 1-3, 5).")
        }

        val selected = sortedSetOf<Int>()
        val tokens = cleaned.split(',')
        for (rawToken in tokens) {
            val token = rawToken.trim()
            if (token.isEmpty()) {
                return ParseResult.Invalid("Empty segment in page range.")
            }
            if ('-' in token) {
                val parts = token.split('-')
                if (parts.size != 2) {
                    return ParseResult.Invalid("Invalid range '$token'. Use start-end like 2-5.")
                }
                val start = parts[0].trim().toIntOrNull()
                    ?: return ParseResult.Invalid("Invalid start page in '$token'.")
                val end = parts[1].trim().toIntOrNull()
                    ?: return ParseResult.Invalid("Invalid end page in '$token'.")
                if (start < 1 || end < 1 || start > end) {
                    return ParseResult.Invalid("Range '$token' must be ascending and >= 1.")
                }
                if (end > totalPages) {
                    return ParseResult.Invalid("Page $end exceeds total pages ($totalPages).")
                }
                for (p in start..end) {
                    selected.add(p - 1)
                }
            } else {
                val page = token.toIntOrNull()
                    ?: return ParseResult.Invalid("Invalid page number '$token'.")
                if (page < 1 || page > totalPages) {
                    return ParseResult.Invalid("Page $page is out of bounds (1-$totalPages).")
                }
                selected.add(page - 1)
            }
        }
        return if (selected.isEmpty()) {
            ParseResult.Invalid("No valid pages selected.")
        } else {
            ParseResult.Valid(selected.toList())
        }
    }
}
