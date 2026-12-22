package yt.javi.gridirontimer.presentation.sync

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.Wearable
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySync

/**
 * Listens for the phone's sync acknowledgement (#103) on the Data Layer. The ack travels as a
 * retained data item like the snapshot itself, so an acknowledgement sent while the watch was
 * disconnected is redelivered on the next connection instead of being lost. Handling never blocks
 * or fails the timer: a failing listener is skipped and the next publish republishes the state.
 */
internal object WearableSyncAckReceiver {
    fun start(context: Context, repository: MatchHistoryRepository) {
        runCatching {
            val handler = MatchSyncAckHandler(repository)
            val client = Wearable.getDataClient(context.applicationContext)
            val listener = DataClient.OnDataChangedListener { buffer ->
                runCatching {
                    for (i in 0 until buffer.count) {
                        val item = buffer.get(i).dataItem ?: continue
                        if (item.uri != Uri.parse(MatchHistorySync.ACK_PATH)) continue
                        val data = item.data ?: continue
                        handler.onPayload(data.toString(Charsets.UTF_8))
                    }
                }
            }
            client.addListener(listener, Uri.parse(MatchHistorySync.ACK_PATH), DataClient.FILTER_LITERAL)
        }
    }
}