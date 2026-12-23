package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.navigation.BarItem
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.OrderedToggles

@Composable
fun BarScreen(places: OrderedToggles<BarItem>, onChange: (OrderedToggles<BarItem>) -> Unit, onBack: () -> Unit) {
    val hidden = stringResource(R.string.bar_settings_hidden)
    ArrangeScreen(
        title = stringResource(R.string.settings_bar),
        hint = stringResource(R.string.bar_hint),
        arrangement = places,
        fixed = BarItem.Home,
        fixedLine = stringResource(R.string.bar_home_stays),
        onChange = onChange,
        onBack = onBack,
        max = BarItem.MAX,
        fullLine = stringResource(R.string.bar_full),
        note = { place -> hidden.takeIf { place == BarItem.Settings && place !in places.shown } },
    )
}

@Composable
fun DockScreen(
    controls: OrderedToggles<DockControl>,
    onChange: (OrderedToggles<DockControl>) -> Unit,
    onBack: () -> Unit,
) = ArrangeScreen(
    title = stringResource(R.string.settings_dock),
    hint = stringResource(R.string.dock_hint),
    arrangement = controls,
    fixed = DockControl.PlayPause,
    fixedLine = stringResource(R.string.dock_play_stays),
    onChange = onChange,
    onBack = onBack,
    max = DockControl.MAX,
    fullLine = stringResource(R.string.dock_full),
)

@Composable
fun BarRoute(navigator: Navigator) {
    val graph = LocalContext.current.graph
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    BarScreen(
        places = BarItem.arrangement(prefs?.barPlaces),
        onChange = { graph.saveSetting { setBarPlaces(it.tokens) } },
        onBack = navigator::back,
    )
}

@Composable
fun DockRoute(navigator: Navigator) {
    val graph = LocalContext.current.graph
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    DockScreen(
        controls = DockControl.arrangement(prefs?.dockControls),
        onChange = { graph.saveSetting { setDockControls(it.tokens) } },
        onBack = navigator::back,
    )
}
