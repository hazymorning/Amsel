package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.RecommendationRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

// An interface so tests can use a fake.
interface HomeSource {
    val layout: StateFlow<HomeLayout?>
    val items: StateFlow<Map<SectionOption, SectionItems>?>

    /** Each option just loaded or changed: Home keeps only the first items, so a See all page reloads on it. */
    val changes: Flow<SectionOption>

    /** The rows the music services offered when last asked by [loadRows]. */
    val rows: StateFlow<List<RecommendationRow>>

    suspend fun loadRows()

    suspend fun edit(change: (HomeLayout) -> HomeLayout)

    suspend fun refresh()

    suspend fun reloadFailed()
}
