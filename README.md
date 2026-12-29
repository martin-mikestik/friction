# Friction

Self-imposed app blocker for Android, built on learned helplessness: once an app group has
used up its free time for the day, opening it requires passing a sequence of tasks that
may fail anyway. See **[SPEC.md](SPEC.md)** for the concepts and rules.

Code map:
- `engine/`: pure Kotlin rules (stages, sessions, blocks, interruptions, usage maths, tokens, words, fate). Unit-tested in `app/src/test`.
- `data/`: JSON config/state files, the wallet, used words, the dictionary and the stats log.
- `service/` + `FrictionAccessibilityService`: watches the foreground app, applies the rules, counts reward-app time and plays the token animation.
- `FrictionActivity` + `gate/`: the task-sequence and block screens, and the tasks themselves.
- `MainActivity` + `ui/`: configuration screens.

## How the build loop works

```
edit code ──git push──▶ GitHub ──Actions──▶ signed APK ──Release──▶ phone downloads & installs
```

`.github/workflows/build.yml` runs on every push to **any branch**:

1. Starts a fresh Ubuntu machine (Android SDK is preinstalled there).
2. Restores the signing key from the repo's encrypted secrets.
3. Runs the unit tests and `./gradlew assembleDebug`.
4. Publishes the APK:
   - from `main`: a normal release `build-<N>` (what `/releases/latest` points to)
   - from any other branch: a **pre-release** `test-<N>-<branch>`, to try a change before merging it
5. If the build fails, it pushes the log to the branch `ci-logs/<branch>`. That lets Claude read errors with plain git.

Build number `N` is also the app's `versionCode`, so each build installs over the previous one.

## One-time setup

### 1. Create the repository

On github.com: **New repository** → name `friction` → **Private** → no README/.gitignore
(the project has them) → Create. Then, in the unzipped project folder:

```bash
git init -b main          # skip if .git already exists
git add .
git commit -m "Dummy Friction app"
git remote add origin git@github.com:<you>/friction.git   # or the https URL
git push -u origin main
```

This first push starts a build, which **fails** because the secrets aren't set yet. That's expected.

### 2. Add the signing secrets

Repo → **Settings** → **Secrets and variables** → **Actions** → **New repository secret**:

| Name | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | whole contents of `SIGNING_KEYSTORE_BASE64.txt` |
| `SIGNING_PASSWORD` | contents of `SIGNING_PASSWORD.txt` |

Keep `friction.jks` and the password somewhere safe (a password manager, for example) and **out of the repo**.
If you lose the key, the next build can't update the installed app. You'd have to uninstall and
set up all the permissions again.

### 3. Run the build

**Actions** tab → *Build APK* → **Run workflow** (or just push again). About 3–5 minutes.
Green check = success. Red = open the run and read the failed step's log.

### 4. Install on the phone

On the phone, sign in to github.com in the browser → `github.com/<you>/friction/releases/latest`
(bookmark it) → tap `friction-N.apk` → open it → allow "Install unknown apps" for the browser
the first time → Install. Play Protect may warn about an unknown app: *More details → Install anyway*.

Later builds install over the old one and keep your permissions (same key, higher versionCode).

Optional, and more comfortable: **Obtainium** (open-source, from GitHub/F-Droid) can watch the
repo's releases and update the app for you. A private repo needs a GitHub token in Obtainium's settings.

### 5. Grant permissions (in the app, *Setup* screen)

1. **Accessibility**: Settings → Accessibility → Installed apps → Friction → on.
   If it's greyed out ("Restricted setting"): App info → ⋮ (top right) → **Allow restricted settings**,
   then try again. Android does this for apps installed from a file.
2. **Display over other apps**: a fallback that lets Friction open its screen from the background.
3. **Unrestricted battery**: helps keep Samsung from killing the service.
4. **Usage access**: measures today's usage per group (decides the stage).

## Testing checklist (v0.10)

- [ ] Satchel button top-left on the intro, Choose, between-tasks and result screens, and in Pay / Surrender / Fate; it shows your tokens; tapping outside closes it.
- [ ] No satchel during Wait, Uncertain fate or any game, nor on the block screen.

## Testing checklist (v0.9)

- [ ] Laser field: hold the ring to start; touching a beam or lifting the finger fails; the page doesn't scroll while you drag.
- [ ] Balance pole: tilting right moves the cart right; the pole can be kept up at length 5, gusts 4.
- [ ] Slingshot: drag back and release; earlier shots stay faint; a level appears within a second.

## Testing checklist (v0.8)

- [ ] Choose your task: icons in a row; tap = panel with settings; ✓ chooses; tapping the background closes it.
- [ ] Pay: coins drop into the slot and the balance counts down; ≤ 5 s even for large costs.
- [ ] Wait: one ring, no blobs at the start or end; a different colour each time.

## Testing checklist (v0.7)

- [ ] A Random task can list a Choose task and vice versa; the picker hides options that would loop back.
- [ ] Running it: the header shows the path (Random → Choose → task).
- [ ] Mental rotation: figures always seen from above, nothing hidden behind another arm.

## Testing checklist (v0.6)

- [ ] Fate (Save & try): wheel, Spin, ticks while it slows, thud on landing, Continue.
- [ ] Math: no vibration any more.
- [ ] Random task with 2+ options: header shows "Random → picked task"; runs a different one now and then.
- [ ] Choice reflex: wrong shape, early tap and slow tap fail; with ✕ on, tapping on ✕ fails.
- [ ] Mental rotation: after each answer B turns into A (and flips when mirrored).

## Testing checklist (v0.5)

- [ ] Home: "Friction" title, tokens, one card per group; tapping them opens Tokens / Status; Rules button; "config" at the bottom.
- [ ] Rules → Task variants: types with icons → a type → its variants → New.
- [ ] Task sequence → Add task: pick a type, then a variant.
- [ ] Factor (Save & try): formulas visible. If they show as plain text instead, Log has lines tagged "Math" explaining why.
- [ ] Earn a token in Anki a few times: the coin always disappears after ~2 s.

## Testing checklist (v0.4)

- [ ] Stage sequences → a stage → "One-time pass" on: pass the tasks, use the app, go home, reopen → tasks again.
- [ ] Same stage: length "Time in the app", 1 min (for testing): after a minute of use the tasks appear over the app.
- [ ] Fail any task for real: the failure screen stays until OK, then Anki opens (and the group is blocked).
- [ ] Math: right answers flash green and tick; a wrong one shakes, buzzes and shows the answer.
- [ ] Factor (Save & try): formulas render; tap an answer.
- [ ] Memory shows a countdown bar; Reflex failures say your time.

## Testing checklist (v0.3: tokens and new tasks)

- [ ] Home → **Tokens** → New → pick Anki, "every 1 min → 1 token" (short, for testing) → Save.
- [ ] Open Anki for a minute: the coin animation plays over Anki and the balance goes up. Leaving Anki pauses the count.
- [ ] Tokens → "Debug: +5 tokens". Task variants → New → **Pay** (cost 2) → Save & try: Pay works, balance unchanged (practice).
- [ ] Put a Pay task into a sequence and run it for real: Pay spends the tokens; Refuse blocks the group.
- [ ] **Surrender** in a real sequence: "Let go" blocks the group and plays the coin animation.
- [ ] **Uncertain fate**: Start → Stop; the chart (curve, gold line = fate, dashed white = you) stays until Continue.
- [ ] **Choose your task** with 2–3 options: pick one, it runs in that step.
- [ ] **Words**: enter words, then repeat one in the next run → fails and names the word. Tokens screen shows how many words are used up.
- [ ] Try Hold still, Math, Reflex, Memory, Press and hold, Justify via Save & try.

## Testing checklist (v0.2)

After installing, the Accessibility toggle might need re-enabling. Then also grant **Usage access** (Setup screen).

- [ ] App groups → "Social" → tick a harmless app (e.g. Calculator) → Save.
- [ ] Open it: stage 1 is free, so nothing happens. Status shows usage going up.
- [ ] Status → "Debug: +10 min" ×6 → reopen the app → the "burnout" sequence starts.
- [ ] Let Go on the intro → home, no block. Start → fail on purpose → blocked 10 min (black timer screen).
- [ ] Status → "Debug: clear" (removes the block, keeps the debug usage) → pass the sequence → 15-minute session (Status shows the countdown).
- [ ] +30 min more → reopen: the session ended (new stage) → "hell" → after passing, black clouds show up within 1–3 min of use.
- [ ] Task variants → any → "Save & try" to practise a task without consequences.
- [ ] Log → Share log / Share stats.

## Logs

Every event goes to an in-app log file (*Log* tab) and to Logcat with tag `Friction`.
With adb (Android platform-tools; Android Studio not needed): `adb logcat -s Friction`.
