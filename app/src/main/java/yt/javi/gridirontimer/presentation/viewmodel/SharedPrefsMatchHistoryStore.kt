package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import androidx.core.content.edit

/**
 * Persists match history to its own SharedPreferences store ("match_history_v1"), separate from the
 * active clock preferences. History is durable locally even if the companion is never installed and
 * the game is never synced. Serialization is shared with the phone side through [MatchHistoryJson].
 */
internal class SharedPrefsMatchHistoryStore(context: Context) : MatchHistoryStore {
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
        const val STORE_NAME = "match_history_v1"
        const val KEY = "history_v1"
    }
}