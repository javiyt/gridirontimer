package yt.javi.gridirontimer.presentation.viewmodel

import org.json.JSONArray
import org.json.JSONObject

/**
 * The wire and persistence format of the match history contract (#88). The watch publishes it as a
 * durable Wear OS data item and the phone stores its read-only copy in this exact shape, so both
 * sides parse a snapshot with identical rules: stable ids, per-event revisions, statuses and the
 * optional team/jersey/try values carried in [MatchEvent.values].
 */
object MatchHistoryJson {

    fun serialize(snapshot: MatchHistorySnapshot): String {
        val matches = JSONArray()
        snapshot.matches.forEach { match ->
            matches.put(
                JSONObject()
                    .put("id", match.id)
                    .put("mode", match.mode.name)
                    .put("startedAt", match.startedAtMs)
                    .put("periodCount", match.periodCount)
                    .put("completed", match.completed)
                    .put("timeoutsPerHalf", match.timeoutsPerHalf)
            )
        }
        val events = JSONArray()
        snapshot.events.forEach { event ->
            val values = JSONObject()
            event.values.forEach { (key, value) -> values.put(key, value) }
            events.put(
                JSONObject()
                    .put("id", event.id)
                    .put("matchId", event.matchId)
                    .put("sequence", event.sequence)
                    .put("kind", event.kind.name)
                    .put("period", event.period)
                    .put("gameClockMs", event.gameClockMs)
                    .put("clockRunning", event.clockRunning)
                    .put("capturedAt", event.capturedAtMs)
                    .put("status", event.status.name)
                    .put("revision", event.revision)
                    .put("values", values)
                    .put("reference", event.referenceEventId ?: JSONObject.NULL)
            )
        }
        return JSONObject()
            .put("matches", matches)
            .put("events", events)
            .toString()
    }

    /**
     * Parses a snapshot, skipping entries whose enum or required field cannot be read so a partially
     * corrupt payload never takes down the receiving side. Never throws.
     */
    fun parse(raw: String?): MatchHistorySnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val matches = mutableListOf<MatchRecord>()
            val matchesJson = root.optJSONArray("matches") ?: JSONArray()
            for (i in 0 until matchesJson.length()) {
                val obj = matchesJson.optJSONObject(i) ?: continue
                val mode = parseEnum<MatchMode>(obj.optString("mode")) ?: continue
                matches.add(
                    MatchRecord(
                        id = obj.optString("id"),
                        mode = mode,
                        startedAtMs = obj.optLong("startedAt"),
                        periodCount = obj.optInt("periodCount"),
                        completed = obj.optBoolean("completed"),
                        // Records saved before per-half allowances existed fall back to the default.
                        timeoutsPerHalf = obj.optInt("timeoutsPerHalf", DEFAULT_TIMEOUTS_PER_HALF),
                    )
                )
            }
            val events = mutableListOf<MatchEvent>()
            val eventsJson = root.optJSONArray("events") ?: JSONArray()
            for (i in 0 until eventsJson.length()) {
                val obj = eventsJson.optJSONObject(i) ?: continue
                val kind = parseEnum<MatchEventKind>(obj.optString("kind")) ?: continue
                val status = parseEnum<MatchEventStatus>(obj.optString("status")) ?: continue
                val valuesJson = obj.optJSONObject("values") ?: JSONObject()
                val values = buildMap {
                    val keys = valuesJson.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        put(key, valuesJson.optString(key))
                    }
                }
                val reference = if (obj.isNull("reference")) null else obj.optString("reference").takeIf { it.isNotEmpty() }
                events.add(
                    MatchEvent(
                        id = obj.optString("id"),
                        matchId = obj.optString("matchId"),
                        sequence = obj.optInt("sequence"),
                        kind = kind,
                        period = obj.optInt("period"),
                        gameClockMs = obj.optLong("gameClockMs"),
                        clockRunning = obj.optBoolean("clockRunning"),
                        capturedAtMs = obj.optLong("capturedAt"),
                        status = status,
                        revision = obj.optInt("revision"),
                        values = values,
                        referenceEventId = reference,
                    )
                )
            }
            MatchHistorySnapshot(matches, events)
        }.getOrNull()
    }

    private inline fun <reified T : Enum<T>> parseEnum(name: String?): T? =
        name?.takeIf { it.isNotEmpty() }?.let { runCatching { enumValueOf<T>(it) }.getOrNull() }
}