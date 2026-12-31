package gr.apa.assistant.core

import gr.apa.assistant.ava.Contact
import gr.apa.assistant.ava.SuperFuzzyContactMatcher
import gr.apa.assistant.dialDigits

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

data class PhoneNumber(val label: String, val number: String)

// One row of Android's phone table; type is Phone.TYPE.
data class PhoneRow(val id: Long, val name: String, val number: String, val type: Int)

private val FAX_TYPES = setOf(4, 5, 13)

private fun label(type: Int) = when (type) {
    2, 17 -> "κινητό"
    1 -> "σπίτι"
    3, 10 -> "εργασία"
    else -> "άλλο"
}

// One contact per person, so their numbers never look like namesakes. The first row is the default number.
fun grouped(rows: List<PhoneRow>): List<Contact> = rows.groupBy { it.id }.values.map { own ->
    val voice = own.filterNot { it.type in FAX_TYPES }.ifEmpty { own }.distinctBy { dialDigits(it.number) }
    contact(voice[0].name, voice[0].number).copy(numbers = voice.map { PhoneNumber(label(it.type), it.number) })
}

class ContactBook(private val load: () -> List<Contact>) {
    // The exact name only: a missing emergency contact must never turn into somebody with a similar name.
    fun named(name: String): Contact? = load().firstOrNull { plain(it.displayName) == plain(name) }

    fun find(name: String): Match {
        val contacts = load()
        // AVA's normalisation drops digits, so numeric names and numbers are matched exactly.
        val digits = name.replace(" ", "")
        if (digits.isNotEmpty() && digits.all { it.isDigit() }) {
            fun same(s: String) = s.replace(" ", "") == digits
            contacts.firstOrNull { same(it.displayName) }?.let { return Match.One(it) }
            // A spoken number is dialled as said: which of the person's numbers is not asked.
            for (c in contacts) {
                val n = (listOf(c.phoneNumber) + c.numbers.map { it.number }).firstOrNull(::same) ?: continue
                return Match.One(c.copy(phoneNumber = n, numbers = emptyList()))
            }
            return Match.None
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
