# Architecture

Comment Cleanup is a native Android application with a single activity, an Accessibility service, and a pure Java rule engine. No network permission or server dependency is required by the app.

## Components

| Component | Responsibility |
| --- | --- |
| `MainActivity` | Account configuration, cleanup dashboard, in-app setup guide and confirmation for 100 or all comments. |
| `CleanupService` | Captures current accessible TikTok windows, schedules each action, handles overlay controls, and records progress. |
| `UiRules` | Parses visible nodes, identifies the configured account and comment body, recognizes navigation screens and Delete confirmations. |
| `CleanupSession` | Owns account-scoped counters, skip records, retry eligibility, deletion checkpoints and the serialized journal. |
| `SessionStore` | Persists journals in Android SharedPreferences and retrieves the selected account's run. |
| `UiRulesTest` | Runs pure Java checks against synthetic accessibility trees. |
| `CleanupSessionTest` | Runs pure Java checks for persistence, account isolation, bounded retries and interrupted deletion checkpoints. |

## Cleanup flow

```mermaid
flowchart TD
    A[Confirm account and run limit] --> B[Open Comment history]
    B --> C{Owned history entry available?}
    C -->|Yes| D[Open its post and comment sheet]
    C -->|No more entries| R{More retry or sweep work?}
    D --> E{Author and text verified?}
    E -->|Yes| F[Long-press and locate Delete]
    E -->|No| H[Record skip]
    F --> G{Deletion confirmed?}
    G -->|Yes| I[Increment verified count]
    G -->|No| H
    H --> B
    I --> K{Requested limit reached?}
    K -->|No| B
    K -->|Yes| J
    R -->|Yes| T[Rewind history for retry or another sweep]
    T --> B
    R -->|No| J[Finish]
```

Every action is based on a fresh accessibility snapshot. Where a comment is missing or the visible evidence does not establish the configured owner, the service records its category and reason in the cleanup journal. It uses a confirmed deletion notice or evidence that the comment and corresponding history row disappeared before counting a deletion. The sample fixture includes another author's identical text so that the selection logic can be checked independently of the live TikTok application.

## Comments on unavailable posts

A lock icon in Comment history or an unavailable-video message may coexist with a visible, deletable comment. The service opens these entries and attempts to match the actual comment first. It recognizes a read-only sheet by its comment-count heading and a Close button on the same header row. Its matching rules require the configured owner and comment text, with adjacent date evidence for flat comment rows where the Reply action is absent. Unavailable indicators are retained for the current entry even if a notification disappears while loading. The service allows 15 seconds for a sheet to appear and waits for a read-only empty sheet to remain empty for eight seconds before recording an unavailable result. A late-arriving read-only sheet receives a further matching window.

Sticker-only entries appear as `[Sticker]` in history. When the corresponding comment contains an accessible image with no text, the service requires a unique sticker row attributed to the configured owner and a matching posting date. A long-press on the date reveals the comment action menu. A long-press on the sticker itself opens the sticker menu.

An explicit comment-specific unavailable notice can also appear on an otherwise accessible video. The service retains that notice while searching for the requested comment. If the search ends without a verified match, it records an unavailable result so automatic sweeps do not repeatedly revisit that entry. An explicit retry can check it again later.

## Session recovery and retries

Each account journal stores confirmed deletions, the requested limit, unresolved skips and their retry counts, the current retry pass, and any pending deletion checkpoint. A deletion is checkpointed before activating its Delete control and cleared after verified deletion or a recorded skip. An incomplete session is resumed explicitly from the dashboard. If its process was terminated with a pending deletion, that entry is treated as unverified until it can be reviewed again.

The dashboard Reset progress action stops an active session and clears the selected account's journal and counters after confirmation. The user can choose to start a fresh unlimited cleanup immediately. Check all remaining starts a new sweep while retaining the existing confirmed count. A history viewport check excludes accessibility nodes outside the displayed list, and shorter overlapping history gestures reduce the chance of passing over a partial row. When the history Back button is exposed, the app uses it to reopen the list from the beginning.

Grouped history layouts expose a date as a section heading and a separate posting time within each row. The parser associates a timed row with its preceding date heading and keeps both values in the history key. It retains the comment's full body, including text that resembles a posting time. Comments containing linked @mentions are verified by owner and body as usual. When the matching posting date is exposed below the verified comment, the service long-presses that date to open the comment action menu.

The first history pass skips entries already in the journal. When it reaches the end, an extra pass is made over eligible unavailable and unverified entries. An unlimited run also sweeps other visible history entries and repeats the sweep whenever the preceding pass confirms more deletions. Persistently unverified entries are eligible for up to two automatic retries after the initial skip, while unavailable entries already retried remain deferred. This captures new entries exposed by pagination changes and stops when a complete pass finds no new deletions. The retry result and attempt count are stored in the same journal, and a verified deletion resolves the corresponding skip. The report supports Retry skipped as well as Check all remaining, which also visits history entries outside the journal. Both reset the retry allowance and respect manual skips. The history key includes comment body, displayed posting date and posting time when available, so identical text posted on the same date may remain ambiguous when TikTok does not expose a unique identifier or posting time.

On upgrade from v1.5 or v1.6, unavailable records are migrated to the unverified category for another check with the delayed-sheet handling in v1.7. The existing session count and manual skips are preserved, and the original reason remains visible in the review dialog.

When TikTok leaves the foreground briefly, the service waits up to 20 seconds. On return, it uses a fresh snapshot to recover through Comment history rather than continuing a stale menu action. An unconfirmed interrupted deletion remains a retryable record. A longer interruption or an explicit user pause requires manual resume.

## Data and privacy

- `SharedPreferences` stores the configured account fields, per-account cleanup journals, current counters, status and latest diagnostic snapshot locally.
- Accessibility event metadata is scoped to supported TikTok packages. Visible nodes are used during an active run.
- The service waits briefly after a foreground interruption and pauses for longer interruptions or verification prompts.
- The user can explicitly copy the latest troubleshooting snapshot. It may contain visible screen text, so review it before sharing.
- Build and signing credentials are excluded from the repository. The distributed APK is signed with a local release key.

## Testing

Run both pure Java test suites from the repository root with a JDK installed.

```powershell
.\tests\run-tests.ps1
```

The fixture under `tests/fixture/` is a disposable demonstration of comment history, comment panels and deletion controls. It includes an unavailable post, an empty sheet, an explicit unavailable-comment notice on a public video, a comment hidden until its second visit, and two unavailable-post comments that become visible after a 5.5-second delay. One of those two starts on an unavailable screen and the other starts with an empty sheet. It uses the same Android package name as one supported TikTok package so that the Accessibility service can recognize it. Use it only in a separate test emulator, because it cannot coexist with TikTok under that package name.

To build the fixture in a separate workspace, use the Android SDK `aapt2`, `javac`, `d8`, `aapt`, `zipalign` and `apksigner` tools in the same sequence as `build.ps1`. Point the resource-link step to `FixtureManifest.xml`, compile `FixtureActivity.java`, and sign with a test key. Install both APKs on the emulator and use the sample account `@sample`, display name `Sample Name`.

The fixture logs verified removals and completion with the `CleanupFixture` logcat tag. The app emits anonymized progress counts and skip reasons with the `CommentCleanup` tag.
