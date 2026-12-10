package gr.apa.assistant.core

private const val LINE_PAUSE_MS = 700L
private const val PARAGRAPH_PAUSE_MS = 1400L

data class SpeechPart(val text: String, val pauseAfterMs: Long)

// A line break in what APA says is a pause: short for one, long for an empty line.
fun speechParts(text: String): List<SpeechPart> {
    val pieces = Regex("([^\n]+)(\n*)").findAll(text).filter { it.groupValues[1].isNotBlank() }.toList()
    if (pieces.isEmpty()) return listOf(SpeechPart(text, 0))
    return pieces.mapIndexed { i, m ->
        val pause = when {
            i == pieces.lastIndex -> 0
            m.groupValues[2].length > 1 -> PARAGRAPH_PAUSE_MS
            else -> LINE_PAUSE_MS
        }
        SpeechPart(m.groupValues[1], pause)
    }
}
