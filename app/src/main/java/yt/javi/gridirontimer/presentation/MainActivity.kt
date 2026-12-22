/* While this template provides a good starting point for using Wear Compose, you can always
 * take a look at https://github.com/android/wear-os-samples/tree/main/ComposeStarter to find the
 * most up to date changes to the libraries and their usages.
 */

package yt.javi.gridirontimer.presentation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.ambient.AmbientLifecycleObserver
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import yt.javi.gridirontimer.presentation.theme.GridironTimerTheme
import yt.javi.gridirontimer.presentation.views.CustomTimerScreen
import yt.javi.gridirontimer.presentation.views.MainScreen
import yt.javi.gridirontimer.presentation.views.MatchSummaryScreen
import yt.javi.gridirontimer.presentation.views.StemHandlerCallbacks
import yt.javi.gridirontimer.presentation.views.TimerScreen

class MainActivity : ComponentActivity() {
    private var onStemPrimaryPressed: (() -> Unit)? = null
    private var onStemPrimaryDoublePressed: (() -> Unit)? = null
    private var onStemPrimaryTriplePressed: (() -> Unit)? = null
    private var onStemPrimaryLongPressed: (() -> Unit)? = null
    private var onRotaryScroll: ((Float) -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastStemPrimaryPressAt = 0L
    private var stemPressCount = 0
    private var pendingSinglePress: Runnable? = null
    private var pendingDoublePress: Runnable? = null
    private var stemPrimaryDownTime = 0L

    private val sessions get() = (application as TimerApplication).sessions
    private val displayPrefs by lazy { getSharedPreferences("display", MODE_PRIVATE) }
    private var keepOn by mutableStateOf(true)
    private var resumeRequest by mutableIntStateOf(0)
    private val releaseDisplay = Runnable {
        if (sessions.idle) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    private lateinit var notificationPermissionRequest: ActivityResultLauncher<String>

    private fun updateDisplay() {
        mainHandler.removeCallbacks(releaseDisplay)
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (sessions.idle) mainHandler.postDelayed(releaseDisplay, HOME_IDLE_MS)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun ensureService() {
        if (sessions.current != null && sessions.onServiceUpdate == null) {
            startForegroundService(Intent(this, TimerService::class.java))
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        ensureService()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        resumeRequest++
    }

    private var isAmbientMode by mutableStateOf(false)

    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            isAmbientMode = true
        }

        override fun onExitAmbient() {
            isAmbientMode = false
        }

        override fun onUpdateAmbient() {
            // Optional: Handle periodic updates (once per minute)
        }
    }

    private var ambientObserver: AmbientLifecycleObserver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        try {
            ambientObserver = AmbientLifecycleObserver(this, ambientCallback).also {
                lifecycle.addObserver(it)
            }
        } catch (e: NoClassDefFoundError) {
            // Handling for environments where Wearable classes are missing (e.g. some unit tests)
        }

        notificationPermissionRequest = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            // Notifications posted while the permission was denied stay blocked, so after
            // a grant we make the running service re-post its ongoing activity.
            if (granted && sessions.current != null) {
                startForegroundService(Intent(this, TimerService::class.java))
            }
        }

        keepOn = displayPrefs.getBoolean("keepOn", true)
        updateDisplay()
        requestNotificationPermission()
        setContent {
            GridironTimerTheme {
                WearApp(isAmbientMode)
            }
        }
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return if (isControlButton(event.keyCode, event)) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> onKeyDown(event.keyCode, event)
                KeyEvent.ACTION_UP -> onKeyUp(event.keyCode, event)
                else -> true
            }
        } else {
            super.dispatchKeyEvent(event)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isControlButton(keyCode, event)) {
            if (event.repeatCount > 0) {
                // Ignore key repeats
                return true
            }
            stemPrimaryDownTime = event.eventTime
            val now = System.currentTimeMillis()
            val withinMultiPressWindow = now - lastStemPrimaryPressAt <= MULTI_PRESS_WINDOW_MS

            if (withinMultiPressWindow) {
                stemPressCount++
            } else {
                stemPressCount = 1
            }

            // Cancel any pending single or double press actions
            pendingSinglePress?.let { mainHandler.removeCallbacks(it) }
            pendingDoublePress?.let { mainHandler.removeCallbacks(it) }
            pendingSinglePress = null
            pendingDoublePress = null

            when (stemPressCount) {
                1 -> {
                    // Schedule single press action
                    pendingSinglePress = Runnable { 
                        onStemPrimaryPressed?.invoke()
                        stemPressCount = 0
                    }.also {
                        mainHandler.postDelayed(it, MULTI_PRESS_WINDOW_MS)
                    }
                }
                2 -> {
                    // Schedule double press action
                    pendingDoublePress = Runnable { 
                        onStemPrimaryDoublePressed?.invoke()
                        stemPressCount = 0
                    }.also {
                        mainHandler.postDelayed(it, MULTI_PRESS_WINDOW_MS)
                    }
                }
                3 -> {
                    // Execute triple press immediately
                    onStemPrimaryTriplePressed?.invoke()
                    stemPressCount = 0
                }
            }

            lastStemPrimaryPressAt = now
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isControlButton(keyCode, event)) {
            val pressDuration = event.eventTime - stemPrimaryDownTime
            if (pressDuration >= LONG_PRESS_DURATION_MS) {
                // Cancel any pending actions
                pendingSinglePress?.let { mainHandler.removeCallbacks(it) }
                pendingDoublePress?.let { mainHandler.removeCallbacks(it) }
                pendingSinglePress = null
                pendingDoublePress = null
                stemPressCount = 0
                
                onStemPrimaryLongPressed?.invoke()
            }
            // Always consume the control button event
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    /**
     * Rotary crown / bezel events arrive as generic motion events with a scroll axis.
     * Forward the sign of the delta so screens can react one notch at a time.
     */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL) {
            val delta = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                .takeIf { it != 0f }
                ?: event.getAxisValue(MotionEvent.AXIS_SCROLL)
            if (delta != 0f) {
                onRotaryScroll?.invoke(delta)
                return true
            }
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(releaseDisplay)
        pendingSinglePress?.let { mainHandler.removeCallbacks(it) }
        pendingDoublePress?.let { mainHandler.removeCallbacks(it) }
        pendingSinglePress = null
        pendingDoublePress = null
        super.onDestroy()
    }

    sealed class Screen(val route: String) {
        object Main : Screen("main")
        object Timer : Screen("timer/{duration}/{mode}") {
            fun createRoute(duration: Long, isFlagMode: Boolean): String {
                val mode = if (isFlagMode) "flag" else "tackle"
                return "timer/$duration/$mode"
            }
        }

        object CustomTimer : Screen("custom_timer")

        /** Compact match summary: scores, timeouts and the event timeline with corrections (#87). */
        object MatchSummary : Screen("match_summary")
    }

    @Composable
    fun WearApp(isAmbient: Boolean) {
        val navController = rememberSwipeDismissableNavController()
        val match = sessions.current
        LaunchedEffect(match, keepOn) { updateDisplay() }
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = Screen.Main.route
        ) {
            composable(Screen.Main.route) {
                MainScreen(
                    navController, sessions.current,
                    onBegin = { duration, flag ->
                        sessions.begin(duration, flag)
                        ensureService()
                    },
                    onEnd = sessions::end,
                    onResetHistory = { sessions.history.resetHistory() },
                    evictionNotice = sessions.history.eviction
                )
            }
            composable(
                route = Screen.Timer.route,
                arguments = listOf(
                    navArgument("duration") { type = NavType.LongType },
                    navArgument("mode") { type = NavType.StringType }
                )
            ) {
                val active = sessions.current ?: return@composable
                TimerScreen(
                    duration = active.duration,
                    isFlagMode = active.flag,
                    timerConfig = active.config,
                    viewModels = active.models,
                    isAmbientMode = isAmbient,
                    timeoutController = sessions.timeoutController,
                    touchdownController = sessions.touchdownController,
                    onStartHalftime = active::startHalftime,
                    onSkipHalftime = active::skipHalftime,
                    onOpenMatchSummary = if (
                        sessions.timeoutController != null && sessions.touchdownController != null
                    ) {
                        { navController.navigate(Screen.MatchSummary.route) }
                    } else {
                        null
                    },
                    stemHandlerCallbacks = StemHandlerCallbacks(
                        onPrimaryChange = { handler -> onStemPrimaryPressed = handler },
                        onPrimaryDoubleChange = { handler -> onStemPrimaryDoublePressed = handler },
                        onPrimaryTripleChange = { handler -> onStemPrimaryTriplePressed = handler },
                        onPrimaryLongChange = { handler -> onStemPrimaryLongPressed = handler },
                        onRotaryChange = { handler -> onRotaryScroll = handler }
                    )
                )
            }
            composable(Screen.MatchSummary.route) {
                val active = sessions.current ?: return@composable
                val matchId = sessions.currentMatchId ?: return@composable
                val timeoutController = sessions.timeoutController ?: return@composable
                val touchdownController = sessions.touchdownController ?: return@composable
                MatchSummaryScreen(
                    history = sessions.history,
                    matchId = matchId,
                    isFlagMode = active.flag,
                    timeoutController = timeoutController,
                    touchdownController = touchdownController,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.CustomTimer.route) {
                LifecycleResumeEffect(Unit) {
                    sessions.editingSettings = true
                    updateDisplay()
                    onPauseOrDispose {
                        sessions.editingSettings = false
                        updateDisplay()
                    }
                }
                CustomTimerScreen(navController, keepOn) { enabled ->
                    keepOn = enabled
                    displayPrefs.edit { putBoolean("keepOn", enabled) }
                }
            }
        }
        // Restore a cold launch or notification tap, but let a deliberate swipe show Resume / End.
        // The match summary is a deliberate detour, so it is never hijacked back to the timer.
        LaunchedEffect(match, resumeRequest) {
            val route = navController.currentDestination?.route
            if (match != null &&
                route != Screen.Timer.route &&
                route != Screen.MatchSummary.route
            ) {
                navController.navigate(Screen.Timer.createRoute(match.duration, match.flag)) {
                    popUpTo(Screen.Main.route)
                    launchSingleTop = true
                }
            } else if (match == null && route == Screen.Timer.route) {
                navController.popBackStack(Screen.Main.route, inclusive = false)
            }
        }
    }

    /**
     * Checks if the given key event corresponds to a control button.
     * Accepts STEM_PRIMARY (real device), VOLUME_UP, DPAD_UP, and KEYCODE_UNKNOWN with scanCode 125 (emulator workarounds).
     */
    private fun isControlButton(keyCode: Int, event: KeyEvent): Boolean {
        return keyCode == KeyEvent.KEYCODE_STEM_PRIMARY ||
               keyCode == KeyEvent.KEYCODE_STEM_1 ||
               keyCode == KeyEvent.KEYCODE_STEM_2 ||
               keyCode == KeyEvent.KEYCODE_STEM_3 ||
               keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
               keyCode == KeyEvent.KEYCODE_DPAD_UP ||
               (keyCode == KeyEvent.KEYCODE_UNKNOWN && event.scanCode == VOLUME_BUTTON_SCAN_CODE)
    }

    private companion object {
        const val MULTI_PRESS_WINDOW_MS = 350L
        const val LONG_PRESS_DURATION_MS = 500L
        const val VOLUME_BUTTON_SCAN_CODE = 125  // Emulator volume button raw scan code
    }
}

internal fun parseIsFlagMode(mode: String?): Boolean = mode == "flag"
