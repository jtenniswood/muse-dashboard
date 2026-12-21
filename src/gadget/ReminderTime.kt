package ai.portal.heymuse

import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs

/** Resolve shorthand once, then calculate relative labels from the fixed due date. */
object ReminderTime {
    private val dayPart = Regex(" (morning|afternoon|evening|night)$")
    private val date = Regex("([0-9]{1,2}) ([a-z]+)(?: ([0-9]{4}))?")
    private val clock = Regex("(?:^| (?:at )?)([0-9]{1,2})(?::([0-9]{2}))? ?(am|pm)?$")
    private val relative = Regex("in ([0-9]{1,4}) (minutes?|mins?|hours?|hrs?|days?|weeks?)")
    private val words = Locale.ENGLISH

    @JvmStatic fun resolve(raw: String, now: ZonedDateTime): String? {
        val value = raw.trim().lowercase(words).replace(Regex("[, ]+"), " ")
        if (value.isEmpty()) return null
        try {
            if (value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) return LocalDate.parse(value).toString()
            if (value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}[t ].+"))) {
                val parsed = DateTimeFormatter.ISO_DATE_TIME.parse(value.uppercase(words).replace(' ', 'T'))
                return LocalDateTime.from(parsed).atZone(
                    if (parsed.isSupported(java.time.temporal.ChronoField.OFFSET_SECONDS))
                        ZoneOffset.from(parsed) else now.zone
                ).toInstant().toString()
            }
            relative.matchEntire(value)?.let {
                val count = it.groupValues[1].toLong()
                return when (it.groupValues[2].first()) {
                    'm' -> now.plusMinutes(count).toInstant().toString()
                    'h' -> now.plusHours(count).toInstant().toString()
                    'd' -> now.toLocalDate().plusDays(count).toString()
                    else -> now.toLocalDate().plusWeeks(count).toString()
                }
            }
            val today = now.toLocalDate()
            val part = dayPart.find(value)?.value ?: if (value == "tonight") " evening" else ""
            val time = clock.find(value)?.takeIf { it.groupValues[2] != "" || it.groupValues[3] != "" }
            val day = value.removeSuffix(part).removeSuffix(time?.value.orEmpty())
            val due = when (day) {
                "today", "tonight", "" -> today
                "tomorrow" -> today.plusDays(1)
                "yesterday" -> today.minusDays(1)
                else -> {
                    val weekday = DayOfWeek.values().find {
                        it.name.lowercase(words) == day || it.name.take(3).lowercase(words) == day
                    }
                    if (weekday != null) today.with(TemporalAdjusters.nextOrSame(weekday))
                    else {
                        val match = date.matchEntire(day) ?: return null
                        val month = Month.values().find {
                            val label = match.groupValues[2]
                            it.name.lowercase(words) == label || it.name.take(3).lowercase(words) == label
                        } ?: return null
                        val year = match.groupValues[3].toIntOrNull()
                        val d = LocalDate.of(year ?: today.year, month, match.groupValues[1].toInt())
                        if (year == null && d < today) d.plusYears(1) else d
                    }
                }
            }
            if (time == null) return due.toString() + part
            var hour = time.groupValues[1].toInt()
            val meridiem = time.groupValues[3]
            if (meridiem.isNotEmpty()) {
                if (hour !in 1..12) return null
                hour = hour % 12 + if (meridiem == "pm") 12 else 0
            }
            return due.atTime(hour, time.groupValues[2].toIntOrNull() ?: 0).atZone(now.zone).toInstant().toString()
        } catch (_: DateTimeException) { return null }
    }

    private fun amount(n: Long, unit: String) = "$n $unit" + if (n == 1L) "" else "s"

    @JvmStatic fun label(value: String, now: ZonedDateTime): String {
        try {
            val part = dayPart.find(value)?.value.orEmpty()
            val date = if (value.endsWith("Z")) {
                val due = Instant.parse(value)
                val seconds = Duration.between(now.toInstant(), due).seconds
                val minutes = (abs(seconds) + 30) / 60
                if (minutes == 0L) return "Now"
                if (minutes < 1440) {
                    val text = when {
                        minutes < 60 -> amount(minutes, "minute")
                        minutes % 60 == 0L -> amount(minutes / 60, "hour")
                        else -> "${minutes / 60} hr ${minutes % 60} min"
                    }
                    return if (seconds < 0) "$text ago" else "In $text"
                }
                due.atZone(now.zone).toLocalDate()
            } else LocalDate.parse(value.removeSuffix(part))
            val days = ChronoUnit.DAYS.between(now.toLocalDate(), date)
            return when (days) {
                0L -> if (part.isEmpty()) "Today" else "This$part"
                1L -> "Tomorrow$part"
                -1L -> "Yesterday$part"
                else -> (if (days > 0) "In $days days" else "${-days} days ago") +
                    if (part.isEmpty()) "" else " ·$part"
            }
        } catch (_: DateTimeException) { return value }
    }
}
