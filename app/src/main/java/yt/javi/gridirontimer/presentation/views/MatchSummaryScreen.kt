package yt.javi.gridirontimer.presentation.views

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import yt.javi.gridirontimer.R
import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TEAM
import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TRY_OUTCOME
import yt.javi.gridirontimer.presentation.viewmodel.MatchEvent
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventStatus
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.TimerUtils
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutController
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutTeam
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownController
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownRules
import yt.javi.gridirontimer.presentation.viewmodel.TryOutcome

/**
 * Compact match summary for the watch (#87): Home/Away points, timeouts used this half and in
 * total, and the recent-first event timeline with period, game time, team and entry details.
 * Incomplete (pending) entries are tagged so they are easy to find. Tapping an entry opens an
 * inline correction panel: a timeout's team, a touchdown's team and jersey, a try's outcome, and
 * voiding with confirmation — a touchdown void names its linked try in the confirmation. Every
 * correction goes through the durable event store with its revisions (#83), preserves the original
 * captured times and never replays clock actions: the clocks are untouched while the summary is
 * open and closing it leaves every clock state exactly as it was.
 */
@Composable
internal fun MatchSummaryScreen(
    history: MatchHistoryRepository,
    matchId: String,
    isFlagMode: Boolean,
    timeoutController: TimeoutController,
    touchdownController: TouchdownController,
    onBack: () -> Unit,
) {
    // Reading both revisions subscribes to every recorded correction so the derived totals and the
    // timeline recompute immediately (#83).
    timeoutController.revision
    touchdownController.revision
    val events = remember(matchId, timeoutController.revision, touchdownController.revision) {
        history.eventsFor(matchId).sortedByDescending { it.sequence }
    }
    var editingId by remember(matchId) { mutableStateOf<String?>(null) }
    var voidConfirmId by remember(matchId) { mutableStateOf<String?>(null) }
    val editing = events.firstOrNull { it.id == editingId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (editing == null) {
            Text(
                text = stringResource(R.string.match_summary_title),
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colors.secondary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            SummaryScores(touchdownController)
            Spacer(modifier = Modifier.height(6.dp))
            SummaryTimeouts(timeoutController)
            Spacer(modifier = Modifier.height(8.dp))
            events.forEach { event ->
                SummaryEventRow(
                    event = event,
                    isFlagMode = isFlagMode,
                    onClick = {
                        voidConfirmId = null
                        editingId = event.id
                    }
                )
            }
        } else {
            SummaryEditPanel(
                event = editing,
                isFlagMode = isFlagMode,
                timeoutController = timeoutController,
                touchdownController = touchdownController,
                voidConfirmed = voidConfirmId == editing.id,
                onVoidClick = { voidConfirmId = editing.id },
                onVoidConfirm = {
                    when (editing.kind) {
                        MatchEventKind.TOUCHDOWN -> touchdownController.voidTouchdown(editing.id)
                        MatchEventKind.TRY -> touchdownController.voidTry(editing.id)
                        MatchEventKind.TIMEOUT -> timeoutController.voidRecorded(editing.id)
                    }
                    voidConfirmId = null
                    editingId = null
                },
                onVoidCancel = { voidConfirmId = null }
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (editing == null) {
            Button(onClick = onBack, colors = ButtonDefaults.secondaryButtonColors()) {
                Text(text = stringResource(R.string.match_summary_back))
            }
        } else {
            Button(onClick = { editingId = null }, colors = ButtonDefaults.secondaryButtonColors()) {
                Text(text = stringResource(R.string.correction_done))
            }
        }
    }
}

/** Home/Away points derived from the counted events, each counted exactly once (#85, #86). */
@Composable
private fun SummaryScores(touchdownController: TouchdownController) {
    val scoreStyle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "${stringResource(R.string.timeout_home)}  ${touchdownController.scoreFor(TimeoutTeam.HOME)}",
            style = scoreStyle
        )
        Text(
            text = "${stringResource(R.string.timeout_away)}  ${touchdownController.scoreFor(TimeoutTeam.AWAY)}",
            style = scoreStyle
        )
    }
}

/** Timeouts used this half and in total per team, derived from the event store (#84). */
@Composable
private fun SummaryTimeouts(timeoutController: TimeoutController) {
    TimeoutTeam.entries.forEach { team ->
        val usage = timeoutController.usageFor(team)
        Text(
            text = stringResource(
                R.string.match_summary_timeouts,
                teamLabel(team),
                usage.used,
                usage.allowance,
                timeoutController.totalUsed(team)
            ),
            style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colors.onSurface)
        )
    }
}

/** One timeline entry: details with team on top, period and captured game time below (#87). */
@Composable
private fun SummaryEventRow(
    event: MatchEvent,
    isFlagMode: Boolean,
    onClick: () -> Unit,
) {
    val voided = event.status == MatchEventStatus.VOIDED
    val color = if (voided) {
        MaterialTheme.colors.onSurface.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colors.onSurface
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = eventSummaryLabel(event),
            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
        )
        Text(
            text = eventSummaryDetail(event, isFlagMode),
            style = TextStyle(fontSize = 10.sp, color = color)
        )
    }
}

/** Inline correction panel for one entry: team, jersey or outcome controls plus void (#87). */
@Composable
private fun SummaryEditPanel(
    event: MatchEvent,
    isFlagMode: Boolean,
    timeoutController: TimeoutController,
    touchdownController: TouchdownController,
    voidConfirmed: Boolean,
    onVoidClick: () -> Unit,
    onVoidConfirm: () -> Unit,
    onVoidCancel: () -> Unit,
) {
    Text(
        text = eventSummaryLabel(event),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)
    )
    Text(
        text = eventSummaryDetail(event, isFlagMode),
        style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colors.secondary)
    )
    Spacer(modifier = Modifier.height(6.dp))
    if (voidConfirmed) {
        // A touchdown void names its linked try so the official confirms the whole sequence.
        val question = if (event.kind == MatchEventKind.TOUCHDOWN) {
            stringResource(R.string.match_summary_void_touchdown)
        } else {
            stringResource(R.string.match_summary_void_event)
        }
        Text(
            text = question,
            style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colors.error)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.Center) {
            Button(onClick = onVoidConfirm, colors = ButtonDefaults.secondaryButtonColors()) {
                Text(text = stringResource(R.string.match_summary_void), fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = onVoidCancel, colors = ButtonDefaults.secondaryButtonColors()) {
                Text(text = stringResource(R.string.match_summary_void_keep), fontSize = 12.sp)
            }
        }
    } else {
        when (event.kind) {
            MatchEventKind.TIMEOUT -> {
                val current = TimeoutTeam.fromValue(event.values[EVENT_VALUE_TEAM])
                TeamToggleRow(selected = current) { team ->
                    timeoutController.reassign(event.id, team)
                }
                Spacer(modifier = Modifier.height(8.dp))
                VoidButton(onVoidClick)
            }
            MatchEventKind.TOUCHDOWN -> {
                var team by remember(event.id) {
                    mutableStateOf(
                        TimeoutTeam.fromValue(event.values[EVENT_VALUE_TEAM]) ?: TimeoutTeam.HOME
                    )
                }
                var jersey by remember(event.id) {
                    mutableStateOf(
                        TouchdownRules.jerseyFromValue(event.values[TouchdownRules.EVENT_VALUE_JERSEY])
                            ?: 0
                    )
                }
                TeamToggleRow(selected = team) { team = it }
                Spacer(modifier = Modifier.height(6.dp))
                JerseyStepper(jersey = jersey, onChange = { jersey = it })
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.Center) {
                    Button(
                        onClick = { touchdownController.updateTouchdown(event.id, team, jersey) },
                        colors = ButtonDefaults.primaryButtonColors()
                    ) {
                        Text(
                            text = if (event.status == MatchEventStatus.PENDING) {
                                stringResource(R.string.touchdown_confirm)
                            } else {
                                stringResource(R.string.match_summary_apply)
                            },
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    VoidButton(onVoidClick)
                }
            }
            MatchEventKind.TRY -> {
                val current = TryOutcome.fromValue(event.values[EVENT_VALUE_TRY_OUTCOME])
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.Center) {
                        OutcomeButton(TryOutcome.ONE, current) {
                            touchdownController.updateTryOutcome(event.id, it)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutcomeButton(TryOutcome.TWO, current) {
                            touchdownController.updateTryOutcome(event.id, it)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.Center) {
                        OutcomeButton(TryOutcome.MISS, current) {
                            touchdownController.updateTryOutcome(event.id, it)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutcomeButton(TryOutcome.NONE, current) {
                            touchdownController.updateTryOutcome(event.id, it)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                VoidButton(onVoidClick)
            }
        }
    }
}

/** Home/Away toggle applied immediately; the event store moves the counts exactly once (#87). */
@Composable
private fun TeamToggleRow(selected: TimeoutTeam?, onSelect: (TimeoutTeam) -> Unit) {
    Row(horizontalArrangement = Arrangement.Center) {
        TimeoutTeam.entries.forEach { team ->
            TeamToggleButton(
                label = teamLabel(team),
                selected = selected == team,
                onClick = { onSelect(team) }
            )
            if (team != TimeoutTeam.entries.last()) {
                Spacer(modifier = Modifier.width(8.dp))
            }
        }
    }
}

/** Try outcome buttons: correcting +1 to +2 adds exactly one point (#86, #87). */
@Composable
private fun OutcomeButton(
    outcome: TryOutcome,
    selected: TryOutcome?,
    onSelect: (TryOutcome) -> Unit,
) {
    TeamToggleButton(
        label = stringResource(
            when (outcome) {
                TryOutcome.ONE -> R.string.try_one
                TryOutcome.TWO -> R.string.try_two
                TryOutcome.MISS -> R.string.try_missed
                TryOutcome.NONE -> R.string.try_no_attempt
            }
        ),
        selected = selected == outcome,
        onClick = { onSelect(outcome) }
    )
}

@Composable
private fun JerseyStepper(jersey: Int, onChange: (Int) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = { onChange((jersey - 1).coerceAtLeast(0)) },
            modifier = Modifier.width(44.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = "−", fontSize = 16.sp)
        }
        Text(
            text = stringResource(R.string.touchdown_jersey, jersey),
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier.width(84.dp),
            textAlign = TextAlign.Center
        )
        Button(
            onClick = { onChange(jersey + 1) },
            modifier = Modifier.width(44.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = "+", fontSize = 16.sp)
        }
    }
}

@Composable
private fun VoidButton(onClick: () -> Unit) {
    Button(onClick = onClick, colors = ButtonDefaults.secondaryButtonColors()) {
        Text(text = stringResource(R.string.match_summary_void), fontSize = 12.sp)
    }
}

/** "Home"/"Away" label for a team. */
@Composable
private fun teamLabel(team: TimeoutTeam): String = stringResource(
    if (team == TimeoutTeam.HOME) R.string.timeout_home else R.string.timeout_away
)

/**
 * The entry's details: kind (TD with jersey, try outcome, timeout), team and a pending/voided tag
 * so incomplete entries are easy to find (#87).
 */
@Composable
private fun eventSummaryLabel(event: MatchEvent): String {
    val team = TimeoutTeam.fromValue(event.values[EVENT_VALUE_TEAM])?.let { teamLabel(it) }
        ?: stringResource(R.string.match_summary_unassigned)
    val detail = when (event.kind) {
        MatchEventKind.TIMEOUT -> stringResource(R.string.timeout)
        MatchEventKind.TOUCHDOWN -> {
            val jersey = TouchdownRules.jerseyFromValue(
                event.values[TouchdownRules.EVENT_VALUE_JERSEY]
            )
            if (jersey != null && jersey > 0) {
                "${stringResource(R.string.touchdown)} #$jersey"
            } else {
                stringResource(R.string.touchdown)
            }
        }
        MatchEventKind.TRY -> when (
            TryOutcome.fromValue(event.values[EVENT_VALUE_TRY_OUTCOME])
        ) {
            TryOutcome.ONE -> stringResource(R.string.try_one)
            TryOutcome.TWO -> stringResource(R.string.try_two)
            TryOutcome.MISS -> stringResource(R.string.try_missed)
            TryOutcome.NONE, null -> stringResource(R.string.try_no_attempt)
        }
    }
    val tag = when (event.status) {
        MatchEventStatus.PENDING -> " · " + stringResource(R.string.match_summary_tag_pending)
        MatchEventStatus.VOIDED -> " · " + stringResource(R.string.match_summary_tag_voided)
        else -> ""
    }
    return "$detail · $team$tag"
}

/** Period and captured game time; the original times are never altered by corrections (#87). */
@Composable
private fun eventSummaryDetail(event: MatchEvent, isFlagMode: Boolean): String {
    val period = if (isFlagMode) {
        stringResource(R.string.match_summary_period_flag, event.period)
    } else {
        stringResource(R.string.quarter, event.period)
    }
    return "$period  ${TimerUtils.formatTime(event.gameClockMs)}"
}