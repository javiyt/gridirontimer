package yt.javi.gridirontimer.presentation

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import yt.javi.gridirontimer.presentation.sync.MatchHistoryPublisher
import yt.javi.gridirontimer.presentation.sync.WearableMatchHistoryPublisher
import yt.javi.gridirontimer.presentation.sync.WearableSyncAckReceiver
import yt.javi.gridirontimer.presentation.viewmodel.AlertEvent
import yt.javi.gridirontimer.presentation.viewmodel.AndroidCountdownScheduler
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings
import yt.javi.gridirontimer.presentation.viewmodel.BatteryState
import yt.javi.gridirontimer.presentation.viewmodel.ClockSnapshot
import yt.javi.gridirontimer.presentation.viewmodel.CountdownScheduler
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.PlayClockViewModel
import yt.javi.gridirontimer.presentation.viewmodel.SharedPrefsMatchHistoryStore
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutController
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownController
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutViewModel
import yt.javi.gridirontimer.presentation.viewmodel.TimerConfig
import yt.javi.gridirontimer.presentation.viewmodel.TimerRules
import yt.javi.gridirontimer.presentation.viewmodel.TimerState
import yt.javi.gridirontimer.presentation.viewmodel.TimerUtils
import yt.javi.gridirontimer.presentation.viewmodel.TimerViewModel
import yt.javi.gridirontimer.presentation.views.TimerScreenViewModels
import kotlinx.coroutines.flow.MutableStateFlow

class TimerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Load persisted timer settings before any session or screen reads them.
        AppTimerSettings.init(this)
        // Track the battery for long games: indicator, low-battery alerts, power-saving.
        BatteryState.start(this)
    }

    internal val sessions by lazy { MatchSessions(this) }
}

internal class Match(
    val duration: Long,
    val flag: Boolean,
    val config: TimerConfig,
    scheduler: CountdownScheduler,
    initialPeriod: Int = 1
) {
    val game = TimerViewModel(scheduler, config)
    val play = PlayClockViewModel(scheduler, config)
    val seven = PlayClockViewModel(scheduler, config)
    val timeout = TimeoutViewModel(scheduler, config)
    val halftime = TimerViewModel(scheduler, config)

    // Flag: two halves (halftime after the 1st). Tackle: four quarters (halftime after the 2nd).
    val periodCount get() = if (flag) 2 else 4
    val halftimeAfter get() = if (flag) 1 else 2
    val period = MutableStateFlow(initialPeriod.coerceIn(1, periodCount))

    val clocks = mapOf(
        "game" to game, "play" to play, "seven" to seven,
        "timeout" to timeout, "halftime" to halftime
    )
    val models = TimerScreenViewModels(game, play, seven, timeout, halftime, period)

    val inHalftime get() = halftime.state.value == TimerState.Running || halftime.state.value == TimerState.Paused

    /**
     * The period before the break has ended but the break clock has not started yet.
     * The break never starts on its own: the official starts it (long press) or skips it.
     */
    val halftimePending get() = game.state.value == TimerState.Finished &&
        period.value == halftimeAfter && halftime.state.value == TimerState.Idle

    val running get() = clocks.values.any { it.state.value == TimerState.Running }
    val complete get() = game.state.value == TimerState.Finished && period.value >= periodCount &&
        !running && clocks.values.none { it.state.value == TimerState.Paused }

    init {
        // A period ending rolls straight into the next period, except before the break:
        // the break waits for the official (startHalftime() or skipHalftime()).
        game.onFinish = {
            when {
                period.value >= periodCount -> {} // final period: the match completes
                period.value == halftimeAfter -> {} // break pending: referee starts or skips it
                else -> advancePeriod()
            }
        }
        halftime.onFinish = { advancePeriod() }
    }

    /** The official explicitly opens the break with a long press. */
    fun startHalftime() {
        if (halftimePending) halftime.startTimer(config.halftimeDurationMs)
    }

    /** Skip the break (or cut a running one short) and roll into the next period. */
    fun skipHalftime() {
        if (!halftimePending && !inHalftime) return
        halftime.reset(0L)
        advancePeriod()
    }

    private fun advancePeriod() {
        if (period.value >= periodCount) return
        period.value += 1
        game.reset(duration)
    }

    /**
     * Completes a period transition that was cut short by process death. A clock restored as
     * Finished never fires onFinish again, so the half/quarter hand-off is reconciled here.
     */
    fun settlePeriodAfterRestore() {
        if (game.state.value != TimerState.Finished || period.value >= periodCount) return
        val hs = halftime.state.value
        if (hs == TimerState.Running || hs == TimerState.Paused) return // halftime still live
        if (period.value == halftimeAfter) {
            // An Idle break stays pending: the official starts it or skips it. Only a
            // break that already finished before process death rolls into the next period.
            if (hs == TimerState.Finished) advancePeriod()
        } else {
            advancePeriod()
        }
    }

    // Alerts belong to the match, including while the Activity is stopped or in ambient mode.
    fun alerts(vibrate: (AlertEvent) -> Unit) {
        game.onStarted = { vibrate(AlertEvent.CLOCK_START) }
        game.onStopped = { vibrate(AlertEvent.CLOCK_STOP) }
        game.onTick = { ms ->
            val warningMark = config.playClockWarningMs
            when {
                ms in config.twoMinuteWarningEndMs..config.twoMinuteWarningStartMs ->
                    vibrate(AlertEvent.TWO_MINUTE)
                // One medium when the 10 s mark is crossed...
                ms <= warningMark && ms > warningMark - 1_000L -> vibrate(AlertEvent.PLAY_TEN_SECONDS)
                // ...then one short per second through the last five.
                ms in 1L..5_000L -> vibrate(AlertEvent.PLAY_LAST_FIVE)
            }
        }
        // The period hand-off already lives in init; append the period-end alert.
        val periodHandOff = game.onFinish
        game.onFinish = {
            periodHandOff()
            vibrate(AlertEvent.PERIOD_END)
        }
        play.onTick = { if (TimerRules.shouldVibratePlayClockWarning(it, play.state.value, config)) vibrate(AlertEvent.PLAY_TICK) }
        play.onFinish = { vibrate(AlertEvent.PLAY_CLOCK_END) }
        timeout.onTick = { if (TimerRules.shouldVibrateTimeoutWarning(it, timeout.state.value, config)) vibrate(AlertEvent.TIMEOUT_TICK) }
        timeout.onFinish = { vibrate(AlertEvent.TIMEOUT_END) }
        seven.onFinish = { if (flag) vibrate(AlertEvent.SEVEN_SECOND_END) }
    }
}

/** Main thread only. Activity and sticky service share exactly one set of clocks per process. */
internal class MatchSessions(
    context: Context,
    private val scheduler: CountdownScheduler = AndroidCountdownScheduler(),
    private val boot: Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1),
    val history: MatchHistoryRepository = MatchHistoryRepository(SharedPrefsMatchHistoryStore(context)),
    private val wallTime: () -> Long = System::currentTimeMillis
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("active_match_v1", Context.MODE_PRIVATE)
    var current by mutableStateOf<Match?>(null)
        private set

    /** Durable id of the active match, reused on restore. Null when no match is active. */
    var currentMatchId: String? = null
        private set

    /** Records and charges timeouts for the active match (#84). Null when no match is active. */
    var timeoutController: TimeoutController? = null
        private set
    /** Records touchdowns with team, jersey and mode-specific clock handling (#85). Null when no match is active. */
    var touchdownController: TouchdownController? = null
        private set
    var onServiceUpdate: (() -> Unit)? = null
    var editingSettings = false
        set(value) {
            field = value
            if (current == null) onServiceUpdate?.invoke()
        }

    val idle get() = current == null && !editingSettings

    /** Publishes every persisted history change to the paired phone (#88). Fire-and-forget. */
    private val historyPublisher: MatchHistoryPublisher =
        WearableMatchHistoryPublisher.create(app, history)

    init {
        if (prefs.contains("duration")) {
            val config = AppTimerSettings.asTimerConfig().copy(
                timeoutDurationMs = prefs.getLong("timeoutMs", 60_000),
                twoMinuteWarningStartMs = prefs.getLong("warning", 120_000),
                twoMinuteWarningEndMs = prefs.getLong("warningEnd", 115_000)
            )
            val match = Match(
                prefs.getLong("duration", 0),
                prefs.getBoolean("flag", false),
                config,
                scheduler,
                prefs.getInt("period", 1)
            )
            // elapsedRealtime resets on reboot. Only then fall back to the wall-clock delta.
            val offset = if (boot == prefs.getInt("boot", -1)) 0L else {
                scheduler.now() - prefs.getLong("elapsed", 0) -
                    (wallTime() - prefs.getLong("wall", 0)).coerceAtLeast(0)
            }
            match.clocks.forEach { (key, clock) -> clock.restore(readClock(key, offset)) }
            match.settlePeriodAfterRestore()
            currentMatchId = resolveMatchId()
            attach(match)
        }
        historyPublisher.start()
        // Reset acknowledged matches once the phone merges them (#103). Fire-and-forget.
        WearableSyncAckReceiver.start(app, history)
    }

    /**
     * Reuses the stored match id, or upgrades a session saved before match history existed by
     * creating a durable record for it. The id is written back at once so a process death cannot
     * orphan the new record or duplicate it on the next restore.
     */
    private fun resolveMatchId(): String {
        val stored = prefs.getString("matchId", null)
        if (stored != null && history.match(stored) != null) return stored
        val flag = prefs.getBoolean("flag", false)
        val record = history.createMatch(
            MatchMode.fromFlag(flag),
            if (flag) 2 else 4,
            prefs.getLong("wall", wallTime()),
            AppTimerSettings.timeoutsPerHalfFor(flag)
        )
        prefs.edit { putString("matchId", record.id) }
        return record.id
    }

    fun begin(duration: Long, flag: Boolean) {
        if (current != null) return
        val record = history.createMatch(
            MatchMode.fromFlag(flag),
            if (flag) 2 else 4,
            wallTime(),
            AppTimerSettings.timeoutsPerHalfFor(flag)
        )
        currentMatchId = record.id
        attach(Match(duration, flag, AppTimerSettings.asTimerConfig(), scheduler))
    }

    private fun attach(match: Match) {
        current = match
        // The allowance is the one saved with the match, so later Settings changes only affect new
        // games. Fall back to the current setting only if the record predates per-half allowances.
        timeoutController = currentMatchId?.let { id ->
            val mode = MatchMode.fromFlag(match.flag)
            val allowance = history.match(id)?.timeoutsPerHalf
                ?: AppTimerSettings.timeoutsPerHalfFor(match.flag)
            TimeoutController(history, id, mode, allowance, match.game, match.period, scheduler, match.timeout)
        }
        // The two-minute threshold is the one snapshotted with the match, so the touchdown clock
        // policy uses the game's own setting even after a process recreation (#85).
        touchdownController = currentMatchId?.let { id ->
            TouchdownController(
                history,
                id,
                MatchMode.fromFlag(match.flag),
                match.config.twoMinuteWarningStartMs,
                match.game,
                match.period,
                scheduler,
                wallTime
            )
        }
        match.alerts { TimerUtils.alert(app, it) }
        match.clocks.values.forEach { clock ->
            clock.onChange = { if (current === match) save(match) }
        }
        save(match)
    }

    fun end() {
        // Archive the match in the durable history before the active preferences are cleared.
        currentMatchId?.let { history.completeMatch(it) }
        current?.clocks?.values?.forEach { it.cancel() }
        current = null
        currentMatchId = null
        timeoutController = null
        touchdownController = null
        prefs.edit { clear() }
        onServiceUpdate?.invoke()
    }

    // One edit per transition, never per tick. Saving the deadline avoids accumulating rounding errors.
    private fun save(match: Match) {
        if (match.complete) return end()
        prefs.edit {
            putLong("duration", match.duration)
            putBoolean("flag", match.flag)
            putInt("period", match.period.value)
            putLong("timeoutMs", match.config.timeoutDurationMs)
            putLong("warning", match.config.twoMinuteWarningStartMs)
            putLong("warningEnd", match.config.twoMinuteWarningEndMs)
            putInt("boot", boot)
            putLong("elapsed", scheduler.now())
            putLong("wall", wallTime())
            currentMatchId?.let { putString("matchId", it) }
            match.clocks.forEach { (key, clock) -> writeClock(key, clock.snapshot()) }
        }
        onServiceUpdate?.invoke()
    }

    private fun SharedPreferences.Editor.writeClock(key: String, clock: ClockSnapshot) {
        val state = when (clock.state) {
            TimerState.Running -> "running"
            TimerState.Paused -> "paused"
            TimerState.Finished -> "finished"
            TimerState.Idle -> "idle"
        }
        putString(key, state).putLong("$key.value", clock.valueMs).putLong("$key.preset", clock.presetMs ?: 0L)
    }

    private fun readClock(key: String, offset: Long): ClockSnapshot {
        val state = when (prefs.getString(key, null)) {
            "running" -> TimerState.Running
            "paused" -> TimerState.Paused
            "finished" -> TimerState.Finished
            else -> TimerState.Idle
        }
        val value = prefs.getLong("$key.value", 0) + if (state == TimerState.Running) offset else 0L
        return ClockSnapshot(state, value, prefs.getLong("$key.preset", 0).takeIf { it > 0 })
    }
}
