package com.commentcleaner.android;

public final class CleanupSessionTest {
    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        System.out.println("PASS " + description);
    }

    public static void main(String[] args) {
        String account = CleanupSession.accountKey("Sample Name", "@Sample");
        check(account.equals(CleanupSession.accountKey("New display name", "sample")), "Sessions remain scoped to the username");
        check(!account.equals(CleanupSession.accountKey("Sample Name", "other")), "Another account has an independent session");
        CleanupSession session = new CleanupSession(account, 100);
        String unicodeKey = "🙂\u0001jan 9";
        session.skip(unicodeKey, "🙂\nSample comment", "Jan 9", CleanupSession.Reason.UNAVAILABLE, "Private post");
        session.skip("retry", "Please retry", "Jan 8", CleanupSession.Reason.UNVERIFIED, "Owner not visible");
        session.skip("manual", "Manual entry", "Jan 7", CleanupSession.Reason.MANUAL, "Skipped by you");
        session.verified("first");
        session.status = "Saved";
        check(session.skipped() == 3 && session.deleted == 1, "Verified and skipped counters are independent");
        check(!session.shouldVisit("retry") && session.shouldVisit("new"), "Initial pass skips previously deferred entries");
        String encoded = session.encode();
        check(encoded.indexOf('\u0001') < 0, "Journal encodes control characters safely for XML preferences");
        CleanupSession saved = CleanupSession.decode(encoded, account);
        check(saved != null && saved.canResume() && saved.limit == 100 && saved.deleted == 1, "Saved run restores its count and limit");
        check(saved.skips.get(unicodeKey).body.equals("🙂\nSample comment"), "Skip text and Unicode survive serialization");
        check(CleanupSession.decode(encoded, "handle:someoneelse") == null, "Another account cannot restore this session");
        check(!saved.shouldVisit(unicodeKey) && !saved.shouldVisit("manual"), "Missing and manual entries stay deferred across restart");
        CleanupSession migrated = CleanupSession.decode(encoded.replace("schema=3", "schema=2"), account);
        check(migrated != null && migrated.skips.get(unicodeKey).reason == CleanupSession.Reason.UNVERIFIED,
            "Old unavailable skips are eligible for a fresh check after upgrading");
        check(migrated.skips.get("manual").reason == CleanupSession.Reason.MANUAL && migrated.skipped() == 3,
            "Migration preserves confirmed counts and deliberate skips");
        migrated.beginRetry(true);
        check(migrated.shouldVisit(unicodeKey) && !migrated.shouldVisit("manual"),
            "An explicit retry can recover an old locked-post comment without revisiting manual skips");
        CleanupSession old = CleanupSession.decode(encoded.replace("schema=3", "schema=1"), account);
        check(old != null && old.skips.get(unicodeKey).reason == CleanupSession.Reason.UNVERIFIED,
            "Version 1 journals can still be upgraded directly");
        CleanupSession retryUnavailable = CleanupSession.decode(encoded, account);
        check(retryUnavailable.manualRetryCount() == 2, "Explicit retry includes unavailable and unverified records");
        retryUnavailable.beginRetry(true);
        check(retryUnavailable.shouldVisit(unicodeKey) && !retryUnavailable.shouldVisit("manual"),
            "Explicit retry can revisit newer unavailable records and respects manual skips");
        retryUnavailable.skip(unicodeKey, "Still missing", "Jan 9", CleanupSession.Reason.UNAVAILABLE, "No sheet");
        retryUnavailable = CleanupSession.decode(retryUnavailable.encode(), account);
        check(!retryUnavailable.shouldVisit(unicodeKey) && retryUnavailable.skips.get(unicodeKey).reason == CleanupSession.Reason.UNAVAILABLE,
            "Current-version unavailable skips stay recorded until an explicit retry");
        saved.beginRetry(false);
        check(saved.retryPass && saved.rewindPending && saved.shouldVisit("retry"), "A retry pass reopens history and targets unverified entries");
        check(saved.shouldVisit(unicodeKey) && !saved.shouldVisit("manual") && !saved.shouldVisit("new"), "Retry mode revisits unavailable entries but excludes manual and unrelated entries");
        saved.skip("retry", "Please retry", "Jan 8", CleanupSession.Reason.UNVERIFIED, "Still unverified");
        check(saved.skipped() == 3 && !saved.shouldVisit("retry"), "A failed retry is recorded once and is not retried infinitely");
        CleanupSession sweep = CleanupSession.decode(saved.encode(), account);
        sweep.beginSweep();
        check(sweep.shouldVisit("new") && sweep.shouldVisit(unicodeKey) && !sweep.shouldVisit("manual"),
            "A full sweep revisits deferred and previously unseen entries while retaining deliberate skips");
        sweep = CleanupSession.decode(sweep.encode(), account);
        check(sweep.sweepAll && sweep.shouldVisit("new"), "A full sweep survives a restart");
        sweep.skip("missing-in-sweep", "Missing", "Jan 9", CleanupSession.Reason.UNAVAILABLE, "Still unavailable");
        check(!sweep.repeatSweepAfterProgress(), "A sweep with no deletions stops instead of retrying indefinitely");
        sweep.verified("new");
        sweep = CleanupSession.decode(sweep.encode(), account);
        check(sweep.repeatSweepAfterProgress() && sweep.rewindPending && sweep.shouldVisit("another-new"),
            "A productive sweep checks history again after restarting");
        check(!sweep.shouldVisit("missing-in-sweep"), "Repeated sweeps respect already retried missing comments");
        check(!sweep.repeatSweepAfterProgress(), "Repeated sweeps stop once no additional deletion is confirmed");
        CleanupSession recurring = new CleanupSession(account, 0);
        recurring.skip("recurring", "Unavailable in every visit", "Jan 9", CleanupSession.Reason.UNVERIFIED, "No matching comment");
        recurring.beginAutomaticSweep();
        recurring.skip("recurring", "Unavailable in every visit", "Jan 9", CleanupSession.Reason.UNVERIFIED, "No matching comment");
        recurring.verified("first-new");
        check(recurring.repeatSweepAfterProgress() && recurring.shouldVisit("recurring"),
            "A still-unverified entry receives a second automatic retry after progress");
        recurring.skip("recurring", "Unavailable in every visit", "Jan 9", CleanupSession.Reason.UNVERIFIED, "No matching comment");
        recurring.verified("second-new");
        recurring = CleanupSession.decode(recurring.encode(), account);
        check(recurring.repeatSweepAfterProgress() && !recurring.shouldVisit("recurring") && recurring.shouldVisit("third-new"),
            "A persistently unresolved entry stops reopening after two automatic retries while new history stays eligible");
        check(recurring.skips.get("recurring").reason == CleanupSession.Reason.UNVERIFIED,
            "The unresolved entry keeps its verification status and does not count as deleted");
        recurring.beginSweep();
        check(recurring.shouldVisit("recurring") && recurring.skips.get("recurring").retryAttempts == 0,
            "Explicit Check all remaining restores the retry allowance");
        CleanupSession unlimited = new CleanupSession(account, 0);
        unlimited.skip("missing", "Missing", "Jan 9", CleanupSession.Reason.UNAVAILABLE, "Unavailable");
        unlimited.beginAutomaticSweep();
        check(unlimited.sweepAll && unlimited.shouldVisit("missing") && unlimited.shouldVisit("new"),
            "An unlimited first pass is followed by a sweep of skipped and newly visible entries");
        saved.completed = true;
        saved.beginRetry(true);
        check(!saved.completed && saved.limit == 0 && saved.shouldVisit("retry"), "Explicit retry re-enables previously unverified entries without a stale limit");
        check(saved.shouldVisit(unicodeKey), "Explicit retry includes a previously unavailable entry");
        saved.skip(unicodeKey, "🙂\nSample comment", "Jan 9", CleanupSession.Reason.UNAVAILABLE, "Still missing");
        saved.verified("retry");
        check(saved.deleted == 2 && saved.skipped() == 2 && !saved.hasRetryCandidates(), "A successful retry resolves its skip and increments verified progress");
        saved.requestDeletion("pending", "Pending entry", "Jan 6");
        saved = CleanupSession.decode(saved.encode(), account);
        saved.recoverPending();
        check(saved.deleted == 2 && saved.skips.get("pending").reason == CleanupSession.Reason.UNVERIFIED,
            "An interrupted deletion is not counted as verified");
        check(saved.pendingKey.isEmpty(), "Recovered pending state is cleared");
        saved.beginRetry(true);
        saved.finishRetry();
        check(saved.skips.get("pending").detail.startsWith("Entry was not found") && !saved.shouldVisit("pending"), "An unresolved retry records its final result");
        CleanupSession limited = new CleanupSession(account, 1);
        limited.verified("done");
        check(limited.limitReached() && !limited.canResume(), "The confirmed deletion limit remains effective after progress is saved");
        System.out.println("All cleanup session checks passed.");
    }
}
