---
name: ui-review
description: Review UI that was changed or added, before it is committed or handed over. It checks the code against the Building UI rules in AGENTS.md, then checks each transition the change involves in a screen recording, frame by frame. Use after implementing or changing UI, when asked to review UI work, or when someone reports a glitch, jump or flicker.
---

# UI review

Implementation only checks settled screens. This review also checks what happens between them. A screenshot shows one moment, usually after things have settled, so a glitch that lasts 0.3 s almost never shows up in one. Transitions are checked here, in recordings.

Work through the steps in order.

## 1. Scope: what UI changed

List the UI the change touches.

- Diff the branch and the working tree against `main`, e.g. `git diff main...HEAD -- app/src/main/java/dev/bennouli/unblocked/ui` plus `git diff -- app/src/main/java/dev/bennouli/unblocked/ui`. Also look at changes in `model/` that decide what a screen shows (e.g. a new state or a new navigation step), and in `res/values/strings.xml`.
- For each changed or added composable, name the screen and the card versions it appears in (GLOSSARY.md).

If nothing visible changed, say so and stop.

## 2. Code against the rules

Read the changed composables and check each rule under "Building UI" in AGENTS.md. For every breach, name the file, the line and the rule.

Only changed code is in scope. Note other breaches you notice in passing, but don't fix them as part of this review.

## 3. List the transitions

For each changed composable, list every action that changes it, and what each action does to the screen:

| Action | Starting state | What appears | What disappears | What resizes or moves | What changes colour |
|---|---|---|---|---|---|

Include actions that change the view indirectly: a step becoming ready, a sheet closing, the keyboard appearing, the map picking another step, system back (including the predictive back gesture), a snackbar appearing or going. Skip actions that change only text in place.

Every row with something in the last four columns is a transition to record.

## 4. Record each transition

Recording runs in a subagent on the emulator (AVD `unblocked`). Spawn it with `model: sonnet`. It only taps, records and reports, while judging the frames stays with you (step 5), so it doesn't need the main model. Brief it with:

- adb isn't on the PATH: use `${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb`, spelled out in each command. Start the emulator with `…/emulator/emulator -avd unblocked` if none is running (`adb devices`).
- The app needs an account. Start the local Worker in the background with its output in a file: `pnpm start` in the web repo (`../unblocked`), then `adb reverse tcp:8787 tcp:8787`. Sign in with any email address; the code is in the Worker's output.
- For a clean start: `adb shell pm clear dev.bennouli.unblocked`, then `./gradlew installDebug` and `adb shell am start -n dev.bennouli.unblocked/.MainActivity`.
- Set up each starting state through the app itself: `adb shell input tap|swipe|text`, with positions from `adb shell uiautomator dump /sdcard/ui.xml` (pull it and read the `bounds`), and `adb exec-out screencap -p > <file>.png` to check where it is.
- For each transition:
  - Start recording in the background: `adb shell screenrecord --bit-rate 8000000 /sdcard/ui-review-<n>.mp4 &`. Wait about 1 s.
  - Perform the action, then wait about 1.5 s for it to settle.
  - Stop with `adb shell pkill -INT screenrecord`, wait 2 s, `adb pull /sdcard/ui-review-<n>.mp4 /tmp/`, and check the file isn't empty.
  - Several transitions may go in one recording if there is at least 1.5 s between them. Note the order, so each stretch of change can be matched to its action.
- Report the file paths, the steps as performed, and anything that went wrong.
- When done, stop the Worker and set back anything it changed (night mode, font scale).

Record in light mode by default. Also record in dark mode when the transition changes colours (`adb shell cmd uimode night yes`; `night no` afterwards).

## 5. Inspect the recordings

Judge the frames yourself. The recording subagent's summary is evidence of what it did, not of how it looked: in the recording this skill was built from, it reported no layout problems, yet its frames showed a title drawn twice and a button under the box. Its "looks fine" doesn't count as a finding.

The scripts are in `scripts/` next to this file. Run them with `swift <script> … 2>/dev/null`, using absolute paths: the shell's working directory may not be the repo root. The shell is zsh, which doesn't split an unquoted `$var` into words, so loop over several transitions in `bash -c '…'`. Write each run's frames into a new folder instead of removing old ones: `rm -rf` inside `bash -c` is blocked by a safety check.

Before trusting a script or any other tool that is new or changed, try it on a case whose answer you already know. This applies to the scripts here: they come from the iOS repo, and `screenrecord` writes a frame only when the screen changes, unlike the iOS simulator. For example, run it on a recording with a transition you have seen. Tools here have failed without an error: a sheet of too many frames came out black, and judging by file size missed changes.

1. **Find the transitions:** `swift scripts/changes.swift <video>`. It prints the stretches where the screen changes.
   - Stretches of only 1–2 frames with a peak near 0.002 are typing or the cursor blinking. Ignore them.
   - Each remaining stretch should match an action from step 3. If one matches nothing, something moved that shouldn't have.
   - Small, local changes can stay under the threshold. A swipe revealing a row's actions is one example. If a transition from step 3 has no stretch, find it by the time the subagent reports for it, or run the script again with a lower threshold, e.g. `0.0008`.
2. **Extract frames across each stretch:** `swift scripts/frames.swift <video> <empty dir> 0.05 <start> <end>`.
3. **Look at them:** put every second frame, six at most, on one sheet with `swift scripts/sheet.swift <out.jpg> <frames…>`, then read the sheet. Open single frames where something looks off.

Check every transition for these faults:

| Fault | What it looks like |
|---|---|
| Overlap | Something slides over something else that is still visible or fading |
| Ghosting | The same text or control drawn twice, or at two places at once |
| Snap | A size or position jumps instead of moving, often after a short freeze |
| Out of step | Parts of one thing change at different times, e.g. a card recolouring row by row |
| Clipping | Content cut off mid-transition, e.g. a title cut by its own card's edge |
| Detour | Something moves away and comes back, or moves before jumping to its place |
| Lost focus | The field loses its cursor, or the keyboard drops and comes back |
| Shift | Content that shouldn't move moves, e.g. the map or the title |

## 6. Report

Start with what was in scope. Then:

1. **Findings, worst first:**

   | Where | Transition or rule | Fault | Evidence (frame file or file:line) | Suggested fix |
   |---|---|---|---|---|

2. **Transitions that are clean:** one line each, so it's clear they were checked.
3. **Not checked:** anything you couldn't reach or record, and why.

Suggest fixes in terms of the Building UI rules in AGENTS.md and the design in DESIGN.md. Don't apply them without asking. After a fix, record the affected transitions again and compare.
