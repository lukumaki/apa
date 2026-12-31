package gr.apa.assistant.ava

/**
 * Represents a phone contact with fuzzy matching support
 * 
 * @property displayName The contact's name as shown in the phone's contacts
 * @property phoneNumber The contact's phone number
 * @property normalizedName Phonetically normalized name for matching (lowercase, no accents, digraphs collapsed)
 */
data class Contact(
    val displayName: String,
    val phoneNumber: String,
    val normalizedName: String,
    val numbers: List<gr.apa.assistant.core.PhoneNumber> = emptyList(), // all of them; phoneNumber is the default one
)
