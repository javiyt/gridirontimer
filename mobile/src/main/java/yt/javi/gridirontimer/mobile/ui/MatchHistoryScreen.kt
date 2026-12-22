package yt.javi.gridirontimer.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import yt.javi.gridirontimer.mobile.PhoneHistoryState
import yt.javi.gridirontimer.mobile.R
import yt.javi.gridirontimer.presentation.viewmodel.MatchEvent
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventStatus
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.MatchRecord
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutCounts
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutTeam
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownRules

/**
 * Read-only mirror of the watch match history (#88). Scores and timeout counts are derived from the
 * merged event store — never from counters — so pending entries never count, corrections and voids
 * move totals exactly once, and a replayed older payload cannot duplicate anything.
 */
@Composable
internal fun MatchHistoryScreen(state: PhoneHistoryState, onRetry: () -> Unit) {
    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.match_history_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            SyncStatusRow(
                lastSyncMs = state.lastSyncMs,
                syncFailed = state.syncFailed,
                onRetry = onRetry,
            )
            val matches = state.snapshot.matches.sortedByDescending { it.startedAtMs }
            if (matches.isEmpty()) {
                Text(
                    stringResource(R.string.no_matches_synced),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                matches.forEach { match ->
                    MatchCard(match, state.snapshot.events.filter { it.matchId == match.id })
                }
            }
        }
    }
}

@Composable
private fun SyncStatusRow(lastSyncMs: Long?, syncFailed: Boolean, onRetry: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val status = when {
            syncFailed -> stringResource(R.string.sync_failed)
            lastSyncMs == null -> stringResource(R.string.sync_never)
            else -> stringResource(R.string.sync_last, formatDateTime(lastSyncMs))
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.sync_retry))
        }
    }
}

@Composable
private fun MatchCard(match: MatchRecord, events: List<MatchEvent>) {
    val homeScore = TouchdownRules.scoreFor(TimeoutTeam.HOME, events)
    val awayScore = TouchdownRules.scoreFor(TimeoutTeam.AWAY, events)
    val homeTimeouts = TimeoutCounts.totalUsed(TimeoutTeam.HOME, events)
    val awayTimeouts = TimeoutCounts.totalUsed(TimeoutTeam.AWAY, events)
    val pending = events.count { it.status == MatchEventStatus.PENDING }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDateTime(match.startedAtMs), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(
                        if (match.completed) R.string.match_archived else R.string.match_active
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                stringResource(if (match.mode == MatchMode.FLAG) R.string.mode_flag else R.string.mode_tackle),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(
                    R.string.score_line,
                    stringResource(R.string.team_home),
                    homeScore,
                    awayScore,
                    stringResource(R.string.team_away),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.timeouts_line, homeTimeouts, awayTimeouts),
                style = MaterialTheme.typography.bodySmall,
            )
            if (pending > 0) {
                Text(
                    stringResource(R.string.pending_note, pending),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun formatDateTime(ms: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))