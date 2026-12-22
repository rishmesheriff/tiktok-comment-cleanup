# Architecture

Comment Cleanup is a native Android application with a single activity, an Accessibility service, and a pure Java rule engine. No network permission or server dependency is required by the app.

## Components

| Component | Responsibility |
| --- | --- |
| `MainActivity` | Account configuration, cleanup dashboard, in-app setup guide and confirmation for 100 or all comments. |
| `CleanupService` | Captures current accessible TikTok windows, schedules each action, handles overlay controls, and records progress. |
| `UiRules` | Parses visible nodes, identifies the configured account and comment body, recognizes navigation screens and Delete confirmations. |
| `UiRulesTest` | Runs pure Java checks against synthetic accessibility trees. |

## Cleanup flow

```mermaid
flowchart TD
    A[Confirm account and run limit] --> B[Open Comment history]
    B --> C{Owned history entry available?}
    C -->|Yes| D[Open its video]
    C -->|No more entries| J[Finish]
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
```

Every action is based on a fresh accessibility snapshot. Where a comment is missing or the visible evidence does not establish the configured owner, the service defers the entry for that cleanup session. It uses a confirmed deletion notice or evidence that the comment and corresponding history row disappeared before counting a deletion. The sample fixture includes another author's identical text so that the selection logic can be checked independently of the live TikTok application.

## Data and privacy

- `SharedPreferences` stores the configured account fields, counters, status and latest diagnostic snapshot locally.
- Accessibility event metadata is scoped to supported TikTok packages. Visible nodes are used during an active run.
- The service pauses when TikTok leaves the foreground or a verification prompt is encountered.
- The user can explicitly copy the latest troubleshooting snapshot. It may contain visible screen text, so review it before sharing.
- Build and signing credentials are excluded from the repository. The distributed APK is signed with a local release key.

## Testing

Run the pure unit suite from the repository root with a JDK installed.

```powershell
.\tests\run-tests.ps1
```

The fixture under `tests/fixture/` is a disposable demonstration of comment history, comment panels and deletion controls. It uses the same Android package name as one supported TikTok package so that the Accessibility service can recognize it. Use it only in a separate test emulator, because it cannot coexist with TikTok under that package name.

To build the fixture in a separate workspace, use the Android SDK `aapt2`, `javac`, `d8`, `aapt`, `zipalign` and `apksigner` tools in the same sequence as `build.ps1`. Point the resource-link step to `FixtureManifest.xml`, compile `FixtureActivity.java`, and sign with a test key. Install both APKs on the emulator and use the sample account `@sample`, display name `Sample Name`.

The fixture logs verified removals and completion with the `CleanupFixture` logcat tag. The app emits anonymized progress counts and skip reasons with the `CommentCleanup` tag.
