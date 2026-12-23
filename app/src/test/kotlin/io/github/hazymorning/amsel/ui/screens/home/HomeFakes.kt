package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.app.Tip
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.HomeSection
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.SpokenWord

internal fun homeActions(
    open: (MediaUi, List<MediaUi>) -> Unit = { _, _ -> },
    resume: (MediaUi) -> Unit = {},
    more: (MediaUi) -> Unit = {},
    search: () -> Unit = {},
    settings: (() -> Unit)? = null,
    openWebUi: () -> Unit = {},
    refresh: () -> Unit = {},
    tipGone: (Tip) -> Unit = {},
    setEditing: (Boolean) -> Unit = {},
    edit: (HomeLayout.() -> HomeLayout) -> Unit = {},
) = HomeActions(
    open = open,
    resume = resume,
    more = more,
    seeAll = {},
    search = search,
    settings = settings,
    openWebUi = openWebUi,
    refresh = refresh,
    retry = {},
    tipGone = tipGone,
    setEditing = setEditing,
    edit = edit,
)

internal fun HomeUiState.stored() = HomeLayout(
    sections.map { section ->
        val pins = if (section.option == SectionOption.Pinned) section.items.map { it.key } else emptyList()
        HomeSection(section.id, section.option, section.layout, section.title, pins = pins)
    },
)

@Composable
internal fun TestHome(state: HomeUiState, actions: HomeActions = homeActions(), tip: Tip? = null) =
    HomeScreen(state, actions, tip)

@Composable
internal fun TestSectionOptions(
    current: SectionOption,
    spoken: SpokenWord = SpokenWord(books = true, podcasts = true, newEpisodes = true),
    rows: List<RecommendationRow> = emptyList(),
    currentRow: RecommendationRow? = null,
) = SectionOptionSheetContent(
    current,
    spoken,
    rows,
    currentRow,
    title = stringResource(R.string.home_edit_what),
    onRow = {},
    onSelect = {},
)
