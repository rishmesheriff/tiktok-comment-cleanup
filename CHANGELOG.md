# Changelog

## v2.2

- Limit automatic retries of persistently unverified comments to two after the initial skip while continuing productive sweeps of newly visible history.
- Persist retry attempts across app upgrades and restarts, retaining unresolved entries for inspection and explicit retry.
- Reset the retry allowance when the user selects Retry skipped or Check all remaining.
- Add session tests for the retry cap, persistence, continued history traversal and explicit retry reset.

## v2.1

- Distinguish TikTok's comment-specific unavailable notice from unavailable-video messages and classify the entry as unavailable if the target never appears in the loaded comment sheet.
- Continue matching accessible comments before deciding the unavailable result, and retain the option to explicitly retry unavailable entries later.
- Exercise the comment-specific notice and other-owner rejection in the emulator fixture.

## v2.0

- Support newer date-grouped Comment history layouts with separate posting times.
- Retain section dates and posting times so repeated comments on the same day can be distinguished.
- Open menus from the matching date on verified comments containing linked @mentions.

## v1.9

- Add a dashboard Reset progress action with options to reset only or immediately begin a fresh unlimited cleanup.
- Expose Check all remaining directly on the dashboard and offer a full sweep when resuming a skipped-only session.
- Exclude hidden history rows using the WebView viewport and scroll overlapping pages to reduce missed entries.
- Recognize the history Back button even if its accessibility label is absent.

## v1.8

- Repeat unlimited history sweeps while verified deletion progress is made, recovering entries that appear after the history list refreshes.
- Retain sweep progress across restarts, retry previously unverified entries after productive passes, and stop when a pass finds no additional deletions.
- Require additional stable end-of-history observations and reopen history through its Back control when available.

## v1.7

- Wait up to 15 seconds for a comment sheet to appear after an unavailable-post indicator, including indicators that disappear during loading.
- Recheck initially empty read-only sheets for eight seconds and give late-arriving sheets additional time for matching.
- Recognize sticker-only comments from a unique owned sticker row and matching posting date. Use its date to open the comment's Delete menu.
- Revisit unavailable and unverified entries during automatic and explicit retries. Check all remaining additionally includes any other history entries and retains verified progress.
- Migrate v1.5 and v1.6 unavailable records for another check and preserve earlier deletion counts and manual skips.
- Exercise delayed unavailable-post sheets and temporarily empty sheets in the synthetic Android test fixture.

## v1.6

- Open locked history entries and check for visible comments even if the associated video or post is unavailable.
- Recognize read-only comment sheets with a comment count and aligned Close control. Match the configured account and comment text using dated rows where Reply controls are missing.
- Prefer a verified comment match over the unavailable-post notice. Skip an entry only after the comment sheet is missing, empty, or cannot be verified.
- Make v1.5 unavailable records eligible for another targeted retry while preserving their prior diagnostic reason and deletion totals.
- Add tests for locked-post comments, empty read-only sheets, other-account matches and previous-journal migration.

## v1.5

- Persist cleanup sessions by account, with a resume action that retains the original confirmed count, skip list and run limit.
- Save a deletion checkpoint before activating Delete. If the process ends before verification, the pending entry becomes an unverified skip on resume.
- Categorize skipped comments as unavailable, unverified or manually skipped and show individual reasons in a scrollable report.
- Run one targeted retry pass after the first pass reaches the end. Resolve successful retries in the same totals. Offer an explicit retry action for remaining unverified entries.
- Wait up to 20 seconds for TikTok to return after a foreground interruption. Recover through fresh history navigation and retain uncertain deletions for review.
- Detect explicit unavailable posts earlier and reduce action and navigation settling delays.
- Add journal tests, updated fixture scenarios, and v1.5 screenshots.

## v1.4

- Added Delete 100 and Delete all run modes with verified deletion limits.
- Improved navigation after TikTok returns to its feed and automatic skipping of unavailable comments.
- Added sticker-reply text matching and the native setup guide.
- Verified a 100-deletion batch on a Samsung Galaxy S24 Ultra.
