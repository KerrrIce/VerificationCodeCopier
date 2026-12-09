package dev.lez.codecopier.core

/**
 * A pattern for one sender whose codes the general rules miss, written as
 * `SENDER => pattern`. The first `(...)` group is the code; without a group the whole match is.
 * `*` as SENDER applies the rule to every sender.
 */
class SenderRule(val sender: String, val pattern: Regex) {

    fun appliesTo(address: String?): Boolean =
        sender == ANY_SENDER || (address != null && address.contains(sender, ignoreCase = true))

    fun find(body: String): String? {
        val match = pattern.find(body) ?: return null
        val code = if (match.groups.size > 1) match.groups[1]?.value else match.value
        return code?.trim()?.takeIf { it.isNotEmpty() }
    }

    data class Parsed(val rules: List<SenderRule>, val errors: List<String>)

    companion object {
        const val SEPARATOR = "=>"
        const val ANY_SENDER = "*"

        /** Parses one rule per line, skipping blank lines and reporting bad ones by line number. */
        fun parse(text: String): Parsed {
            val rules = mutableListOf<SenderRule>()
            val errors = mutableListOf<String>()
            text.lines().forEachIndexed { index, rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty()) return@forEachIndexed
                val lineNumber = index + 1
                val separator = line.indexOf(SEPARATOR)
                if (separator < 0) {
                    errors += "Line $lineNumber: missing \"$SEPARATOR\" between sender and pattern"
                    return@forEachIndexed
                }
                val sender = line.substring(0, separator).trim()
                val pattern = line.substring(separator + SEPARATOR.length).trim()
                if (sender.isEmpty() || pattern.isEmpty()) {
                    errors += "Line $lineNumber: sender and pattern can't be empty"
                    return@forEachIndexed
                }
                try {
                    rules += SenderRule(sender, Regex(pattern, RegexOption.IGNORE_CASE))
                } catch (e: IllegalArgumentException) {
                    errors += "Line $lineNumber: invalid pattern (${e.message?.lineSequence()?.firstOrNull()})"
                }
            }
            return Parsed(rules, errors)
        }
    }
}
