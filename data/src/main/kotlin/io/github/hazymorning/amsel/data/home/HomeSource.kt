package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.RecommendationRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface HomeSource {
    val layout: StateFlow<HomeLayout?>
    val items: StateFlow<Map<SectionOption, SectionItems>?>

    /** Home keeps only the first items, so a See all page reloads on it. */
    val changes: Flow<SectionOption>

    val rows: StateFlow<List<RecommendationRow>>

    suspend fun loadRows()

    suspend fun edit(change: (HomeLayout) -> HomeLayout)

    /** [reshuffle]: random albums anew too, as a pull at Home's top asks. */
    suspend fun refresh(reshuffle: Boolean = false)

    suspend fun reloadFailed()
}
