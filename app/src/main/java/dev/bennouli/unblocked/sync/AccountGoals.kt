package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.GoalStorage
import java.io.IOException
import java.nio.file.Path

/**
 * The goals of one account on this device, each with what is unsent of it, and how far the account was read.
 *
 * The app can be gone after any single write. So a change is saved with its id before it is sent, and the cursor is saved
 * after the goals that came with it.
 */
class AccountGoals internal constructor(directory: Path, private val disk: Disk = Disk()) : GoalStorage {
    private val goalsDirectory = directory.resolve("goals")
    private val cursorFile = directory.resolve("cursor")
    private val _entries = mutableMapOf<String, GoalEntry>()

    /** Goals whose entry here is newer than the saved one, because it couldn't be saved. */
    private val unsaved = mutableSetOf<String>()

    /** Everything up to here was received. null: read everything. */
    var cursor: String? = null
        private set

    /** The account isn't signed in any more: whatever still runs for it does nothing. */
    var isClosed = false
        private set

    /** The user changed a goal. */
    var onEdit: () -> Unit = {}

    private fun file(id: String) = goalsDirectory.resolve("$id$EXTENSION")

    // ---- GoalStorage

    override fun loadGoals(): Map<String, Goal> {
        _entries.clear()
        cursor = null
        var isComplete = true
        for (file in filesIn(goalsDirectory)) {
            val name = file.fileName.toString()
            // Not one that was being written when the app was ended.
            if (!name.endsWith(EXTENSION)) continue
            val entry = readWhole(file)?.let { WireJson.read<GoalEntry>(it) }
            if (entry == null || entry.goal?.isWhole == false) isComplete = false else _entries[name.removeSuffix(EXTENSION)] = entry
        }
        // Without the cursor everything is read again, and with it what couldn't be read here.
        if (isComplete) cursor = readWhole(cursorFile)?.ifEmpty { null }
        return goals
    }

    override fun saveGoal(id: String, goal: Goal?) {
        if (isClosed) return
        try {
            put(id, GoalEntry.edited(_entries[id], goal?.let(::WireGoal)), isOnlyHere = true)
        } finally {
            onEdit()
        }
    }

    // ---- What there is

    val goals: Map<String, Goal>
        get() = buildMap { for ((id, entry) in _entries) entry.goal?.let { put(id, Goal(it)) } }

    val unsentCount: Int get() = _entries.values.count { it.unsent != null }

    /** Why the server doesn't take a goal, by the id of the goal. */
    val refusals: Map<String, String>
        get() = buildMap { for ((id, entry) in _entries) entry.unsent?.refused?.let { put(id, it.reason) } }

    @Throws(IOException::class)
    private fun put(id: String, entry: GoalEntry?, isOnlyHere: Boolean) {
        if (entry == _entries[id] && id !in unsaved) return
        if (entry == null) _entries -= id else _entries[id] = entry
        unsaved += id
        // This one first: what failed before may be larger.
        for (x in listOf(id) + (unsaved - id).sorted()) {
            write(x, _entries[x], isOnlyHere)
            unsaved -= x
        }
    }

    private fun write(id: String, entry: GoalEntry?, isOnlyHere: Boolean) {
        if (entry == null) disk.delete(file(id)) else disk.write(file(id), WireJson.encode(entry), isOnlyHere)
    }

    // ---- Syncing. What can't be saved stays in memory, is sent all the same and is tried again with every write.

    /** What a sync writes doesn't wait for the disk: the server has it, or it was there before, only without its id. */
    private fun tryPut(id: String, entry: GoalEntry?) {
        try {
            put(id, entry, isOnlyHere = false)
        } catch (_: IOException) {
            // It stays in `unsaved`.
        }
    }

    /**
     * The next changes to send, as many as one request may hold, each saved as on its way. Adds the goals they are about to
     * [tried], and leaves out those that are in it.
     */
    fun outbox(tried: MutableSet<String>): List<GoalChange> {
        if (isClosed) return emptyList()
        val changes = mutableListOf<GoalChange>()
        var bytes = WireJson.size(SyncRequest(emptyList()))
        for (id in _entries.keys.sorted()) {
            val entry = _entries.getValue(id)
            if (id in tried || entry.unsent == null) continue
            if (entry.isToSend) {
                val sending = entry.sending(Goal::newId)
                tryPut(id, sending)
                val change = sending.change(id)
                if (change != null) {
                    // The comma counts too. A change that doesn't fit goes with the next request.
                    bytes += WireJson.size(change) + 1
                    if (changes.isNotEmpty() && bytes > WireLimits.REQUEST_BYTES) break
                    changes += change
                }
            }
            tried += id
            if (changes.size == WireLimits.CHANGES) break
        }
        return changes
    }

    /** Takes in what the server made of the changes. Returns the goals that now have another id. */
    fun settle(changes: List<GoalChange>, answers: List<SyncAnswer>): Map<String, String> {
        val moved = mutableMapOf<String, String>()
        if (isClosed) return moved
        for (change in changes) {
            val answer = answers.find { it.id == change.id } ?: continue
            val entry = _entries[change.goalId] ?: continue
            // The account's own goal under this id was passed over while there was a change to it here.
            if (answer is SyncAnswer.Refused && answer.reason == GoalEntry.OTHER_ROOT) saveCursor(null)
            when (val answered = entry.answered(answer)) {
                is GoalEntry.Answered.Stays -> tryPut(change.goalId, answered.entry)
                is GoalEntry.Answered.Moves -> {
                    // Under the new id first. If the app is ended in between, this happens again and ends the same.
                    if (answered.to !in _entries) tryPut(answered.to, answered.entry)
                    tryPut(change.goalId, null)
                    moved[change.goalId] = answered.to
                }
            }
        }
        return moved
    }

    /** The server says what a goal is now, or null when it has none. */
    fun receive(id: String, goal: WireGoal?) {
        // Ids are file names here, so nothing else may get in.
        if (isClosed || !WireJson.isId(id) || goal?.isWhole == false) return
        tryPut(id, GoalEntry.received(_entries[id], goal))
    }

    /** Goals that the server has as they are here. */
    val settledIds: Set<String> get() = _entries.filterValues { it.unsent == null }.keys

    fun saveCursor(value: String?) {
        if (isClosed) return
        cursor = value
        try {
            if (value == null) {
                disk.delete(cursorFile)
            } else if (unsaved.isEmpty()) {
                // Otherwise the saved one waits until everything that came before it is saved too.
                disk.write(cursorFile, value, isOnlyHere = false)
            }
        } catch (_: IOException) {
            // With an older cursor some things come again.
        }
    }

    fun close() {
        isClosed = true
    }

    private companion object {
        const val EXTENSION = ".json"
    }
}
