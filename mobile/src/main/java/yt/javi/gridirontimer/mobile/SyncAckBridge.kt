package yt.javi.gridirontimer.mobile

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySync

/**
 * Seam for telling the watch which matches were merged (#103), so reconciliation logic can be unit
 * tested without Play Services. The payload is the [yt.javi.gridirontimer.presentation.viewmodel.
 * MatchSyncAck] encoding of the applied match ids.
 */
internal fun interface SyncAckBridge {
    fun send(payload: String)
}

/**
 * Real Data Layer ack: a retained data item on the ack path, mirroring the snapshot channel. Using
 * the same durable mechanism means an acknowledgement sent while the watch was disconnected is
 * redelivered on the next connection instead of being lost, and failures are swallowed — the watch
 * simply keeps the matches until the next acknowledged sync.
 */
internal object WearableSyncAckBridge {
    fun create(context: Context): SyncAckBridge = SyncAckBridge { payload ->
        runCatching {
            val client = Wearable.getDataClient(context.applicationContext)
            val request = PutDataRequest
                .create(MatchHistorySync.ACK_PATH)
                .setData(payload.toByteArray(Charsets.UTF_8))
            client.putDataItem(request).addOnFailureListener {
                // Swallowed on purpose: the next acknowledged sync resets the matches again.
            }
        }
    }
}