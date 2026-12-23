package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.OrderedToggles
import io.github.hazymorning.amsel.ui.screens.library.LibraryKind

@Composable
fun LibraryKindsScreen(
    kinds: OrderedToggles<LibraryKind>,
    held: Set<LibraryKind>,
    onChange: (OrderedToggles<LibraryKind>) -> Unit,
    onBack: () -> Unit,
) {
    val waits = stringResource(R.string.library_kind_waits)
    ArrangeScreen(
        title = stringResource(PlaybackR.string.library),
        hint = stringResource(R.string.library_kinds_hint),
        arrangement = kinds,
        fixed = null,
        fixedLine = stringResource(R.string.library_kind_last_stays),
        onChange = onChange,
        onBack = onBack,
        note = { if (it in held) null else waits },
    )
}

@Composable
fun LibraryKindsRoute(navigator: Navigator) {
    val graph = LocalContext.current.graph
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    val types by graph.data.library.heldTypes.collectAsStateWithLifecycle(emptySet())
    val downloads by graph.downloading.rows.collectAsStateWithLifecycle(emptyList())
    LibraryKindsScreen(
        kinds = LibraryKind.arrangement(prefs?.libraryKinds),
        held = LibraryKind.entries.filter { it.isHeld(types, downloads.isNotEmpty()) }.toSet(),
        onChange = { graph.saveSetting { setLibraryKinds(it.tokens) } },
        onBack = navigator::back,
    )
}
