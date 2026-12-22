package yt.javi.gridirontimer.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import yt.javi.gridirontimer.mobile.ui.MatchDetailScreen
import yt.javi.gridirontimer.mobile.ui.MatchHistoryScreen

/**
 * Phone companion entry point (#88, browsed per #89). Opens straight into the read-only match
 * history mirror: the sync controller is created once, subscribes to the watch data item, and the
 * screen renders the stored copy with the last successful sync time and a retry path. Opening a
 * match shows its detail; nothing here can affect the watch timers.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        val sync = PhoneHistorySync(
            store = PhoneMatchHistoryStore(app),
            meta = PrefsSyncMetaStore(app),
            bridge = WearableHistoryBridge(app),
            ack = WearableSyncAckBridge.create(app),
        )
        sync.start()
        setContent {
            val state by sync.state.collectAsState()
            var selectedMatchId by rememberSaveable { mutableStateOf<String?>(null) }
            val selected = state.snapshot.matches.firstOrNull { it.id == selectedMatchId }
            if (selected == null) {
                MatchHistoryScreen(
                    state = state,
                    onRetry = sync::retry,
                    onOpenMatch = { selectedMatchId = it },
                )
            } else {
                MatchDetailScreen(
                    match = selected,
                    events = state.snapshot.events.filter { it.matchId == selected.id },
                    onBack = { selectedMatchId = null },
                )
            }
        }
    }
}