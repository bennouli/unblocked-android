# Glossary

The words we use for Unblocked, with the code's names and the on-screen text where they differ.
The same glossary is in the iOS repo with the Swift names; keep the two in step.

## Steps

**Step**
Anything you want to tick off. A goal and everything in its way are all steps.
- Code: `Step`, identified by a `StepId`.

**Goal**
The Root Step: the one step nothing else depends on.
- The word also means the container: the Root Step with every step under it, saved and synced as one.
- Every step belongs to exactly one goal.
- Code: `Goal` for the container, `goal.root` for the Root Step.
- On screen: "Goal ·" on the Root Step's pill.

**Blocker**
A step listed under another step, because it is in the way of that step.
- A step can be a blocker of several steps in the same goal.
- Code: the step's ID in the other step's `blockers`.
- On screen: a row in the box under "What's stopping you?".

**Actionable Blocker**
A blocker you can simply do. It keeps the step above it blocked until it is done.

**Unattainable Blocker**
A blocker that is something to overcome, not something to do, like a fear.
- It never blocks the step above it.
- You list steps that help with it under it, then accept it.
- The Root Step can't be unattainable.
- Code: `isUnattainable`.
- On screen: the violet card.

**Step above**
The step a blocker is in the way of.
- Code: `goal.stepsBlockedBy(id)`.

## States of a step

| State | Meaning | Code | On screen |
|---|---|---|---|
| Ready | Nothing in the way, can be done now | `StepState.Ready` | yellow card, "Nothing in the way" |
| Blocked | Actionable blockers still open, or for an unattainable step, steps that help with it still open | `StepState.Blocked` | "Blocked by n", "n to do about it" |
| Scheduled | Put off until a time | `StepState.Later` | "Scheduled for …" |
| Can't act | Unattainable, with nothing listed under it | `StepState.CantAct` | "Can't act on it" |
| Cleared | Unattainable, with everything under it done; waits to be accepted | `StepState.Cleared` | "Out of the way" |
| Done | Ticked off | `StepState.Done` | crossed out, "Done" |
| Accepted | An unattainable step, ticked off | `StepState.Done` with `isUnattainable` | crossed out, "Accepted" |

**Tick off**
Finish a step: mark an actionable step done, or accept an unattainable one.
- Code: `finish`, `accept`.
- On screen: "Done", "Already done", "Accept it".

**Doable**
A Ready step, in any goal.
- Code: `readySteps`.

**Up next**
The Doables that aren't being done already.
- Code: `upNext`.
- On screen: "Up next" on the Home Screen, each with "Do this one".

## Picked and active

**Picked Step**
The step shown in the card above the map. Pick one by tapping it on the map or in the box.
- With nothing picked, the card shows the Goal.
- Code: `Place.focus`, `GoalStore.pickStep`, `GoalsState.pickedStep(goal)`.

**Active Step**
The step you started with "Do this one" and are doing now.
- There is at most one per goal.
- It keeps being done while you pick other steps.
- Code: `goal.doing`, `GoalsState.doingStep(goal)`.
- On screen: "Doing now · Continue" while another step is picked, and under "In progress" on the Home Screen.
- Code for the Active Steps of every goal: `stepsInProgress`.

## Screens and views

**Home Screen**
The field to start a new goal, "In progress" (the Active Steps), "Up next", and the list of goals.
- Code: `HomeScreen`.

**Goal Screen**
One goal: the card for the Picked Step, with the map below.
- Code: `GoalScreen`.

**Card**
The view of one step, above the map. It comes in versions:

| Version | Shown for |
|---|---|
| White | a blocked or scheduled step |
| Yellow | a ready step |
| Violet | an unattainable step |
| Crossed out | a done or accepted step |
| Focus card ("Only this. The rest can wait.") | the Active Step, whenever it is picked |

- Code: `StepCard`, and `FocusCard` for the focus card.

**Box**
The shaded group inside a card. It holds "What's stopping you?", the field to add a blocker, "Pick one already on the map", and the step's blockers.

**Map**
Every step of one goal, with arrows pointing from each step to its blockers.
- Code: `StepMap`.
