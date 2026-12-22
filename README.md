# Comment Cleanup for TikTok

**An Android utility for removing your own TikTok comments directly from your comment history.**

Comment Cleanup was built to make reviewing and deleting a large comment history practical on a phone. It uses Android Accessibility to follow the same visible controls you would use manually, checks the selected account and comment text, and moves to the next entry when a comment is unavailable or cannot be verified.

**[Download Comment Cleanup v1.4 (APK)](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.4.apk)** · [Installation guide](#getting-started) · [Build from source](#build-from-source)

| Version | Platform | Implementation |
| --- | --- | --- |
| 1.4 | Android 7.0+ (API 24) | Native Java, Android AccessibilityService |

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/dashboard.png" width="245" alt="Main cleanup dashboard"><br><b>Cleanup dashboard</b></td>
    <td align="center"><img src="docs/screenshots/setup-guide.png" width="245" alt="Seven step setup guide"><br><b>Setup guide</b></td>
    <td align="center"><img src="docs/screenshots/run-options.png" width="245" alt="Confirmation with Delete 100 and Delete all options"><br><b>Run options</b></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/cleanup-in-progress.png" width="245" alt="Floating cleanup controls during a synthetic test"><br><b>Live cleanup controls</b></td>
    <td align="center"><img src="docs/screenshots/completed.png" width="245" alt="Completed synthetic test with four verified deletions"><br><b>Completed test run</b></td>
  </tr>
</table>

Screenshots were captured from the actual v1.4 app in an Android emulator. The account and comments shown in the automation demo are synthetic test data.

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

1. Download the [v1.4 APK](https://github.com/rishmesheriff/tiktok-comment-cleanup/raw/refs/heads/main/downloads/Comment-Cleanup-v1.4.apk) to your Android phone. Review the source and install it only if you trust it.
2. Open the downloaded file with your phone's file manager or browser. Android may ask you to allow installation from that source.
3. On a Samsung phone, if **Auto Blocker** prevents installation, open **Settings → Security and privacy → Auto Blocker**. Temporarily turn it off, install the APK, then restore the setting. [Samsung installation help](https://www.samsung.com/us/support/troubleshoot/TSG10001914/)
4. On Android 13 or later, if Accessibility is blocked for the sideloaded app, find **Comment Cleanup** in Android's app settings and use **Allow restricted settings** if available. [Android restricted settings help](https://support.google.com/android/answer/12623953)
5. Open Comment Cleanup and grant its Accessibility service access through **Settings → Accessibility → Installed apps** (the menu name can vary by device). Return to the app.
6. Enter the exact TikTok username and display name for the account that is signed in, including any decorative emoji shown next to comments. Tap **Save account**.
7. Tap **Start cleanup**, review the account, and choose **Delete 100** or **Delete all**. Keep TikTok open while it works. The app can navigate to **Profile → menu → Activity center → Comment history**. If TikTok changes screens, follow the floating panel's instructions and resume.

Deletion is permanent. The floating panel lets you pause or stop at any point. Use it only for comments on your own account.

## How it works

The Accessibility service reads the current TikTok view and locates an entry owned by the configured account. It opens the associated video, verifies the visible author and comment text, long-presses the matched comment, and selects Delete from the context menu. It records a confirmed deletion or defers the entry when verification fails, then continues from Comment history.

The app uses local Android UI automation. It does not request the TikTok password, use a private TikTok API or transmit account details to a server. Account settings, counters and the latest troubleshooting snapshot are kept on the device. A user can explicitly copy the snapshot for troubleshooting.

[Read the architecture and verification details](docs/ARCHITECTURE.md).

## Validation

- Tested on a Samsung Galaxy S24 Ultra with the real TikTok Android application. A 100-deletion batch stopped at the requested limit with 100 confirmed removals and nine skips. Longer unlimited runs continued through hundreds of additional entries.
- The local UI-rule suite exercises ownership matching, reply parsing, unavailable comments, duplicate Delete labels, collapsed text and deletion confirmation.
- A disposable Android emulator fixture verified all four sample deletions and preserved the other author's comments without connecting to TikTok or accessing a real account.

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
  res/                      Native Android resources and service metadata
tests/                      UI-rule tests and a synthetic Android fixture
docs/                       Screenshots and architecture notes
downloads/                  Signed v1.4 APK
build.ps1                   Reproducible local Android build
```

## Roadmap

- Recover automatically from brief foreground interruptions.
- Persist a cleanup session and skipped entries across app restarts.
- Show skipped-entry reasons and allow a targeted retry pass.
- Reduce time spent waiting for known unavailable entries.

