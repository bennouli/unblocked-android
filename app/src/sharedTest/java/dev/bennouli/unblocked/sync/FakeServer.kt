package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.Goal

/**
 * Accounts and goals in memory. Of the server's merge it has only the counters, which show a change that counts twice;
 * for everything else the last change wins.
 */
class FakeServer : Server {
    class Stored {
        val goals = mutableMapOf<String, Pair<Int, WireGoal?>>()
        var version = 0
    }

    val accounts = mutableMapOf<String, Stored>()
    private val applied = mutableSetOf<String>()
    val received = mutableListOf<GoalChange>()
    var largestRequest = 0
    var mostChanges = 0
    var signedIn: Account? = null

    /** The start of the ids: with another one, the address has a new account. */
    var idPrefix = "id-"

    /** What the next requests about goals fail with. */
    val problems = ArrayDeque<Problem>()

    /** The change arrives, but its answer doesn't. */
    var losesNextAnswer = false
    var refusal: Pair<String, Boolean>? = null
    var codeProblem: Problem? = null
    var signOutProblem: Problem? = null
    var isSignInTooOld = false
    var pageSize = 50
    var oldestCursor = 0

    /** Gets what a request to sync says, to check it. */
    var onRequest: (String) -> Unit = {}
    var ways: Answer<SignInWays> = Answer.Ok(SignInWays(email = true, apple = false))

    /** Runs while a request to sync is on its way. */
    var meanwhile: () -> Unit = {}

    override suspend fun signInWays() = ways

    override suspend fun sendCode(email: String): Problem? = codeProblem

    override suspend fun signIn(email: String, code: String): Answer<Account> {
        if (code != "123456") return Answer.No(Problem.WrongCode)
        val account = Account(idPrefix + email, email)
        signedIn = account
        isSignInTooOld = false
        accounts.putIfAbsent(account.id, Stored())
        return Answer.Ok(account)
    }

    override suspend fun signOut(): Problem? = signOutProblem.also { if (it == null) signedIn = null }

    override suspend fun deleteAccount(account: String): Problem? = when {
        signedIn?.id != account -> Problem.NotSignedIn
        isSignInTooOld -> Problem.SignInTooOld
        else -> {
            accounts -= account
            signedIn = null
            null
        }
    }

    fun put(id: String, goal: WireGoal?, account: String = ANN) {
        val stored = accounts.getOrPut(account, ::Stored)
        stored.version++
        stored.goals[id] = stored.version to goal
    }

    override suspend fun sync(changes: List<GoalChange>, account: String): Answer<List<SyncAnswer>> {
        if (signedIn?.id != account) return Answer.No(Problem.NotSignedIn)
        problems.removeFirstOrNull()?.let { return Answer.No(it) }
        val body = WireJson.encode(SyncRequest(changes))
        onRequest(body)
        check(changes.distinctBy { it.goalId }.size == changes.size) { "Two changes to one goal" }
        received += changes
        mostChanges = maxOf(mostChanges, changes.size)
        largestRequest = maxOf(largestRequest, body.encodeToByteArray().size)
        val answers = changes.map { change ->
            val stored = accounts.getValue(account).goals[change.goalId]?.second
            val refusal = refusal
            when {
                refusal != null -> SyncAnswer.Refused(change.id, refusal.first, refusal.second)
                stored != null && change.goal != null && stored.root != change.goal.root ->
                    SyncAnswer.Refused(change.id, "other-root", retry = false)
                else -> {
                    if (applied.add(change.id)) put(change.goalId, change.mergedWith(stored), account)
                    SyncAnswer.Ok(change.id, accounts.getValue(account).goals.getValue(change.goalId).second)
                }
            }
        }
        val run = meanwhile
        meanwhile = {}
        run()
        if (losesNextAnswer) {
            losesNextAnswer = false
            return Answer.No(Problem.NoAnswer)
        }
        return Answer.Ok(answers)
    }

    private fun GoalChange.mergedWith(stored: WireGoal?): WireGoal? {
        val counted = (goal?.stuck?.blocker ?: 0) - (base?.stuck?.blocker ?: 0)
        return goal?.copy(stuck = goal.stuck.copy(blocker = (stored?.stuck?.blocker ?: 0) + counted))
    }

    override suspend fun goals(since: String?, account: String): Answer<GoalsPage> {
        if (signedIn?.id != account) return Answer.No(Problem.NotSignedIn)
        problems.removeFirstOrNull()?.let { return Answer.No(it) }
        val stored = accounts.getValue(account)
        // Like the server's: after a page of a first read, the cursor says what was purged when that began.
        val parts = (since ?: "0-$oldestCursor").split("-").map { it.toInt() }
        if (parts.max() < oldestCursor) return Answer.No(Problem.CursorExpired)
        val news = stored.goals.entries.filter { it.value.first > parts[0] }.sortedBy { it.value.first }
        val page = news.take(pageSize)
        val isMore = page.size < news.size
        return Answer.Ok(
            GoalsPage(
                goals = page.map { GoalsPage.Item(it.key, it.value.second) },
                cursor = if (isMore) "${page.last().value.first}-$oldestCursor" else "${stored.version}",
                more = isMore,
            ),
        )
    }

    override fun dropToken() {
        signedIn = null
    }

    fun texts(account: String = ANN): Set<String> =
        accounts[account]?.goals?.values.orEmpty().mapNotNull { it.second }.map { Goal(it).title }.toSet()

    companion object {
        const val ANN = "id-ann"
    }
}
