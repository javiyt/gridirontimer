package yt.javi.gridirontimer.presentation.views

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import yt.javi.gridirontimer.presentation.theme.backgroundGradientBrush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import yt.javi.gridirontimer.R
import yt.javi.gridirontimer.presentation.viewmodel.AlertEvent
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings
import yt.javi.gridirontimer.presentation.viewmodel.TimerUtils

@Composable
fun CustomTimerScreen(
    navController: NavController,
    keepScreenOn: Boolean,
    onSaveDisplay: (Boolean) -> Unit
) {
    var alwaysOn by remember { mutableStateOf(keepScreenOn) }
    var flagMinutes by remember { mutableIntStateOf((AppTimerSettings.flagGameDurationMs / 60_000L).toInt()) }
    var tackleMinutes by remember { mutableIntStateOf((AppTimerSettings.tackleGameDurationMs / 60_000L).toInt()) }
    var timeoutSeconds by remember { mutableIntStateOf((AppTimerSettings.timeoutDurationMs / 1_000L).toInt()) }
    var twoMinuteWarningMinutes by remember { mutableIntStateOf((AppTimerSettings.twoMinuteWarningMs / 60_000L).toInt()) }
    var halftimeMinutes by remember { mutableIntStateOf((AppTimerSettings.halftimeDurationMs / 60_000L).toInt()) }
    var blackAndWhite by remember { mutableStateOf(AppTimerSettings.blackAndWhite) }
    var alertVolume by remember { mutableIntStateOf(AppTimerSettings.alertVolumePercent) }
    var mutedAlerts by remember { mutableStateOf(AppTimerSettings.mutedAlertEvents) }
    val context = LocalContext.current

    val bg = backgroundGradientBrush(Color(0xFF16243A))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Text(
                text = stringResource(R.string.settings),
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colors.onSurface)
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingStepper(
                label = stringResource(R.string.flag_game_clock),
                valueText = "$flagMinutes min",
                onDecrease = { flagMinutes = (flagMinutes - 1).coerceAtLeast(1) },
                onIncrease = { flagMinutes += 1 }
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingStepper(
                label = stringResource(R.string.tackle_game_clock),
                valueText = "$tackleMinutes min",
                onDecrease = { tackleMinutes = (tackleMinutes - 1).coerceAtLeast(1) },
                onIncrease = { tackleMinutes += 1 }
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingStepper(
                label = stringResource(R.string.two_minute_warning),
                valueText = "$twoMinuteWarningMinutes min",
                onDecrease = { twoMinuteWarningMinutes = (twoMinuteWarningMinutes - 1).coerceAtLeast(1) },
                onIncrease = { twoMinuteWarningMinutes += 1 }
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingStepper(
                label = stringResource(R.string.timeout_clock),
                valueText = "$timeoutSeconds s",
                onDecrease = { timeoutSeconds = (timeoutSeconds - 5).coerceAtLeast(5) },
                onIncrease = { timeoutSeconds += 5 }
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingStepper(
                label = stringResource(R.string.halftime_clock),
                valueText = "$halftimeMinutes min",
                onDecrease = { halftimeMinutes = (halftimeMinutes - 1).coerceAtLeast(1) },
                onIncrease = { halftimeMinutes += 1 }
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingStepper(
                label = stringResource(R.string.alert_volume),
                valueText = if (alertVolume == 0) stringResource(R.string.muted) else "$alertVolume%",
                onDecrease = { alertVolume = (alertVolume - 10).coerceAtLeast(0) },
                onIncrease = { alertVolume = (alertVolume + 10).coerceAtMost(100) }
            )

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    // Audition the beep with the pending volume before saving.
                    AppTimerSettings.alertVolumePercent = alertVolume
                    TimerUtils.playSound(context)
                },
                modifier = Modifier.width(132.dp).height(40.dp),
                colors = ButtonDefaults.secondaryButtonColors()
            ) {
                Text(stringResource(R.string.test_sound), fontSize = 13.sp)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { alwaysOn = !alwaysOn },
                modifier = Modifier.width(132.dp).height(40.dp),
                colors = ButtonDefaults.secondaryButtonColors()
            ) {
                Text(
                    stringResource(if (alwaysOn) R.string.screen_on else R.string.screen_auto),
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { blackAndWhite = !blackAndWhite },
                modifier = Modifier.width(132.dp).height(40.dp),
                colors = if (blackAndWhite) ButtonDefaults.primaryButtonColors() else ButtonDefaults.secondaryButtonColors()
            ) {
                Text(
                    stringResource(R.string.black_and_white),
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.vibrations),
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colors.onSurface)
            )
            AlertEvent.entries.forEach { event ->
                val muted = event.name in mutedAlerts
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(event.labelRes),
                        modifier = Modifier.weight(1f),
                        style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colors.onSurface)
                    )
                    Button(
                        onClick = {
                            mutedAlerts = if (muted) mutedAlerts - event.name else mutedAlerts + event.name
                            AppTimerSettings.mutedAlertEvents = mutedAlerts
                        },
                        colors = if (muted) ButtonDefaults.secondaryButtonColors() else ButtonDefaults.primaryButtonColors()
                    ) {
                        Text(
                            stringResource(if (muted) R.string.vibration_off else R.string.vibration_on),
                            fontSize = 13.sp
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = {
                    AppTimerSettings.flagGameDurationMs = flagMinutes * 60L * 1_000L
                    AppTimerSettings.tackleGameDurationMs = tackleMinutes * 60L * 1_000L
                    AppTimerSettings.timeoutDurationMs = timeoutSeconds * 1_000L
                    AppTimerSettings.twoMinuteWarningMs = twoMinuteWarningMinutes * 60L * 1_000L
                    AppTimerSettings.halftimeDurationMs = halftimeMinutes * 60L * 1_000L
                    AppTimerSettings.blackAndWhite = blackAndWhite
                    AppTimerSettings.alertVolumePercent = alertVolume
                    AppTimerSettings.mutedAlertEvents = mutedAlerts
                    AppTimerSettings.save()
                    onSaveDisplay(alwaysOn)
                    navController.popBackStack()
                },
                modifier = Modifier.width(110.dp),
                colors = ButtonDefaults.primaryButtonColors()
            ) {
                Text(stringResource(R.string.save))
            }
        }
    }
}

@Composable
private fun SettingStepper(
    label: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Text(
        text = label,
        style = TextStyle(
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colors.onSurface
        )
    )
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = onDecrease,
            colors = ButtonDefaults.secondaryButtonColors()
        ) {
            Text("-")
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = valueText,
            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colors.onBackground)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Button(
            onClick = onIncrease,
            colors = ButtonDefaults.primaryButtonColors()
        ) {
            Text("+")
        }
    }
}
