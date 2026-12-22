package yt.javi.gridirontimer.presentation.viewmodel

/**
 * The outcome the official records for the try that follows a touchdown (#86). One tap captures
 * the game clock and period at the instant of the tap and links the result to the touchdown by id.
 * A miss stays visible in the history with zero points; [NONE] closes the scoring sequence without
 * an attempt and is never counted as a miss.
 */
internal enum class TryOutcome(val settingValue: String, val points: Int) {
    ONE("one", 1),
    TWO("two", 2),
    MISS("miss", 0),
    NONE("none", 0);

    companion object {
        /** The outcome stored under [EVENT_VALUE_TRY_OUTCOME], or null when missing or unknown. */
        fun fromValue(value: String?): TryOutcome? = entries.firstOrNull { it.settingValue == value }
    }
}

/** Key under which a TRY event stores its [TryOutcome]. */
internal const val EVENT_VALUE_TRY_OUTCOME = "tryOutcome"