package io.github.hazymorning.amsel.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.components.ChoiceSheet
import io.github.hazymorning.amsel.ui.navigation.Arrangeable
import io.github.hazymorning.amsel.ui.navigation.BarItem
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.screens.library.LibraryKind
import io.github.hazymorning.amsel.ui.screens.library.libraryKinds
import io.github.hazymorning.amsel.ui.theme.AmselSheet
import io.github.hazymorning.amsel.ui.theme.ThemeMode

@Composable
fun AppearanceScreen(
    theme: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    onLanguage: (() -> Unit)?,
    onBack: () -> Unit,
    open: (Route) -> Unit,
    ownWidgetCss: Boolean,
    homeSections: Int,
    library: List<LibraryKind>,
    dock: List<DockControl>,
    bar: List<BarItem>,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingsPage(
        stringResource(R.string.settings_appearance),
        onBack,
        stringResource(R.string.appearance_intro),
    ) {
        SettingsBlock {
            row { shape ->
                ValueRow(stringResource(R.string.settings_theme), stringResource(theme.label), shape) {
                    choosing = true
                }
            }
            row { shape ->
                SettingRow(
                    stringResource(R.string.widget_css),
                    shape,
                    subtitle = stringResource(if (ownWidgetCss) R.string.widget_css_own else R.string.widget_css_amsel),
                    onClick = { open(Route.WidgetCssEditor) },
                )
            }
            if (onLanguage != null) {
                row { shape ->
                    SettingRow(
                        stringResource(R.string.settings_language),
                        shape,
                        subtitle = stringResource(R.string.settings_language_current),
                        onClick = onLanguage,
                        trailing = { ExternalGlyph() },
                    )
                }
            }
        }
        SettingsGroup(stringResource(R.string.settings_arrange), above = BetweenGroups) {
            row { shape ->
                SettingRow(
                    stringResource(R.string.tab_home),
                    shape,
                    subtitle = pluralStringResource(R.plurals.settings_home_sections, homeSections, homeSections),
                    onClick = { open(Route.HomeEdit) },
                )
            }
            fun arrange(@StringRes title: Int, items: List<Arrangeable>, route: Route) = row { shape ->
                val names = items.map { stringResource(it.label) }.joinToString(", ")
                SettingRow(stringResource(title), shape, subtitle = names, onClick = { open(route) })
            }
            arrange(PlaybackR.string.library, library, Route.LibraryKinds)
            arrange(R.string.settings_dock, dock, Route.Dock)
            arrange(R.string.settings_bar, bar, Route.Bar)
        }
    }
    if (choosing) {
        AmselSheet(onDismiss = { choosing = false }) {
            ChoiceSheet(
                stringResource(R.string.settings_theme),
                ThemeMode.entries,
                theme,
                label = { stringResource(it.label) },
                onPick = {
                    onThemeChange(it)
                    close()
                },
            )
        }
    }
}

@Composable
fun AppearanceRoute(navigator: Navigator) {
    val context = LocalContext.current
    val graph = context.graph
    val viewModel = rememberSettingsViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val held by graph.data.library.heldTypes.collectAsStateWithLifecycle(emptySet())
    val home by graph.data.home.layout.collectAsStateWithLifecycle()
    val downloaded by graph.downloading.rows.collectAsStateWithLifecycle(emptyList())
    val widgetCss by graph.widgets.css.texts.collectAsStateWithLifecycle(null)
    val prefs = state.prefs
    AppearanceScreen(
        theme = state.theme,
        onThemeChange = viewModel::onThemeChange,
        onLanguage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            { context.openLanguageSettings() }
        } else {
            null
        },
        onBack = navigator::back,
        open = navigator::open,
        ownWidgetCss = widgetCss?.isNotEmpty() == true,
        homeSections = (home ?: HomeLayout()).sections.size,
        library = libraryKinds(LibraryKind.arrangement(prefs.libraryKinds).visible, held, downloaded.isNotEmpty()),
        dock = DockControl.arrangement(prefs.dockControls).visible,
        bar = BarItem.of(prefs.barPlaces),
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Context.openLanguageSettings() {
    val app = Uri.fromParts("package", packageName, null)
    try {
        startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, app))
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
    }
}
