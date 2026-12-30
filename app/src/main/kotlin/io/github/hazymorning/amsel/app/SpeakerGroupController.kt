package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.api.Player
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.syncGroups
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.model.PlayOnUiState
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** [loads] is 0 until the server has listed its speakers: before that no group is known. */
class SpeakerGroupController(
    private val players: StateFlow<Map<String, Player>>,
    private val loads: StateFlow<Int>,
    private val listed: StateFlow<List<SpeakerUi>>,
    private val phoneId: StateFlow<String?>,
    private val away: StateFlow<Boolean?>,
    private val nameOf: (String) -> String,
    private val messages: MessageController,
    private val scope: CoroutineScope,
    private val setMembers: suspend (leaderId: String, add: List<String>, remove: List<String>) -> Unit,
) {
    // Members asked for and not yet settled, by leader; an empty set lets the group go.
    private val asked = MutableStateFlow<Map<String, PendingGroup>>(emptyMap())

    // Commands go out in the order they were asked for: each builds on the one before.
    private val sending = Mutex()

    fun playOn(currentId: String): Flow<PlayOnUiState> =
        combine(players, asked, phoneId, listed, loads) { players, asked, phoneId, listed, loads ->
            playOnState(players, asked.members(), phoneId, listed, currentId, known = loads > 0)
        }.combine(away) { state, away -> state.offered(away == true) }

    fun playOnNow(currentId: String): PlayOnUiState =
        playOnState(players.value, asked.value.members(), phoneId.value, listed.value, currentId, loads.value > 0)
            .offered(away.value == true)

    fun set(leaderId: String, add: List<String>, remove: List<String>) {
        if (add.isEmpty() && remove.isEmpty()) return
        val members = groups()[leaderId].orEmpty() + add - remove.toSet()
        ask(leaderId, members, add, remove.toSet()) { set(leaderId, add, remove) }
    }

    fun ungroupAll() = groups().keys.forEach(::ungroup)

    private fun ungroup(leaderId: String) {
        ask(leaderId, emptySet(), emptyList(), leaving = null) { ungroup(leaderId) }
    }

    private fun groups() = players.value.syncGroups().with(asked.value.members())

    private fun ask(
        leaderId: String,
        members: Set<String>,
        add: List<String>,
        leaving: Set<String>?,
        retry: () -> Unit,
    ) {
        val pending = PendingGroup(members)
        val joining = asked.value[leaderId]?.members.orEmpty()
        asked.update { it + (leaderId to pending) }
        scope.launch {
            val error = failureOf { settle(leaderId, pending, add, leaving, joining) }
            asked.update { if (it[leaderId] === pending) it - leaderId else it }
            if (error != null) messages.show(failureText(error), nameOf(leaderId), retry)
        }
    }

    // A speaker that just joined is named seconds later and can be let go only once named, so this follows the server
    // until all are named (adds only) or its word stood still for GROUP_CONFIRM_MS. [leaving] null is every member.
    private suspend fun settle(
        leaderId: String,
        pending: PendingGroup,
        add: List<String>,
        leaving: Set<String>?,
        joining: Set<String>,
    ) {
        // [joining], asked by the request this one replaces, count from the leader's own list too, which names them
        // first; any other member counts only by its own synced_to.
        fun members(players: Map<String, Player>): Set<String> {
            val listed = players[leaderId]?.takeIf { it.canLeadGroup }?.groupMembers.orEmpty()
            return players.syncGroups()[leaderId].orEmpty() +
                listed.filter { it in joining && players[it]?.canPlayAlong == true }
        }
        val removed = mutableSetOf<String>()
        var join = add
        while (true) {
            val named = sending.withLock {
                val named = members(players.value)
                val leave = (leaving?.let(named::intersect) ?: named) - removed
                if (join.isNotEmpty() || leave.isNotEmpty()) setMembers(leaderId, join, leave.sorted())
                removed += leave
                join = emptyList()
                named
            }
            if (leaving?.isEmpty() == true && named == pending.members) return
            val change = withTimeoutOrNull(GROUP_CONFIRM_MS) {
                combine(players, asked) { players, asked ->
                    when {
                        asked[leaderId] !== pending -> GroupChange.Superseded
                        members(players) != named -> GroupChange.Changed
                        else -> null
                    }
                }.filterNotNull().first()
            }
            if (change != GroupChange.Changed) return
        }
    }

    private class PendingGroup(val members: Set<String>)

    private enum class GroupChange { Changed, Superseded }

    private fun Map<String, PendingGroup>.members() = mapValues { it.value.members }
}

// What was [asked] for replaces the server's group; an empty asking is no group.
private fun Map<String, Set<String>>.with(asked: Map<String, Set<String>>): Map<String, Set<String>> =
    this - asked.keys + asked.filterValues { it.isNotEmpty() }

// Away from home no group is offered either: the speakers there would not hear of a change.
private fun PlayOnUiState.offered(away: Boolean): PlayOnUiState =
    if (away) PlayOnUiState(speakers, currentId, known = known, away = true) else this

internal fun playOnState(
    players: Map<String, Player>,
    asked: Map<String, Set<String>>,
    phoneId: String?,
    listed: List<SpeakerUi>,
    currentId: String,
    known: Boolean,
): PlayOnUiState {
    fun Player.speaker() = SpeakerUi(playerId, shownName, isPhone = playerId == phoneId, available = available)
    val groups = players.syncGroups().with(asked)
    val members = groups.values.flatten().toSet()
    // A speaker just let go still reports synced_to, so the speaker list leaves it out: it is added at once.
    val freed = players.values
        .filter { it.syncedTo in asked && it.playerId !in members && listed.none { row -> row.id == it.playerId } }
        .filter { it.copy(syncedTo = null).isShownSpeaker(phoneId) }
        .map { it.speaker() }
    val (phone, others) = listed.partition { it.isPhone }
    val speakers = (phone + if (freed.isEmpty()) others else (others + freed).sortedBy { it.name.lowercase() })
        .filter { it.id !in members }
        .map { if (it.id in groups || it.id in asked) it.copy(others = groups[it.id].orEmpty().size) else it }
    fun leads(id: String) = choices(players, groups, id).isNotEmpty()
    val leaderId = currentId.takeIf { it in groups }
        ?: speakers.firstOrNull { it.id in groups }?.id
        ?: groups.keys.firstOrNull()
        ?: currentId.takeIf(::leads)
        ?: speakers.filterNot { it.isPhone }.sortedByDescending { it.isPlaying }.firstOrNull { leads(it.id) }?.id
        ?: currentId
    return PlayOnUiState(
        speakers,
        currentId,
        leader = speakers.firstOrNull { it.id == leaderId } ?: players[leaderId]?.speaker(),
        choices = choices(players, groups, leaderId).map { it.speaker() },
        members = groups[leaderId].orEmpty(),
        grouped = groups.isNotEmpty(),
        known = known,
    )
}

// By the group as it stands rather than the ticks, so ticking moves no row; then the free speakers the server lets
// join.
private fun choices(players: Map<String, Player>, groups: Map<String, Set<String>>, leaderId: String): List<Player> {
    val leader = players[leaderId]?.takeIf { it.canLeadGroup } ?: return emptyList()
    val members = groups[leaderId].orEmpty()
    val taken = groups.values.flatten() - members
    return (members + leader.canGroupWith - leaderId)
        .mapNotNull { players[it] }
        .filter { it.playerId in members || (it.isFree && it.playerId !in taken) }
        .sortedWith(compareBy({ it.playerId !in members }, { it.shownName.lowercase() }))
}

private val Player.isFree: Boolean get() = canPlayAlong && !hideInUi && syncedTo == null

private const val GROUP_CONFIRM_MS = 5_000L
