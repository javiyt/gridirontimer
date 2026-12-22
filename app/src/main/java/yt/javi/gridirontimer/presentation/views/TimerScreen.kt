package yt.javi.gridirontimer.presentation.views

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.tooling.preview.devices.WearDevices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import yt.javi.gridirontimer.R
import yt.javi.gridirontimer.presentation.theme.GridironTimerTheme
import yt.javi.gridirontimer.presentation.theme.backgroundGradientBrush
import yt.javi.gridirontimer.presentation.theme.animatedValue
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings
import yt.javi.gridirontimer.presentation.viewmodel.PlayClockViewModel
import yt.javi.gridirontimer.presentation.viewmodel.PresetLayout
import yt.javi.gridirontimer.presentation.viewmodel.SecondaryClockKind
import yt.javi.gridirontimer.presentation.viewmodel.TimerConfig
import yt.javi.gridirontimer.presentation.viewmodel.TimerConfigs
import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TEAM
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutController
import yt.javi.gridirontimer.presentation.viewmodel.TryOutcome
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutTeam
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutUsage
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownController
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutViewModel
import yt.javi.gridirontimer.presentation.viewmodel.TimerState
import yt.javi.gridirontimer.presentation.viewmodel.TimerUtils
import yt.javi.gridirontimer.presentation.viewmodel.TimerViewModel

data class TimerScreenViewModels(
    val gameClockViewModel: TimerViewModel,
    val playClockViewModel: PlayClockViewModel,
    val sevenSecondClockViewModel: PlayClockViewModel,
    val timeoutViewModel: TimeoutViewModel,
    val halftimeViewModel: TimerViewModel = TimerViewModel(),
    val period: StateFlow<Int> = MutableStateFlow(1),
)

data class GameAndPlayClockScreenState(
    val gameClockRemaining: Long,
    val gameClockState: TimerState,
    val gameClockViewModel: TimerViewModel,
    val playClockViewModel: PlayClockViewModel,
    val playClockState: TimerState,
    val playClockRemaining: Long,
    val timeoutViewModel: TimeoutViewModel
)

data class StemHandlerCallbacks(
    val onPrimaryChange: (((() -> Unit)?) -> Unit)? = null,
    val onPrimaryDoubleChange: (((() -> Unit)?) -> Unit)? = null,
    val onPrimaryTripleChange: (((() -> Unit)?) -> Unit)? = null,
    val onPrimaryLongChange: (((() -> Unit)?) -> Unit)? = null,
    // Rotary crown / bezel scroll deltas, delivered when the device emits them.
    val onRotaryChange: (((Float) -> Unit)?) -> Unit = {},
)

data class GameAndPlayClockScreenCallbacks(
    val startFlagPlayClock25: () -> Unit,
    val startSevenSecondClock: () -> Unit,
    val resetFlagTimers: () -> Unit
)

private enum class FlagActiveButton {
    NONE,
    TWENTY_FIVE,
    SEVEN
}

@Composable
internal fun TimerScreen(
    duration: Long,
    isFlagMode: Boolean,
    timerConfig: TimerConfig = TimerConfigs.Default,
    viewModels: TimerScreenViewModels,
    isAmbientMode: Boolean = false,
    timeoutController: TimeoutController? = null,
    touchdownController: TouchdownController? = null,
    stemHandlerCallbacks: StemHandlerCallbacks = StemHandlerCallbacks(),
    onStartHalftime: () -> Unit = {},
    onSkipHalftime: () -> Unit = {},
    onOpenMatchSummary: (() -> Unit)? = null,
    layout: PresetLayout = AppTimerSettings.currentLayout(),
) {
    val gameClockState by viewModels.gameClockViewModel.state.collectAsState()
    val gameClockRemaining by viewModels.gameClockViewModel.time.collectAsState()
    val playClockState by viewModels.playClockViewModel.state.collectAsState()
    val playClockRemaining by viewModels.playClockViewModel.time.collectAsState()
    val playClockPresetDuration by viewModels.playClockViewModel.presetDuration.collectAsState()
    val sevenSecondClockState by viewModels.sevenSecondClockViewModel.state.collectAsState()
    val sevenSecondClockRemaining by viewModels.sevenSecondClockViewModel.time.collectAsState()
    val timeoutState by viewModels.timeoutViewModel.state.collectAsState()
    val timeoutTimeRemaining by viewModels.timeoutViewModel.time.collectAsState()
    val halftimeState by viewModels.halftimeViewModel.state.collectAsState()
    val halftimeRemaining by viewModels.halftimeViewModel.time.collectAsState()
    val period by viewModels.period.collectAsState()

    // Reading the revision subscribes to touchdown draft changes so the entry screen opens and
    // closes on record/confirm/cancel (#85).
    touchdownController?.revision

    // Manual clock correction screen, opened by a long press on a paused game clock.
    var showCorrection by remember { mutableStateOf(false) }
    LaunchedEffect(gameClockState) {
        if (showCorrection && gameClockState != TimerState.Paused) showCorrection = false
    }

    val inHalftime = halftimeState is TimerState.Running || halftimeState is TimerState.Paused
    // The period before the break is over but the break clock has not started: the official
    // decides whether to open the break (long press) or skip it straight to the next period.
    val halftimePending = gameClockState is TimerState.Finished &&
        halftimeState is TimerState.Idle &&
        period == if (isFlagMode) 1 else 2
    val periodLabel = when {
        inHalftime -> stringResource(R.string.halftime)
        isFlagMode -> if (period == 1) stringResource(R.string.first_half) else stringResource(R.string.second_half)
        else -> stringResource(R.string.quarter, period)
    }
    // During halftime the big clock shows the halftime countdown and long-press controls it.
    val displayRemaining = if (inHalftime) halftimeRemaining else gameClockRemaining
    val displayState = if (inHalftime) halftimeState else gameClockState
    val displayViewModel = if (inHalftime) viewModels.halftimeViewModel else viewModels.gameClockViewModel
    val displayDuration = if (inHalftime) timerConfig.halftimeDurationMs else duration

    val activePlayClockState = resolveActivePlayClockState(isFlagMode, sevenSecondClockState, playClockState)
    val activePlayClockRemaining = resolveActivePlayClockRemaining(isFlagMode, sevenSecondClockState, sevenSecondClockRemaining, playClockRemaining)
    val flagActiveButton = resolveFlagActiveButton(sevenSecondClockState, playClockState)
    val resetFlagTimers by rememberUpdatedState(newValue = {
        viewModels.playClockViewModel.stopAndReset(timerConfig.flagPlayClockMs)
        viewModels.sevenSecondClockViewModel.stopAndReset(timerConfig.flagSevenSecondMs)
    })
    val startFlagPlayClock25 by rememberUpdatedState(newValue = {
        viewModels.sevenSecondClockViewModel.stopAndReset(timerConfig.flagSevenSecondMs)
        viewModels.playClockViewModel.startTimer(timerConfig.flagPlayClockMs)
    })
    val startSevenSecondClock by rememberUpdatedState(newValue = {
        viewModels.playClockViewModel.stopAndReset(timerConfig.flagPlayClockMs)
        viewModels.sevenSecondClockViewModel.startTimer(timerConfig.flagSevenSecondMs)
    })
    val stemPrimaryAction by rememberUpdatedState(newValue = {
        handleStemPrimaryAction(
            timeoutState,
            gameClockState,
            inHalftime,
            halftimePending,
            isFlagMode,
            timerConfig,
            layout,
            activePlayClockState,
            sevenSecondClockState,
            viewModels,
            duration,
            onStartHalftime
        )
    })
    val stemPrimaryDoubleAction by rememberUpdatedState(newValue = {
        handleStemPrimaryDoubleAction(
            timeoutState,
            gameClockState,
            isFlagMode,
            viewModels,
            startFlagPlayClock25,
            timerConfig
        )
    })
    val stemPrimaryTripleAction by rememberUpdatedState(newValue = {
        handleStemPrimaryTripleAction(
            timeoutState,
            gameClockState,
            isFlagMode,
            viewModels,
            timerConfig
        )
    })
    val stemPrimaryLongAction by rememberUpdatedState(newValue = {
        handleStemPrimaryLongAction(
            timeoutState,
            gameClockState,
            isFlagMode,
            viewModels,
            timerConfig
        )
    })

    DisposableEffect(stemHandlerCallbacks.onPrimaryChange) {
        stemHandlerCallbacks.onPrimaryChange?.invoke { stemPrimaryAction() }
        onDispose { stemHandlerCallbacks.onPrimaryChange?.invoke(null) }
    }
    DisposableEffect(stemHandlerCallbacks.onPrimaryDoubleChange) {
        stemHandlerCallbacks.onPrimaryDoubleChange?.invoke { stemPrimaryDoubleAction() }
        onDispose { stemHandlerCallbacks.onPrimaryDoubleChange?.invoke(null) }
    }
    DisposableEffect(stemHandlerCallbacks.onPrimaryTripleChange) {
        stemHandlerCallbacks.onPrimaryTripleChange?.invoke { stemPrimaryTripleAction() }
        onDispose { stemHandlerCallbacks.onPrimaryTripleChange?.invoke(null) }
    }
    DisposableEffect(stemHandlerCallbacks.onPrimaryLongChange) {
        stemHandlerCallbacks.onPrimaryLongChange?.invoke { stemPrimaryLongAction() }
        onDispose { stemHandlerCallbacks.onPrimaryLongChange?.invoke(null) }
    }
    val rotaryScrollAction by rememberUpdatedState(newValue = { delta: Float ->
        // One notch = one second while the correction screen is open.
        if (showCorrection) {
            viewModels.gameClockViewModel.adjustTime(if (delta > 0) 1_000L else -1_000L)
        }
    })
    DisposableEffect(stemHandlerCallbacks.onRotaryChange) {
        stemHandlerCallbacks.onRotaryChange { delta -> rotaryScrollAction(delta) }
        onDispose { stemHandlerCallbacks.onRotaryChange(null) }
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        val bg = if (isAmbientMode) {
            Brush.linearGradient(colors = listOf(Color.Black, Color.Black))
        } else {
            backgroundGradientBrush(Color(0xFF132033))
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (showCorrection && !isAmbientMode) {
                    ClockCorrectionScreen(
                        gameClockViewModel = viewModels.gameClockViewModel,
                        periodLabel = periodLabel,
                        onDone = { showCorrection = false }
                    )
                } else if (timeoutState !in listOf(TimerState.Running, TimerState.Paused)) {
                    if (!isAmbientMode && touchdownController != null && touchdownController.openTouchdown() != null) {
                        // A touchdown draft is open: keep the game clock visible while the official
                        // enters the team and jersey (#85).
                        TouchdownEntryScreen(
                            controller = touchdownController,
                            gameClockRemaining = if (gameClockState == TimerState.Idle) duration else gameClockRemaining,
                            periodLabel = periodLabel
                        )
                    } else if (!isAmbientMode && touchdownController != null && touchdownController.pendingTryTarget() != null) {
                        // A touchdown is confirmed and its try is still to be recorded: the try
                        // outcomes replace the TD control while the game clock stays visible (#86).
                        TryEntryScreen(
                            controller = touchdownController,
                            gameClockRemaining = if (gameClockState == TimerState.Idle) duration else gameClockRemaining,
                            periodLabel = periodLabel
                        )
                    } else if (halftimePending) {
                        HalftimePendingScreen(
                            isAmbientMode = isAmbientMode,
                            onStartHalftime = onStartHalftime,
                            onSkipHalftime = onSkipHalftime
                        )
                    } else if (layout.primaryIsGameClock || inHalftime) {
                        // Game-time primary layouts (and breaks, which always show the
                        // break clock big) keep the classic game clock screen.
                        GameAndPlayClockScreen(
                            isFlagMode,
                            GameAndPlayClockScreenState(
                                displayRemaining,
                                displayState,
                                displayViewModel,
                                viewModels.playClockViewModel,
                                activePlayClockState,
                                activePlayClockRemaining,
                                viewModels.timeoutViewModel
                            ),
                            GameAndPlayClockScreenCallbacks(
                                startFlagPlayClock25,
                                startSevenSecondClock,
                                resetFlagTimers
                            ),
                            playClockPresetDuration = playClockPresetDuration,
                            flagActiveButton = flagActiveButton,
                            timeoutController = timeoutController,
                            touchdownController = touchdownController,
                            gameClockDuration = displayDuration,
                            timeoutDurationMs = timerConfig.timeoutDurationMs,
                            periodLabel = periodLabel,
                            inHalftime = inHalftime,
                            isAmbientMode = isAmbientMode,
                            onSkipHalftime = onSkipHalftime,
                            onPausedClockLongPress = {
                                // During the break the big clock is the halftime clock: keep the
                                // long-press pause/resume behaviour. Otherwise a long press on a
                                // paused game clock opens the manual correction screen.
                                if (inHalftime) viewModels.halftimeViewModel.resumeTimer()
                                else showCorrection = true
                            }
                        )
                    } else {
                        // Play-clock primary layouts: the play clock takes the big display
                        // and the game clock moves to a secondary control (if any).
                        PlayClockPrimaryScreen(
                            isFlagMode = isFlagMode,
                            timerConfig = timerConfig,
                            layout = layout,
                            viewModels = viewModels,
                            activePlayClockState = activePlayClockState,
                            activePlayClockRemaining = activePlayClockRemaining,
                            playClockPresetDuration = playClockPresetDuration,
                            flagActiveButton = flagActiveButton,
                            timeoutController = timeoutController,
                            touchdownController = touchdownController,
                            gameClockRemaining = gameClockRemaining,
                            gameClockState = gameClockState,
                            gameClockDuration = duration,
                            timeoutDurationMs = timerConfig.timeoutDurationMs,
                            periodLabel = periodLabel,
                            callbacks = GameAndPlayClockScreenCallbacks(
                                startFlagPlayClock25,
                                startSevenSecondClock,
                                resetFlagTimers
                            ),
                            isAmbientMode = isAmbientMode
                        )
                    }
                } else {
                    TimeOutScreen(
                        timeoutTimeRemaining, 
                        timeoutState, 
                        viewModels.timeoutViewModel, 
                        if (gameClockState == TimerState.Idle) duration else gameClockRemaining,
                        timeoutController = timeoutController,
                        isAmbientMode = isAmbientMode
                    )
                }
            }
            if (!isAmbientMode) {
                // Discreet battery readout plus the compact match-summary entry (#87). Kept at the
                // top level so every preset layout (#80) keeps the primary controls reachable and
                // the summary stays accessible; hidden in ambient mode to keep it minimal.
                Row(
                    modifier = Modifier.align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BatteryIndicator()
                    if (onOpenMatchSummary != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.match_summary),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colors.surface, RoundedCornerShape(50))
                                .clickable(onClick = onOpenMatchSummary)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            style = TextStyle(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colors.primary
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GameAndPlayClockScreen(
    isFlagMode: Boolean,
    state: GameAndPlayClockScreenState,
    callbacks: GameAndPlayClockScreenCallbacks,
    playClockPresetDuration: Long?,
    flagActiveButton: FlagActiveButton,
    gameClockDuration: Long,
    timeoutDurationMs: Long,
    periodLabel: String,
    inHalftime: Boolean,
    timeoutController: TimeoutController? = null,
    touchdownController: TouchdownController? = null,
    isAmbientMode: Boolean = false,
    onSkipHalftime: () -> Unit = {},
    onPausedClockLongPress: () -> Unit = {}
) {
    GameClockDisplay(
        gameClockRemaining = state.gameClockRemaining,
        gameClockState = state.gameClockState,
        gameClockViewModel = state.gameClockViewModel,
        gameClockDuration = gameClockDuration,
        periodLabel = periodLabel,
        isAmbientMode = isAmbientMode,
        onPausedLongPress = onPausedClockLongPress
    )
    // Halftime is a break: no play clock or timeout controls.
    if (!isAmbientMode && !inHalftime) {
        Spacer(modifier = Modifier.height(10.dp))
        PlayClockSelector(
            isFlagMode = isFlagMode,
            playClockViewModel = state.playClockViewModel,
            callbacks = callbacks,
            playClockState = state.playClockState,
            playClockRemaining = state.playClockRemaining,
            playClockPresetDuration = playClockPresetDuration,
            flagActiveButton = flagActiveButton
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.Center) {
            TimeoutButton(isFlagMode, state, callbacks, timeoutDurationMs, timeoutController)
            if (touchdownController != null) {
                Spacer(modifier = Modifier.width(12.dp))
                TouchdownButton(touchdownController)
            }
        }
    }
    // During the break the only extra control is skipping it.
    if (!isAmbientMode && inHalftime) {
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onSkipHalftime,
            modifier = Modifier.width(92.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = stringResource(R.string.skip))
        }
    }
}

/**
 * Play-clock primary layouts (Play Clock, Play Clock Only and the CUSTOM preset when
 * its primary clock is a play clock). The play clock takes the big display and is
 * controlled with the same long-press pattern as the game clock; the play clock
 * duration buttons below it and the timeout button stay available. When the preset
 * also configures a game-time secondary, the game clock moves here as a hold-to-toggle
 * control.
 */
@Composable
private fun PlayClockPrimaryScreen(
    isFlagMode: Boolean,
    timerConfig: TimerConfig,
    layout: PresetLayout,
    viewModels: TimerScreenViewModels,
    activePlayClockState: TimerState,
    activePlayClockRemaining: Long,
    playClockPresetDuration: Long?,
    flagActiveButton: FlagActiveButton,
    gameClockRemaining: Long,
    gameClockState: TimerState,
    gameClockDuration: Long,
    timeoutDurationMs: Long,
    periodLabel: String,
    callbacks: GameAndPlayClockScreenCallbacks,
    timeoutController: TimeoutController? = null,
    touchdownController: TouchdownController? = null,
    isAmbientMode: Boolean = false
) {
    // Idle duration of the primary play clock: an explicit custom length wins, otherwise
    // the mode default (25 s in flag, 40 s in tackle).
    val idleDurationMs = layout.playIdleDurationMs(isFlagMode, timerConfig)

    PrimaryPlayClockDisplay(
        idleDurationMs = idleDurationMs,
        activePlayClockState = activePlayClockState,
        activePlayClockRemaining = activePlayClockRemaining,
        playClockViewModel = viewModels.playClockViewModel,
        periodLabel = periodLabel,
        isAmbientMode = isAmbientMode
    )
    if (!isAmbientMode) {
        Spacer(modifier = Modifier.height(10.dp))
        PlayClockSelector(
            isFlagMode = isFlagMode,
            playClockViewModel = viewModels.playClockViewModel,
            callbacks = callbacks,
            playClockState = activePlayClockState,
            playClockRemaining = activePlayClockRemaining,
            playClockPresetDuration = playClockPresetDuration,
            flagActiveButton = flagActiveButton
        )
        if (layout.secondary == SecondaryClockKind.GAME) {
            Spacer(modifier = Modifier.height(10.dp))
            GameClockSecondaryControl(
                gameClockState = gameClockState,
                gameClockRemaining = gameClockRemaining,
                gameClockViewModel = viewModels.gameClockViewModel,
                gameClockDuration = gameClockDuration,
                isAmbientMode = isAmbientMode
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.Center) {
            TimeoutButton(
                isFlagMode = isFlagMode,
                state = GameAndPlayClockScreenState(
                    gameClockRemaining = gameClockRemaining,
                    gameClockState = gameClockState,
                    gameClockViewModel = viewModels.gameClockViewModel,
                    playClockViewModel = viewModels.playClockViewModel,
                    playClockState = activePlayClockState,
                    playClockRemaining = activePlayClockRemaining,
                    timeoutViewModel = viewModels.timeoutViewModel
                ),
                callbacks = callbacks,
                timeoutDurationMs = timeoutDurationMs,
                timeoutController = timeoutController
            )
            if (touchdownController != null) {
                Spacer(modifier = Modifier.width(12.dp))
                TouchdownButton(touchdownController)
            }
        }
    }
}

/**
 * The big play clock of a play-clock primary layout. Long press: start when idle,
 * pause while running, resume while paused — the same safety pattern as the game
 * clock so a stray touch never moves the clock.
 */
@Composable
private fun PrimaryPlayClockDisplay(
    idleDurationMs: Long,
    activePlayClockState: TimerState,
    activePlayClockRemaining: Long,
    playClockViewModel: PlayClockViewModel,
    periodLabel: String,
    isAmbientMode: Boolean = false
) {
    val progress = animatedValue(
        if (activePlayClockState is TimerState.Running) 1f else 0f,
        spring(dampingRatio = 0.82f, stiffness = 300f),
        "play_clock_primary_progress"
    )
    val clockColor = if (isAmbientMode) Color.White else lerp(
        MaterialTheme.colors.onSurface, MaterialTheme.colors.onBackground, progress
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = periodLabel,
            style = TextStyle(
                fontSize = if (isAmbientMode) 13.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAmbientMode) Color.White else MaterialTheme.colors.secondary,
                letterSpacing = 0.8.sp
            )
        )
        Text(
            text = TimerUtils.formatTime(
                if (activePlayClockState is TimerState.Idle) idleDurationMs else activePlayClockRemaining
            ),
            style = TextStyle(
                fontSize = if (isAmbientMode) 54.sp else 44.sp,
                fontWeight = FontWeight.ExtraBold,
                color = clockColor,
                letterSpacing = 0.6.sp
            ),
            modifier = Modifier.pointerInput(isAmbientMode, activePlayClockState, idleDurationMs) {
                if (!isAmbientMode) {
                    detectTapGestures(
                        onLongPress = {
                            when (activePlayClockState) {
                                is TimerState.Running -> playClockViewModel.pauseTimer()
                                is TimerState.Paused -> playClockViewModel.resumeTimer()
                                is TimerState.Idle -> playClockViewModel.startTimer(idleDurationMs)
                                else -> {}
                            }
                        }
                    )
                }
            },
        )
        if (!isAmbientMode) {
            Text(
                text = when (activePlayClockState) {
                    is TimerState.Running -> stringResource(R.string.status_running)
                    is TimerState.Paused -> stringResource(R.string.status_paused)
                    else -> stringResource(R.string.status_ready)
                },
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colors.onSurface
                )
            )
        }
    }
}

/**
 * Secondary game-time control of a play-clock primary layout. Hold to start, pause
 * or resume, mirroring the long-press safety pattern of the primary game clock.
 */
@Composable
private fun GameClockSecondaryControl(
    gameClockState: TimerState,
    gameClockRemaining: Long,
    gameClockViewModel: TimerViewModel,
    gameClockDuration: Long,
    isAmbientMode: Boolean = false
) {
    val label = TimerUtils.formatTime(
        if (gameClockState is TimerState.Idle) gameClockDuration else gameClockRemaining
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.clock_game),
            style = TextStyle(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAmbientMode) Color.White else MaterialTheme.colors.secondary,
                letterSpacing = 0.8.sp
            )
        )
        Text(
            text = label,
            style = TextStyle(
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isAmbientMode) Color.White else MaterialTheme.colors.onBackground,
                letterSpacing = 0.4.sp
            ),
            modifier = Modifier.pointerInput(isAmbientMode, gameClockState) {
                if (!isAmbientMode) {
                    detectTapGestures(
                        onLongPress = {
                            when (gameClockState) {
                                is TimerState.Running -> gameClockViewModel.pauseTimer()
                                is TimerState.Paused -> gameClockViewModel.resumeTimer()
                                is TimerState.Idle -> gameClockViewModel.startTimer(gameClockDuration)
                                else -> {}
                            }
                        }
                    )
                }
            }
        )
    }
}

/**
 * Shown between periods once the game clock has expired but the break has not started.
 * A long press on the clock opens the break; the Skip button rolls into the next period.
 */
@Composable
private fun HalftimePendingScreen(
    isAmbientMode: Boolean,
    onStartHalftime: () -> Unit,
    onSkipHalftime: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.halftime),
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAmbientMode) Color.White else MaterialTheme.colors.secondary,
                letterSpacing = 0.8.sp
            )
        )
        Text(
            text = TimerUtils.formatTime(0L),
            style = TextStyle(
                fontSize = if (isAmbientMode) 54.sp else 44.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isAmbientMode) Color.White else MaterialTheme.colors.onBackground,
                letterSpacing = 0.6.sp
            ),
            // Long-press only, same rationale as the game clock: the break must never
            // start by accident (rain, sleeve, phantom touch).
            modifier = Modifier.pointerInput(isAmbientMode) {
                if (!isAmbientMode) {
                    detectTapGestures(onLongPress = { onStartHalftime() })
                }
            },
        )
        if (!isAmbientMode) {
            Text(
                text = stringResource(R.string.hold_to_start_break),
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colors.onSurface
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onSkipHalftime,
                modifier = Modifier.width(92.dp),
                colors = ButtonDefaults.secondaryButtonColors()
            ) {
                Text(text = stringResource(R.string.skip))
            }
        }
    }
}

/**
 * Manual correction of a stopped game clock, opened by a long press on the paused clock.
 * Offers +/-1s, +/-10s, +/-1min steps, rotary crown support (one notch = one second) and
 * undo of the last change. Resuming the clock stays on the crown/stem button.
 */
@Composable
private fun ClockCorrectionScreen(
    gameClockViewModel: TimerViewModel,
    periodLabel: String,
    onDone: () -> Unit
) {
    val remaining by gameClockViewModel.time.collectAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = periodLabel,
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colors.secondary,
                letterSpacing = 0.8.sp
            )
        )
        Text(
            text = TimerUtils.formatTime(remaining),
            style = TextStyle(
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colors.onBackground,
                letterSpacing = 0.6.sp
            )
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CorrectionButton("-1m") { gameClockViewModel.adjustTime(-60_000L) }
                CorrectionButton("-10s") { gameClockViewModel.adjustTime(-10_000L) }
                CorrectionButton("-1s") { gameClockViewModel.adjustTime(-1_000L) }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CorrectionButton("+1s") { gameClockViewModel.adjustTime(1_000L) }
                CorrectionButton("+10s") { gameClockViewModel.adjustTime(10_000L) }
                CorrectionButton("+1m") { gameClockViewModel.adjustTime(60_000L) }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { gameClockViewModel.undoLastAdjustment() },
                    modifier = Modifier.width(64.dp),
                    colors = ButtonDefaults.secondaryButtonColors()
                ) {
                    Text(stringResource(R.string.correction_undo), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
                Button(
                    onClick = onDone,
                    modifier = Modifier.width(64.dp),
                    colors = ButtonDefaults.primaryButtonColors()
                ) {
                    Text(stringResource(R.string.correction_done), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
private fun CorrectionButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.width(48.dp),
        colors = ButtonDefaults.secondaryButtonColors()
    ) {
        Text(label, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun GameClockDisplay(
    gameClockRemaining: Long,
    gameClockState: TimerState,
    gameClockViewModel: TimerViewModel,
    gameClockDuration: Long = 0L,
    periodLabel: String,
    isAmbientMode: Boolean = false,
    onPausedLongPress: () -> Unit = {}
) {
    val gameClockProgress = animatedValue(
        if (gameClockState is TimerState.Running) 1f else 0f,
        spring(dampingRatio = 0.82f, stiffness = 300f),
        "game_clock_progress"
    )
    val gameClockColor = if (isAmbientMode) Color.White else lerp(MaterialTheme.colors.onSurface, MaterialTheme.colors.onBackground, gameClockProgress)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = periodLabel,
            style = TextStyle(
                fontSize = if (isAmbientMode) 13.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAmbientMode) Color.White else MaterialTheme.colors.secondary,
                letterSpacing = 0.8.sp
            )
        )
        Text(
            text = TimerUtils.formatTime(
                if (gameClockState is TimerState.Idle && gameClockDuration > 0L) 
                    gameClockDuration 
                else 
                    gameClockRemaining
            ),
            style = TextStyle(
                fontSize = if (isAmbientMode) 54.sp else 44.sp,
                fontWeight = FontWeight.ExtraBold,
                color = gameClockColor,
                letterSpacing = 0.6.sp
            ),
            // Long-press only: a brief touch (rain, sleeve, phantom touch) must not
            // pause or start the match clock. The crown/stem button also pauses/resumes.
            modifier = Modifier.pointerInput(isAmbientMode, gameClockState, gameClockDuration) {
                if (!isAmbientMode) {
                    detectTapGestures(
                        onLongPress = {
                            when (gameClockState) {
                                is TimerState.Running -> gameClockViewModel.pauseTimer()
                                is TimerState.Paused -> onPausedLongPress()
                                is TimerState.Idle -> if (gameClockDuration > 0L) gameClockViewModel.startTimer(gameClockDuration)
                                else -> {}
                            }
                        }
                    )
                }
            },
        )
        if (!isAmbientMode) {
            Text(
                text = when (gameClockState) {
                    is TimerState.Running -> stringResource(R.string.status_running)
                    is TimerState.Paused -> stringResource(R.string.status_paused)
                    else -> stringResource(R.string.status_ready)
                },
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colors.onSurface
                )
            )
        }
    }
}

@Composable
private fun PlayClockSelector(
    isFlagMode: Boolean,
    playClockViewModel: PlayClockViewModel,
    callbacks: GameAndPlayClockScreenCallbacks,
    playClockState: TimerState,
    playClockRemaining: Long,
    playClockPresetDuration: Long?,
    flagActiveButton: FlagActiveButton
) {
    if (isFlagMode) {
        FlagPlayClock(
            startFlagPlayClock25 = callbacks.startFlagPlayClock25,
            startSevenSecondClock = callbacks.startSevenSecondClock,
            activeButton = flagActiveButton,
            playClockRemaining = playClockRemaining
        )
    } else {
        DualPlayClock(
            playClockViewModel = playClockViewModel,
            playClockState = playClockState,
            playClockRemaining = playClockRemaining,
            playClockPresetDuration = playClockPresetDuration
        )
    }
}

@Composable
private fun TimeoutButton(
    isFlagMode: Boolean,
    state: GameAndPlayClockScreenState,
    callbacks: GameAndPlayClockScreenCallbacks,
    timeoutDurationMs: Long,
    timeoutController: TimeoutController? = null
) {
    Button(
        onClick = {
            if (isFlagMode) {
                callbacks.resetFlagTimers()
            } else {
                state.playClockViewModel.cancelTimer()
            }
            if (timeoutController != null) {
                // Capture the game clock and period first, then pause the game clock and open a
                // pending timeout event for the official to charge to a team (#84).
                timeoutController.startTimeout(timeoutDurationMs)
            } else {
                state.gameClockViewModel.pauseTimer()
                state.timeoutViewModel.startTimer(timeoutDurationMs)
            }
        },
        modifier = Modifier.width(92.dp),
        colors = ButtonDefaults.secondaryButtonColors()
    ) {
        Text(text = stringResource(R.string.timeout))
    }
}

@Composable
private fun TouchdownButton(touchdownController: TouchdownController) {
    Button(
        onClick = {
            // Capture the game clock and period at the instant of the tap, apply the mode-specific
            // clock policy and open a pending touchdown draft for the team/jersey entry (#85).
            touchdownController.recordTouchdown()
        },
        modifier = Modifier.width(92.dp),
        colors = ButtonDefaults.primaryButtonColors()
    ) {
        Text(text = stringResource(R.string.touchdown))
    }
}

/**
 * Team and jersey entry shown while a touchdown draft is open (#85). The game clock stays visible at
 * the top while the details are entered; the official picks Home or Away, sets the scorer's jersey
 * (0 is a valid value) and confirms or cancels. Confirming records the touchdown once; cancelling
 * adds no points and leaves any later clock control to the official.
 */
@Composable
private fun TouchdownEntryScreen(
    controller: TouchdownController,
    gameClockRemaining: Long,
    periodLabel: String,
) {
    var team by remember { mutableStateOf<TimeoutTeam?>(null) }
    var jersey by remember { mutableStateOf(0) }

    // The game clock stays visible (and keeps running above the Flag threshold) while entering.
    Text(
        text = "$periodLabel  ${TimerUtils.formatTime(gameClockRemaining)}",
        style = TextStyle(
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center
        )
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.Center) {
        TeamToggleButton(
            label = stringResource(R.string.timeout_home),
            selected = team == TimeoutTeam.HOME,
            onClick = { team = TimeoutTeam.HOME }
        )
        Spacer(modifier = Modifier.width(8.dp))
        TeamToggleButton(
            label = stringResource(R.string.timeout_away),
            selected = team == TimeoutTeam.AWAY,
            onClick = { team = TimeoutTeam.AWAY }
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    // Jersey stepper; 0 is a valid value so it is never skipped.
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = { jersey = (jersey - 1).coerceAtLeast(0) },
            modifier = Modifier.width(44.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = "-", fontSize = 16.sp)
        }
        Text(
            text = stringResource(R.string.touchdown_jersey, jersey),
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colors.onSurface)
        )
        Button(
            onClick = { jersey = (jersey + 1).coerceAtMost(99) },
            modifier = Modifier.width(44.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = "+", fontSize = 16.sp)
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.Center) {
        Button(
            onClick = { team?.let { controller.confirm(it, jersey) } },
            enabled = team != null,
            modifier = Modifier.width(82.dp),
            colors = ButtonDefaults.primaryButtonColors()
        ) {
            Text(text = stringResource(R.string.touchdown_confirm), fontSize = 13.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = { controller.cancel() },
            modifier = Modifier.width(82.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = stringResource(R.string.timeout_cancel), fontSize = 13.sp)
        }
    }
}

/**
 * Linked try outcomes shown while a confirmed touchdown awaits its try (#86). The game clock stays
 * visible at the top while the official taps one outcome for the scoring team: +1, +2, Missed or
 * No try. The tapped outcome captures the game clock and period at that instant, links the event to
 * the touchdown and resolves the sequence; the TD control returns afterwards. The try never moves
 * the clock and never inherits the touchdown scorer.
 */
@Composable
private fun TryEntryScreen(
    controller: TouchdownController,
    gameClockRemaining: Long,
    periodLabel: String,
) {
    val target = controller.pendingTryTarget() ?: return
    val team = TimeoutTeam.fromValue(target.values[EVENT_VALUE_TEAM])
    val teamLabel = when (team) {
        TimeoutTeam.HOME -> stringResource(R.string.timeout_home)
        TimeoutTeam.AWAY -> stringResource(R.string.timeout_away)
        null -> ""
    }

    // The game clock stays visible while the outcome is tapped.
    Text(
        text = "$periodLabel  ${TimerUtils.formatTime(gameClockRemaining)}",
        style = TextStyle(
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center
        )
    )
    Spacer(modifier = Modifier.height(8.dp))
    // The try belongs to the team that scored; no scorer is asked for.
    Text(
        text = stringResource(R.string.try_for_team, teamLabel),
        style = TextStyle(
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center
        )
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.Center) {
        Button(
            onClick = { controller.recordTry(TryOutcome.ONE) },
            modifier = Modifier.width(82.dp),
            colors = ButtonDefaults.primaryButtonColors()
        ) {
            Text(text = stringResource(R.string.try_one), fontSize = 13.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = { controller.recordTry(TryOutcome.TWO) },
            modifier = Modifier.width(82.dp),
            colors = ButtonDefaults.primaryButtonColors()
        ) {
            Text(text = stringResource(R.string.try_two), fontSize = 13.sp)
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.Center) {
        Button(
            onClick = { controller.recordTry(TryOutcome.MISS) },
            modifier = Modifier.width(82.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = stringResource(R.string.try_missed), fontSize = 13.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = { controller.recordTry(TryOutcome.NONE) },
            modifier = Modifier.width(82.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = stringResource(R.string.try_no_attempt), fontSize = 13.sp)
        }
    }
}

@Composable
internal fun TeamToggleButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.width(76.dp),
        colors = if (selected) {
            ButtonDefaults.primaryButtonColors()
        } else {
            ButtonDefaults.secondaryButtonColors()
        }
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun DualPlayClock(
    playClockViewModel: PlayClockViewModel,
    playClockState: TimerState,
    playClockRemaining: Long,
    playClockPresetDuration: Long?
) {
    val isPlayClockActive = playClockState in listOf(TimerState.Running, TimerState.Paused)
    val is25Active = isPlayClockActive && playClockPresetDuration == 25_000L
    val is40Active = isPlayClockActive && playClockPresetDuration == 40_000L
    val playClockLabel = TimerUtils.formatSeconds(playClockRemaining)
    Row {
        Button(
            onClick = {
                playClockViewModel.startTimer(25_000L)
            },
            modifier = Modifier.width(88.dp),
            colors = ButtonDefaults.primaryButtonColors(
                backgroundColor = MaterialTheme.colors.primary,
                contentColor = MaterialTheme.colors.onPrimary
            ),
        ) {
            Text(
                text = if (is25Active) playClockLabel else stringResource(R.string._25s),
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Button(
            onClick = {
                playClockViewModel.startTimer(40_000L)
            },
            modifier = Modifier.width(88.dp),
            colors = ButtonDefaults.secondaryButtonColors(
                backgroundColor = MaterialTheme.colors.secondary,
                contentColor = MaterialTheme.colors.onSecondary
            )
        ) {
            Text(
                text = if (is40Active) playClockLabel else stringResource(R.string._40s),
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun FlagPlayClock(
    startFlagPlayClock25: () -> Unit,
    startSevenSecondClock: () -> Unit,
    activeButton: FlagActiveButton,
    playClockRemaining: Long
) {
    val activeLabel = TimerUtils.formatSeconds(playClockRemaining)
    Row {
        Button(
            onClick = startFlagPlayClock25,
            modifier = Modifier.width(88.dp),
            colors = ButtonDefaults.primaryButtonColors(
                backgroundColor = MaterialTheme.colors.primary,
                contentColor = MaterialTheme.colors.onPrimary
            ),
        ) {
            Text(
                text = if (activeButton == FlagActiveButton.TWENTY_FIVE) activeLabel else stringResource(R.string._25s),
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Button(
            onClick = startSevenSecondClock,
            modifier = Modifier.width(88.dp),
            colors = ButtonDefaults.secondaryButtonColors(
                backgroundColor = MaterialTheme.colors.secondary,
                contentColor = MaterialTheme.colors.onSecondary
            ),
        ) {
            Text(
                text = if (activeButton == FlagActiveButton.SEVEN) activeLabel else stringResource(R.string._7s),
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun TimeOutScreen(
    timeoutTimeRemaining: Long,
    timeoutState: TimerState,
    timeoutViewModel: TimeoutViewModel,
    gameClockRemaining: Long,
    timeoutController: TimeoutController? = null,
    isAmbientMode: Boolean = false
) {
    val timeoutProgress = animatedValue(
        if (timeoutState is TimerState.Running) 1f else 0f,
        spring(dampingRatio = 0.8f, stiffness = 260f),
        "timeout_progress"
    )
    val timeoutColor = if (isAmbientMode) Color.White else lerp(MaterialTheme.colors.onSurface, MaterialTheme.colors.secondary, timeoutProgress)
    Text(
        text = stringResource(R.string.game_time, TimerUtils.formatTime(gameClockRemaining)),
        style = TextStyle(
            fontSize = 17.sp,
            // Ambient mode renders pure black & white to spend the least power on the AMOLED panel.
            color = if (isAmbientMode) Color.White else MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center
        )
    )
    Text(
        text = TimerUtils.formatSeconds(timeoutTimeRemaining),
        style = TextStyle(
            fontSize = if (isAmbientMode) 64.sp else 54.sp,
            fontWeight = FontWeight.ExtraBold,
            color = timeoutColor,
            letterSpacing = 0.4.sp
        ),
        // Long-press only, same rationale as the game clock.
        modifier = Modifier.pointerInput(isAmbientMode, timeoutState) {
            if (!isAmbientMode) {
                detectTapGestures(
                    onLongPress = {
                        when (timeoutState) {
                            is TimerState.Running -> timeoutViewModel.pauseTimer()
                            is TimerState.Paused -> timeoutViewModel.resumeTimer()
                            else -> {}
                        }
                    }
                )
            }
        },
    )
    if (!isAmbientMode && timeoutController != null) {
        TimeoutChargeControls(timeoutController, timeoutViewModel)
    } else if (!isAmbientMode) {
        Button(
            onClick = {
                timeoutViewModel.stopTimer()
            },
            modifier = Modifier.width(100.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = stringResource(R.string.stop), style = TextStyle(fontWeight = FontWeight.Bold))
        }
    }
}

/**
 * Team-selection controls shown while a timeout is being charged (#84). While a timeout event is
 * open the official taps Home or Away to charge it; a team with none left asks for explicit
 * confirmation before an over-allowance charge. Cancelling discards the open event so the counts
 * are unchanged. Once charged, the updated counts confirm the entry. The countdown and its
 * long-press pause/resume stay available above these controls.
 */
@Composable
private fun TimeoutChargeControls(
    controller: TimeoutController,
    timeoutViewModel: TimeoutViewModel,
) {
    // Reading the revision subscribes this screen to every charge, reassign or cancel, so the
    // derived counts and the open event recompute.
    controller.revision
    val openEvent = controller.openTimeoutEvent()
    var pendingTeam by remember { mutableStateOf<TimeoutTeam?>(null) }

    if (openEvent != null) {
        val home = controller.usageFor(TimeoutTeam.HOME)
        val away = controller.usageFor(TimeoutTeam.AWAY)
        val team = pendingTeam
        if (team == null) {
            Text(
                text = teamUsageLine(home, away),
                style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colors.onSurface, textAlign = TextAlign.Center)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                TeamChargeButton(
                    label = stringResource(R.string.timeout_home),
                    remainingText = stringResource(R.string.timeout_left, home.remaining),
                    onClick = {
                        if (home.remaining > 0) controller.assign(TimeoutTeam.HOME) else pendingTeam = TimeoutTeam.HOME
                    }
                )
                Spacer(modifier = Modifier.width(8.dp))
                TeamChargeButton(
                    label = stringResource(R.string.timeout_away),
                    remainingText = stringResource(R.string.timeout_left, away.remaining),
                    onClick = {
                        if (away.remaining > 0) controller.assign(TimeoutTeam.AWAY) else pendingTeam = TimeoutTeam.AWAY
                    }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    controller.discardOpenTimeout()
                    timeoutViewModel.stopTimer()
                },
                modifier = Modifier.width(100.dp),
                colors = ButtonDefaults.secondaryButtonColors()
            ) {
                Text(text = stringResource(R.string.timeout_cancel), style = TextStyle(fontWeight = FontWeight.Bold))
            }
        } else {
            // Over-allowance: warn and require an explicit confirmation before charging.
            Text(
                text = stringResource(
                    R.string.timeout_over_allowance,
                    stringResource(if (team == TimeoutTeam.HOME) R.string.timeout_home else R.string.timeout_away)
                ),
                style = TextStyle(fontSize = 13.sp, color = MaterialTheme.colors.onSurface, textAlign = TextAlign.Center)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(
                    onClick = {
                        controller.assign(team)
                        pendingTeam = null
                    },
                    colors = ButtonDefaults.primaryButtonColors()
                ) {
                    Text(text = stringResource(R.string.timeout_charge), fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { pendingTeam = null },
                    colors = ButtonDefaults.secondaryButtonColors()
                ) {
                    Text(text = stringResource(R.string.timeout_back), fontSize = 13.sp)
                }
            }
        }
    } else {
        // Charged: the updated counts are the visible confirmation; Done ends the timeout.
        val home = controller.usageFor(TimeoutTeam.HOME)
        val away = controller.usageFor(TimeoutTeam.AWAY)
        Text(
            text = teamUsageLine(home, away),
            style = TextStyle(fontSize = 13.sp, color = MaterialTheme.colors.onSurface, textAlign = TextAlign.Center)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Button(
            onClick = { timeoutViewModel.stopTimer() },
            modifier = Modifier.width(100.dp),
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text(text = stringResource(R.string.timeout_done), style = TextStyle(fontWeight = FontWeight.Bold))
        }
    }
}

/** "Home 1/2 · Away 0/2" — used/allowance per team for the current half. */
@Composable
private fun teamUsageLine(home: TimeoutUsage, away: TimeoutUsage): String =
    "${stringResource(R.string.timeout_home)} ${home.used}/${home.allowance}  ·  " +
        "${stringResource(R.string.timeout_away)} ${away.used}/${away.allowance}"

@Composable
private fun TeamChargeButton(
    label: String,
    remainingText: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.width(88.dp),
        colors = ButtonDefaults.primaryButtonColors()
    ) {
        Text(
            text = "$label\n$remainingText",
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        )
    }
}

/** The clock the physical button (single stem press) should toggle in the current context. */
internal enum class PrimaryClockTarget {
    /** The game clock: start when idle, pause when running, resume when paused. */
    GAME,
    /** The break clock: start the pending break, or pause/resume a running one. */
    HALFTIME,
    /** The timeout clock while the timeout screen is showing. */
    TIMEOUT,
    /** The primary play clock of a play-clock primary layout. */
    PLAY,
    /** Nothing to toggle (e.g. the game clock has finished). */
    NONE
}

/**
 * Resolves which clock the physical button toggles, in screen priority: a showing
 * timeout wins, then the break (including the pending break before it starts), then
 * the primary play clock of play-clock primary layouts, then the game clock.
 */
internal fun resolvePrimaryClockTarget(
    inHalftime: Boolean,
    halftimePending: Boolean,
    timeoutState: TimerState,
    gameClockState: TimerState,
    playPrimary: Boolean,
    activePlayClockState: TimerState
): PrimaryClockTarget = when {
    inHalftime || halftimePending -> PrimaryClockTarget.HALFTIME
    timeoutState is TimerState.Running || timeoutState is TimerState.Paused -> PrimaryClockTarget.TIMEOUT
    playPrimary -> PrimaryClockTarget.PLAY
    gameClockState is TimerState.Running ||
        gameClockState is TimerState.Paused ||
        gameClockState is TimerState.Idle -> PrimaryClockTarget.GAME
    else -> PrimaryClockTarget.NONE
}

/**
 * Single press of the physical control button: toggles start/stop/resume of the
 * active primary clock (see [resolvePrimaryClockTarget]) so a referee with busy hands
 * can run the match without looking at the screen. The system power/wake button is
 * never routed here.
 */
private fun handleStemPrimaryAction(
    timeoutState: TimerState,
    gameClockState: TimerState,
    inHalftime: Boolean,
    halftimePending: Boolean,
    isFlagMode: Boolean,
    timerConfig: TimerConfig,
    layout: PresetLayout,
    activePlayClockState: TimerState,
    sevenSecondClockState: TimerState,
    viewModels: TimerScreenViewModels,
    gameClockDuration: Long,
    onStartHalftime: () -> Unit
) {
    when (resolvePrimaryClockTarget(
        inHalftime,
        halftimePending,
        timeoutState,
        gameClockState,
        playPrimary = !layout.primaryIsGameClock,
        activePlayClockState
    )) {
        PrimaryClockTarget.HALFTIME ->
            if (halftimePending) {
                onStartHalftime()
            } else when (viewModels.halftimeViewModel.state.value) {
                is TimerState.Running -> viewModels.halftimeViewModel.pauseTimer()
                is TimerState.Paused -> viewModels.halftimeViewModel.resumeTimer()
                else -> {}
            }
        PrimaryClockTarget.TIMEOUT -> when (timeoutState) {
            is TimerState.Running -> viewModels.timeoutViewModel.pauseTimer()
            is TimerState.Paused -> viewModels.timeoutViewModel.resumeTimer()
            else -> {}
        }
        PrimaryClockTarget.PLAY -> {
            val sevenActive = sevenSecondClockState in listOf(TimerState.Running, TimerState.Paused)
            val playViewModel =
                if (sevenActive) viewModels.sevenSecondClockViewModel else viewModels.playClockViewModel
            val playState = if (sevenActive) sevenSecondClockState else activePlayClockState
            when (playState) {
                is TimerState.Running -> playViewModel.pauseTimer()
                is TimerState.Paused -> playViewModel.resumeTimer()
                is TimerState.Idle -> playViewModel.startTimer(
                    layout.playIdleDurationMs(isFlagMode, timerConfig)
                )
                else -> {}
            }
        }
        PrimaryClockTarget.GAME -> when (gameClockState) {
            is TimerState.Running -> viewModels.gameClockViewModel.pauseTimer()
            is TimerState.Paused -> viewModels.gameClockViewModel.resumeTimer()
            is TimerState.Idle -> viewModels.gameClockViewModel.startTimer(gameClockDuration)
            else -> {}
        }
        PrimaryClockTarget.NONE -> {}
    }
}

private fun handleStemPrimaryDoubleAction(
    timeoutState: TimerState,
    gameClockState: TimerState,
    isFlagMode: Boolean,
    viewModels: TimerScreenViewModels,
    startFlagPlayClock25: () -> Unit,
    timerConfig: TimerConfig
) {
    if (timeoutState !in listOf(TimerState.Running, TimerState.Paused) && gameClockState !is TimerState.Finished) {
        if (isFlagMode) {
            // Flag mode: 2 taps = reset 25 second play clock
            startFlagPlayClock25()
        } else {
            // Tackle mode: 2 taps = start 40 second play clock
            viewModels.playClockViewModel.startTimer(timerConfig.tacklePlayClock40Ms)
        }
    }
}

private fun handleStemPrimaryTripleAction(
    timeoutState: TimerState,
    gameClockState: TimerState,
    isFlagMode: Boolean,
    viewModels: TimerScreenViewModels,
    timerConfig: TimerConfig
) {
    if (gameClockState !is TimerState.Finished) {
        if (isFlagMode) {
            // Flag mode: 3 taps = start timeout
            if (timeoutState is TimerState.Idle) {
                viewModels.timeoutViewModel.startTimer(timerConfig.timeoutDurationMs)
            }
        } else {
            // Tackle mode: 3 taps = start 25 second play clock
            if (timeoutState !in listOf(TimerState.Running, TimerState.Paused)) {
                viewModels.playClockViewModel.startTimer(timerConfig.tacklePlayClock25Ms)
            }
        }
    }
}

private fun handleStemPrimaryLongAction(
    timeoutState: TimerState,
    gameClockState: TimerState,
    isFlagMode: Boolean,
    viewModels: TimerScreenViewModels,
    timerConfig: TimerConfig
) {
    if (gameClockState !is TimerState.Finished) {
        // Tackle mode only: long press = start timeout
        if (!isFlagMode && timeoutState is TimerState.Idle) {
            viewModels.timeoutViewModel.startTimer(timerConfig.timeoutDurationMs)
        }
    }
}

@Preview(device = WearDevices.SMALL_ROUND, showSystemUi = true)
@Composable
fun TimerPreview() {
    GridironTimerTheme {
        TimerScreen(
            duration = TimerConfigs.Default.flagGameDurationMs,
            viewModels = TimerScreenViewModels(
                viewModel(), viewModel(key = "play_clock"), viewModel(key = "seven_second_clock"), viewModel()
            ),
            isFlagMode = true
        )
    }
}

private fun resolveActivePlayClockState(
    isFlagMode: Boolean,
    sevenSecondClockState: TimerState,
    playClockState: TimerState
): TimerState = if (isFlagMode && sevenSecondClockState in listOf(TimerState.Running, TimerState.Paused)) {
    sevenSecondClockState
} else {
    playClockState
}

private fun resolveActivePlayClockRemaining(
    isFlagMode: Boolean,
    sevenSecondClockState: TimerState,
    sevenSecondClockRemaining: Long,
    playClockRemaining: Long
): Long = if (isFlagMode && sevenSecondClockState in listOf(TimerState.Running, TimerState.Paused)) {
    sevenSecondClockRemaining
} else {
    playClockRemaining
}

private fun resolveFlagActiveButton(
    sevenSecondClockState: TimerState,
    playClockState: TimerState
): FlagActiveButton = when {
    sevenSecondClockState in listOf(TimerState.Running, TimerState.Paused) -> FlagActiveButton.SEVEN
    playClockState in listOf(TimerState.Running, TimerState.Paused) -> FlagActiveButton.TWENTY_FIVE
    else -> FlagActiveButton.NONE
}
