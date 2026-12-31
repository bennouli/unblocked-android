package dev.bennouli.unblocked.model

const val HOUR = 3_600_000L

/** 2026-05-09T06:13:20Z */
const val NOW = 1_778_307_200_000L

fun step(
    vararg blockers: StepId,
    text: String = "",
    isAnswered: Boolean = true,
    isDone: Boolean = false,
    notBefore: Long? = null,
    isUnattainable: Boolean = false,
) = Step(text, blockers.toList(), isAnswered, isDone, notBefore, isUnattainable)

fun unattainable(vararg blockers: StepId, isAnswered: Boolean = true, isDone: Boolean = false) =
    step(*blockers, isAnswered = isAnswered, isDone = isDone, isUnattainable = true)

fun goal(vararg steps: Pair<StepId, Step>) = Goal(root = "goal", steps = mapOf(*steps))

/** The fixtures of the web app. */
object Fixtures {
    fun invoice(vararg steps: Pair<StepId, Step>, doing: StepId? = null) =
        Goal(root = "invoice", steps = mapOf(*steps), doing = doing, changedAt = NOW)

    fun new() = invoice("invoice" to step(text = "Send the overdue invoice", isAnswered = false))

    fun ready(doing: StepId? = null) = invoice(
        "invoice" to step("hours", "fear", text = "Send the overdue invoice"),
        "hours" to step("export", text = "I don't know my hours"),
        "fear" to step("draft", text = "Scared of what the client says"),
        "export" to step(text = "Export the time tracker"),
        "draft" to step(text = "Write a 3-line honest email draft"),
        doing = doing,
    )

    fun everyState() = invoice(
        "invoice" to step("hours", "fear", "address", text = "Send the overdue invoice"),
        "hours" to step("login", "export", text = "I don't know my hours"),
        "fear" to step("export", "draft", text = "Scared of what the client says"),
        "address" to step(text = "Find the billing address", isDone = true),
        "login" to step(text = "Get the login from Sam", notBefore = NOW + 22 * HOUR),
        "export" to step(text = "Export the time tracker"),
        "draft" to step(text = "Write a 3-line honest email draft", isAnswered = false),
    )

    /** The ready goal with the fear unattainable: something to do about it, the draft, is ready. */
    fun fear(doing: StepId? = null) = ready(doing).withStep("fear") { it.copy(isUnattainable = true) }

    fun waiting() = invoice(
        "invoice" to step("call", text = "Book the dentist"),
        "call" to step(text = "Call when they open", notBefore = NOW + 22 * HOUR),
    )

    fun done() = invoice("invoice" to step(text = "Renew the passport", isDone = true))
}
