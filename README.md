<p align="center">
  <img src="docs/branding/banner.png" width="100%" alt="Comment Cleanup: clear your TikTok comment history with on-device Android automation and saved progress.">
</p>

<h1 align="center">
  <img src="docs/branding/logo.png" width="36" height="36" alt=""> Comment Cleanup for TikTok
</h1>

<p align="center"><strong>An Android utility for removing your own TikTok comments directly from your comment history.</strong></p>

<p align="center">
  <strong><a href="https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v2.2.apk">Download v2.2 APK</a></strong>
  &nbsp;·&nbsp; <a href="#getting-started">Installation guide</a>
  &nbsp;·&nbsp; <a href="#build-from-source">Build from source</a>
  &nbsp;·&nbsp; <a href="CHANGELOG.md">Changelog</a>
  &nbsp;·&nbsp; <a href="LICENSE">MIT License</a>
</p>

Comment Cleanup was built to make reviewing and deleting a large comment history practical on a phone. It uses Android Accessibility to follow the same visible controls you would use manually, checks the selected account and comment text, and moves to the next entry when a comment is unavailable or cannot be verified.

| Version | Platform | Implementation |
| --- | --- | --- |
| 2.2 | Android 7.0+ (API 24) | Native Java, Android AccessibilityService |

## What's new in v2.2

- Limits automatic retries of the same unresolved entry to two attempts after its initial skip, so missing comments cannot repeatedly slow productive history sweeps.
- Keeps unresolved comments in the skipped report with their original verification status. The app continues searching for newly available history entries.
- Stores the retry count alongside cleanup progress. **Retry skipped** and **Check all remaining** reset the retry allowance for another deliberate pass.

## What's new in v2.1

- Recognizes TikTok's explicit “Comment isn’t available” notice on otherwise accessible videos.
- Checks the comment sheet as before, then records the entry as unavailable if the requested comment does not appear. Confirmed unavailable entries are excluded from repeated productive sweeps and remain available for an explicit retry.
- Preserves the current cleanup session and its verified deletion total when upgrading.

## What's new in v2.0

- Recognizes the updated TikTok history screen with date-section headings and separate posting times, including the oldest-to-newest view.
- Uses the comment's posting date to open its action menu when the verified comment contains linked @mentions. This avoids accidentally opening the tagged user's profile.
- Includes posting times in keys for grouped history rows, improving the distinction between repeated comments made on the same day.

## What's new in v1.9

- **Reset progress** clears the saved deletion count and skipped list for the selected account. Choose Reset only or Reset & delete all from the dashboard.
- **Check all remaining** is available directly on the dashboard. A saved skipped-comments-only run also offers a full history sweep when resumed.
- **Visible history processing** uses the actual Comment history viewport, excludes rows hidden beneath fixed controls, and scrolls with overlapping pages for safer coverage.
- **Faster history rewind** recognizes an unlabeled Back button on compatible TikTok history screens and reopens the list from the beginning.

<p align="center"><img src="docs/screenshots/reset-progress.png" width="280" alt="v1.9 dashboard with Check all remaining and Reset progress controls"><br><b>Reset and check all controls (sample account)</b></p>

## What's new in v1.8

- Unlimited cleanup checks the complete history again whenever a pass finds additional confirmed deletions, so comments exposed by history refreshes can also be removed.
- An additional pass revisits unverified entries and respects unavailable entries already checked, preventing endless repeats of missing comments.
- The app waits for more history scroll observations before concluding it reached the end and can use the history Back control to reopen at the beginning when it is exposed.

## What's new in v1.7

- **Delayed unavailable-post comments** get up to 15 seconds for a comment sheet to appear. When a read-only sheet appears empty, the app waits for it to finish loading before deciding its comment is missing.
- **Sticker-only comments** can be removed by matching the account and posting date, then opening the comment menu from the date beneath the sticker.
- **Retry skipped** rechecks unavailable and unverified entries, while **Check all remaining** also visits any other comments still in history without resetting confirmed progress. The automatic retry pass includes unavailable entries as well.
- **Upgrade recovery** preserves existing deletion totals and makes unavailable records saved by v1.5 or v1.6 eligible for a fresh check.

## What's new in v1.6

- **Comments on locked or blank posts** can be deleted when their comment sheet is still accessible, even if TikTok reports the video as unavailable or hides Reply and Add comment controls.
- **Existing skipped entries** from v1.5 that were marked unavailable became eligible for a fresh check in v1.6.
- **Genuinely missing comments** remain skipped if TikTok exposes no comment sheet or the comment is absent. Ownership and confirmed-deletion checks apply to every post.

<p align="center"><img src="docs/screenshots/blank-video.png" width="280" alt="App checking a synthetic read-only comment sheet on an unavailable video"><br><b>Checking a still-visible comment on an unavailable post (test fixture)</b></p>

<p align="center"><img src="docs/screenshots/waiting-for-unavailable-post.png" width="280" alt="v1.7 waits for the unavailable post's comment sheet"><br><b>Waiting for an unavailable post to finish loading (test fixture)</b></p>

## What's new in v1.5

- **Saved cleanup sessions** retain the confirmed count, run limit and skip records separately for each account. Choose Resume cleanup after reopening the app.
- **Skipped comment report** shows each entry's text, date, reason and retry outcome. Review it from the progress card.
- **Automatic targeted retry** makes one additional pass over unverified entries after reaching the end of the first pass. A later manual Retry unverified action is available from the report.
- **Foreground recovery** waits briefly for TikTok after an interruption, then returns to Comment history. A longer interruption pauses for manual resume.
- **Faster navigation and unavailable detection** use shorter action waits and immediately recognize explicit private or removed post indicators.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/dashboard-v21.png" width="245" alt="Main cleanup dashboard with nine test deletions and three skips"><br><b>Cleanup dashboard (v2.1)</b></td>
    <td align="center"><img src="docs/screenshots/setup-guide.png" width="245" alt="Seven step setup guide"><br><b>Setup guide</b></td>
    <td align="center"><img src="docs/screenshots/run-options.png" width="245" alt="Confirmation with Delete 100 and Delete all options"><br><b>Run options</b></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/saved-session.png" width="245" alt="Saved cleanup session with three confirmed deletions"><br><b>Resume a saved run (v1.5)</b></td>
    <td align="center"><img src="docs/screenshots/skipped-report.png" width="245" alt="Skipped comment report with separate unavailable and unverified reasons"><br><b>Review skipped entries</b></td>
    <td align="center"><img src="docs/screenshots/completed.png" width="245" alt="Completed synthetic test with eight verified deletions and two genuinely inaccessible entries"><br><b>Completed v1.7 test run</b></td>
  </tr>
</table>

Screenshots were captured from the actual app in an Android emulator. The account and comments shown in the automation demo are synthetic test data. [See the live cleanup overlay](docs/screenshots/cleanup-in-progress.png).

## What it does

- Choose an editable TikTok username and display name, then save those details between runs.
- Delete the next **100 verified comments** or continue through **all available history**.
- Match comment text and author before opening TikTok's comment actions.
- Handle emoji, numeric comments, truncated text, replies, sticker text and duplicate accessibility labels.
- Automatically skip unavailable or unverifiable entries and keep a live count of deletions and skips.
- Reopen Comment history if TikTok returns to its main feed after leaving a video.
- Pause, resume, skip or stop cleanup from a floating panel.
- Follow a seven-step in-app installation and troubleshooting guide.

## Getting started

1. Download the [v2.2 APK](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v2.2.apk) to your Android phone. Review the source and install it only if you trust it.
2. Open the downloaded file with your phone's file manager or browser. Android may ask you to allow installation from that source.
3. On a Samsung phone, if **Auto Blocker** prevents installation, open **Settings → Security and privacy → Auto Blocker**. Temporarily turn it off, install the APK, then restore the setting. [Samsung installation help](https://www.samsung.com/us/support/troubleshoot/TSG10001914/)
4. On Android 13 or later, if Accessibility is blocked for the sideloaded app, find **Comment Cleanup** in Android's app settings and use **Allow restricted settings** if available. [Android restricted settings help](https://support.google.com/android/answer/12623953)
5. Open Comment Cleanup and grant its Accessibility service access through **Settings → Accessibility → Installed apps** (the menu name can vary by device). Return to the app.
6. Enter the exact TikTok username and display name for the account that is signed in, including any decorative emoji shown next to comments. Tap **Save account**.
7. Tap **Start cleanup**, review the account, and choose **Delete 100** or **Delete all**. Keep TikTok open while it works. The app can navigate to **Profile → menu → Activity center → Comment history**. If TikTok changes screens, follow the floating panel's instructions and resume.

Deletion is permanent. The floating panel lets you pause or stop at any point. Use it only for comments on your own account.

## Resuming and reviewing a run

When the app is reopened, select the same TikTok account to see its saved progress. Choose **Resume cleanup** to continue its original limit and skip records. The dashboard's **Reset progress** action clears the selected account's counters and skipped entries, with an explicit option to begin a fresh Delete all run. If Android disabled the service after a force-stop, enable Accessibility again before resuming.

The **Review skipped comments** button displays three categories. An unavailable entry has an explicit unavailable-comment or missing/private-post indicator, or a comment sheet that stayed empty. An unverified entry has incomplete ownership or deletion evidence. A manual entry was skipped by the user. The first automatic retry checks unavailable and unverified entries. Unlimited runs continue sweeping while additional deletions are confirmed and check newly visible history entries. Persistently unresolved entries receive up to two automatic retries after their initial skip. A successful retry removes that entry from the unresolved skip total. Select **Retry skipped** from the report for another targeted pass, or **Check all remaining** to include other history entries too. Both options reset the retry allowance, preserve the existing deletion count and respect manual skips.

When upgrading from v1.5 or v1.6, previous unavailable entries are reclassified for verification because their comment sheets may still become accessible. The original reason is retained in the report. Previous downloads remain available for [v1.9](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.9.apk), [v1.8](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.8.apk), [v1.7](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.7.apk), [v1.6](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.6.apk), [v1.5](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.5.apk) and [v1.4](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.4.apk).

## How it works

The Accessibility service reads the current TikTok view and locates an entry owned by the configured account. It opens the associated post and checks its comment sheet, verifies the visible author and comment text, long-presses the matched comment, and selects Delete from the context menu. A read-only sheet with a comment count, adjacent Close button and dated comment rows can be used even when its video is unavailable. It records a confirmed deletion or defers the entry when verification fails, then continues from Comment history.

The app uses local Android UI automation. Account settings, counters, per-account session journals, skip reasons and the latest troubleshooting snapshot are kept on the device. A user can explicitly copy the snapshot for troubleshooting.

[Read the architecture and verification details](docs/ARCHITECTURE.md).

## Validation

- Version 1.4 was tested on a Samsung Galaxy S24 Ultra with the real TikTok Android application. A 100-deletion batch stopped at the requested limit with 100 confirmed removals and nine skips. Longer unlimited runs continued through hundreds of additional entries.
- Version 1.5 passed the UI-rule suite and a session-journal suite covering account isolation, persistence, deletion limits, checkpoint recovery and bounded retries.
- An Android emulator test force-stopped v1.5 after three confirmed deletions and restored those three confirmations. An interrupted deletion remained unverified, and the subsequent retry resolved a temporarily hidden comment.
- A full v1.5 fixture run recovered from a notification-shade interruption and finished with five verified deletions and one unavailable post. The temporarily hidden comment was deleted during the automatic retry, and the other author's comments stayed untouched.
- A v1.6 fixture run confirmed seven deletions, including two locked-post comments with no normal reply controls, and skipped two genuinely inaccessible entries. It also verified migration of old unavailable skips and protected another author's identical comment text.
- A v1.7 fixture run confirmed eight deletions, including an image-only sticker and two unavailable-post comments that needed 5.5 seconds to load. It retried both genuinely inaccessible cases and left them recorded as skipped. The UI-rule tests cover matching dates, ambiguity, and other-owner rejection for sticker-only comments.
- During real-device testing on a Samsung Galaxy S24 Ultra, a manual review confirmed that comments can be deleted from an unavailable video's sheet, including a sticker comment through the date below its image. The updated app also successfully rechecked previously skipped history entries.
- The v1.8 emulator repeated its history sweep after a successful retry and completed with eight confirmed deletions and two inaccessible entries. Session tests confirm that productive sweeps survive a restart and that a pass with no new deletions stops.
- The v1.9 viewport rules were exercised against a synthetic model of a history list containing off-screen rows. The reset action cleared a saved eight-deletion, two-skip session; reopening the app retained the zero counts, and a fresh fixture cleanup successfully removed accessible entries.
- Version 2.0 was tested against TikTok's grouped-date history layout on a real Samsung Galaxy S24 Ultra. Previously skipped @mention comments were automatically deleted after the fix. The updated emulator fixture confirmed nine deletions, including a mention-only comment, and two genuinely inaccessible entries.
- Version 2.1's emulator fixture confirmed nine deletions and three inaccessible entries. A public-video comment with an explicit unavailable notice was correctly recorded as unavailable, and another entry that became visible during retry was successfully deleted.
- A monitored Samsung Galaxy S24 Ultra cleanup with versions 2.0 and 2.1 confirmed 112 additional deletions and reached the end of its available history. Version 2.2 was developed in response to repeatedly unresolved entries observed in that run. Its session tests verify the automatic retry limit, persistence, eligibility of newly found comments and explicit retry reset.

The automation depends on TikTok's accessible English UI labels and screen structure. A private or removed video, hidden comment, unsupported UI change or an interrupted run can require a skip or manual intervention. Skipped entries are not counted as successful deletions. This is an independent utility and is not affiliated with TikTok.

## Build from source

The source is plain Java and Android XML resources. The Windows PowerShell build script uses the Android SDK Build Tools directly.

**Prerequisites**

- JDK 17 or newer, with `JAVA_HOME` set.
- Android SDK platform 36 and Build Tools 36.0.0 installed, with `ANDROID_SDK_ROOT` or `ANDROID_HOME` set.
- PowerShell 7 or Windows PowerShell 5.1.

```powershell
.\build.ps1
.\tests\run-tests.ps1
```

The build writes `dist/Comment-Cleanup.apk`, generates a local signing key on the first build, and verifies the APK signature. Keep that key private and retain it for subsequent builds. A locally signed build uses your local key, so it cannot update an APK signed with a different key.

For the disposable test app, see [the testing instructions](docs/ARCHITECTURE.md#testing).

## Project structure

```text
src/main/
  AndroidManifest.xml
  java/com/commentcleaner/android/
    MainActivity.java       Dashboard, account setup and run controls
    CleanupService.java     Accessibility automation and run state
    UiRules.java            UI parsing, ownership and verification rules
    CleanupSession.java     Account-specific session, skip reasons and retry policy
    SessionStore.java       Durable Android preferences for cleanup progress
  res/                      Native Android resources and service metadata
tests/                      UI-rule tests and a synthetic Android fixture
docs/                       Screenshots and architecture notes
downloads/                  Signed v2.2 and earlier APKs
build.ps1                   Reproducible local Android build
```

## Version history

See the [changelog](CHANGELOG.md) for the changes in each version.

## License

Comment Cleanup is released under the [MIT License](LICENSE). Copyright (c) 2026 rishmesheriff.

