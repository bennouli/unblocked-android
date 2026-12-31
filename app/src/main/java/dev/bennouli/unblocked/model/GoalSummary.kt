package dev.bennouli.unblocked.model

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** What the list of goals says about a goal. */
sealed interface GoalStatus {
    data object Done : GoalStatus
    data class Ready(val count: Int) : GoalStatus
    data class Waiting(val until: Long) : GoalStatus

    /** Not done, with nothing ready and nothing waiting. */
    data object Open : GoalStatus
}

/** What the goal screen says when there is no question to answer. */
enum class GoalHeadline { Done, PickOne, NothingToDo }

/** The line under a step on the map. */
sealed interface StepCaption {
    data object Ready : StepCaption
    data object Done : StepCaption
    data object Accepted : StepCaption

    /** Unattainable, and everything you could do about it is out of the way. */
    data object Cleared : StepCaption

    /** Unattainable, with nothing listed you could do about it. */
    data object CantAct : StepCaption
    data class Later(val until: Long) : StepCaption

    /** Attainable blockers still open. */
    data class BlockedBy(val count: Int) : StepCaption

    /** Unattainable, with this many things you could do about it still open. */
    data class ToDo(val count: Int) : StepCaption
}

fun Goal.status(now: Long): GoalStatus {
    if (isDone) return GoalStatus.Done
    val ready = readySteps(now).size
    if (ready > 0) return GoalStatus.Ready(ready)
    val next = waitingSteps(now).firstNotNullOfOrNull { steps[it]?.notBefore }
    return if (next != null) GoalStatus.Waiting(next) else GoalStatus.Open
}

fun Goal.headline(now: Long): GoalHeadline = when {
    isDone -> GoalHeadline.Done
    readySteps(now).isNotEmpty() -> GoalHeadline.PickOne
    else -> GoalHeadline.NothingToDo
}

fun Goal.caption(id: StepId, now: Long): StepCaption = when (state(id, now)) {
    StepState.Done -> if (isUnattainable(id)) StepCaption.Accepted else StepCaption.Done
    StepState.Cleared -> StepCaption.Cleared
    StepState.CantAct -> StepCaption.CantAct
    StepState.Blocked ->
        if (isUnattainable(id)) StepCaption.ToDo(openItems(id).size) else StepCaption.BlockedBy(openBlockers(id).size)
    StepState.Later -> StepCaption.Later(steps[id]?.notBefore ?: now)
    StepState.Ready -> StepCaption.Ready
}

/** The time a step is postponed to, while that time is still to come. */
fun Goal.waitingTime(id: StepId, now: Long): Long? = steps[id]?.notBefore?.takeIf { it > now }

val Goal.hasBeenStuck: Boolean get() = stuckOnBlocker + stuckOnStarting > 0

/** One hour from now rounded up to five minutes, and tomorrow at 10:00. */
fun postponeChoices(now: Long, zone: ZoneId): List<Long> {
    val fiveMinutes = 5 * 60_000L
    val inAnHour = Math.ceilDiv(now + 3_600_000L, fiveMinutes) * fiveMinutes
    val tomorrow = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atTime(10, 0).atZone(zone)
    return listOf(inAnHour, tomorrow.toInstant().toEpochMilli())
}

/** How much of a step's time to show: the full date and time is long, and a map node is too narrow for it. */
enum class TimeStyle {
    /** Later today, e.g. "09:30". */
    Time,

    /** Within the next six days, e.g. "Tue 09:30". */
    WeekdayAndTime,

    /** Further away, on the map, e.g. "5 Jan". */
    Date,

    /** Further away, in a list row, e.g. "5 Jan, 09:30". */
    DateAndTime,

    /** Everything, e.g. "Tue 5 Jan, 09:30". */
    Full,
}

fun shortTimeStyle(time: Long, now: Long, zone: ZoneId, onMap: Boolean): TimeStyle {
    fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    return when (ChronoUnit.DAYS.between(day(now), day(time))) {
        in Long.MIN_VALUE..0 -> TimeStyle.Time
        in 1..6 -> TimeStyle.WeekdayAndTime
        else -> if (onMap) TimeStyle.Date else TimeStyle.DateAndTime
    }
}
