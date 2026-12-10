package gr.apa.assistant.core

// One item of the setup check. ok: nothing to do. label: what is wrong, said and shown.
data class Check(val label: String, val ok: Boolean)

// Spoken summary: all fine, or the items that need fixing.
fun checkSummary(checks: List<Check>): String {
    val bad = checks.filterNot { it.ok }
    return if (bad.isEmpty()) "Όλοι οι έλεγχοι είναι εντάξει."
    else "Χρειάζεται διόρθωση: " + bad.joinToString(". ") { it.label }
}
