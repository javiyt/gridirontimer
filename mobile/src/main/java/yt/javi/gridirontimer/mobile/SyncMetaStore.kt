package yt.javi.gridirontimer.mobile

import android.content.Context
import androidx.core.content.edit

/** When the phone last stored a healthy snapshot from the watch. */
internal interface SyncMetaStore {
    /** Wall-clock instant of the last successful sync, or null when never synced. */
    fun lastSyncMs(): Long?

    fun recordSync(ms: Long)
}

/** Persists [SyncMetaStore] separately from the history so a sync never rewrites match records. */
internal class PrefsSyncMetaStore(context: Context) : SyncMetaStore {
    private val prefs =
        context.applicationContext.getSharedPreferences(META_STORE_NAME, Context.MODE_PRIVATE)

    override fun lastSyncMs(): Long? {
        val stored = prefs.getLong(KEY, NEVER_SYNCED)
        return if (stored == NEVER_SYNCED) null else stored
    }

    override fun recordSync(ms: Long) {
        prefs.edit { putLong(KEY, ms) }
    }

    private companion object {
        const val META_STORE_NAME = "phone_sync_meta_v1"
        const val KEY = "lastSyncMs"
        const val NEVER_SYNCED = -1L
    }
}