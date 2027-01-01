# Design

What makes Unblocked look and feel like itself, on every platform. The words are defined in GLOSSARY.md. The same file is in
the iOS and the Android repo; keep the two in step. How a platform builds it (components, menus, sheets, back) follows that
platform; what is shown, in what order and with what emphasis follows this file.

## Colours and buttons

- Three card colours carry meaning: white for a blocked or scheduled step, yellow for a ready step (dark text), the theme's
  deep violet for an unattainable step (light text). The focus card is the Active Step.
- Yellow means ready or the main action, never decoration.
- Every button that starts a step ("Do this one", "Do it now", the main action under the question) is solid yellow. On a
  yellow card the main button is violet with yellow text, like Done on the focus card.
- No outlined or see-through buttons, and no pale or greyed-out yellow to make a button less important: pale yellow turns
  olive in dark mode and looks disabled. Show hierarchy with size and position instead: full width for the Picked Step,
  compact in lists. A grey filled button (as on "Add") is fine.
- Solve contrast problems on a coloured card by changing the card, not by outlining the yellow buttons. A pale violet card
  was tried and made the yellow buttons unreadable.

## Goal Screen

- One card for the Picked Step (the Goal when nothing is picked), with the map right below. No separate lists of ready or
  later steps; the Home Screen lists the Doables.
- Card order: the state pill with the more menu on the same line, the step's name as a large title,
  "This gets you closer to: …", the one main button. Then the box, inside the card: "What's stopping you?", the field to add
  a blocker, "Pick one already on the map", and the blocker rows (swipe to remove, tap to open, a yellow Do or Continue on
  the row).
- Boxes may be nested inside cards to group things.
- Copy roles look the same on every card: title and listed steps in the text colour, secondary lines in the card's own ink,
  the add field as a filled rounded box, links in the tint. Inside a card, lines only separate the listed steps; everything
  else is grouped by spacing.
- Keep new step UI inside the card. Don't bring back separate list boxes on the Goal Screen without asking.

## One view per thing

- The Active Step has exactly one view: its focus card, shown whenever it is opened (started, continued or picked on the
  map). "Doing now · Continue" appears only while a different step is picked.
- Steps that block nothing any more (done, accepted, or cleared and only waiting to be accepted) are left out of a card's
  blocker rows and shown only on the map: they aren't real blockers. Until it is accepted, a cleared step looks open on the
  map.

## Navigation

- Ticking a step off goes on to the step above, not back to the Goal.
- Scheduling or reopening a step stays on it.
- The card's "In the way of: …" links lead up, and the map scrolls to the Picked Step.
