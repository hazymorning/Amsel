package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.data.ItemPosition
import io.github.hazymorning.amsel.data.library.ProgressUpdate
import io.github.hazymorning.amsel.data.readJson
import io.github.hazymorning.amsel.data.unlessStorageFull
import io.github.hazymorning.amsel.data.writeJson
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
internal data class HomeSnapshot(val serverId: String, val sections: Map<SectionOption, SectionItems>)

// Keyed by option, not by section, so a section whose layout changes redraws at once.
class HomeRepository(
    private val sources: SectionLoader,
    private val layouts: HomeLayoutStore,
    private val file: File,
    private val serverIds: Flow<String?>,
    scope: CoroutineScope,
    // Played here reloads for each new speaker.
    speakers: Flow<String?>,
) : HomeSource {
    private val _layout = MutableStateFlow<HomeLayout?>(null)

    /** Null until read. Home is its only writer, so each edit shows before it is saved. */
    override val layout: StateFlow<HomeLayout?> = _layout.asStateFlow()

    private val _rows = MutableStateFlow<List<RecommendationRow>>(emptyList())

    override val rows: StateFlow<List<RecommendationRow>> = _rows.asStateFlow()

    private val _items = MutableStateFlow<Map<SectionOption, SectionItems>?>(null)

    override val items: StateFlow<Map<SectionOption, SectionItems>?> = _items.asStateFlow()

    private val _changes = MutableSharedFlow<SectionOption>(
        extraBufferCapacity = SectionOption.entries.size,
        onBufferOverflow = DROP_OLDEST,
    )

    override val changes: Flow<SectionOption> = _changes.asSharedFlow()

    private val _loaded = MutableStateFlow(false)

    /** The splash screen stays until [load] has run, so Home's first frame shows the stored layout and items. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val layoutEdits = Mutex()
    private val writes = Mutex()
    private val failed: MutableSet<SectionOption> = ConcurrentHashMap.newKeySet()

    init {
        scope.launch {
            serverIds.distinctUntilChanged().collectLatest { id ->
                _rows.value = emptyList()
                _layout.value = if (id == null) HomeLayout() else layouts.layout(id)
            }
        }
        scope.launch {
            speakers.distinctUntilChanged().collect { speaker ->
                loaded.first { it }
                if (_items.value?.get(SectionOption.PlayedHere)?.speaker != speaker) {
                    orNullOnFailure { reload { it == SectionOption.PlayedHere } }
                }
            }
        }
    }

    suspend fun load() {
        try {
            layout.filterNotNull().first()
            val id = serverIds.first() ?: return
            if (_items.value != null) return
            val snapshot = withContext(Dispatchers.IO) { file.readJson(HomeSnapshot.serializer()) }
            if (snapshot?.serverId == id) _items.compareAndSet(null, snapshot.sections)
        } finally {
            _loaded.value = true
        }
    }

    override suspend fun refresh(reshuffle: Boolean) = reload(reshuffle) { true }

    /** Call while Home is not visible: on screen, random albums change only when a pull asks. */
    suspend fun reshuffle() = reload(reshuffle = true) { it == SectionOption.RandomAlbums }

    override suspend fun reloadFailed() = reload { it in failed }

    suspend fun refreshIndexed() = reload { it.indexed != null }

    private suspend fun reload(reshuffle: Boolean = false, which: (SectionOption) -> Boolean) {
        val current = layout.filterNotNull().first()
        load(current, current.sections.map { it.option }.filter(which).toSet(), reshuffle)
    }

    override suspend fun loadRows() {
        _rows.value = sources.rows()
    }

    /** An option removed from Home loses its items: brought back, it loads afresh instead of showing old ones. */
    override suspend fun edit(change: (HomeLayout) -> HomeLayout) {
        val before = layout.value?.pins(SNAPSHOT_ITEMS).orEmpty().toSet()
        val next = changeLayout(change) ?: return
        val shown = next.sections.map { it.option }.toSet()
        val left = _items.value.orEmpty().keys - shown
        if (left.isNotEmpty()) {
            _items.update { it?.minus(left) }
            serverIds.first()?.let { save(it) }
        }
        val rowsHeld = _items.value?.get(SectionOption.Recommendations)?.rows.orEmpty()
        val missing = buildSet {
            addAll(shown - _items.value.orEmpty().keys)
            if (next.pins(SNAPSHOT_ITEMS).any { it !in before }) add(SectionOption.Pinned)
            if (next.rows().any { it.key !in rowsHeld }) add(SectionOption.Recommendations)
        }
        load(next, missing)
    }

    private suspend fun changeLayout(change: (HomeLayout) -> HomeLayout): HomeLayout? = layoutEdits.withLock {
        val id = serverIds.first() ?: return null
        val before = layout.filterNotNull().first()
        val next = change(before)
        _layout.value = next
        try {
            layouts.save(id, next)
        } catch (e: IOException) {
            _layout.value = before
            throw e
        }
        next
    }

    fun isPinned(uri: String): Boolean = layout.value?.isPinned(uri) == true

    // The server saves a place only when playback stops: while a book or an episode plays, Home shows where it is.
    @Volatile private var playingPlace: ItemPosition? = null

    /** Shows [update] at once wherever Home lists its item, before Home reloads. */
    fun progress(update: ProgressUpdate) = _items.update { it?.withProgress(update, inProgressRows(layout.value)) }

    /** The book or episode this user listens to now, and where; null once none plays. */
    fun playing(position: ItemPosition?) {
        playingPlace = position
        if (position != null) progress(position.progress())
    }

    suspend fun offerListening() {
        if (layout.filterNotNull().first().listeningOffered) return
        val next = changeLayout { it.offerListening() } ?: return
        load(next, setOf(SectionOption.ContinueListening))
    }

    suspend fun pin(uri: String, section: String) = editPins { it.pin(uri, section) }

    suspend fun pinToNew(uri: String, name: String) = editPins { it.pinToNew(uri, name) }

    suspend fun unpin(uri: String) = editPins { it.unpin(uri) }

    /** For See all; not cached. */
    suspend fun all(option: SectionOption, limit: Int, section: String? = null): SectionItems {
        val pins = layout.value?.pins(limit, section).orEmpty()
        val rows = layout.value?.rows(section).orEmpty()
        val loaded = sources.load(option, limit, pins, _items.value?.get(option), rows)
        val row = rows.singleOrNull()?.takeIf { option == SectionOption.Recommendations } ?: return loaded
        return SectionItems(loaded.rows[row.key].orEmpty())
    }

    fun listsInProgress(option: SectionOption, section: String?): Boolean = option == SectionOption.ContinueListening ||
        layout.value?.sections?.any { it.id == section && it.inProgress } == true

    /** Layouts stay, so signing back in finds the same Home. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        writes.withLock {
            _items.value = null
            file.delete()
        }
    }

    private suspend fun editPins(change: (HomeLayout) -> HomeLayout) {
        val next = changeLayout(change) ?: return
        // The pin is stored, whether or not its cover loads now.
        orNullOnFailure { load(next, setOf(SectionOption.Pinned)) }
    }

    /** Throws the first failure once every option has loaded. */
    private suspend fun load(layout: HomeLayout, options: Set<SectionOption>, reshuffle: Boolean = false) {
        val id = serverIds.first()
        if (options.isEmpty() || id == null) return
        val failures = coroutineScope {
            options.map { option -> async { load(layout, option, reshuffle) } }.awaitAll().filterNotNull()
        }
        save(id)
        failures.firstOrNull()?.let { throw it }
    }

    private suspend fun load(layout: HomeLayout, option: SectionOption, reshuffle: Boolean): MaException? {
        val previous = _items.value?.get(option)
        if (option == SectionOption.RandomAlbums && !reshuffle && !previous?.items.isNullOrEmpty()) return null
        val from = previous.takeUnless { option == SectionOption.RandomAlbums }
        val (loaded, failure) = try {
            sources.load(option, SNAPSHOT_ITEMS, layout.pins(SNAPSHOT_ITEMS), from, layout.rows()) to null
        } catch (e: MaException) {
            // A first load that fails shows the section as empty rather than loading for ever.
            (previous ?: SectionItems()) to e
        }
        val shown = playingPlace?.let {
            loaded.withProgress(it.progress(), option == SectionOption.ContinueListening, inProgressRows(layout))
        } ?: loaded
        _items.update { (it ?: emptyMap()) + (option to shown) }
        if (failure == null) {
            failed -= option
            _changes.tryEmit(option)
        } else {
            failed += option
        }
        return failure
    }

    private suspend fun save(serverId: String) = withContext(Dispatchers.IO) {
        writes.withLock {
            val sections = _items.value ?: return@withLock
            unlessStorageFull { file.writeJson(HomeSnapshot.serializer(), HomeSnapshot(serverId, sections)) }
        }
    }

    companion object {
        /** One more than any layout shows, so a section knows when to offer See all. */
        const val SNAPSHOT_ITEMS = 13
    }
}

private fun inProgressRows(layout: HomeLayout?): Set<String> =
    layout?.sections.orEmpty().filter { it.inProgress }.mapNotNullTo(HashSet()) { it.row?.key }

private fun ItemPosition.progress() = ProgressUpdate(uri, fullyPlayed = false, positionMs)
