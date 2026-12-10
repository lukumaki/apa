package gr.apa.assistant.core

import gr.apa.assistant.ava.Contact

const val APA_OFF = "Ο βοηθός είναι κλειστός. Ζητήστε βοήθεια."

// One help contact: the person to call when help is needed.
const val HELPER_SLOTS = 1

// What to say about APA's health, null when all is well.
fun healthWarning(serviceRunning: Boolean, missingPermissions: List<String>): String? =
    if (serviceRunning && missingPermissions.isEmpty()) null else APA_OFF

private val separators = Regex("[ ()-]")

// The chosen helper numbers in slot order. Without a contact name the number stands for it,
// spoken digit by digit even if it was saved in groups.
fun helperContacts(numbers: List<String?>, nameFor: (String) -> String?): List<Contact> =
    numbers.filterNotNull().filter { it.isNotBlank() }.distinct()
        .map { contact(spokenCaller(Caller(nameFor(it), it.replace(separators, ""))), it) }
