package app.kodopocket.domain

import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

/** How a document stands against its expiry date (SPEC §12). */
sealed interface Expiry {
    /** More than [SOON_DAYS] days left: [years], [months] and [days] of it. */
    data class Valid(val years: Int, val months: Int, val days: Int) : Expiry

    /** Valid for [days] more days (0 is the last day): shown in orange. */
    data class Soon(val days: Int) : Expiry

    /** Past its last day: shown in red. */
    data object Expired : Expiry

    companion object {
        /** Under this many days left the date turns orange. */
        const val SOON_DAYS = 60

        fun of(lastDay: LocalDate, today: LocalDate): Expiry {
            val days = ChronoUnit.DAYS.between(today, lastDay)
            return when {
                days < 0 -> Expired
                days < SOON_DAYS -> Soon(days.toInt())
                else -> Period.between(today, lastDay).let { Valid(it.years, it.months, it.days) }
            }
        }
    }
}
