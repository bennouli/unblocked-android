# Unblocked for Android

The Android app for a blocker map for goals. See `README.md` for commands and where things live. The words used are defined in
`GLOSSARY.md`. What the app looks like and how it behaves, on every platform, is in `DESIGN.md`.

`GLOSSARY.md`, `DESIGN.md`, the Building UI principles below and the `ui-review` and `ux-laws-review` skills have copies in
the iOS repo (`../unblocked-ios`). When you change one, change the other copy too, or say that it needs changing.

## Rules

- The iOS app (`../unblocked-ios`) is the reference for sections, their order, emphasis and texts. How something is done
  follows Android: Material 3 components, system back, snackbars, bottom sheets. Don't copy a habit of iOS.
- Keep `model/` and `sync/` free of Android and Compose classes, so that they run as plain unit tests. Pass the time in; only
  `AccountSession` has a clock by default.
- Change goals only through the actions in `GoalStore`, so that saving, syncing and Undo keep working. Every call to
  `GoalStore` and `AccountSession` is on the main thread.
- The app can be ended after any single write. A goal and what is unsent of it are one file, and each file is replaced as a
  whole. All writing goes through `Disk` in `sync/Files.kt`; `AccountSessionTest` ends the app before each of its writes.
- Never show or send the goals of one account to another: a new `GoalStore` and a folder of its own for each. After a
  request, check that the account is still the same before using the answer.
- `docs/backend.md` in the web repo is the contract with the server. Ignore fields that are not known, and don't invent any.
- Never log an email address, code, token or goal. No analytics and no crash reporting.
- No permission besides INTERNET and ACCESS_NETWORK_STATE. No clear text, except in debug builds to localhost.
- The token and the goals stay out of backups: they are in `noBackupFilesDir`, and `data_extraction_rules.xml` excludes
  everything.
- Take colours from the theme. Every role in `ui/theme/Color.kt` has a colour of ours; dynamic colour stays off. Yellow
  (`ready`) means ready or the main action, never decoration.
- All texts are in `strings.xml`. The app is in English.
- Touch targets have at least 48 dp. Whatever a swipe does is also an accessibility action.
- Few dependencies. Each needs a reason; versions are in `gradle/libs.versions.toml`.
- No paths of one machine in files that are committed, and no keystore.
- Run `./gradlew lint testDebugUnitTest assembleDebug assembleRelease` and `scripts/e2e.sh` before calling a change done.

## Building UI

Before handing over UI work, run the `ui-review` skill (`.claude/skills/ui-review`). Implementation checks settled screens;
the review checks the code against the rules below and each transition in a screen recording.

### What looks like one thing is one view, and it changes rather than being replaced

Design for how the UI changes, not only for how it looks once it has settled. Before building anything a person acts on, list
for each action what appears, disappears, resizes or changes colour. Then build it so the container can animate each of those.

- **One shape, one view.** Something that reads as one thing, like a card or a box, is one composable with one background.
  Don't piece it together from several `LazyColumn` items, each drawing part of its background: they animate separately and
  fall out of step.
- **A lazy list is for items that keep their size.** `Modifier.animateItem()` animates items being added, removed and moved.
  Before relying on it for an item whose own height changes, check that the item itself animates and doesn't snap while the
  others slide (on iOS, `List` snaps it). Content that grows, shrinks or changes colour goes inside one item or a `Column`,
  animated with `AnimatedVisibility` or `animateContentSize`.
- **Change values, not identities.** When a colour, size or text changes, change it on the same composable, e.g. with
  `animateColorAsState` (see `animated` in `ui/StepCard.kt`). Swapping one composable for another, e.g. `Crossfade` or
  `AnimatedContent` between a yellow and a white card, cross-fades two views instead of animating one.
- **Old out first, new in last.** Whatever a change removes fades out quickly, then the layout moves, then whatever it adds
  fades in. Otherwise moving parts slide over things that are still fading (see `Enter` and `Exit` in `ui/StepCard.kt`).
- **One animation per change.** Drive everything a change touches from the same state change and the same timing (one
  `updateTransition`, or shared constants like `MOVE` and `OUT`), so the parts move together instead of each on its own.

### When the design is forced, check what forces it

- **Check constraints against the current SDK.** If one requirement forces the structure (e.g. "swipe to dismiss needs a
  lazy list"), look it up in the current documentation before building around it. APIs change each year, and an assumption
  from an older version can force a worse design for no reason.
- **When fixes fight the framework, question the container.** If the second or third workaround is needed for the same
  problem (extra spacer items, overridden heights, backgrounds split across items), stop patching. Ask whether the container
  is the wrong one for the job, and say so before adding the next workaround.

## Testing

Write tests alongside every feature. Use the lowest layer that can catch the bug, and don't assert the same thing twice.

- Unit: `model/` and `sync/`, on the JVM, next to nothing of Android. Requests are checked against `openapi.json`.
- Screens: `ui/AppTest.kt`, on the JVM with Robolectric, with a real store and session and the fake server. Test what a
  person sees and does, not colours, sizes or parameters. Find elements through `Screens`.
- Emulator: only flows that need real files, the Keystore or the real server. Keep them few.
- Look at a changed screen in light and dark, at 320 dp, with font scale 2, in landscape and on a tablet.
- Finish with mutation testing: in a copy of the project, change one condition, value or call at a time and run the layer that
  covers it. Add a test for a survivor that shows missing behaviour; otherwise say why it is equivalent. Never leave a mutant
  in the source.
