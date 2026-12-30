package io.github.hazymorning.amsel.ui.screens.home

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.app.Tip
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.LocalStartSearch
import io.github.hazymorning.amsel.ui.components.AmselPullToRefresh
import io.github.hazymorning.amsel.ui.components.EmptyState
import io.github.hazymorning.amsel.ui.components.FailedState
import io.github.hazymorning.amsel.ui.components.MaterialScreen
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.TextAction
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.navigation.BarItem
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.navigation.rememberOpenInList
import io.github.hazymorning.amsel.ui.navigation.rememberResume
import io.github.hazymorning.amsel.ui.rememberRetry
import io.github.hazymorning.amsel.ui.theme.Space
import kotlinx.coroutines.flow.combine

/** [settings] is null while they have their place in the bar. */
@Immutable
data class HomeActions(
    val open: (item: MediaUi, among: List<MediaUi>) -> Unit,
    val resume: (MediaUi) -> Unit,
    val more: (MediaUi) -> Unit,
    val seeAll: (SectionUi) -> Unit,
    val search: () -> Unit,
    val settings: (() -> Unit)?,
    val openWebUi: () -> Unit,
    val refresh: () -> Unit,
    val retry: () -> Unit,
    val tipGone: (Tip) -> Unit,
    val setEditing: (Boolean) -> Unit,
    val edit: (HomeLayout.() -> HomeLayout) -> Unit,
)

@Composable
fun HomeScreen(state: HomeUiState, actions: HomeActions, tip: Tip?) {
    BackHandler(enabled = state.editing) { actions.setEditing(false) }
    val bar: (@Composable BoxScope.() -> Unit)? = if (state.editing) {
        {
            PageTopBar(
                stringResource(R.string.home_edit),
                onBack = null,
                shorterTitle = stringResource(R.string.home_edit_short),
            ) {
                TextAction(stringResource(R.string.done), onClick = { actions.setEditing(false) })
            }
        }
    } else {
        null
    }
    MaterialScreen(bar = bar) { insets ->
        if (state.editing || state.visible.isNotEmpty()) {
            val list = rememberLazyListState()
            AmselPullToRefresh(
                state.refreshing,
                actions.refresh,
                firstLine = Space.Group,
                modifier = Modifier.fillMaxSize(),
                enabled = !state.editing && !state.loading,
                scroll = list,
            ) { itemActions -> Sections(state, actions, tip, list, insets, itemActions) }
        } else {
            val scroll = rememberScrollState()
            ScrollEdges(scroll)
            BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
                val screen = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    if (actions.settings != null) {
                        MessageOverSettings(screen, actions.settings) { NothingToShow(state, actions, it) }
                    } else {
                        NothingToShow(state, actions, Modifier.fillMaxWidth().heightIn(min = screen))
                    }
                }
            }
        }
    }
}

@Composable
private fun NothingToShow(state: HomeUiState, actions: HomeActions, modifier: Modifier) {
    when {
        state.offline -> FailedState(PlaybackR.string.error_not_connected, actions.retry, modifier)

        state.libraryEmpty == true -> EmptyState(
            R.drawable.ic_library,
            stringResource(R.string.add_music),
            modifier,
            actionLabel = stringResource(R.string.open_music_assistant),
            onAction = actions.openWebUi,
        )

        // Sections without items are hidden; edit mode still shows them.
        state.sections.isEmpty() || state.libraryEmpty == false -> EmptyState(
            R.drawable.ic_home,
            stringResource(R.string.home_no_sections),
            modifier,
            actionLabel = stringResource(
                if (state.sections.isEmpty()) R.string.home_edit_add_section else R.string.home_edit,
            ),
            onAction = { actions.setEditing(true) },
        )

        // Until the index answers, nothing rather than a message that may be wrong.
        else -> Spacer(modifier)
    }
}

@Composable
fun HomeRoute(navigator: Navigator, editOnly: Boolean = false) {
    val graph = LocalContext.current.graph
    val viewModel = viewModel {
        val data = graph.data
        HomeViewModel(
            createSavedStateHandle(),
            data.home,
            data.session.state,
            data.library.syncing,
            data.library.synced,
            data.library.isEmpty(),
            graph.mapper,
            graph.messages,
            graph.spokenWord,
            combine(graph.playing.allSpeakers, graph.playing.speaker, HomeSpeakers::of),
            editOnly = editOnly,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    if (editOnly) {
        LaunchedEffect(Unit) { graph.tips.seen(Tip.EditHome) }
        LaunchedEffect(state.editing) { if (!state.editing) navigator.back() }
    }
    val app = LocalAppActions.current
    val tips = graph.tips
    val tip by tips.current.collectAsStateWithLifecycle()
    // TalkBack announces every long-press action and reads Settings at Home's end: no tips.
    val told = touchExploration()
    ReportDrawnWhen { state.hasContent }
    HomeScreen(
        state,
        HomeActions(
            open = rememberOpenInList(navigator, asks = true),
            resume = rememberResume(asks = true),
            more = {
                tips.seen(Tip.More)
                app.more(ActionTarget.Media(it))
            },
            seeAll = { section ->
                val own = section.id.takeIf { section.option == SectionOption.Pinned || section.row != null }
                navigator.open(Route.SeeAll(section.option, section.title ?: section.row?.name, own))
            },
            search = LocalStartSearch.current,
            settings = {
                tips.seen(Tip.Settings)
                navigator.open(Route.Settings)
            }.takeIf { BarItem.Settings !in BarItem.of(prefs?.barPlaces) },
            openWebUi = app::openWebUi,
            refresh = viewModel::refresh,
            retry = rememberRetry(),
            tipGone = tips::seen,
            setEditing = { on ->
                if (on) tips.seen(Tip.EditHome)
                viewModel.setEditing(on)
            },
            edit = viewModel::edit,
        ),
        tip = tip.takeUnless { told },
    )
}

@Composable
private fun touchExploration(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java) ?: return false
    var on by remember(manager) { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}
