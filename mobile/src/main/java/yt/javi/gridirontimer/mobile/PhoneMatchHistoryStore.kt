package yt.javi.gridirontimer.mobile

import android.content.Context
import androidx.core.content.edit
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryJson
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySnapshot
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryStore

/**
 * The phone's read-only local copy of the watch match history (#88). Stored in its own
 * SharedPreferences store so a sync failure or reinstall can never touch the watch records, and
 * serialized with the shared [MatchHistoryJson] contract so both sides parse identically.
 */
internal class PhoneMatchHistoryStore(context: Context) : MatchHistoryStore {
    private val prefs =
        context.applicationContext.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE)

    override fun load(): MatchHistorySnapshot {
        val raw = prefs.getString(KEY, null) ?: return MatchHistorySnapshot()
        return MatchHistoryJson.parse(raw) ?: MatchHistorySnapshot()
    }

    override fun save(snapshot: MatchHistorySnapshot) {
        prefs.edit { putString(KEY, MatchHistoryJson.serialize(snapshot)) }
    }

    private companion object {
        const val STORE_NAME = "phone_match_history_v1"
        const val KEY = "history_v1"
    }
}