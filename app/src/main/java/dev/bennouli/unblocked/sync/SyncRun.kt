package dev.bennouli.unblocked.sync

enum class SyncEnd {
    Done,

    /** Not everything is synced, and trying again later can help. */
    Retry,

    /** The session is over. */
    SignedOut,
}

/**
 * One run of the sync: sends what is unsent, then receives what changed. It decides nothing about a goal itself and
 * remembers nothing that matters, so it can end anywhere.
 * @param onStep called whenever something may have changed, with the goals that have another id now
 */
suspend fun runSync(
    goals: AccountGoals,
    account: String,
    server: Server,
    onStep: (moved: Map<String, String>) -> Unit = {},
): SyncEnd {
    var end = SyncEnd.Done
    // Goals that this run has nothing more to send of.
    val tried = mutableSetOf<String>()
    while (true) {
        val changes = goals.outbox(tried)
        onStep(emptyMap())
        if (changes.isEmpty()) break
        val answer = server.sync(changes, account)
        if (answer is Answer.No) {
            if (answer.problem == Problem.NotSignedIn) return SyncEnd.SignedOut
            if (answer.problem == Problem.NoAnswer) return SyncEnd.Retry
            // Too many changes for today, for example, is no reason not to receive any.
            end = SyncEnd.Retry
            break
        }
        val answers = (answer as Answer.Ok).value
        val moved = goals.settle(changes, answers)
        for (one in answers) {
            if (one is SyncAnswer.Refused && one.retry) {
                // Worth repeating as it is, but not now: the next run does that.
                end = SyncEnd.Retry
            } else {
                // The user may have gone on with the goal meanwhile. Then there is another change to send.
                changes.find { it.id == one.id }?.let { tried -= it.goalId }
            }
        }
        onStep(moved)
    }

    var since = goals.cursor
    // Reading from the start: goals that the account had and that don't come are gone from it. The cursor is only kept with
    // the last page, because after a page in between nobody would know which ones had come.
    var missing = if (since == null) goals.settledIds.toMutableSet() else null
    while (!goals.isClosed) {
        when (val answer = server.goals(since, account)) {
            is Answer.Ok -> {
                val page = answer.value
                for (item in page.goals) {
                    goals.receive(item.id, item.goal)
                    missing?.remove(item.id)
                }
                if (!page.more) missing?.forEach { goals.receive(it, null) }
                if (!page.more || missing == null) goals.saveCursor(page.cursor)
                onStep(emptyMap())
                if (!page.more) return end
                since = page.cursor
            }
            is Answer.No -> when {
                answer.problem == Problem.CursorExpired && missing == null -> {
                    goals.saveCursor(null)
                    since = null
                    missing = goals.settledIds.toMutableSet()
                }
                answer.problem == Problem.NotSignedIn -> return SyncEnd.SignedOut
                else -> return SyncEnd.Retry
            }
        }
    }
    return end
}
