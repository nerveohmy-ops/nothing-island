package com.example.nothingisland.util

/**
 * Extracts 4–8 digit verification / OTP codes from incoming SMS, bank, or messenger notifications.
 * Requires explicit verification context keywords so prices, timestamps, dates, or phone numbers
 * are not misclassified.
 */
object OtpExtractor {

    private val contextKeywords = listOf(
        "код",
        "пароль",
        "подтвержд",
        "смс",
        "однораз",
        "никому не сообща",
        "никому не переда",
        "вход",
        "авториз",
        "пин",
        "otp",
        "code",
        "passcode",
        "pin",
        "verif",
        "security",
        "2fa",
        "auth",
        "login",
        "sign in",
        "one-time",
        "do not share"
    )

    // Matches 4–8 digit codes, optionally split in the middle like "123-456" or "123 456"
    private val splitCodeRegex = Regex("""(?<!\d)(\d{3})[-\s](\d{3})(?!\d)""")
    private val plainCodeRegex = Regex("""(?<!\d)(\d{4,8})(?!\d)""")

    // Exclusions: amounts, dates, times, masked cards/phones
    private val currencyAfterRegex = Regex("""^\s*(?:₽|руб|р\.|usd|eur|\$|€|£|kzt|uah|byn|%)""", RegexOption.IGNORE_CASE)
    private val timeOrDateCharBefore = setOf(':', '.', '+', '*', '/')
    private val timeOrDateCharAfter = setOf(':', '.', '/')

    fun extractOtpCode(title: String, text: String, bigText: String = ""): String? {
        val combined = listOf(title, text, bigText)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (combined.length < 4) return null

        val lower = combined.lowercase()
        val hasContext = contextKeywords.any { kw -> lower.contains(kw) }
        if (!hasContext) return null

        // Prefer hyphen/space-grouped 3+3 digits first (e.g. "123-456" or "482 910")
        for (m in splitCodeRegex.findAll(combined)) {
            val start = m.range.first
            val end = m.range.last + 1
            if (isValidBoundary(combined, start, end)) {
                return m.groupValues[1] + m.groupValues[2]
            }
        }

        val candidates = mutableListOf<Pair<String, Int>>()
        for (m in plainCodeRegex.findAll(combined)) {
            val digits = m.groupValues[1]
            val start = m.range.first
            val end = m.range.last + 1
            if (!isValidBoundary(combined, start, end)) continue
            if (isLikelyYearOrCardSuffix(combined, digits, start)) continue

            // Score: 6-digit and 4-digit codes near keywords score highest
            var score = when (digits.length) {
                6 -> 30
                4 -> 22
                5 -> 20
                else -> 12
            }
            val windowStart = (start - 24).coerceAtLeast(0)
            val windowEnd = (end + 24).coerceAtMost(lower.length)
            val localSlice = lower.substring(windowStart, windowEnd)
            if (localSlice.contains("код") || localSlice.contains("code") ||
                localSlice.contains("otp") || localSlice.contains("пароль") ||
                localSlice.contains("pin")
            ) {
                score += 20
            }
            candidates.add(digits to score)
        }

        return candidates.maxByOrNull { it.second }?.first
    }

    private fun isValidBoundary(text: String, start: Int, end: Int): Boolean {
        if (start > 0 && text[start - 1] in timeOrDateCharBefore) return false
        if (end < text.length && text[end] in timeOrDateCharAfter) {
            // Reject dates/decimals/times like 12.05 or 14:30:00, but allow sentence-ending '.'
            if (end + 1 < text.length && text[end + 1].isDigit()) return false
        }
        if (end < text.length && currencyAfterRegex.containsMatchIn(text.substring(end))) return false
        return true
    }

    private fun isLikelyYearOrCardSuffix(text: String, digits: String, start: Int): Boolean {
        val before = text.substring((start - 8).coerceAtLeast(0), start).lowercase()
        if (before.endsWith("*") || before.endsWith("••") || before.contains("карт")) {
            // Card last 4 digits like *4829 or карта 4829
            if (digits.length == 4 && (before.trimEnd().endsWith("*") || before.trimEnd().endsWith("•"))) {
                return true
            }
        }
        return false
    }
}
