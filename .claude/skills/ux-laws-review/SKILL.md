---
name: ux-laws-review
description: Judge an existing UX (a screen, card, flow, or sheet) against the Laws of UX (lawsofux.com), measured against the job that UX is meant to do. Use when asked to review, critique, or audit a screen's UX or design, when someone asks why a layout feels off, or before redesigning a screen.
---

# UX laws review

Judge an existing UX against the laws of UX, for the job it is meant to do. A law only matters as far as it helps or hurts that job. So the job comes first, and every finding must tie back to it.

Work through the four steps in order. Don't skip to findings.

## Ground rule: judge the app, not the code

A UX review is purely functional and visual. Judge only what a person sees and does in the running app.

- Don't read or search source code, and don't render previews: they show what the code intends, not what the person gets.
- If you already know the code, don't use it as evidence.
- Fixes may only name elements as they appear on screen.

## 1. Identify the job

State in one or two sentences what the UX is for: who comes to it, in what situation, and what they must be able to do or decide there. Also state what success looks like, e.g. "names what's in the way in under 10 seconds, without reading anything twice".

- Take the job from the user's request if they gave one.
- Otherwise derive it from what the app itself says on screen, from the project's GLOSSARY.md and DESIGN.md, and from memory (project notes on intent).
- If the job is still unclear or there are competing readings, ask the user before going on. The whole review depends on it.

Also list the job's secondary tasks, ranked by how often they happen, e.g. "start the step", "link one already on the map", "rename".

## 2. Identify the existing UX

Use the app on the emulator (AVD `unblocked`) or a phone. Device interaction runs in a subagent that drives it with adb. Spawn it with `model: sonnet`. It only performs the tasks and captures what it sees, while judging against the laws stays with you, so it doesn't need the main model. Brief it with:
- the states to reach
- the tasks to perform
- what to capture
- the rule that it must not read code
- how to drive the app: adb is at `${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb`; `adb shell input tap|swipe|text`, positions from `adb shell uiautomator dump`, screenshots with `adb exec-out screencap -p`
- how to sign in: start the local Worker (`pnpm start` in `../unblocked`, output to a file), `adb reverse tcp:8787 tcp:8787`, any email address, the code is in the Worker's output

Reach each state through the app itself. Create the data by using the app as a person would, e.g. add a goal, add blockers, start one, mark one unattainable.

- **Pictures:**
  - Capture a screenshot of every state the UX can be in (empty, filled, each status or colour variant).
  - Check light and dark mode (`adb shell cmd uimode night yes|no`), and font scale 2 (`adb shell settings put system font_scale 2.0`; set it back to `1.0` afterwards).
  - Use screenshots the user attached.
  - If a state can't be reached, say so; don't fill it in from code.
- **Inventory:** list every element in reading order. For each one, note:
  - its role (title, label, input, placeholder, secondary copy, link, primary button, secondary button, list item, status)
  - its size and weight, as seen
  - its colour on its background
  - what it is grouped with: its box, the spacing around it, and any lines next to it

  The accessibility hierarchy may be used to name elements and read their frames, because it is what the device exposes.
- **Behaviour:** perform each task from step 1 and record:
  - every tap and swipe it takes, and what happens after each one
  - anything surprising: no feedback, a jump, a lost scroll position, a moved control, the keyboard covering something
  - how far the thumb has to travel to reach each control

## 3. Identify the relevant laws

Start from the index below and pick the laws the job and the inventory actually touch. Usually that's 5–10. For Jakob's Law, the expectations are Android's and Material 3's (system back, snackbars, bottom sheets), not iOS's.

- For each law, write one line on why it applies here.
- Leave out the rest, but note that you considered them. Don't pad the list.

Then read each chosen law's page with `WebFetch` before judging. Ask for the definition, the key takeaways and the origins. Judge against what the page says, not against memory of the law. If a page can't be fetched, say so and mark findings from that law as based on memory.

| Law | One line | Page |
|---|---|---|
| Aesthetic-Usability Effect | Attractive designs are seen as easier to use | https://lawsofux.com/aesthetic-usability-effect/ |
| Choice Overload | Too many options overwhelm | https://lawsofux.com/choice-overload/ |
| Chunking | Group information into meaningful units | https://lawsofux.com/chunking/ |
| Cognitive Bias | Systematic thinking errors shape decisions | https://lawsofux.com/cognitive-bias/ |
| Cognitive Load | Mental effort needed to use an interface | https://lawsofux.com/cognitive-load/ |
| Doherty Threshold | Respond within ~400 ms | https://lawsofux.com/doherty-threshold/ |
| Fitts's Law | Large, close targets are faster to hit | https://lawsofux.com/fittss-law/ |
| Flow | Absorbed, focused engagement | https://lawsofux.com/flow/ |
| Goal-Gradient Effect | Effort rises near the goal | https://lawsofux.com/goal-gradient-effect/ |
| Hick's Law | Decision time grows with choices | https://lawsofux.com/hicks-law/ |
| Jakob's Law | Users expect it to work like what they know | https://lawsofux.com/jakobs-law/ |
| Law of Common Region | A bounded area reads as a group | https://lawsofux.com/law-of-common-region/ |
| Law of Proximity | Near things read as related | https://lawsofux.com/law-of-proximity/ |
| Law of Prägnanz | Ambiguous shapes are read in the simplest form | https://lawsofux.com/law-of-pr%C3%A4gnanz/ |
| Law of Similarity | Similar-looking things read as a group | https://lawsofux.com/law-of-similarity/ |
| Law of Uniform Connectedness | Visually connected things read as related | https://lawsofux.com/law-of-uniform-connectedness/ |
| Mental Model | Users' picture of how the system works | https://lawsofux.com/mental-model/ |
| Miller's Law | Working memory holds about 7 ± 2 items | https://lawsofux.com/millers-law/ |
| Occam's Razor | Prefer the fewest assumptions | https://lawsofux.com/occams-razor/ |
| Paradox of the Active User | Users act before reading | https://lawsofux.com/paradox-of-the-active-user/ |
| Pareto Principle | ~80% of effects from ~20% of causes | https://lawsofux.com/pareto-principle/ |
| Parkinson's Law | Work fills the time available | https://lawsofux.com/parkinsons-law/ |
| Peak-End Rule | Judged by the peak and the end | https://lawsofux.com/peak-end-rule/ |
| Postel's Law | Liberal in input, strict in output | https://lawsofux.com/postels-law/ |
| Selective Attention | People attend to what serves their goal | https://lawsofux.com/selective-attention/ |
| Serial Position Effect | First and last items are best recalled | https://lawsofux.com/serial-position-effect/ |
| Tesler's Law | Complexity can only be moved, not removed | https://lawsofux.com/teslers-law/ |
| Von Restorff Effect | The item that differs is remembered | https://lawsofux.com/von-restorff-effect/ |
| Working Memory | Temporary store for information in use | https://lawsofux.com/working-memory/ |
| Zeigarnik Effect | Unfinished tasks are remembered better | https://lawsofux.com/zeigarnik-effect/ |

If the index page lists laws that aren't in this table, check https://lawsofux.com/ and add them.

## 4. Test the UX against each law

For each chosen law, judge the inventory against the page's takeaways. Give one of these verdicts:

- **Follows:** name the element and how it follows the law.
- **Breaks:** name the element, what the user will do wrong or slowly because of it, and which part of the job suffers.
- **Tension:** two laws, or a law and the job, pull in different directions (e.g. Hick's Law against putting everything on screen). Say which should win for this job, and why.

Make every verdict point to something concrete: an element, a state, or a screenshot. Vague verdicts ("could be cleaner") don't count.

## Report

Start with the job from step 1. Then:

1. **Findings, most harmful to the job first.** One table with every row filled in:

   | Law | Verdict | Where | Evidence | Effect on the job | Suggested fix |
   |---|---|---|---|---|---|

2. **What already works.** Say this in a few lines, so it isn't lost in a redesign.
3. **Tensions and the call you'd make** for each.
4. **Laws considered but not applied**, with a short reason each.

Keep fixes within the project's design rules (DESIGN.md and AGENTS.md). For example, don't suggest outlined buttons where solid ones are the rule.

This skill only judges; it doesn't change code. Offer to apply the fixes, and let the user choose which ones.
