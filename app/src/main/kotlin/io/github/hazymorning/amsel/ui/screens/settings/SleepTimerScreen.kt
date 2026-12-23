package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.Prefs
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.ChoiceSheet
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.theme.AmselSheet

@Composable
fun SleepTimerScreen(prefs: Prefs, save: SaveSetting, onBack: () -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(R.string.sleep_timer), onBack, stringResource(R.string.sleep_intro)) {
        SettingsBlock {
            row { shape ->
                ValueRow(stringResource(R.string.settings_sleep_fade), fadeLabel(prefs.sleepFadeSec), shape) {
                    choosing = true
                }
            }
            row { shape ->
                ToggleRow(
                    stringResource(R.string.settings_sleep_shake),
                    prefs.sleepShake,
                    shape,
                    detail = stringResource(R.string.settings_sleep_shake_detail),
                ) { save { setSleepShake(it) } }
            }
            row { shape ->
                ToggleRow(
                    stringResource(R.string.settings_sleep_on_play),
                    prefs.sleepOnPlay,
                    shape,
                    detail = stringResource(R.string.settings_sleep_on_play_detail),
                ) { save { setSleepOnPlay(it) } }
            }
        }
    }
    if (choosing) {
        AmselSheet(onDismiss = { choosing = false }) {
            ChoiceSheet(
                stringResource(R.string.settings_sleep_fade),
                FADES,
                prefs.sleepFadeSec,
                label = { fadeLabel(it) },
                onPick = {
                    save { setSleepFade(it) }
                    close()
                },
            )
        }
    }
}

@Composable
private fun fadeLabel(seconds: Int): String =
    if (seconds == 0) stringResource(R.string.off) else stringResource(R.string.settings_sleep_seconds, seconds)

private val FADES = listOf(0, 10, 15, 30, 60)

@Composable
fun SleepTimerRoute(navigator: Navigator) {
    val graph = LocalContext.current.graph
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    SleepTimerScreen(prefs ?: Prefs(), graph::saveSetting, navigator::back)
}
