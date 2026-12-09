package dev.lez.codecopier.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** How sure the extractor is about the code it picked. */
enum class Confidence {
    /** Copy without asking. */
    HIGH,

    /** Offer the code in a notification instead of copying it. */
    LOW,

    /** No code. */
    NONE,
}

data class Candidate(
    val code: String,
    val score: Int,
    /** How the score was built, e.g. `+30 next to "code"`. */
    val notes: List<String>,
    /** Why the candidate was dropped, or null if it was kept. */
    val rejectedBecause: String? = null,
)

data class Extraction(
    val code: String?,
    val confidence: Confidence,
    /** One line explaining the decision, shown in the app's test box. */
    val summary: String,
    /** Kept candidates best first, then dropped ones. */
    val candidates: List<Candidate> = emptyList(),
)

data class ExtractorConfig(
    val keywords: List<String> = DEFAULT_KEYWORDS,
    val blockedSenders: List<String> = emptyList(),
    val senderRules: List<SenderRule> = emptyList(),
) {
    companion object {
        val DEFAULT_KEYWORDS = listOf(
            "code", "passcode", "verification", "verify", "OTP", "one-time", "one time",
            "PIN", "2FA", "MFA", "authentication",
            "验证码", "驗證碼", "校验码", "动态码", "動態碼", "código", "codice",
        )
    }
}

/**
 * Finds the verification code in an SMS body:
 * sender rules → keyword check → candidate numbers → drop false matches → score → decide.
 *
 * Unit tests run these regexes on the JVM while the phone runs them on ICU, so they stick to
 * features both engines treat the same: explicit letter ranges instead of `\w`, `\b` or `\p{..}`.
 */
class CodeExtractor(private val config: ExtractorConfig = ExtractorConfig()) {

    private val keywordRegex: Regex? = config.keywords
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .sortedByDescending { it.length }
        .takeIf { it.isNotEmpty() }
        ?.joinToString("|") { Regex.escape(it) }
        ?.let { Regex("(?<![$LATIN])(?:$it)(?:e?s)?(?![$LATIN])", RegexOption.IGNORE_CASE) }

    fun extract(body: String, sender: String? = null): Extraction {
        if (sender != null && config.blockedSenders.any { it.isNotBlank() && sender.contains(it.trim(), ignoreCase = true) }) {
            return Extraction(null, Confidence.NONE, "The sender is on the blocked list")
        }

        for (rule in config.senderRules) {
            if (!rule.appliesTo(sender)) continue
            val code = rule.find(body) ?: continue
            return Extraction(code, Confidence.HIGH, "Matched the sender rule for \"${rule.sender}\"")
        }

        val keywords = keywordRegex?.findAll(body)
            ?.filterNot { NOT_AN_OTP_KEYWORD.containsMatchIn(body.substring(max(0, it.range.first - 15), it.range.first)) }
            ?.toList()
            .orEmpty()
        if (keywords.isEmpty()) {
            return Extraction(null, Confidence.NONE, "No keyword such as \"code\" or \"OTP\" found")
        }

        val excluded = excludedSpans(body)
        val promotion = PROMOTION.containsMatchIn(body)
        val scored = findCandidates(body).map { score(it, body, sender, keywords, excluded, promotion) }
        val kept = scored.filter { it.rejectedBecause == null }.sortedByDescending { it.score }
        val candidates = kept + scored.filter { it.rejectedBecause != null }

        val best = kept.firstOrNull()
            ?: return Extraction(null, Confidence.NONE, "Found a keyword, but no number that looks like a code", candidates)
        if (best.score < LOW_THRESHOLD) {
            return Extraction(null, Confidence.NONE, "Nothing scored the $LOW_THRESHOLD points needed to be a code", candidates)
        }

        val runnerUp = kept.firstOrNull { it.code != best.code }
        val tooClose = runnerUp != null && best.score - runnerUp.score < MIN_MARGIN
        return when {
            tooClose -> Extraction(
                best.code, Confidence.LOW,
                "${best.code} and ${runnerUp.code} scored too close to pick one", candidates,
            )
            best.score < HIGH_THRESHOLD -> Extraction(
                best.code, Confidence.LOW,
                "${best.code} scored ${best.score}, below the $HIGH_THRESHOLD needed to copy without asking", candidates,
            )
            else -> Extraction(best.code, Confidence.HIGH, "Picked ${best.code} with score ${best.score}", candidates)
        }
    }

    private enum class Kind { DIGITS, SPLIT, ALPHANUMERIC }

    private class Raw(val code: String, val start: Int, val end: Int, val kind: Kind, val rejectedBecause: String? = null)

    private fun findCandidates(body: String): List<Raw> {
        val raws = mutableListOf<Raw>()
        for (match in NUMBER_TOKEN.findAll(body)) {
            val token = match.value
            val digits = token.filter { it.isDigit() }
            val groups = token.split(TOKEN_SEPARATORS)
            val start = match.range.first
            val end = match.range.last + 1
            fun reject(reason: String) {
                raws += Raw(token, start, end, Kind.DIGITS, reason)
            }
            when {
                // Shorter numbers can't be codes and aren't worth listing.
                digits.length < 4 -> Unit
                groups.size == 1 && digits.length > 8 -> reject("too long, likely a phone or account number")
                groups.size == 1 -> raws += Raw(digits, start, end, Kind.DIGITS)
                ':' in token -> reject("looks like a time")
                '/' in token -> reject("looks like a date")
                '.' in token || ',' in token -> reject("looks like an amount or decimal number")
                groups.size == 2 && groups[0].length == groups[1].length && groups[0].length in 3..4 ->
                    raws += Raw(digits, start, end, Kind.SPLIT)
                else -> reject("looks like a phone number or date")
            }
        }
        for (match in SPACED_CODE.findAll(body)) {
            raws += Raw(match.groupValues[1] + match.groupValues[2], match.range.first, match.range.last + 1, Kind.SPLIT)
        }
        for (match in ALPHANUMERIC_CODE.findAll(body)) {
            raws += Raw(match.value, match.range.first, match.range.last + 1, Kind.ALPHANUMERIC)
        }
        return raws
    }

    private fun score(
        raw: Raw,
        body: String,
        sender: String?,
        keywords: List<MatchResult>,
        excluded: List<Pair<IntRange, String>>,
        promotion: Boolean,
    ): Candidate {
        val rejection = raw.rejectedBecause ?: contextRejection(raw, body, sender, excluded)
        if (rejection != null) return Candidate(raw.code, 0, emptyList(), rejection)

        var score = 0
        val notes = mutableListOf<String>()
        fun add(points: Int, why: String) {
            score += points
            notes += "${if (points >= 0) "+" else "−"}${abs(points)} $why"
        }

        when (raw.kind) {
            Kind.DIGITS -> if (raw.code.length == 6) add(30, "6 digits") else add(20, "${raw.code.length} digits")
            Kind.SPLIT -> add(25, "split code like 123-456")
            Kind.ALPHANUMERIC -> add(10, "letters and digits")
        }

        val nearest = keywords.minBy { distance(it.range, raw) }
        val distance = distance(nearest.range, raw)
        if (distance <= 20) add(30, "next to \"${nearest.value}\"") else if (distance <= 60) add(15, "near \"${nearest.value}\"")

        val before = body.substring(max(0, raw.start - 20), raw.start)
        val after = body.substring(raw.end, min(body.length, raw.end + 20))
        val leadIn = LEAD_IN.find(before)
        val followedBy = FOLLOWED_BY.find(after)
        when {
            leadIn != null -> add(25, "after \"${leadIn.value.trim()}\"")
            followedBy != null -> add(25, "followed by \"${followedBy.value.trim { it.isWhitespace() || it in ".,)" }}\"")
            else -> NEGATIVE_CONTEXT.find(body.substring(max(0, raw.start - 15), raw.start))
                ?.let { add(-30, "after \"${it.value}\"") }
        }

        if (raw.kind == Kind.DIGITS && raw.code.length == 4 && raw.code.toInt() in 1900..2099) add(-15, "looks like a year")
        if (promotion) add(-40, "the text reads like a promotion")

        return Candidate(raw.code, score, notes)
    }

    private fun contextRejection(raw: Raw, body: String, sender: String?, excluded: List<Pair<IntRange, String>>): String? {
        excluded.firstOrNull { (span, _) -> raw.start <= span.last && raw.end > span.first }?.let { return it.second }
        val before = body.substring(max(0, raw.start - 20), raw.start)
        val after = body.substring(raw.end, min(body.length, raw.end + 12))
        if (MONEY_BEFORE.containsMatchIn(before) || MONEY_AFTER.containsMatchIn(after)) return "looks like an amount of money"
        if (CARD_ENDING_BEFORE.containsMatchIn(before)) return "looks like the end of a card or account number"
        if (UNIT_AFTER.containsMatchIn(after)) return "a quantity, not a code"
        if (raw.kind == Kind.ALPHANUMERIC && MASKED_NUMBER.matches(raw.code)) return "looks like a masked card number"
        val senderDigits = sender?.filter { it.isDigit() }.orEmpty()
        if (senderDigits.length >= 4 && raw.code == senderDigits) return "the sender's own number"
        return null
    }

    private fun excludedSpans(body: String): List<Pair<IntRange, String>> =
        LINK.findAll(body).map { it.range to "inside a link" }.toList() +
            PHONE_PATTERNS.flatMap { pattern -> pattern.findAll(body).map { it.range to "looks like a phone number" } }

    private fun distance(keyword: IntRange, raw: Raw): Int = when {
        keyword.last < raw.start -> raw.start - keyword.last - 1
        keyword.first >= raw.end -> keyword.first - raw.end
        else -> 0
    }

    private companion object {
        const val HIGH_THRESHOLD = 50
        const val LOW_THRESHOLD = 30
        const val MIN_MARGIN = 15

        /** Latin letters, for word boundaries that still work next to Chinese text. */
        const val LATIN = "A-Za-z\\u00C0-\\u024F"

        /** Digits joined by `- . , / :`. Spaces are handled separately by [SPACED_CODE]. */
        val NUMBER_TOKEN = Regex("(?<![$LATIN\\d])\\d+(?:[-.,/:]\\d+)*(?![$LATIN\\d])")
        val TOKEN_SEPARATORS = Regex("[-.,/:]")

        /** Codes written as `123 456`. */
        val SPACED_CODE = Regex("(?<![$LATIN\\d])(\\d{3}) (\\d{3})(?![$LATIN\\d])")

        /** Upper-case codes such as `K7Q2XP`: 5-10 characters with at least one letter and one digit. */
        val ALPHANUMERIC_CODE = Regex("(?<![A-Za-z\\d])(?=[A-Z\\d]*\\d)(?=[A-Z\\d]*[A-Z])[A-Z\\d]{5,10}(?![A-Za-z\\d])")
        val MASKED_NUMBER = Regex("[X*]{2,}\\d+")

        /** "zip code", "promo code" and the like aren't verification keywords. */
        val NOT_AN_OTP_KEYWORD = Regex(
            "(?<![A-Za-z])(?:zip|postal|post|area|country|promo|promotion|coupon|discount|referral|invite|invitation|gift|voucher|tracking|qr|bar)\\s*$",
            RegexOption.IGNORE_CASE,
        )
        val PROMOTION = Regex(
            "(?<![A-Za-z])(?:promo|promotion|coupon|voucher|discount|sale)(?![A-Za-z])|%\\s*off(?![A-Za-z])|优惠|折扣",
            RegexOption.IGNORE_CASE,
        )

        /** Text right before a code: "code is", "code:", "Use", "验证码为"… */
        val LEAD_IN = Regex(
            "(?:(?<![A-Za-z])(?:is|are|use|enter|input|type|code|pin|otp|passcode)|[:：=是为為])[\\s#:：-]{0,3}$",
            RegexOption.IGNORE_CASE,
        )

        /** Text right after a code: "482913 is your code", "482913为您的验证码". */
        val FOLLOWED_BY = Regex(
            "^[\\s.,)]*(?:(?:is|are)\\s+(?:your|the|a|an)(?![A-Za-z])|[为是為]您)",
            RegexOption.IGNORE_CASE,
        )

        /** Words before a number that make it a reference, phone number or opt-out short code. */
        val NEGATIVE_CONTEXT = Regex(
            "(?<![A-Za-z])(?:ref|reference|order|invoice|tracking|transaction|txn|account|acct|a/c|card|booking|ticket|id|reply|call|text|dial|stop|no\\.)(?![A-Za-z])",
            RegexOption.IGNORE_CASE,
        )

        val MONEY_BEFORE = Regex(
            "(?:[\$€£¥₹₩]|(?<![A-Za-z])(?:usd|eur|gbp|cny|rmb|jpy|inr|aud|cad|hkd|sgd|rs\\.?))\\s*$",
            RegexOption.IGNORE_CASE,
        )
        val MONEY_AFTER = Regex("^\\s*(?:%|(?:usd|eur|gbp|dollars?|yuan|rmb)(?![A-Za-z])|[元円])", RegexOption.IGNORE_CASE)
        val CARD_ENDING_BEFORE = Regex(
            "(?:(?<![A-Za-z])(?:ending|ends)(?:\\s+(?:in|with))?|last\\s+(?:4|four)(?:\\s+digits)?|尾号|尾號|[*•·]{2,})[\\s:：#]*$",
            RegexOption.IGNORE_CASE,
        )
        val UNIT_AFTER = Regex(
            "^\\s*(?:min(?:ute)?s?|hours?|hrs?|secs?|seconds?|days?|[kmg]b|km|kg|points?|pts|miles?|分钟|分鐘|秒|小时|小時|天|个|個|次)(?![A-Za-z])",
            RegexOption.IGNORE_CASE,
        )

        val LINK = Regex("(?:https?://|www\\.)\\S+|[A-Za-z0-9.-]+\\.[A-Za-z]{2,}/\\S*", RegexOption.IGNORE_CASE)
        val PHONE_PATTERNS = listOf(
            // +1 800 555 0123, +86 138 0013 8000
            Regex("\\+\\d{1,3}[ .-]?\\(?\\d{1,4}\\)?(?:[ .-]?\\d{2,4}){2,4}"),
            // (800) 555-0123, 800-555-0123, 800 555 0123
            Regex("(?:\\(\\d{3}\\)\\s?|(?<!\\d)\\d{3}[ .-])\\d{3}[ .-]\\d{4}(?!\\d)"),
        )
    }
}
