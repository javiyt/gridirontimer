package yt.javi.gridirontimer.presentation.sync

import android.content.Context
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryJson
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySync

/**
 * Wires [MatchHistoryPublisher] to the Wear OS Data Layer (#88). The serialized snapshot travels as
 * the raw bytes of a single retained data item: the platform keeps data items per node and
 * redelivers the current one on connection, so a paired phone receives the latest history —
 * including games recorded while the phone was out of range, or before the companion was ever
 * installed. Publishing is fire-and-forget: failures are swallowed rather than retried in a loop,
 * and the clock path is never held waiting for device discovery, transfer or acknowledgement.
 */
internal object WearableMatchHistoryPublisher {
    fun create(context: Context, repository: MatchHistoryRepository): MatchHistoryPublisher =
        MatchHistoryPublisher(repository) { payload ->
            runCatching {
                val client = Wearable.getDataClient(context.applicationContext)
                val request = PutDataRequest
                    .create(MatchHistorySync.DATA_ITEM_PATH)
                    .setData(payload.toByteArray(Charsets.UTF_8))
                client.putDataItem(request).addOnFailureListener {
                    // Swallowed on purpose: the next history change republishes the latest state.
                }
            }
        }
}