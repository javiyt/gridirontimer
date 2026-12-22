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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import yt.javi.gridirontimer.mobile.GameClockFormat
import yt.javi.gridirontimer.mobile.MatchDetailModel
import yt.javi.gridirontimer.mobile.PhoneHistoryState
import yt.javi.gridirontimer.mobile.R
import yt.javi.gridirontimer.mobile.TimelineKindFilter
import yt.javi.gridirontimer.mobile.TimelineTeamFilter
import yt.javi.gridirontimer.presentation.viewmodel.MatchEvent
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventStatus
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.MatchRecord
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutCounts
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutTeam
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownRules
import yt.javi.gridirontimer.presentation.viewmodel.TryOutcome

/**
 * Read-only mirror of the watch match history (#88, browsed per #89). Scores and timeout counts are
 * derived from the merged event store — never from counters — so pending entries never count,
 * corrections and voids move totals exactly once, and a replayed older payload cannot duplicate
 * anything. Nothing on this screen can affect the watch timers: it only reads the local copy.
 */
@Composable
internal fun MatchHistoryScreen(
    state: PhoneHistoryState,
    onRetry: () -> Unit,
    onOpenMatch: (String) -> Unit,
) {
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
            when {
                // No data and no successful sync yet: the phone is simply waiting for the watch.
                matches.isEmpty() && state.lastSyncMs == null -> Text(
                    stringResource(R.string.phone_waiting_sync),
                    style = MaterialTheme.typography.bodyMedium,
                )
                // A sync happened but the watch had no games: the empty history is real.
                matches.isEmpty() -> Text(
                    stringResource(R.string.no_matches_synced),
                    style = MaterialTheme.typography.bodyMedium,
                )
                else -> {
                    if (state.syncFailed) {
                        Text(
                            stringResource(R.string.sync_cached_note),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    matches.forEach { match ->
                        MatchCard(
                            match = match,
                            events = state.snapshot.events.filter { it.matchId == match.id },
                            onOpen = { onOpenMatch(match.id) },
                        )
                    }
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
private fun MatchCard(match: MatchRecord, events: List<MatchEvent>, onOpen: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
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
            SummaryLines(match, events)
        }
    }
}

/** Score, timeouts and pending note shared by the list card and the detail header. */
@Composable
private fun SummaryLines(match: MatchRecord, events: List<MatchEvent>) {
    val homeScore = TouchdownRules.scoreFor(TimeoutTeam.HOME, events)
    val awayScore = TouchdownRules.scoreFor(TimeoutTeam.AWAY, events)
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
    val homeTimeouts = TimeoutCounts.totalUsed(TimeoutTeam.HOME, events)
    val awayTimeouts = TimeoutCounts.totalUsed(TimeoutTeam.AWAY, events)
    Text(
        stringResource(R.string.timeouts_line, homeTimeouts, awayTimeouts),
        style = MaterialTheme.typography.bodySmall,
    )
    val pending = events.count { it.status == MatchEventStatus.PENDING }
    if (pending > 0) {
        Text(
            stringResource(R.string.pending_note, pending),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * Match detail (#89): recorded points per team, timeouts per half and total, and the chronological
 * timeline grouped by period with team, event type, TD jersey and linked try outcomes. Team and
 * event-type filters narrow the timeline only; the totals above always include every recorded event.
 */
@Composable
internal fun MatchDetailScreen(
    match: MatchRecord,
    events: List<MatchEvent>,
    onBack: () -> Unit,
) {
    var teamFilter by remember { mutableStateOf(TimelineTeamFilter.ALL) }
    var kindFilter by remember { mutableStateOf(TimelineKindFilter.ALL) }

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = onBack) {
                Text(stringResource(R.string.back_to_history))
            }
            Text(formatDateTime(match.startedAtMs), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(
                    if (match.completed) R.string.match_archived else R.string.match_active
                ) + " · " + stringResource(
                    if (match.mode == MatchMode.FLAG) R.string.mode_flag else R.string.mode_tackle
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            SummaryLines(match, events)
            TeamTimeoutsBlock(match, events)

            Text(stringResource(R.string.filter_team_label), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimelineTeamFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = teamFilter == filter,
                        onClick = { teamFilter = filter },
                        label = { Text(stringResource(filter.teamLabelRes())) },
                    )
                }
            }
            Text(stringResource(R.string.filter_kind_label), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimelineKindFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = kindFilter == filter,
                        onClick = { kindFilter = filter },
                        label = { Text(stringResource(filter.kindLabelRes())) },
                    )
                }
            }
            Text(
                stringResource(R.string.filter_totals_note),
                style = MaterialTheme.typography.bodySmall,
            )

            val visible = MatchDetailModel.filter(events, events, teamFilter, kindFilter)
            MatchDetailModel.groupedByPeriod(visible, match.mode).forEach { (period, periodEvents) ->
                Text(
                    stringResource(periodLabelRes(match.mode, period)),
                    style = MaterialTheme.typography.titleSmall,
                )
                periodEvents.forEach { event ->
                    TimelineRow(event, events)
                }
            }
        }
    }
}

@Composable
private fun TeamTimeoutsBlock(match: MatchRecord, events: List<MatchEvent>) {
    listOf(TimeoutTeam.HOME, TimeoutTeam.AWAY).forEach { team ->
        val halves = MatchDetailModel.timeoutsByHalf(team, events, match.mode, match.timeoutsPerHalf)
        val total = TimeoutCounts.totalUsed(team, events)
        Text(
            stringResource(teamLabelRes(team)) + ": " + stringResource(
                if (match.mode == MatchMode.FLAG) R.string.timeouts_flag_line else R.string.timeouts_tackle_line,
                halves[0],
                halves[1],
                total,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun TimelineRow(event: MatchEvent, allEvents: List<MatchEvent>) {
    val linked = event.kind == MatchEventKind.TRY && event.referenceEventId != null
    val indent = if (linked) 24.dp else 0.dp
    Row(
        modifier = Modifier.padding(start = indent),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(GameClockFormat.format(event.gameClockMs), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(teamLabelRes(MatchDetailModel.teamOf(event, allEvents))),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(eventDetailLabel(event), style = MaterialTheme.typography.bodyMedium)
        StatusTag(event.status)
    }
}

@Composable
private fun StatusTag(status: MatchEventStatus) {
    val res = when (status) {
        MatchEventStatus.PENDING -> R.string.tag_pending
        MatchEventStatus.VOIDED -> R.string.tag_voided
        MatchEventStatus.CORRECTED -> R.string.tag_corrected
        MatchEventStatus.CONFIRMED -> null
    } ?: return
    Text(stringResource(res), style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun eventDetailLabel(event: MatchEvent): String = when (event.kind) {
    MatchEventKind.TIMEOUT -> stringResource(R.string.event_timeout)
    MatchEventKind.TOUCHDOWN -> {
        val jersey = event.values[TouchdownRules.EVENT_VALUE_JERSEY]
        if (jersey == null) {
            stringResource(R.string.event_touchdown)
        } else {
            stringResource(R.string.event_touchdown_jersey, jersey)
        }
    }
    MatchEventKind.TRY -> {
        val outcome = MatchDetailModel.outcomeOf(event)
        val outcomeRes = when (outcome) {
            TryOutcome.ONE -> R.string.outcome_one
            TryOutcome.TWO -> R.string.outcome_two
            TryOutcome.MISS -> R.string.outcome_missed
            TryOutcome.NONE -> R.string.outcome_none
            null -> R.string.event_try
        }
        stringResource(outcomeRes)
    }
}

private fun TimelineTeamFilter.teamLabelRes(): Int = when (this) {
    TimelineTeamFilter.ALL -> R.string.filter_all
    TimelineTeamFilter.HOME -> R.string.team_home
    TimelineTeamFilter.AWAY -> R.string.team_away
}

private fun TimelineKindFilter.kindLabelRes(): Int = when (this) {
    TimelineKindFilter.ALL -> R.string.filter_all
    TimelineKindFilter.TIMEOUT -> R.string.filter_timeouts
    TimelineKindFilter.TOUCHDOWN -> R.string.filter_touchdowns
    TimelineKindFilter.TRY -> R.string.filter_tries
}

private fun teamLabelRes(team: TimeoutTeam?): Int = when (team) {
    TimeoutTeam.HOME -> R.string.team_home
    TimeoutTeam.AWAY -> R.string.team_away
    null -> R.string.team_unassigned
}

private fun periodLabelRes(mode: MatchMode, period: Int): Int = when (mode) {
    MatchMode.FLAG -> when (period) {
        1 -> R.string.period_h1
        else -> R.string.period_h2
    }
    MatchMode.TACKLE -> when (period) {
        1 -> R.string.period_q1
        2 -> R.string.period_q2
        3 -> R.string.period_q3
        else -> R.string.period_q4
    }
}

private fun formatDateTime(ms: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))