package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.HintKind
import io.github.hazymorning.amsel.data.HINTS_ALL
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.navigation.Navigator

/** The switch for all has a key of its own, so each hint keeps its choice while all are off. */
@Composable
fun HintsScreen(kinds: List<HintKind>, off: Set<String>, onChange: (Set<String>) -> Unit, onBack: () -> Unit) {
    val all = HINTS_ALL !in off
    val set = { key: String, on: Boolean -> onChange(if (on) off - key else off + key) }
    SettingsPage(stringResource(R.string.hints), onBack, stringResource(R.string.hints_intro)) {
        SettingsBlock {
            row { shape ->
                val detail = stringResource(R.string.hints_all_detail)
                ToggleRow(stringResource(R.string.hints_all), all, shape, detail = detail) { set(HINTS_ALL, it) }
            }
        }
        if (all) {
            SettingsGroup(stringResource(R.string.hints_when), above = BetweenGroups) {
                for (kind in kinds) {
                    row { shape ->
                        val suggests = stringResource(kind.suggests)
                        ToggleRow(stringResource(kind.situation), kind.isOn(off), shape, detail = suggests) {
                            set(kind.key, it)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HintsRoute(navigator: Navigator) {
    val graph = LocalContext.current.graph
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    HintsScreen(
        kinds = HintKind.all(prefs?.speakersFromAway == true),
        off = prefs?.hintsOff.orEmpty(),
        onChange = { graph.saveSetting { setHintsOff(it) } },
        onBack = navigator::back,
    )
}
