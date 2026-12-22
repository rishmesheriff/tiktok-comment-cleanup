# Changelog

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
