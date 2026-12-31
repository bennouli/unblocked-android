package dev.bennouli.unblocked.model

import java.io.IOException

/** Where the store keeps the goals. */
interface GoalStorage {
    /** All saved goals by id. Throws when they cannot be read at all. */
    @Throws(IOException::class)
    fun loadGoals(): Map<String, Goal>

    /**
     * Saves a goal, or deletes it when [goal] is null. After it threw, the storage still has the change in memory and
     * tries it again with the next one.
     */
    @Throws(IOException::class)
    fun saveGoal(id: String, goal: Goal?)
}
