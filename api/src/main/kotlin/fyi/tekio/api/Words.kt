package fyi.tekio.api

import fyi.tekio.api.SignInProblem.Next
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

// The few sentences that depend on the phone's own clock, so the API cannot
// write them. Each is the web's, word for word (tekio.web, src/lib).

private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sept", "Oct", "Nov", "Dec")

/** Day first, the month as a word, the year only when it is another one:
 *  "8 Oct", "Wed 8 Oct", "3 Mar 2025". A chart's axis leaves the year out. */
fun dayInWords(day: LocalDate, today: LocalDate = Days.clock().toLocalDate(), weekday: Boolean = false, year: Boolean = true): String =
    (if (weekday) "${WEEKDAYS[day.dayOfWeek.value - 1]} " else "") +
        "${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}" +
        if (!year || day.year == today.year) "" else " ${day.year}"

/** A day among others: "Today", "Yesterday", "Tomorrow", else as
 *  [dayInWords] prints it. Inside a sentence the word is in lower case. */
fun dayAmongOthers(day: String, weekday: Boolean = false, midSentence: Boolean = false, today: LocalDate = Days.clock().toLocalDate()): String {
    val on = Days.parse(day)
    val word = when (ChronoUnit.DAYS.between(today, on)) {
        0L -> "Today"
        -1L -> "Yesterday"
        1L -> "Tomorrow"
        else -> return dayInWords(on, today, weekday)
    }
    return if (midSentence) word.lowercase() else word
}

/** A month's name on a chart's axis. */
fun monthInWords(day: LocalDate): String = MONTHS[day.monthValue - 1]

/** A number with no needless decimals: "18", "7.5". */
fun plain(n: Double): String = if (n % 1.0 == 0.0) n.toLong().toString() else n.toString()

/** A measurement to a tenth, whatever language the phone is in: "72.5". */
fun oneDecimal(n: Double): String = String.format(Locale.ROOT, "%.1f", n)

/** A number as it was typed, with a point or a comma, or null when it is not one. */
fun typed(text: String): Double? = text.trim().replace(',', '.').takeIf { NUMBER.matches(it) }?.toDouble()
private val NUMBER = Regex("-?(\\d+(\\.\\d*)?|\\.\\d+)")

/** "just now", "08:02", "yesterday 08:01" or "8 Oct": when Garmin last reached
 *  Tekiō (RFC 0110). */
fun syncWhen(finishedAt: String, now: ZonedDateTime = ZonedDateTime.now(), zone: ZoneId = now.zone): String {
    val at = Instant.parse(finishedAt).atZone(zone)
    if (Duration.between(at, now).seconds < 60) return "just now"
    val clock = String.format(Locale.ROOT, "%02d:%02d", at.hour, at.minute)
    return when (ChronoUnit.DAYS.between(at.toLocalDate(), now.toLocalDate())) {
        0L -> clock
        1L -> "yesterday $clock"
        else -> dayInWords(at.toLocalDate(), now.toLocalDate())
    }
}

/** The morning sync runs daily, so a day without one means it was missed. */
fun syncStale(finishedAt: String, now: Instant = Instant.now()): Boolean =
    Duration.between(Instant.parse(finishedAt), now) > Duration.ofHours(24)

/** A wait in words, rounded up so that it is never too short: "40 seconds",
 *  "12 minutes", "3 hours". */
fun waitFor(seconds: Int): String {
    val (n, unit) = when {
        seconds < 90 -> seconds to "second"
        seconds < 90 * 60 -> (seconds + 59) / 60 to "minute"
        else -> (seconds + 3599) / 3600 to "hour"
    }
    return "$n $unit${if (n == 1) "" else "s"}"
}

/** Where a device signed in and when it was last used: "Dublin IE · signed
 *  in 3 Dec · last used yesterday". */
fun Device.words(zone: ZoneId = ZoneId.systemDefault()): String {
    fun day(at: String) = dayAmongOthers(Instant.parse(at).atZone(zone).toLocalDate().toString(), midSentence = true)
    return listOfNotNull(place, "signed in ${day(signedInAt)}", if (thisOne) null else "last used ${day(lastSeenAt)}").joinToString(" · ")
}

/** When a passkey was added and last used: "added 3 Dec · last used yesterday". */
fun Passkey.words(zone: ZoneId = ZoneId.systemDefault()): String {
    fun day(at: String) = dayAmongOthers(Instant.parse(at).atZone(zone).toLocalDate().toString(), midSentence = true)
    return "added ${day(addedAt)} · ${lastUsedAt?.let { "last used ${day(it)}" } ?: "not used yet"}"
}

/** The phone's own no to a passkey. Closing its window is none. */
class PasskeyFault(val why: Why, cause: Throwable? = null) : Exception("The phone said no to a passkey: $why.", cause) {
    enum class Why {
        /** It holds one for this account already. */
        HasOne,

        /** It holds none for Tekiō. */
        HasNone,

        /** Tekiō does not know the key this build of the app is signed with. */
        NotThisApp,
        Other,
    }
}

/** Why the sign-in said no. `next` when the code in hand is worth nothing any
 *  more: ask for another one, or for another address. */
data class SignInProblem(val text: String, val next: Next? = null) {
    enum class Next { Code, Address }
}

// What it means that an address is taken, on each screen that asks for one.
const val TAKEN_SIGNING_IN = "An account moved away from this address in the last 7 days, so nobody else can use it yet. " +
    "If that was you, sign in with the new address. If it was not, use the link in the email we sent you."
const val TAKEN_MOVING = "Another account has that address, or had it in the last 7 days."
const val TAKEN_ALREADY = "That is your address already."

fun signInProblem(e: Throwable, taken: String): SignInProblem {
    val trouble = SignInProblem("Tekiō's server has a problem right now. It is not your connection. Try again later.")
    if (e is NoAnswer && e.reached) return trouble
    if (e is PasskeyFault) return SignInProblem(
        when (e.why) {
            PasskeyFault.Why.HasOne -> "This phone already has a passkey for your account."
            PasskeyFault.Why.HasNone -> "This phone has no passkey for Tekiō. Use a code from your email instead."
            PasskeyFault.Why.NotThisApp -> "Passkeys do not work in this version of the app. A code from your email still works."
            PasskeyFault.Why.Other -> "Your phone could not do that with a passkey. A code from your email still works."
        },
    )
    if (e !is Refused) return SignInProblem("No answer from the server. Check your connection and try again.")
    return when (e.code) {
        "EMAIL_NOT_VALID" -> SignInProblem("That is not a full email address.")
        "EMAIL_NOT_SENT" -> SignInProblem("The email could not be sent. Try again in a moment.")
        "EMAIL_TAKEN" -> SignInProblem(taken, Next.Address)
        "TOO_MANY_CODES" -> SignInProblem("You can ask for another code in ${waitFor(e.waitSeconds ?: 60)}.")
        "WRONG_CODE" -> when (val left = e.triesLeft ?: 0) {
            0 -> SignInProblem("That is not the code, and it was the last try. Ask for a new one.", Next.Code)
            else -> SignInProblem("That is not the code. $left ${if (left == 1) "try" else "tries"} left.")
        }
        "CODE_ENDED" -> SignInProblem("That code no longer works. Ask for a new one.", Next.Code)
        "PASSKEY_REFUSED" -> SignInProblem("That passkey was not accepted. Use a code from your email instead.")
        "TOO_MANY_PASSKEYS" -> SignInProblem("An account has ten passkeys at most. Remove one first.")
        "TOO_MANY_TRIES" -> SignInProblem("Too many tries. Use a code from your email, or wait ${waitFor(e.waitSeconds ?: 3600)}.")
        "NAME_NOT_VALID" -> SignInProblem("A name needs a letter or a number.")
        // A refusal that names no code carries its own words.
        null -> SignInProblem(e.reason)
        else -> trouble
    }
}
