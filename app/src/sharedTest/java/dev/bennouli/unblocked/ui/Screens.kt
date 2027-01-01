package dev.bennouli.unblocked.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import kotlin.test.assertFalse

/** Uses the screens the way a person does: scrolls to what it looks for and waits until it is there. */
class Screens(private val rule: ComposeTestRule) {
    private fun exists(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** Brings the first one into view. */
    private fun look(matcher: SemanticsMatcher): Boolean {
        if (exists(matcher)) return true
        if (!exists(hasTestTag("list"))) return false
        return try {
            rule.onAllNodesWithTag("list").onFirst().performScrollToNode(matcher)
            true
        } catch (_: AssertionError) {
            false
        }
    }

    fun find(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        rule.waitUntil("${matcher.description} is there", 10_000) { look(matcher) }
        return rule.onAllNodes(matcher).onFirst().also {
            try {
                it.performScrollTo()
            } catch (_: AssertionError) {
                // Nothing around it scrolls, as in a dialog or a menu.
            }
        }
    }

    fun tag(tag: String) = find(hasTestTag(tag))

    fun sees(text: String) {
        find(hasText(text, substring = true)).assertExists()
    }

    fun seesNot(text: String) {
        rule.waitForIdle()
        assertFalse(look(hasText(text, substring = true)), "“$text” is there")
    }

    /** Without scrolling, which would close an open menu. */
    fun menuLacks(text: String) {
        rule.waitForIdle()
        assertFalse(exists(hasText(text, substring = true)), "“$text” is there")
    }

    fun has(tag: String): Boolean {
        rule.waitForIdle()
        return look(hasTestTag(tag))
    }

    fun press(tag: String) {
        tag(tag).assertIsEnabled().performClick()
    }

    /** A menu item, a button in a dialog or anything else with these words. */
    fun pressText(text: String) {
        find(hasText(text).and(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))).performClick()
    }

    fun type(text: String, into: String) {
        tag(into).performTextInput(text)
    }

    fun menu(text: String) {
        press("questionMenu")
        pressText(text)
    }

    fun textOf(tag: String): String {
        val config = tag(tag).fetchSemanticsNode().config
        return config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
    }

    fun asksAbout(step: String) {
        rule.waitUntil("It asks about $step", 5_000) { has("questionTitle") && step in textOf("questionTitle") }
    }

    fun addGoal(text: String) {
        type(text, "goalField")
        press("startButton")
        asksAbout(text)
    }

    fun addBlocker(text: String) {
        type(text, "blockerField")
        press("addBlockerButton")
        find(hasTestTag("blockerRow").and(hasText(text, substring = true)))
    }

    fun openBlocker(text: String) {
        find(hasTestTag("blockerRow").and(hasText(text, substring = true))).performClick()
        asksAbout(text)
    }

    fun openGoal(title: String) {
        find(hasTestTag("goalRow").and(hasText(title, substring = true))).performClick()
    }

    fun pickOnMap(step: String) {
        // The map can be wider than the screen, where a tap would land beside it.
        find(hasTestTag("mapStep").and(hasText(step, substring = true))).performSemanticsAction(SemanticsActions.OnClick)
        asksAbout(step)
    }

    fun notes(text: String) {
        rule.waitUntil("The note “$text”", 5_000) { exists(hasText(text, substring = true)) }
    }
}
