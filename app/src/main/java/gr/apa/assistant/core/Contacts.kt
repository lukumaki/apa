package gr.apa.assistant.core

import gr.apa.assistant.ava.Contact
import gr.apa.assistant.ava.SuperFuzzyContactMatcher

// Same thresholds as AVA's private MIN_CONFIDENCE and MIN_CONFIDENCE_GAP.
private const val MIN_SCORE = 0.4
private const val MAX_BEHIND_BEST = 0.10

sealed interface Match {
    data class One(val c: Contact) : Match
    data class Several(val all: List<Contact>) : Match
    data object None : Match
}

// Accents are stripped first, as parse() does; AVA alone mangles accented "άι" and "ΐ".
fun contact(name: String, number: String): Contact =
    Contact(name, number, SuperFuzzyContactMatcher.cleanTranscription(plain(name)))

class ContactBook(private val load: () -> List<Contact>) {
    fun find(name: String): Match {
        val contacts = load()
        // AVA's normalisation drops digits, so numeric names and numbers are matched exactly.
        val digits = name.replace(" ", "")
        if (digits.isNotEmpty() && digits.all { it.isDigit() }) {
            return contacts.firstOrNull {
                it.displayName.replace(" ", "") == digits || it.phoneNumber.replace(" ", "") == digits
            }?.let { Match.One(it) } ?: Match.None
        }
        SuperFuzzyContactMatcher.findBestMatch("κληση $name", contacts)?.let { return Match.One(it.contact) }
        // AVA's list is sorted best first and also holds unrelated names.
        val candidates = SuperFuzzyContactMatcher.getLastAmbiguousCandidates().orEmpty()
        val best = candidates.firstOrNull()?.confidence ?: return Match.None
        val close = candidates
            .filter { it.confidence >= MIN_SCORE && it.confidence >= best - MAX_BEHIND_BEST }
            .map { it.contact }
        return when (close.size) {
            0 -> Match.None
            1 -> Match.One(close[0])
            else -> Match.Several(close)
        }
    }
}
