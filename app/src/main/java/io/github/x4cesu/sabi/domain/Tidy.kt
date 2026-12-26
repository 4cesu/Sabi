package io.github.x4cesu.sabi.domain

const val MAX_ITEM = 500

/** Said between two things. "Tapos" is also "finished", as in "tapos na". "Next" and "pagkatapos" are left out, because "next book" and "pagkatapos kumain" are more common. */
private val BETWEEN = Regex(
    """\s+(?:(?:and|at|tas|tapos)\s+)?(?:""" +
        listOf(
            """(?<!\b(?:hindi|di)\s)(?<!\b(?:hindi|di)\spa\s)tapos(?!\s+(?:na|ko|mo|kong|mong|niya|nila|namin|natin|nito)\b)""",
            """(?:at\s*)?(?:saka|tsaka)(?!\s+na\b)""", """tas""", """then""", """after that""",
        ).joinToString("|") + """)(?=\s|$)\s*""",
    RegexOption.IGNORE_CASE,
)
/** The same words at the start of what was said after a pause. */
private val FIRST_BETWEEN = Regex("^${BETWEEN.pattern.removePrefix("""\s+""")}", RegexOption.IGNORE_CASE)

/** A comma or full stop, but not the one in 1,000 or 3.50 or p.m. */
private val PAUSE = Regex("""\s*(?:[;\n]+|,(?!\d)|(?<!\d),|!+(?=\s|$)|(?<!\b[A-Za-z])(?<!\b(?:mr|ms|dr|st|no|mrs|sta|sto|atty|engr|brgy|prof|jr|fr|gov|ave|blk))\.(?=\s|$))\s*""", RegexOption.IGNORE_CASE)
/** Kept, because it changes what the item means. */
private val QUESTION = Regex("""\?(?=\s|$)""")
private const val MARK = '\u0001'

private val FILLER = Regex("""^(?:(?:u+h*m+|u+h+|e+r+m+|e{2,}r+|h+m+|a+h+|ay|okay so|ok so)\b|ano(?=\s*,)|ano(?!\s+(?:ang|ba|na|yung|ung|iyong|mga|pa|nga|kaya|sa|raw|daw|bang|oras|pangalan|araw|petsa|number|address)\b)(?=\s+\S))[\s,]*""", RegexOption.IGNORE_CASE)
private val LEADING_AND = Regex("""^(?:and(?=\s)|at(?!\s+(?:\d|the|a|an|my|our|his|her|their|least|home|work|school|night|noon|midnight|lunch|dinner|once|first|last|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\b)(?=\s))\s+""", RegexOption.IGNORE_CASE)
/** "At" is Filipino for "and", but not in English. So nothing is split here until the user asks. */
private val MAYBE = Regex("""\s+(?:and|at|&)\s+""", RegexOption.IGNORE_CASE)

/** Turns one thing that was said or typed into separate items. An item is never empty. */
fun tidy(said: String): List<String> = said.replace(QUESTION, "?$MARK").split(PAUSE, MARK).flatMap { it.split(BETWEEN) }.map(::clean).filter(String::isNotEmpty).flatMap(::fit)

private fun String.split(pause: Regex, mark: Char) = split(mark).flatMap { it.split(pause) }

private fun clean(text: String): String {
    var now = text.trim()
    while (!NOISE.matches(now)) {
        val next = now.replace(FIRST_BETWEEN, "").replace(FILLER, "").replace(LEADING_AND, "").trim()
        if (next == now) return capital(now)
        now = next
    }
    return ""
}

/** Alone, these say nothing. */
private val NOISE = Regex("""(?:|u+h*m+|u+h+|e+r+m+|e{2,}r+|h+m+|a+h+|ay|ano|then|tapos|tas|saka|and|at|so|okay so|ok so)""", RegexOption.IGNORE_CASE)
private fun capital(text: String) = text.replaceFirstChar(Char::uppercaseChar)

/** Very long speech without a pause is cut between two words. */
fun fit(text: String): List<String> {
    if (text.length <= MAX_ITEM) return listOf(text)
    val space = text.lastIndexOf(' ', MAX_ITEM).takeIf { it > 0 } ?: MAX_ITEM
    return listOf(text.take(space)) + fit(text.drop(space).trim())
}

fun canSplit(text: String) = MAYBE.containsMatchIn(text)
fun splitAtAnd(text: String): List<String> = text.split(MAYBE).map { capital(it.trim()) }.filter(String::isNotEmpty)

/** For a plain note: one line for each thing that was said. */
fun asLine(said: String): List<String> = fit(capital(said.trim())).filter(String::isNotEmpty)
