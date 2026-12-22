package yt.javi.gridirontimer.presentation.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import yt.javi.gridirontimer.presentation.theme.backgroundGradientBrush
import yt.javi.gridirontimer.presentation.theme.animatedValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.tooling.preview.devices.WearDevices
import yt.javi.gridirontimer.R
import yt.javi.gridirontimer.presentation.MainActivity.Screen
import yt.javi.gridirontimer.presentation.Match
import yt.javi.gridirontimer.presentation.theme.GridironTimerTheme
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.TimerPreset
import yt.javi.gridirontimer.presentation.viewmodel.TimerPresets

@Composable
internal fun MainScreen(
    navController: NavController,
    match: Match? = null,
    onBegin: (Long, Boolean) -> Unit = { _, _ -> },
    onEnd: () -> Unit = {},
    onResetHistory: () -> Unit = {},
    evictionNotice: MatchHistoryRepository.HistoryEviction? = null,
) {
    var confirming by remember(match) { mutableStateOf(false) }
    var confirmingReset by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    val flagDurationMs = AppTimerSettings.flagGameDurationMs
    val tackleDurationMs = AppTimerSettings.tackleGameDurationMs
    LaunchedEffect(Unit) { reveal = true }
    val titleAlpha = animatedValue(
        if (reveal) 1f else 0f,
        spring(dampingRatio = 0.85f, stiffness = 220f),
        "title_alpha"
    )
    val topButtonScale = animatedValue(
        if (reveal) 1f else 0.9f,
        spring(dampingRatio = 0.72f, stiffness = 280f),
        "flag_scale"
    )
    val bottomButtonScale = animatedValue(
        if (reveal) 1f else 0.88f,
        spring(dampingRatio = 0.7f, stiffness = 250f),
        "tackle_scale"
    )
    val bg = backgroundGradientBrush(Color(0xFF16243A))
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(10.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    modifier = Modifier.alpha(titleAlpha),
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colors.onSurface
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (match != null) {
                    Button(
                        onClick = {
                            confirming = false
                            navController.navigate(Screen.Timer.createRoute(match.duration, match.flag))
                        },
                        modifier = Modifier.width(124.dp).height(44.dp)
                    ) { Text(stringResource(R.string.resume)) }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { if (confirming) onEnd() else confirming = true },
                        modifier = Modifier.width(124.dp).height(44.dp),
                        colors = ButtonDefaults.secondaryButtonColors()
                    ) {
                        Text(
                            stringResource(if (confirming) R.string.confirm_end else R.string.end_match),
                            fontSize = 14.sp
                        )
                    }
                } else {
                    Button(
                        onClick = { onBegin(flagDurationMs, true) },
                        modifier = Modifier
                            .width(124.dp)
                            .height(44.dp)
                            .scale(topButtonScale),
                        colors = ButtonDefaults.primaryButtonColors()
                    ) {
                        Text(
                            text = stringResource(R.string.flag),
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { onBegin(tackleDurationMs, false) },
                        modifier = Modifier
                            .width(124.dp)
                            .height(44.dp)
                            .scale(bottomButtonScale),
                        colors = ButtonDefaults.secondaryButtonColors()
                    ) {
                        Text(
                            text = stringResource(R.string.tackle),
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (AppTimerSettings.activePreset == TimerPreset.CUSTOM) {
                        // The CUSTOM preset adds its own start button: the match begins with
                        // the user-configured clocks and period structure.
                        val (customDuration, customFlag) = TimerPresets.customMatchStart(
                            AppTimerSettings.customPresetConfig,
                            tackleDurationMs
                        )
                        Button(
                            onClick = { onBegin(customDuration, customFlag) },
                            modifier = Modifier
                                .width(124.dp)
                                .height(40.dp),
                            colors = ButtonDefaults.secondaryButtonColors()
                        ) {
                            Text(
                                text = stringResource(R.string.preset_custom),
                                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Button(
                        onClick = { navController.navigate(Screen.CustomTimer.route) },
                        modifier = Modifier
                            .width(124.dp)
                            .height(36.dp),
                        colors = ButtonDefaults.secondaryButtonColors()
                    ) {
                        Text(
                            text = stringResource(R.string.settings),
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        )
                    }
                    // Manual history reset (#103): only between matches, and only after a second
                    // tap confirms. The repository refuses while a match is active or unfinished.
                    if (match == null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (confirmingReset) {
                                    confirmingReset = false
                                    onResetHistory()
                                } else {
                                    confirmingReset = true
                                }
                            },
                            modifier = Modifier
                                .width(124.dp)
                                .height(36.dp),
                            colors = ButtonDefaults.secondaryButtonColors()
                        ) {
                            Text(
                                text = stringResource(
                                    if (confirmingReset) R.string.reset_history_confirm
                                    else R.string.reset_history
                                ),
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                    evictionNotice?.let { eviction ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                R.string.history_eviction_notice,
                                eviction.evictedMatchIds.size
                            ),
                            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Normal),
                            color = Color(0xFF9FB4D6),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }
        // Discreet battery readout, shared with the timer screen.
        BatteryIndicator(modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Preview(device = WearDevices.SMALL_ROUND, showSystemUi = true)
@Composable
fun DefaultPreview() {
    GridironTimerTheme {
        MainScreen(rememberSwipeDismissableNavController())
    }
}
