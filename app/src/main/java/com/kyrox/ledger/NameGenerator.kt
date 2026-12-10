package com.kyrox.ledger

// ---------------------------------------------------------------------------------------------
// Name ideas for a new account, built from the email: the part before the @ is split into
// likely words, so the name tells you which email it belongs to. "davidjsingleton@gmail.com"
// gives "David Singleton", "David S." and "D. Singleton". Demo mode has its own names
// (DemoData.kt) and does not use this file.
// ---------------------------------------------------------------------------------------------

/** Common first names, used to find where a run-together address ("davidjsingleton") splits. */
private val FIRST_NAMES: Set<String> = (
    "abel abebe abigail adam adrian aiden alan alberto alejandro alemu alex alexander alexandra alice alicia " +
    "almaz amanda amanuel amber amy andrea andrew angela anna anne anthony aster austin barbara ben benjamin " +
    "bereket bethlehem betelhem bezawit birtukan biruk blen brandon brian bruce caleb carlos carol caroline " +
    "catherine charles charlie chris christian christina christopher claire daniel daniela dagmawi dave david " +
    "dawit deborah dennis diana diego donald dorothy douglas dylan eden edward elena elias elijah elizabeth " +
    "emily emma eric erica ethan eugene eva evan eyob fasil feven firaol frank gabriel gary genet george grace " +
    "gregory habtamu hana hanna hannah harold hayden heather helen henok henry hiwot ian isaac isabella jack " +
    "jacob jake james jamie jane janet jason jeff jeffrey jennifer jeremy jessica jesse joan joe joel john " +
    "jonathan jordan jose joseph joshua juan judith julia julie justin kaleb karen kate katherine kathleen " +
    "kebron keith kelly ken kenneth kevin kidus kim kyle larry laura lauren lemlem liam lidya liya linda lisa " +
    "louis lucas lucy luis luke maria marie mark martin mary matthew megan mekdes melissa meron michael michelle " +
    "mikias mike nahom natalie natnael nathan nicholas nicole noah olivia oscar pamela patricia patrick paul " +
    "peter philip rachel rahel ralph randy raymond rebecca richard robel robert roger ronald rose roy ruth " +
    "ryan samuel sandra sara sarah saron scott sean selam selamawit senait sharon simon sophia stephanie " +
    "stephen steve steven surafel susan tadesse tamara taylor teresa theodore thomas tigist timothy tom " +
    "tsion tyler victoria vincent walter wendy william yared yohannes yonas zachary zelalem zewditu"
    ).split(' ').toSet()

/** Two-letter starts that are real sounds at the start of a word, so the first letter is not an initial. */
private val WORD_ONSETS = setOf(
    "bl", "br", "ch", "cl", "cr", "dr", "fl", "fr", "gl", "gr", "kn", "ph", "pl", "pr", "sc", "sh", "sk",
    "sl", "sm", "sn", "sp", "st", "sw", "th", "tr", "tw", "wh", "wr",
    "ts", "ng", "kh", "gh", "zh", "dz", "ny", "mb", "nd"
)

private fun isVowel(c: Char) = c in "aeiou"
private fun hasVowel(s: String) = s.any { it in "aeiouy" }

private fun capitalized(s: String) = s.lowercase().replaceFirstChar { it.uppercase() }

/** A single letter followed by a consonant that cannot start a word looks like an initial ("js…", "ds…"). */
private fun startsWithInitial(s: String) =
    s.length >= 2 && !isVowel(s[1]) && s.take(2) !in WORD_ONSETS

/**
 * Splits one run of letters ("davidjsingleton") into words. A known first name is matched from the
 * left, a single letter after it is dropped as a middle initial, and the rest is the last name. With no
 * known first name, a leading initial is split off ("dsing" gives "d", "sing"); otherwise one word.
 */
private fun splitLetters(run: String): List<String> {
    if (run.length < 4) return listOf(run)
    for (len in run.length - 4 downTo 3) {
        if (run.take(len) !in FIRST_NAMES) continue
        val rest = run.drop(len)
        if (!hasVowel(rest)) continue
        val last = if (rest.length >= 5 && startsWithInitial(rest)) rest.drop(1) else rest
        return listOf(run.take(len), last)
    }
    if (run in FIRST_NAMES) return listOf(run)
    return if (startsWithInitial(run)) listOf(run.take(1), run.drop(1)) else listOf(run)
}

/**
 * Up to [max] name ideas for [email], none matching [taken] (compared with [nameKey]), so every idea
 * shown can be used as is. Empty until the email has a part before an @.
 *
 * Numbers are left out. They come back only when the name cannot stand without them: an address
 * that is a single word ("jan2873456") also gets that word with its number, and if every plain idea is
 * already used, the same ideas are offered with the number added.
 */
fun nameIdeasFromEmail(email: String, taken: Collection<String>, max: Int = 4): List<String> {
    val trimmed = email.trim()
    val at = trimmed.indexOf('@')
    if (at <= 0) return emptyList()
    val local = trimmed.substring(0, at).substringBefore('+').lowercase()

    val pieces = Regex("\\p{L}+").findAll(local).map { it.value }.toList()
    if (pieces.isEmpty()) return emptyList()
    val digits = Regex("\\d+").findAll(local).lastOrNull()?.value.orEmpty()

    val words = if (pieces.size == 1) splitLetters(pieces[0]) else pieces
    // Anything between the first and last word (a middle name or initial) is dropped.
    val first = words.first()
    val last = if (words.size >= 2) words.last() else null

    val plain: List<String> = when {
        last == null -> listOf(capitalized(first))
        first.length == 1 && last.length == 1 -> listOf("${first.uppercase()}. ${last.uppercase()}.")
        first.length == 1 -> listOf("${first.uppercase()}. ${capitalized(last)}", capitalized(last))
        last.length == 1 -> listOf("${capitalized(first)} ${last.uppercase()}.")
        else -> listOf(
            "${capitalized(first)} ${capitalized(last)}",
            "${capitalized(first)} ${last.first().uppercase()}.",
            "${first.first().uppercase()}. ${capitalized(last)}"
        )
    }

    val used = taken.mapTo(HashSet()) { nameKey(it) }
    fun usable(list: List<String>) = list.distinctBy { nameKey(it) }.filter { nameKey(it) !in used }

    var ideas = usable(plain)
    if (digits.isNotEmpty()) {
        if (last == null) ideas = usable(ideas + "${capitalized(first)} $digits")
        else if (ideas.isEmpty()) ideas = usable(plain.take(2).map { "$it $digits" })
    }
    return ideas.take(max)
}
