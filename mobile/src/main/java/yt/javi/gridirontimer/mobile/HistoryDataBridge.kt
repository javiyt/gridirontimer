package yt.javi.gridirontimer.mobile

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.Wearable
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySync

/**
 * Thin seam between the phone sync logic and the Wear OS Data Layer (#88), so reconciliation can be
 * unit tested without Play Services. [attach] registers for the match history data item; the
 * platform retains data items and redelivers the current one on connection, which is exactly how a
 * late-installed companion imports games retained on the watch.
 */
internal interface HistoryDataBridge {
    fun attach(onPayload: (String?) -> Unit)
    fun detach()
}

/**
 * Real Data Layer bridge. The watch publishes the serialized snapshot as the raw bytes of a single
 * retained data item. Listener registration and removal are best effort: when Play Services is
 * unavailable the sync simply stays idle and the UI retry path re-attaches later. Never polls and
 * never prompts repeatedly — retained items are re-delivered by the platform on reconnection.
 */
internal class WearableHistoryBridge(private val context: Context) : HistoryDataBridge {
    private var listener: DataClient.OnDataChangedListener? = null

    override fun attach(onPayload: (String?) -> Unit) {
        detach()
        val client = runCatching { Wearable.getDataClient(context.applicationContext) }.getOrNull()
            ?: return
        val registered = DataClient.OnDataChangedListener { buffer ->
            for (i in 0 until buffer.count) {
                val bytes = buffer.get(i).dataItem?.data ?: continue
                onPayload(bytes.toString(Charsets.UTF_8))
            }
        }
        runCatching {
            client.addListener(
                registered,
                Uri.parse(MatchHistorySync.DATA_ITEM_PATH),
                DataClient.FILTER_LITERAL,
            )
            listener = registered
        }
    }

    override fun detach() {
        val registered = listener ?: return
        listener = null
        val client = runCatching { Wearable.getDataClient(context.applicationContext) }.getOrNull()
            ?: return
        runCatching { client.removeListener(registered) }
    }
}