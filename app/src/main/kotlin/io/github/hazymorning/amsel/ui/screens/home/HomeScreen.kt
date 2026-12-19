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
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.LocalStartSearch
import io.github.hazymorning.amsel.ui.components.AmselPullToRefresh
import io.github.hazymorning.amsel.ui.components.EmptyState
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

@Composable
fun HomeScreen(
    state: HomeUiState,
    /** A tap on an item, with the items of its section: a song plays on through the songs after it there. */
    onOpen: (MediaUi, List<MediaUi>) -> Unit,
    onMore: (MediaUi) -> Unit,
    onSeeAll: (SectionUi) -> Unit,
    onOpenWebUi: () -> Unit,
    modifier: Modifier = Modifier,
    editor: HomeEditor = HomeEditor.None,
    onRetry: () -> Unit = {},
    /** A tap on an item of a section of what is in progress. */
    onResume: (MediaUi) -> Unit = { onOpen(it, emptyList()) },
    /** Settings at Home's end; null while they have their own place in the bar. */
    onSettings: (() -> Unit)? = null,
    /** A pull at Home's top; null for none. */
    onRefresh: (() -> Unit)? = null,
    tip: Tip? = null,
    onTipGone: (Tip) -> Unit = {},
    onSearch: () -> Unit = {},
) {
    BackHandler(enabled = state.editing) { editor.doneEditing() }
    // Only edit mode has a top bar; otherwise content starts under the status bar.
    val bar: (@Composable BoxScope.() -> Unit)? = if (state.editing) {
        {
            PageTopBar(
                stringResource(R.string.home_edit),
                onBack = null,
                shorterTitle = stringResource(R.string.home_edit_short),
            ) {
                TextAction(stringResource(R.string.home_edit_done), editor::doneEditing)
            }
        }
    } else {
        null
    }
    MaterialScreen(modifier, bar = bar) { insets ->
        if (state.editing || state.visible.isNotEmpty()) {
            val list = rememberLazyListState()
            // One composition whether the pull is on or off, so Home keeps its place as editing starts.
            AmselPullToRefresh(
                state.refreshing,
                onRefresh ?: {},
                firstLine = Space.Group,
                modifier = Modifier.fillMaxSize(),
                enabled = onRefresh != null && !state.editing && !state.loading,
                scroll = list,
            ) { itemActions ->
                Sections(
                    state,
                    onOpen,
                    onMore,
                    onSeeAll,
                    editor,
                    onResume,
                    insets,
                    list,
                    Modifier.fillMaxSize(),
                    tip,
                    onTipGone,
                    onSearch,
                    onSettings,
                    itemActions,
                )
            }
        } else {
            // Held sideways, the message and Settings under it may not fit: they scroll rather than overlap.
            val scroll = rememberScrollState()
            ScrollEdges(scroll)
            val message: @Composable (Modifier) -> Unit = { NothingToShow(state, editor, onRetry, onOpenWebUi, it) }
            BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
                val screen = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    if (onSettings != null) {
                        MessageOverSettings(screen, onSettings, message)
                    } else {
                        message(Modifier.fillMaxWidth().heightIn(min = screen))
                    }
                }
            }
        }
    }
}

@Composable
private fun NothingToShow(
    state: HomeUiState,
    editor: HomeEditor,
    onRetry: () -> Unit,
    onOpenWebUi: () -> Unit,
    modifier: Modifier,
) {
    when {
        state.offline -> EmptyState(
            R.drawable.ic_offline,
            stringResource(PlaybackR.string.error_not_connected),
            modifier,
            actionLabel = stringResource(R.string.retry),
            onAction = onRetry,
        )

        state.sections.isEmpty() -> EmptyState(
            R.drawable.ic_home,
            stringResource(R.string.home_no_sections),
            modifier,
            actionLabel = stringResource(R.string.home_edit_add_section),
            onAction = editor::startEditing,
        )

        state.libraryEmpty == true -> EmptyState(
            R.drawable.ic_library,
            stringResource(R.string.add_music),
            modifier,
            actionLabel = stringResource(R.string.open_music_assistant),
            onAction = onOpenWebUi,
        )

        // Sections without items are hidden; edit mode still shows them.
        state.libraryEmpty == false -> EmptyState(
            R.drawable.ic_home,
            stringResource(R.string.home_no_sections),
            modifier,
            actionLabel = stringResource(R.string.home_edit),
            onAction = editor::startEditing,
        )

        // Until the index answers, nothing rather than a message that may be wrong.
        else -> Spacer(modifier)
    }
}

/** [editOnly]: edit mode as a page of its own, opened from Settings, that goes back when editing ends. */
@Composable
fun HomeRoute(navigator: Navigator, modifier: Modifier = Modifier, editOnly: Boolean = false) {
    val graph = LocalContext.current.graph
    val viewModel = viewModel {
        val data = graph.data
        HomeViewModel(
            createSavedStateHandle(),
            data.home,
            data.session.state,
            data.library.syncing,
            data.library.synced,
            data.library.isEmpty,
            graph.mapper,
            graph.messages,
            graph.spokenWord,
            combine(graph.playing.speakers, graph.playing.speaker, HomeSpeakers::of),
            editOnly = editOnly,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    if (editOnly) {
        LaunchedEffect(Unit) { graph.tips.seen(Tip.EditHome) }
        LaunchedEffect(state.editing) { if (!state.editing) navigator.back() }
    }
    val actions = LocalAppActions.current
    val tips = graph.tips
    val tip by tips.current.collectAsStateWithLifecycle()
    // TalkBack announces every long-press action and reads Settings at Home's end: no tips.
    val told = touchExploration()
    val editor = remember(viewModel, tips) {
        object : HomeEditor by viewModel {
            override fun startEditing() {
                tips.seen(Tip.EditHome)
                viewModel.startEditing()
            }
        }
    }
    ReportDrawnWhen { state.hasContent }
    HomeScreen(
        state = state,
        onOpen = rememberOpenInList(navigator, asks = true),
        onMore = {
            tips.seen(Tip.More)
            actions.more(ActionTarget.Media(it))
        },
        onSeeAll = { section ->
            val own = section.id.takeIf { section.option == SectionOption.Pinned || section.row != null }
            navigator.open(Route.SeeAll(section.option, section.title ?: section.row?.name, own))
        },
        onOpenWebUi = { actions.openWebUi() },
        editor = editor,
        onRetry = rememberRetry(),
        onResume = rememberResume(asks = true),
        onSettings = {
            tips.seen(Tip.Settings)
            navigator.open(Route.Settings)
        }.takeIf { BarItem.Settings !in BarItem.of(prefs?.barPlaces) },
        tip = tip.takeUnless { told },
        onTipGone = tips::seen,
        onSearch = LocalStartSearch.current,
        // No reconnect, as in the Library: Home reloads by itself once connected, and the offline message retries.
        onRefresh = viewModel::refresh,
        modifier = modifier,
    )
}

/** Whether touch exploration (TalkBack) is on; updates when it changes. */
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
