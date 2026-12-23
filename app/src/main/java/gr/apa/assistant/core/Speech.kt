package gr.apa.assistant.core

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private val dayAndClock = DateTimeFormatter.ofPattern("d MMMM, HH:mm", Locale.forLanguageTag("el-GR"))

fun spokenClock(now: ZonedDateTime): String = now.format(clock)

// The date is said only when it is not today.
fun spokenTime(millis: Long, now: ZonedDateTime): String {
    val then = Instant.ofEpochMilli(millis).atZone(now.zone)
    return then.format(if (then.toLocalDate() == now.toLocalDate()) clock else dayAndClock)
}

private val longNumber = Regex("\\d{4,}")
private val link = Regex("(https?://|www\\.)\\S+", RegexOption.IGNORE_CASE)

// Codes and numbers are read digit by digit.
internal fun spaceDigits(text: String) = longNumber.replace(text) { it.value.toList().joinToString(" ") }

fun spokenCaller(c: Caller): String =
    c.name?.ifBlank { null } ?: spaceDigits(c.number).ifBlank { "άγνωστος αριθμός" }

// The remote help number as shown, group by group. Null if it is not a number.
fun spokenRemoteId(shown: String): String? {
    if (shown.count { it.isDigit() } < 9 || shown.any { !it.isDigit() && !it.isWhitespace() }) return null
    val said = shown.trim().split(Regex("\\s+")).joinToString(", ") { it.toList().joinToString(" ") }
    return "Ο αριθμός σύνδεσης είναι: $said."
}

// Links go first, so digits inside them are not left behind.
fun spokenSms(body: String): String = spaceDigits(link.replace(body, "σύνδεσμος"))
