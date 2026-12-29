# Friction — specification (v0.10)

Goal: use *learned helplessness* to make opening social media apps tedious and uncertain.
When a group of apps runs out of free time for the day, opening it requires passing a
sequence of tasks. Some are merely slow, some are rigged by chance, and failing blocks the
group for a while.

## Concepts

| Id | Concept | In code |
|---|---|---|
| T1 | **Task Type**: what a task looks like, its pass criterion, and which variables it has | `TaskTypes` (`engine/Catalog.kt`), UI in `gate/Tasks.kt` |
| T3 | **Task Variable**: one parameter of a type. Always a number (choices = index, booleans = 0/1); either **fixed** or a **random range**, rolled anew each time the task starts | `ParamSpec`, `ParamValue` (`engine/Params.kt`) |
| T2 | **Task Variant**: a Task Type with its variables set, named by the user (names are unique) | `TaskVariant` |
| T4 | **Task Sequence**: named, ordered list of task variants, plus the *block time after failing*. Empty = free pass | `TaskSequence` |
| A1 | **Individual App**: an installed app (package name) | `String` |
| A2 | **App Group**: named set of apps with one stage sequence and one shared usage budget. An app can be in at most one group | `AppGroup` |
| O1 | **Stage Sequence**: named, reusable, ordered list of stages | `StageSequence` |
| O2 | **Stage**: duration (minutes of the group's *usage*), a task sequence (or none), and session rules | `Stage` |
| O3 | **Session (Rules)**: what passing unlocks: a length in clock minutes *or minutes of use* (or unlimited), optionally a *one-time pass*, an interruption set, and launcher settings | `SessionRules`; the running session is `SessionState` |
| I1 | **Interruption Type**: e.g. black clouds | `InterruptionTypes` |
| I2 | **Interruption Variant**: named type with variables set | `InterruptionVariant` |
| I3 | **Interruption Set**: the variants a session may show (may be empty) | `SessionRules.interruptionIds` |
| R1 | **Reward Rule**: an app (e.g. Anki) and "every *n* minutes in it → *y* tokens". One rule per app | `RewardRule` (`engine/Model.kt`) |
| R2 | **Wallet**: the token balance, plus each reward app's unfinished minutes | `Wallet`, `Rewards` (`engine/Rewards.kt`), `WalletStore` |
| I4 | **Interruption Launcher**: waits a random time in [min, max] seconds of in-app time, then shows a random variant from the set; repeats after each one ends | `SessionRules.launcherMin/MaxSeconds` |

## Rules

**Day and stages**
- One global daily reset time (default 04:00). At the reset every group returns to stage 1, today's usage starts at 0, and running sessions end. **Blocks survive the reset.**
- *Usage* = time an app of the group is in the foreground with the screen on (from Android UsageStats). Time spent in Friction's own screens doesn't count; time under an interruption does.
- The current stage follows from today's usage: stage 1 lasts `duration₁` minutes of usage, stage 2 the next `duration₂`, and so on. **The last stage lasts until the reset**, whatever its duration.

**Opening an app of a group**
1. A valid session is running → the app opens.
2. The group is blocked → black screen with the remaining time.
3. The stage has no task sequence, or an empty one → a session starts silently and the app opens.
4. Otherwise the stage's task sequence starts.

**Task sequence**
- Order is fixed. Random variables are rolled when each task starts.
- **Let Go** (no penalty) exists only on the intro screen and between tasks. Back on the intro counts as Let Go.
- **Fail** = failing a task, or during/between tasks: pressing Back, leaving the screen (home, recents, another app), the screen turning off, an incoming call. *If in doubt, it's a fail.* Task screens keep the screen awake.
- On fail: the whole group is blocked for the sequence's block time (**real time**). The failure screen (with the reason, e.g. the expected string) **stays until you press OK**; then **Anki opens** (hardwired, `com.ichi2.anki`; the home screen if Anki isn't installed). Leaving the screen still counts as a fail but just goes home (so a call or screen-off never pops up Anki).
- Results that need reading wait for a button too: Fate's "Granted / Denied", Uncertain fate's chart, the failure screen.
- On pass: a session starts with the rules of the stage the group is in.

**Session**
- Length is **clock time** from unlocking, **minutes of use** (in-app time, counted by the service), or unlimited (lasts until the stage changes or the reset).
- When minutes of use run out while you're in the app, the task sequence starts again right there (no kick). E.g. Substack: tasks on every open, and again every 5 minutes of use.
- **One-time pass** (optional): the session ends as soon as you leave the group's apps or the screen turns off, so every open needs the tasks again. Combines with any length.
- While it runs, all apps of the group open freely; leaving and coming back is free.
- A session **always ends when the group moves to another stage**.
- When a session ends while you're in the app, Friction sends you to the home screen (no warning). In a free stage it renews silently instead.

**Interruptions**
- Only during a session, from that session's interruption set.
- The launcher counts only in-app time. An interruption's hidden duration pauses while you're outside the group's apps and resumes when you return.
- *Black clouds*: dark puffs drift over the whole screen (touches are swallowed); density 1–10; duration fixed or random range (default 7–30 s), never shown.
- *Glitch*: Friction takes a screenshot of the app (Android 11+ accessibility screenshot), then shows it cut into horizontal bands that jump sideways and change colour, re-rolled ~7–16×/s. Intensity 1–10 sets band thickness (48dp → 3dp), the share of bands that glitch (≈17% → 100%) and the shift size (up to ~38% of the width). At 10 nothing stays in place and bands are thinner than a line of text, so the app is unreadable. Touches are swallowed. If no screenshot is available, the glitched bands are solid noise. Duration default 5–20 s, hidden.

**Tokens**
- Reward apps earn tokens while they are in the foreground with the screen on (measured live by the accessibility service, once a second). Every full *n* minutes pays *y* tokens; leftover time carries over to the next period.
- Leftover minutes are dropped at the daily reset. **Tokens never expire.**
- Each time tokens are earned, a 2-second animation (coin, "+N TOKENS") plays on a transparent overlay that doesn't take touches, so the app underneath stays visible and usable.
- A reward app may also be in an app group; the two don't interact.
- Practice runs ("Save & try") never spend or earn tokens and never use up words.

## Task types (v0.3)

| Type | Variables | Pass |
|---|---|---|
| **Wait** | seconds | wait it out; a single grey ring fills with a random hue (no rounded ends) |
| **Fate** (dice) | chance % | a monochrome wheel of fortune with 20 segments; light ✓ segments win, and their share shows the chance (rounded to 5 %, at least one of each kind unless 0 % / 100 %). Press Spin; the outcome is drawn with the exact chance and the wheel coasts 5–7 turns to a matching segment. A haptic tick per peg (rate-limited), a thud on landing; result and Continue afterwards |
| **Shake** | target intensity (m/s², gravity removed, smoothed ~0.3 s), allowed deviation ±, hold time, deadline to reach the band, how long you may stray outside the band | reach the band before the deadline, then hold it; being outside longer than allowed = fail |
| **Tilt** | max target angle, tolerance (°), hold time, deadline | a random target on both axes; roll the "ball" into the ring and hold it; the deadline covers reaching and holding |
| **Type** | length, character set (letters / digits / both / look-alikes such as `l1I O0`), case sensitivity, deadline (0 = none) | retype exactly and submit; no paste or keyboard suggestions (one character at a time) |
| **Pay** | cost (tokens) | press Pay: the tokens are spent at once, then coins drop one by one from the balance into a slot while it counts down (≤ 20 coins drawn, batches above that, ≤ ~4.6 s). Refuse = fail; not enough tokens = Pay is disabled, so Refuse is the only way out |
| **Surrender** | tokens paid for surrendering | "Let go" = **fail** (with the block) but you get the tokens; "Proceed" = pass, free |
| **Uncertain fate** | mean (shown), variance (s²) | Start, then Stop whenever you like. A hidden time *x* ~ N(mean, variance) (negative draws re-drawn) is drawn; stopping before *x* = fail. No wait is ever completely safe. Afterwards a chart shows the distribution, where *x* landed, how long you waited and the chance that wait had; it stays until you press Continue |
| **Choose your task** | options: a list of task variants (≥ 2) | the options are round task-type icons in a row (wrapping); tapping one enlarges it and opens a panel with its settings, and only the ✓ button there chooses it; tapping elsewhere closes the panel. Pick one; it then runs in this step and its result counts |
| **Random task** | options, as for Choose | one option is picked at random (equal odds) and runs in this step |

Choose and Random tasks may contain each other, to any depth, but never in a loop: the option picker hides any variant that leads back to the one being edited (`Config.canBeOption`). At run time the screen resolves them step by step (a depth limit of 8 is a backstop) and the header shows the path, e.g. "Random → Your pick → Wait 60 s".
| **Words** | number of words, minimum length (default 4), deadline (0 = none) | enter that many English words (bundled SCOWL list, ~65k lowercase words incl. inflections; "cat" ≠ "cats") never entered in *any* Words task before, and submit. A repeated or unknown word = fail, and the screen names it. Every valid new word of the attempt is used up for good, pass or fail |
| **Hold still** | seconds, sensitivity 1–10, deadline (0 = none) | keep the phone still that long; movement restarts the count |
| **Math** | problems, difficulty (easy / medium / hard), deadline (0 = none) | answer each; one wrong answer = fail. Right: green flash and pop. Wrong: shake, red flash, the right answer shown. No vibration |
| **Reflex** | rounds, time to react (ms) | tap when the box turns green (after 1.5–5 s); too early or too slow = fail, and the failure says your actual time |
| **Choice reflex** | rounds, shapes (2–4), time to react (ms), don't-tap signal on/off | after 1.2–3.6 s a shape appears; tap the button with the same shape. Wrong button, too early or too slow = fail. With the don't-tap signal about a quarter of rounds (never the last) show ✕: tapping anything = fail. Buttons react on touch-down |
| **Mental rotation** | pairs, rotation (around the vertical axis / any axis), time per pair (0 = none) | two Shepard–Metzler block figures (9–12 cubes, four arms, chiral); answer Same or Mirror. Each figure has its own camera within fixed bounds: seen from 20–40° above, any direction around, tilted ≤ 12°. "Vertical axis" = a turntable turn of 50–180°; "any axis" also lays figure B on another side. Poses are redrawn until no arm points almost straight at the viewer, no two non-neighbouring cubes overlap on screen, and A and B differ by ≥ 45°. After each answer figure B turns back into A's pose (and flips, if mirrored). One wrong answer = fail |
| **Laser field** | survive for (s), beams (1–8), speed 1–10 | put a finger on the ring, then keep it on the screen while beams move: sweeping rays, sliding walls with a moving gap, and flashing chords that warn (dashed, harmless) before firing. Beams fade in harmlessly for 1.3 s. Touching a beam's centre line (within 6 dp) or lifting the finger = fail |
| **Balance pole** | keep it up for (s), pole length 1–10, gusts 0–10 | press Start, then tilt the phone left/right to accelerate a cart and keep an inverted pendulum upright (`engine/CartPole.kt`, gravity weakened so humans can keep up; shorter = faster). Gusts kick the pole at random (weaker on longer poles); hitting the track's end stops jolts it. Leaning past ~52° = fail. Unit-tested: a controller reacting 150 ms late survives every length with gusts ≤ 4 |
| **Slingshot** | levels, planets (1–5), attempts per level, target size | drag back and release to launch a probe; planets' gravity bends its path into (or away from) the target. Levels are generated (`engine/Slingshot.kt`) so the straight line is always blocked by a planet and several launches are known to hit. Earlier shots stay as faint dashed trails. Hitting a planet or leaving the field uses up an attempt; running out = fail |
| **Memory** | digits, shown for (s) | type back a number shown briefly (a countdown bar shows how long it stays) |
| **Press and hold** | seconds | keep a finger on the circle; letting go early = fail |
| **Factor** | problems, difficulty (easy x²+5x+6 / medium x²−x−12 / hard 6x²+x−2), deadline (0 = none) | pick the right factorisation of four, shown with KaTeX (bundled offline, `assets/katex`, `gate/MathView.kt`); one wrong pick = fail |
| **Justify** | minimum length (chars) | write why you want to open the app; no pasting. The text is logged |

## App screens
- **Home**: the title, today's date, tokens (→ Tokens), one card per app group (time used today, stage and progress to the next one, open / free / locked / blocked, session time left; → Status), a **Rules** button and a small **config** link.
- **Rules**: app groups, stage sequences, task sequences, task variants, interruptions, reward apps.
- **Config**: setup (permissions, reset time, export/import), status details (with debug buttons), log.
- Task variants are grouped by task type, and wherever a variant is picked (adding a step, Choose options) you pick the type first, then the variant. Every task type has a monochrome icon (`res/drawable/ic_task_*.xml`), tinted from the theme.
- **Inventory** (task screen): a satchel button in the top-left corner opens a panel listing what you own (so far only tokens; new kinds go into `engine/Inventory.kt`). Tapping outside closes it. It is shown on the intro, Choose, between-tasks, failed and passed screens, and during decision tasks (`TaskTypes.showsInventory`: Pay, Surrender, Fate). It is hidden while any other task runs — anything you play or are meant to sit through bored (Wait, Uncertain fate, Hold still…) — and on the block screen.
- Look: IBM Plex Serif everywhere (monospace only where characters must be told apart); colours live in `ui/Theme.kt` (`Palette`).

## Editing the configuration
- Everything refers to everything else by id: editing a variant updates every sequence using it.
- Deleting something that's still used is refused, with a list of where it's used.
- Changes apply immediately. The stage is recomputed from today's usage, so a session whose stage changed ends.
- Export/Import the whole configuration as JSON (Setup screen).

## Logging
- `friction.log`: every decision, human-readable (Log screen → Share log).
- `stats.jsonl`: one JSON event per line (Log screen → Share stats). Events:
  - `task_result`, `sequence_result` (PASSED / FAILED / LET_GO), `task_chosen`
  - `tokens_gained` (reward app, Surrender, debug), `tokens_spent` (Pay), `pass_used` (one-time pass ended by leaving)
  - `open_while_blocked`, `kick`, `interruption`
  - `service_connected` / `service_unbound`
  - `debug_*`

  These answer the dice-roll question (retries after failure, walk-aways, attempts per day).

## Debug tools (temporary)
Status screen → "+10 min" fakes usage (to reach later stages), and "clear" resets a group's
session and block. Tokens screen → "+5 tokens" and "Preview popup". Both are recorded in the stats. Remove them once testing is done.

## Out of scope for now
Web versions of apps, tamper resistance (turning off the service, loosening rules),
per-weekday rules, statistics UI.
