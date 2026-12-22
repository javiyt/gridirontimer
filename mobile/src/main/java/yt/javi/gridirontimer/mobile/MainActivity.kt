package yt.javi.gridirontimer.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import yt.javi.gridirontimer.mobile.ui.MatchHistoryScreen

/**
 * Phone companion entry point (#88). Opens straight into the read-only match history mirror: the
 * sync controller is created once, subscribes to the watch data item, and the screen renders the
 * stored copy with the last successful sync time and a retry path.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        val sync = PhoneHistorySync(
            store = PhoneMatchHistoryStore(app),
            meta = PrefsSyncMetaStore(app),
            bridge = WearableHistoryBridge(app),
        )
        sync.start()
        setContent {
            val state by sync.state.collectAsState()
            MatchHistoryScreen(state = state, onRetry = sync::retry)
        }
    }
}