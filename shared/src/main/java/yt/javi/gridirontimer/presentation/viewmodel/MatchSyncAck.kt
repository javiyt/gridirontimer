package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Wire format for the sync acknowledgement (#103): after the phone merges a published snapshot it
 * sends back the ids it applied, as one id per line. The watch resets exactly those completed
 * matches; unsynced and still-active matches are kept. Blank entries are ignored so a truncated or
 * partially written payload never resets anything by accident.
 */
object MatchSyncAck {

    /** Encodes [ids] as a newline-separated payload. Blank ids are dropped. */
    fun encode(ids: List<String>): String =
        ids.filter { it.isNotBlank() }.joinToString("\n")

    /** Decodes a newline-separated payload; null or blank text yields an empty list. */
    fun decode(text: String?): List<String> =
        text?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}