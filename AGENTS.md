# Amsel

Native Android player for Music Assistant: find something in your library and play it, on the
phone or on any speaker. Simple, light, beautiful; usable by anyone at home without explanation.
Design: `docs/DESIGN.md`. Architecture: `docs/ARCHITECTURE.md`. Server behaviour:
`docs/API-NOTES.md`.

## Writing style (owner's rules, strict)

- No filler. Comments only where the code cannot say it: a non-obvious why, a constraint, a
  workaround. Never restate the code, never narrate, no banner or decorative comments. KDoc only
  where a public API would be misread without it.
- No tool branding anywhere: code, comments, commit messages, pull requests, release notes, docs.
  No `Co-Authored-By`, session links or "generated with" lines.
- If a name for a helper or its tooling is unavoidable, use German bird words: **Kiebitz** (the
  helper), **Nest** (its working branch or session), **Schwarm** (several at once), **Gezwitscher**
  (drafts and working notes).
- Commit messages: short imperative subject; a body only when it adds information.
- Docs stay short and factual. The README is the owner's: the header (`docs/design/readme`, drawn
  by `scripts/design/readme-header.py`), what Amsel is, four screens in GitHub's light or dark
  theme (laid out by `scripts/design/readme-screens.py`), the ideas behind it, the toggles Features,
  Requirements, Installation, Privacy and Security, and small at its foot the blackbird's line.
- Every release has a short name of its own with some character, from a bird's life, the heading of
  `release/NOTES.md`, a version counted from 1.0 (1.1, 1.2, …), and is titled "Nesting luck • 1.1";
  its notes are at most three short, general lines under each of New, Better and Fixed, never to the
  reader and without details (`docs/RELEASING.md`, checked by `scripts/release/check-notes.sh`).

## How decisions are made

Decide without asking the owner, using these questions in order. A decision that changes the
architecture goes into `docs/ARCHITECTURE.md`; no other decision is written down:
1. What would a first-time user expect? 2. Fewest elements, steps and rules? 3. Calmer and better
looking? 4. Faster and lighter? Evidence (household tests, owner feedback) beats reasoning, and the
owner's explicit wishes come first.

## How to work here

- The owner's requests come first. Finish each one and make it visible on `main` before anything
  else, then say plainly what was done and what is still open.
- One working branch per task, from `main`, ending in one pull request squash-merged into `main`
  once its CI is green; then delete the branch. No other branch is left behind.
- The repo stays clean: no files for helpers or their tools (their settings folders, hooks,
  prompts, task or work-queue files), no stray branches, nothing left half done.
- Spend effort where a user would notice: a bug, a crash, lost data, a security hole, or what the
  owner asked for. No open-ended review rounds: at most one, on what the task touched. Wording,
  renames and tidying only alongside such a change.
- Before work that runs several helpers at once or many hours, say what it will cost and wait for
  the owner's go. Stop when asked.
- A clear request is done, not asked about. Replies: the answer or link first, in the first line;
  then at most a few short lines; no recap of the work.

## Rules

1. The server does the work: no client-side recommendations, enrichment or scrobbling.
2. No parity chasing: admin stays in the Music Assistant web UI ("Open web UI").
3. A feature ships only if it is used weekly, needs no new permission and works untold;
   everything else goes to `docs/PARKING-LOT.md`.
4. Settings fit one screen.
5. Permissions: INTERNET, ACCESS_NETWORK_STATE, ACCESS_LOCAL_NETWORK, FOREGROUND_SERVICE,
   FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK; and, as the owner asked, FOREGROUND_SERVICE_DATA_SYNC
   and POST_NOTIFICATIONS for downloads, REQUEST_INSTALL_PACKAGES for updates. Nothing else.
6. Budgets fail the build: APK <= 15 MB, permission and dependency allowlists
   (`:app:checkBudgets`).
7. One corner rule for every cover, artists included (continuous corners by size, `Shapes.cover`):
   no artwork is ever a circle (`CoverShapeTest`).

Words in the UI: "speaker" not "player", "Play on" not "transfer", "Up next" not "queue",
"music service" not "provider". German and English strings stay in step.

## Code

| Module | Holds |
| --- | --- |
| `:api` | The Music Assistant WebSocket client and commands, pure Kotlin (`MaClient`, `MaApi`, `MaAuth`) |
| `:data` | `Session`, `TokenCipher`, server discovery, the Room library index, the speaker, Home and download repositories (`DataGraph`) |
| `:playback` | The Media3 session (`PlaybackService`), speakers as players, This phone (Sendspin), downloads played on the phone, Android Auto |
| `:app` | Compose screens and ViewModels, navigation, theme, app-wide state and controllers (`app/`), widgets, `AppGraph` |
| `:sendspin` | Vendored unchanged (`sendspin/VENDORED.md`); never edit, re-vendor |

- One screen is one file plus one ViewModel; files under ~300 lines; no `!!`.
- Immutable UI state; lazy lists with stable keys; no work in composition.
- Every tap answers within 100 ms (optimistic state); errors are plain sentences with Retry.
- New dependency or permission only with a reason in the pull request.
- Check `docs/API-NOTES.md` before using a server command and record new ones there.

## Names and comments

- Names say what a thing is, in the usual Android and Kotlin terms (…Repository, …Controller,
  …Store, …State, …JobService). No images or metaphors. One concept, one name; no type name twice.
- Comments only for a non-obvious why, a constraint or a server behaviour: technical, mostly one
  line, at most three. Nothing the code already says; no narration, no images. Server
  measurements and version evidence go to `docs/API-NOTES.md`; the code keeps a short reference.
- Every class has one task that fits in one sentence. Dependencies have no cycles; what runs for
  the app's life starts explicitly (`AppGraph.start`), never as a side effect of touching a `lazy`.

## Commands

```
./gradlew :app:assembleDebug
./gradlew test testDebugUnitTest :sendspin:testAndroidHostTest
./gradlew recordRoborazziDebug / verifyRoborazziDebug
./gradlew ktlintCheck
./gradlew :app:checkBudgets
scripts/test-server/start.sh 2.11.0b7    # local Music Assistant in Docker
scripts/check.sh                         # all CI runs, live servers too
```

Done means: lint, the unit tests and the affected screenshots pass. Every pull request that changes
the app first passes `scripts/check.sh`, all CI runs; one that changes only the README, docs or
their pictures is merged without tests.
