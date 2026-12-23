package com.commentcleaner.android;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public final class CleanupService extends AccessibilityService {
    static final String[] TIKTOK_PACKAGES = {
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"
    };
    static final String PREFS = "cleanup";
    private static CleanupService instance;
    private static final long TICK = 270;
    private static final long ACTION_SETTLE = 600;
    private static final long INTERRUPT_GRACE = 20000;
    private static final long UNAVAILABLE_PANEL_WAIT = 15000;
    private static final long UNAVAILABLE_EMPTY_WAIT = 8000;
    private static final long UNAVAILABLE_MATCH_WAIT = 12000;
    private enum Stage { NAVIGATE, HISTORY, OPEN, MENU, VERIFY, RETURN, VERIFY_HISTORY, REWIND }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::runTick;
    private UiRules.Account account;
    private CleanupSession session;
    private UiRules.Entry target;
    private Stage stage;
    private long stageStarted, nextAction, interruptedAt;
    private long panelShownAt, emptyShownAt;
    private int deleted, skipped, deletionLimit, beforeCount, findScrolls, returnBacks;
    private int holdAttempts, deleteAttempts, confirmationAttempts;
    private int navigationAttempts, sameScrolls, missingChecks;
    private boolean running, paused, sawHistory, deleteNotice, commentGone, attemptedDelete;
    private boolean deleteVisibleBeforeHold;
    private boolean unavailableNotice, targetUnavailableNotice;
    private boolean startedInTikTok, gesturePending, scrollPending, recoverWhenVisible, rewindBackAttempted;
    private String historySignature = "", lastNavSignature = "";
    private String beforeMenuSignature = "", deleteMenuSignature = "", lastDiagnostic = "";
    private String status = "Ready";
    private WindowManager windows;
    private LinearLayout overlay;
    private WindowManager.LayoutParams overlayParams;
    private TextView overlayCount, overlayStatus;
    private Button pauseButton, skipButton, stopButton;

    static CleanupService get() { return instance; }

    static boolean isTikTok(CharSequence packageName) {
        if (packageName == null) return false;
        for (String candidate : TIKTOK_PACKAGES) if (candidate.contentEquals(packageName)) return true;
        return false;
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    boolean isRunning() { return running; }
    boolean isPaused() { return paused; }
    int deleted() { return deleted; }
    int skipped() { return skipped; }
    String status() { return status; }
    CleanupSession session() { return session; }

    void start(String displayName, String username, int limit) {
        if (running) stop("Stopped");
        startSession(displayName, username, new CleanupSession(CleanupSession.accountKey(displayName, username), limit));
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove("diagnostic").apply();
    }

    boolean startSaved(String displayName, String username, boolean retry, boolean sweepAll) {
        if (running) return false;
        CleanupSession saved = SessionStore.read(getSharedPreferences(PREFS, MODE_PRIVATE), displayName, username);
        if (saved == null || (!sweepAll && (retry ? !saved.hasManualRetryCandidates() : !saved.canResume()))) return false;
        saved.recoverPending();
        if (sweepAll) saved.beginSweep();
        else if (retry) saved.beginRetry(true);
        else saved.rewindPending = true;
        startSession(displayName, username, saved);
        return running;
    }

    private void startSession(String displayName, String username, CleanupSession saved) {
        account = new UiRules.Account(displayName, username);
        session = saved;
        deleted = session.deleted;
        skipped = session.skipped();
        deletionLimit = session.limit;
        running = true;
        paused = false;
        target = null;
        attemptedDelete = false;
        deleteNotice = false;
        commentGone = false;
        holdAttempts = 0;
        deleteAttempts = 0;
        confirmationAttempts = 0;
        lastDiagnostic = "";
        unavailableNotice = false;
        targetUnavailableNotice = false;
        startedInTikTok = false;
        recoverWhenVisible = true;
        interruptedAt = 0;
        sawHistory = false;
        gesturePending = false;
        sameScrolls = 0;
        scrollPending = false;
        rewindBackAttempted = false;
        navigationAttempts = 0;
        lastNavSignature = "";
        stage = Stage.NAVIGATE;
        stageStarted = now();
        nextAction = 0;
        showOverlay();
        if (!running) return;
        setStatus(session.retryPass ? "Opening TikTok for the retry pass…" : "Opening TikTok…");
        Log.i("CommentCleanup", "Started with deletion limit=" + deletionLimit);
        if (!persist()) pauseFor("Paused. Could not save the cleanup session.");
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    void stop(String message) {
        running = false;
        paused = false;
        handler.removeCallbacks(tick);
        if (session != null && !session.completed) session.recoverPending();
        target = null;
        skipped = session == null ? skipped : session.skipped();
        attemptedDelete = false;
        interruptedAt = 0;
        status = message;
        persist();
        removeOverlay();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!running || paused || interruptedAt != 0 || !isTikTok(event.getPackageName())) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            for (CharSequence value : event.getText()) {
                String notice = UiRules.lower(value);
                if (attemptedDelete && (notice.equals("deleted") || notice.equals("comment deleted")
                    || notice.equals("comment deleted successfully"))) deleteNotice = true;
                if (stage == Stage.OPEN && UiRules.isUnavailableNotice(notice)) {
                    unavailableNotice = true;
                    if (UiRules.isCommentUnavailableNotice(notice)) targetUnavailableNotice = true;
                }
            }
        }
    }

    @Override public void onInterrupt() {
        if (running) stop("Stopped because the accessibility service was interrupted.");
    }

    @Override public void onDestroy() {
        if (running) stop("Accessibility service disconnected.");
        else removeOverlay();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    private void runTick() {
        if (!running) return;
        if (session != null && session.limitReached()) {
            finish("Finished. Reached the requested " + deletionLimit + " confirmed deletions.");
            return;
        }
        try {
            if (!paused && !gesturePending && now() >= nextAction) {
                Snapshot snapshot = Snapshot.read(this);
                if (snapshot == null) {
                    if (startedInTikTok) {
                        if (interruptedAt == 0) {
                            interruptedAt = now();
                            recoverWhenVisible = true;
                            Log.i("CommentCleanup", "Temporary foreground interruption; waiting for TikTok");
                            setStatus("Interrupted. Waiting for TikTok to return…");
                        } else if (now() - interruptedAt >= INTERRUPT_GRACE) {
                            pauseFor("Paused. TikTok is in the background. Return to TikTok and resume.");
                        }
                    } else setStatus("Open TikTok and sign in first.");
                } else {
                    startedInTikTok = true;
                    if (recoverWhenVisible) recoverFromScreen(snapshot);
                    else step(snapshot);
                }
            }
        } catch (RuntimeException error) {
            pauseFor("TikTok’s screen changed. Open Comment history and resume.");
        }
        if (running) handler.postDelayed(tick, TICK);
    }

    private void step(Snapshot snap) {
        UiRules.Tree tree = snap.tree;
        if (tree.has("Verify to continue", "Security verification", "Confirm your age", "Log in or sign up")
            || tree.containsText("complete the verification")) {
            pauseFor("TikTok needs your attention. Complete its prompt yourself and reopen Comment history.");
            return;
        }
        switch (stage) {
            case NAVIGATE:
                navigate(snap);
                break;
            case HISTORY:
                history(snap);
                break;
            case OPEN:
                findComment(snap);
                break;
            case MENU:
                menu(snap);
                break;
            case VERIFY:
                verifyComment(snap);
                break;
            case RETURN:
                returnToHistory(snap);
                break;
            case VERIFY_HISTORY:
                verifyHistory(snap);
                break;
            case REWIND:
                rewindHistory(snap);
                break;
        }
    }

    private void recoverFromScreen(Snapshot snap) {
        if (interruptedAt != 0) Log.i("CommentCleanup", "TikTok returned; recovering from history");
        recoverWhenVisible = false;
        interruptedAt = 0;
        if (attemptedDelete && deleteNotice && target != null) {
            recordDeletion();
            if (!running || paused) return;
        } else if (attemptedDelete && target != null) {
            defer(CleanupSession.Reason.UNVERIFIED, "Interrupted before the deletion could be confirmed.");
        } else {
            target = null;
        }
        attemptedDelete = false;
        deleteNotice = false;
        commentGone = false;
        navigationAttempts = 0;
        lastNavSignature = "";
        returnBacks = 0;
        resetScrolling();
        if (UiRules.isHistory(snap.tree)) enterHistory();
        else if (UiRules.profileTab(snap.tree) != null
            || snap.tree.topLabel("Activity center", "Activity centre", "Settings and privacy") != null) {
            transition(Stage.NAVIGATE, "Reopening Comment history…", 350);
        } else {
            transition(Stage.RETURN, "Returning to Comment history safely…", 450);
        }
    }

    private void resetScrolling() {
        scrollPending = false;
        sameScrolls = 0;
        historySignature = "";
    }

    private void enterHistory() {
        if (target != null) transition(Stage.VERIFY_HISTORY, "Checking the history after deletion…", 650);
        else if (session.rewindPending) transition(Stage.REWIND, "Returning to the beginning of Comment history…", 450);
        else transition(Stage.HISTORY, "Reading Comment history…", 400);
    }

    private void navigate(Snapshot snap) {
        UiRules.Tree t = snap.tree;
        if (UiRules.isHistory(t)) {
            navigationAttempts = 0;
            enterHistory();
            return;
        }
        String signature = t.signature();
        if (!signature.equals(lastNavSignature)) {
            lastNavSignature = signature;
            navigationAttempts = 0;
        }
        if (navigationAttempts > 3) {
            setStatus("Open Profile › ☰ › Settings and privacy › Activity center › Comment history.");
            return;
        }
        UiRules.Node control = null;
        String message = "";
        if (t.topLabel("Activity center", "Activity centre", "Comment and watch history") != null) {
            control = UiRules.uniqueExact(t, "Comment history");
            message = "Opening Comment history…";
        } else if (t.topLabel("Settings and privacy") != null) {
            control = UiRules.uniqueExact(t, "Activity center", "Activity centre", "Comment and watch history");
            message = "Opening Activity center…";
            if (control == null) {
                UiRules.Node scroll = UiRules.scrollable(t, t.height / 10, t.height);
                if (scroll != null && navigationAttempts < 3 && snap.action(scroll, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    navigationAttempts++;
                    settle();
                    return;
                }
            }
        } else if (t.has("Settings and privacy") && t.has("Balance", "TikTok Studio", "QR code", "Business suite", "My QR code")) {
            control = UiRules.uniqueExact(t, "Activity center", "Activity centre");
            message = "Opening Activity center…";
            if (control == null) {
                control = UiRules.uniqueExact(t, "Settings and privacy");
                message = "Opening Settings and privacy…";
            }
        } else if (t.has("Edit profile", "Share profile") && t.has("Followers", "Following", "Likes")) {
            for (UiRules.Node candidate : t.exactAll("Menu", "More options", "Settings", "Profile menu", "Open menu")) {
                if (candidate.cx() > t.width * .6 && candidate.top < t.height * .22) {
                    control = candidate;
                    message = "Opening the profile menu…";
                    break;
                }
            }
        } else {
            control = UiRules.profileTab(t);
            message = "Opening your profile…";
        }
        if (control != null) {
            navigationAttempts++;
            setStatus(message);
            tap(snap, control, null);
            settle();
        } else {
            setStatus("Open Profile › ☰ › Settings and privacy › Activity center › Comment history.");
        }
    }

    private void history(Snapshot snap) {
        UiRules.Tree t = snap.tree;
        if (!UiRules.isHistory(t)) {
            transition(Stage.NAVIGATE, "Waiting for Comment history…", 400);
            return;
        }
        List<UiRules.Entry> entries = UiRules.historyEntries(t, account);
        if (!entries.isEmpty()) sawHistory = true;
        if (entries.isEmpty() && UiRules.emptyHistory(t)) {
            session.finishRetry();
            finish(sawHistory || deleted > 0 ? "Finished. TikTok shows an empty comment history."
                : "TikTok reports an empty comment history.");
            return;
        }
        if (entries.isEmpty() && !sawHistory) {
            setStatus("Waiting for history entries. Make sure your display name matches the name on the list.");
            if (elapsed() > 12000) {
                remember(snap, "History list did not expose matching entries");
                pauseFor("Could not read your history. Check your display name and English TikTok labels, then resume.");
            }
            return;
        }
        if (entries.isEmpty() && elapsed() < 4800) {
            setStatus("Waiting for the history list to refresh…");
            return;
        }
        if (session.retryPass && !session.sweepAll && !session.hasUntriedRetryCandidates()) {
            finish("Finished the retry pass.");
            return;
        }
        for (UiRules.Entry entry : entries) {
            if (!session.shouldVisit(entry.key)) continue;
            target = entry;
            boolean lockedPost = UiRules.historyEntryUnavailable(t, entry);
            beforeCount = countKey(entries, entry.key);
            deleteNotice = false;
            unavailableNotice = lockedPost;
            targetUnavailableNotice = false;
            panelShownAt = emptyShownAt = 0;
            attemptedDelete = false;
            commentGone = false;
            holdAttempts = 0;
            deleteAttempts = 0;
            confirmationAttempts = 0;
            beforeMenuSignature = "";
            deleteMenuSignature = "";
            deleteVisibleBeforeHold = false;
            missingChecks = 0;
            findScrolls = 0;
            returnBacks = 0;
            scrollPending = false;
            sameScrolls = 0;
            setStatus("Opening your next comment…");
            if (tap(snap, entry.bodyNode, entry.row)) {
                transition(Stage.OPEN, lockedPost ? "Checking comments on the unavailable post…"
                    : "Locating your comment on the post…", 750);
            } else {
                defer("Could not open this history entry.");
                transition(Stage.HISTORY, "Moving to the next history entry…", 650);
            }
            return;
        }
        // Re-evaluate every page after skipped or unavailable entries. No entry is
        // removed merely because its text was encountered.
        String signature = t.signature();
        if (scrollPending) {
            if (signature.equals(historySignature)) sameScrolls++;
            else sameScrolls = 0;
            scrollPending = false;
        }
        if (sameScrolls >= 4) {
            completeHistoryPass();
            return;
        }
        historySignature = signature;
        scrollPending = true;
        if (!scrollHistory(snap, true)) sameScrolls++;
        setStatus(session.retryPass && !session.sweepAll ? "Looking for saved skipped comments…"
            : "Checking the next visible history entries…");
        nextAction = now() + 850;
    }

    private void completeHistoryPass() {
        boolean needsAnotherPass = session.repeatSweepAfterProgress();
        if (!session.retryPass && session.limit == 0 && (session.deleted > 0 || session.hasUntriedRetryCandidates())) {
            session.beginAutomaticSweep();
            needsAnotherPass = true;
        } else if (!session.retryPass && session.hasUntriedRetryCandidates()) {
            session.beginRetry(false);
            needsAnotherPass = true;
        }
        if (needsAnotherPass) {
            rewindBackAttempted = false;
            resetScrolling();
            transition(Stage.REWIND, session.sweepAll ? "Checking history again for remaining comments…"
                : "Retrying skipped comments once…", 450);
            persist();
        } else {
            session.finishRetry();
            finish(session.retryPass ? "Finished the retry pass." : "Reached the end of the available history.");
        }
    }

    private void rewindHistory(Snapshot snap) {
        UiRules.Tree tree = snap.tree;
        if (!UiRules.isHistory(tree)) {
            transition(Stage.NAVIGATE, "Reopening Comment history for retries…", 350);
            return;
        }
        if (UiRules.emptyHistory(tree)) { session.finishRetry(); finish("Finished. TikTok shows an empty comment history."); return; }
        if (!rewindBackAttempted) {
            rewindBackAttempted = true;
            UiRules.Node back = UiRules.historyBack(tree);
            if (back != null && tap(snap, back, null)) {
                resetScrolling();
                transition(Stage.NAVIGATE, "Reopening Comment history from the beginning…", 650);
                return;
            }
        }
        if (UiRules.historyEntries(tree, account).isEmpty()) {
            if (elapsed() > 12000) pauseFor("Paused. Comment history did not load for the retry pass.");
            return;
        }
        String signature = tree.signature();
        if (scrollPending) {
            sameScrolls = signature.equals(historySignature) ? sameScrolls + 1 : 0;
            scrollPending = false;
        }
        if (sameScrolls >= 2) {
            session.rewindPending = false;
            resetScrolling();
            transition(Stage.HISTORY, session.retryPass ? "Checking skipped and remaining comments…" : "Continuing the saved cleanup…", 350);
            persist();
            return;
        }
        historySignature = signature;
        scrollPending = true;
        if (!scrollHistory(snap, false)) sameScrolls++;
        nextAction = now() + 850;
    }

    private void findComment(Snapshot snap) {
        UiRules.Tree t = snap.tree;
        if (target == null) {
            transition(Stage.NAVIGATE, "Open Comment history.", 300);
            return;
        }
        if (UiRules.isHistory(t)) {
            if (elapsed() > 5500) {
                defer("The video did not open.");
                transition(Stage.HISTORY, "Moving to the next entry…", 400);
            }
            return;
        }
        // A missing video does not imply that its comments are inaccessible.
        // Match the visible comment before considering the unavailable notice.
        UiRules.Comment comment = UiRules.findComment(t, account, target);
        if (comment != null) {
            setStatus("Matched your name and comment text.");
            if (holdAttempts < 3 && openMatchedMenu(snap, comment)) {
                transition(Stage.MENU, "Long-pressing your matched comment…", 450);
            } else if (holdAttempts >= 3 || elapsed() > 11000) {
                remember(snap, "Verified comment could not be long-pressed");
                skipAndReturn("Could not open the verified comment menu.");
            } else {
                nextAction = now() + 450;
            }
            return;
        }
        boolean panelVisible = UiRules.commentsPanel(t);
        targetUnavailableNotice |= UiRules.explicitCommentUnavailable(t);
        unavailableNotice |= UiRules.unavailableComment(t) || UiRules.readOnlyCommentsPanel(t);
        long time = now();
        if (elapsed() > 35000) {
            remember(snap, "The comment sheet never stabilized");
            skipAndReturn("TikTok's comment sheet did not stabilize. Skipping it for retry.");
            return;
        }
        if (panelVisible && panelShownAt == 0) panelShownAt = time;
        if (UiRules.emptyCommentPanel(t)) {
            if (emptyShownAt == 0) emptyShownAt = time;
            long stableEmptyWait = unavailableNotice ? UNAVAILABLE_EMPTY_WAIT : 4000;
            if (time - emptyShownAt >= stableEmptyWait) {
                skipAndReturn(CleanupSession.Reason.UNAVAILABLE, "The comment sheet stayed empty while waiting for TikTok to load it.");
            } else {
                setStatus("Waiting to see if the missing comment loads…");
            }
            return;
        }
        emptyShownAt = 0;
        if (!panelVisible) {
            UiRules.Node button = UiRules.commentsButton(t);
            if (button != null && findScrolls == 0 && elapsed() > 900) {
                findScrolls = 1;
                tap(snap, button, null);
                settle();
                return;
            }
            // TikTok can show an unavailable notice before the comment sheet
            // arrives. Keep checking after that notice disappears.
            if (unavailableNotice) {
                if (elapsed() >= UNAVAILABLE_PANEL_WAIT) {
                    skipAndReturn(CleanupSession.Reason.UNAVAILABLE, "TikTok did not expose a comment sheet after waiting for the unavailable post.");
                } else {
                    setStatus("Waiting for the unavailable post's comment sheet…");
                }
                return;
            }
        } else if (time - panelShownAt > 2800 && findScrolls < 4) {
            UiRules.Node header = UiRules.commentsHeader(t);
            int panelTop = header == null ? t.height / 3 : header.bottom;
            findScrolls++;
            scrollWithin(snap, panelTop, t.height - dp(85));
            nextAction = now() + 950;
            return;
        }
        boolean searchExpired = unavailableNotice && panelShownAt > 0
            ? time - panelShownAt > UNAVAILABLE_MATCH_WAIT : elapsed() > 11500;
        if (searchExpired) {
            remember(snap, "Comment or its author was not readable on the post");
            if (targetUnavailableNotice) {
                skipAndReturn(CleanupSession.Reason.UNAVAILABLE,
                    "TikTok says this comment is unavailable, and it did not appear in the comment sheet.");
            } else {
                skipAndReturn("Could not verify the comment and its owner. Skipping it.");
            }
        } else {
            setStatus(unavailableNotice ? "Checking whether your comment is still available…"
                : "Finding the exact comment from your history…");
        }
    }

    private void menu(Snapshot snap) {
        UiRules.Tree t = snap.tree;
        boolean changed = !t.signature().equals(beforeMenuSignature) && !deleteVisibleBeforeHold;
        UiRules.Node delete = UiRules.deleteAfterVerifiedLongPress(t, changed);
        if (delete != null && target != null && !attemptedDelete) {
            // The contextual fallback is allowed only for an action surfaced
            // by the matched comment's long-press and absent from the old screen.
            if (UiRules.commentDeleteMenu(t) == null && !snap.actionLike(delete)) {
                if (elapsed() > 5500) {
                    remember(snap, "Delete label appeared without a tappable comment menu action");
                    skipAndReturn("TikTok's Delete label was not tappable.");
                }
                return;
            }
            deleteMenuSignature = t.signature();
            deleteAttempts = 1;
            session.requestDeletion(target.key, target.body, target.date);
            if (!persist()) {
                session.clearPending();
                pauseFor("Paused. Could not save the deletion checkpoint.");
                return;
            }
            attemptedDelete = true;
            if (dispatchPoint(snap, delete, 85) || tap(snap, delete, null)) {
                transition(Stage.VERIFY, "Tapping Delete for your matched comment…", 650);
            } else {
                attemptedDelete = false;
                session.clearPending();
                persist();
                deleteAttempts = 0;
                if (elapsed() > 5500) {
                    remember(snap, "Unable to tap the Delete control");
                    skipAndReturn("The comment Delete control could not be activated.");
                }
                nextAction = now() + 450;
            }
            return;
        }
        if (elapsed() > 1500 && holdAttempts < 3 && !attemptedDelete) {
            UiRules.Comment match = UiRules.findComment(t, account, target);
            if (match != null && openMatchedMenu(snap, match)) {
                transition(Stage.MENU, "Trying another long-press on your comment…", 650);
                return;
            }
        }
        if (elapsed() > 5500) {
            remember(snap, "No recognized Delete option appeared after the verified long-press");
            skipAndReturn("The expected comment action menu did not appear.");
        }
    }

    private void verifyComment(Snapshot snap) {
        UiRules.Tree t = snap.tree;
        if (UiRules.deletedNotice(t)) deleteNotice = true;
        UiRules.Node confirmation = UiRules.confirmationAfterVerifiedDelete(t);
        if (confirmation != null && attemptedDelete && confirmationAttempts < 2) {
            missingChecks = -1;
            confirmationAttempts++;
            if (!dispatchPoint(snap, confirmation, 85)) tap(snap, confirmation, null);
            setStatus("Confirming the comment deletion…");
            nextAction = now() + 950;
            return;
        }
        boolean unchangedMenu = t.signature().equals(deleteMenuSignature);
        if (attemptedDelete && deleteAttempts < 2 && confirmationAttempts == 0
            && !deleteNotice && elapsed() > 1600 && unchangedMenu) {
            UiRules.Node delete = UiRules.deleteAfterVerifiedLongPress(t, !deleteVisibleBeforeHold);
            if (delete != null && snap.actionLike(delete)) {
                deleteAttempts++;
                if (!tap(snap, delete, null)) dispatchPoint(snap, delete, 95);
                setStatus("Retrying the same comment Delete control…");
                nextAction = now() + 950;
                return;
            }
        }
        if (confirmation != null) {
            if (elapsed() > 8500) {
                remember(snap, "Comment deletion confirmation remained open");
                skipAndReturn("TikTok's confirmation did not close.");
            }
            return;
        }
        if (attemptedDelete && deleteNotice) {
            recordDeletion();
            if (running && !paused) transition(Stage.RETURN, "TikTok confirmed the deletion. Returning to history…", 350);
            return;
        }
        if (UiRules.isHistory(t)) {
            transition(Stage.VERIFY_HISTORY, "Checking the history after deletion…", 550);
            return;
        }
        if (UiRules.commentsPanel(t) && UiRules.commentDeleteMenu(t) == null
            && UiRules.findComment(t, account, target) == null) {
            if (missingChecks < 0) missingChecks = 0;
            missingChecks++;
            if (missingChecks >= 2 || deleteNotice) {
                commentGone = true;
                transition(Stage.RETURN, "Checking the comment disappeared…", 350);
                return;
            }
        } else if (UiRules.commentsPanel(t) && missingChecks > 0) {
            missingChecks = 0;
        }
        if (elapsed() > 8500) {
            remember(snap, "TikTok did not confirm the comment deletion");
            skipAndReturn("TikTok did not confirm the deletion. Moving on without counting it.");
        }
    }

    private void returnToHistory(Snapshot snap) {
        if (UiRules.isHistory(snap.tree)) {
            enterHistory();
            return;
        }
        // TikTok may close its history activity and return straight to For You.
        // Reopen the history using the normal navigation instead of backing out
        // of TikTok or losing the current entry's verification state.
        if (UiRules.profileTab(snap.tree) != null
            || snap.tree.topLabel("Activity center", "Activity centre", "Settings and privacy") != null
            || (snap.tree.has("Settings and privacy") && snap.tree.has("Balance", "TikTok Studio"))) {
            navigationAttempts = 0;
            lastNavSignature = "";
            transition(Stage.NAVIGATE, "Reopening Comment history…", 350);
            return;
        }
        if (returnBacks >= 3) {
            pauseFor("Please return to Comment history. Resume to continue from the list.");
            return;
        }
        returnBacks++;
        performGlobalAction(GLOBAL_ACTION_BACK);
        nextAction = now() + 650;
    }

    private void verifyHistory(Snapshot snap) {
        if (!UiRules.isHistory(snap.tree)) {
            transition(Stage.RETURN, "Returning to Comment history…", 500);
            return;
        }
        if (target == null) {
            transition(Stage.HISTORY, "Reading the next comment…", 500);
            return;
        }
        List<UiRules.Entry> entries = UiRules.historyEntries(snap.tree, account);
        int remaining = countKey(entries, target.key);
        boolean fewer = remaining < beforeCount && (!entries.isEmpty() || UiRules.emptyHistory(snap.tree));
        if (attemptedDelete && (deleteNotice || (commentGone && fewer))) {
            recordDeletion();
            if (running && !paused) transition(Stage.HISTORY, "Deletion verified. Reading the next comment…", 600);
        } else if (elapsed() > 6500) {
            remember(snap, "History entry still appeared after the attempted deletion");
            defer("The history entry could not be verified as deleted.");
            transition(Stage.HISTORY, "Continuing with the next accessible entry…", 800);
        } else if (fewer && attemptedDelete) {
            // Require a clear result from the video or TikTok, even if the list refreshes.
            if (elapsed() > 1500) {
                defer("The entry changed without a confirmed deletion.");
                transition(Stage.HISTORY, "Continuing with the remaining history…", 700);
            }
        }
    }

    private void skipAndReturn(String message) {
        skipAndReturn(CleanupSession.Reason.UNVERIFIED, message);
    }

    private void skipAndReturn(CleanupSession.Reason reason, String message) {
        defer(reason, message);
        returnBacks = 0;
        transition(Stage.RETURN, message, 400);
    }

    private void recordDeletion() {
        if (target == null) return;
        session.verified(target.key);
        deleted = session.deleted;
        skipped = session.skipped();
        target = null;
        attemptedDelete = false;
        deleteNotice = false;
        if (!persist()) {
            pauseFor("Paused. Could not save the confirmed deletion.");
            return;
        }
        Log.i("CommentCleanup", "Verified deletion " + deleted + "; skipped=" + skipped);
        if (deletionLimit > 0 && deleted >= deletionLimit) {
            finish("Finished. Reached the requested " + deletionLimit + " confirmed deletions.");
        }
    }

    private void defer(String reason) {
        defer(CleanupSession.Reason.UNVERIFIED, reason);
    }

    private void defer(CleanupSession.Reason reason, String message) {
        if (target != null) {
            session.skip(target.key, target.body, target.date, reason, message);
            skipped = session.skipped();
            Log.i("CommentCleanup", "Skipped " + skipped + "; deleted=" + deleted + "; " + message);
        }
        target = null;
        attemptedDelete = false;
        deleteNotice = false;
        setStatus(message);
        if (!persist()) pauseFor("Paused. Could not save the skipped entry.");
    }

    private int countKey(List<UiRules.Entry> list, String key) {
        int count = 0;
        for (UiRules.Entry entry : list) if (key.equals(entry.key)) count++;
        return count;
    }

    private void finish(String message) {
        String result = skipped == 0 ? message : message + (skipped == 1 ? " 1 entry remains skipped." : " " + skipped + " entries remain skipped.");
        running = false;
        paused = false;
        target = null;
        session.completed = true;
        session.rewindPending = false;
        status = result;
        Log.i("CommentCleanup", "Finished: deleted=" + deleted + "; skipped=" + skipped);
        persist();
        updateOverlay();
        if (overlay != null) {
            pauseButton.setVisibility(View.GONE);
            skipButton.setVisibility(View.GONE);
            stopButton.setText("Close");
        }
    }

    private void pauseFor(String message) {
        paused = true;
        interruptedAt = 0;
        recoverWhenVisible = true;
        Log.i("CommentCleanup", "Paused: " + message);
        setStatus(message);
        persist();
        updateOverlay();
    }

    private void togglePause() {
        if (!running) { stop(status); return; }
        if (!paused) {
            pauseFor("Paused. Return to Comment history before resuming.");
        } else {
            paused = false;
            recoverWhenVisible = true;
            interruptedAt = 0;
            nextAction = now() + 400;
            setStatus("Resuming from Comment history…");
            updateOverlay();
        }
    }

    private void skipCurrent() {
        if (!running || paused || target == null || attemptedDelete) return;
        skipAndReturn(CleanupSession.Reason.MANUAL, "Skipped by you. Returning to history…");
    }

    private void transition(Stage next, String message, long delay) {
        stage = next;
        stageStarted = now();
        nextAction = now() + delay;
        setStatus(message);
    }

    private long elapsed() { return now() - stageStarted; }
    private long now() { return SystemClock.uptimeMillis(); }
    private void settle() { nextAction = now() + ACTION_SETTLE; }

    private boolean tap(Snapshot snap, UiRules.Node targetNode, UiRules.Node limit) {
        if (!running || paused || !snap.isCurrent(this) || !snap.matches(targetNode)) return false;
        for (UiRules.Node n = targetNode; n != null; n = n.parent) {
            if (n != targetNode && n.height() > snap.tree.height * .38) break;
            if (n.clickable && snap.action(n, AccessibilityNodeInfo.ACTION_CLICK)) {
                settle();
                return true;
            }
            if (n == limit || (limit == null && n.height() > snap.tree.height * .38)) break;
        }
        return dispatchPoint(snap, targetNode, 75);
    }

    private boolean openMatchedMenu(Snapshot snap, UiRules.Comment comment) {
        beforeMenuSignature = snap.tree.signature();
        deleteVisibleBeforeHold = snap.tree.has("Delete", "Delete comment", "Delete this comment");
        int attempt = holdAttempts++;
        return hold(snap, comment, attempt);
    }

    private boolean hold(Snapshot snap, UiRules.Comment comment, int attempt) {
        if (!snap.isCurrent(this) || !snap.matches(comment.body) || !snap.matches(comment.pressNode)) return false;
        // TikTok can report a successful native long-click without displaying
        // its menu. Try a real on-screen press first, then the native action,
        // and one alternate in-bounds press if necessary.
        if (attempt == 1 && comment.pressNode == comment.body) {
            for (UiRules.Node n = comment.body; n != null; n = n.parent) {
                if (n.longClickable && snap.action(n, AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true;
                if (n == comment.row) break;
            }
        }
        UiRules.Node body = comment.pressNode;
        boolean compound = body == comment.row && body.height() > dp(60);
        float x = attempt >= 2 ? body.cx() : body.left
            + Math.min(body.width() * .40f, dp(compound ? 75 : 24));
        float y = compound || attempt >= 2 ? body.cy() : body.top
            + Math.min(body.height() * .5f, dp(16));
        x = Math.max(2, Math.min(snap.tree.width - 3, x));
        y = Math.max(2, Math.min(snap.tree.height - 3, y));
        return gesture(snap, x, y, x, y, attempt >= 2 ? 1050 : 820, body);
    }

    private boolean dispatchPoint(Snapshot snap, UiRules.Node node, long duration) {
        if (!node.occupiesScreen() || !snap.matches(node)) return false;
        float x = Math.max(2, Math.min(snap.tree.width - 3, node.cx()));
        float y = Math.max(2, Math.min(snap.tree.height - 3, node.cy()));
        return gesture(snap, x, y, x, y, duration, node);
    }

    private boolean scrollWithin(Snapshot snap, int top, int bottom) {
        return scrollWithin(snap, top, bottom, true);
    }

    private boolean scrollHistory(Snapshot snap, boolean forward) {
        if (!snap.isCurrent(this)) return false;
        int top = UiRules.historyContentTop(snap.tree);
        int bottom = UiRules.historyContentBottom(snap.tree);
        if (bottom - top < dp(160)) return false;
        UiRules.Node scrollable = UiRules.scrollable(snap.tree, top, bottom);
        int action = forward ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        if (scrollable != null && snap.action(scrollable, action)) return true;
        // Keep overlapping pages in view so a clipped row can be read on the
        // next page without jumping past part of Comment history.
        int start = bottom - dp(40);
        int end = Math.max(top + dp(40), start - (bottom - top) / 2);
        int x = snap.tree.width / 2;
        return gesture(snap, x, forward ? start : end, x, forward ? end : start, 650, null);
    }

    private boolean scrollWithin(Snapshot snap, int top, int bottom, boolean forward) {
        if (!snap.isCurrent(this)) return false;
        UiRules.Node scrollable = UiRules.scrollable(snap.tree, top, bottom);
        int action = forward ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        if (scrollable != null && snap.action(scrollable, action)) return true;
        if (bottom - top < dp(160)) return false;
        int start = bottom - dp(28);
        int end = top + dp(35);
        if (start - end < dp(70)) return false;
        int x = snap.tree.width / 2;
        return gesture(snap, x, forward ? start : end, x, forward ? end : start, 480, null);
    }

    private boolean gesture(Snapshot snap, float x1, float y1, float x2, float y2, long duration,
                            UiRules.Node expectedNode) {
        if (!running || paused || gesturePending || !snap.isCurrent(this)) return false;
        Path path = new Path();
        path.moveTo(x1, y1);
        if (x1 != x2 || y1 != y2) path.lineTo(x2, y2);
        GestureDescription g = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, duration)).build();
        boolean hide = touchesOverlay(x1, y1) || touchesOverlay(x2, y2);
        if (hide && overlay != null) overlay.setVisibility(View.INVISIBLE);
        gesturePending = true;
        Runnable action = () -> {
            if (!running || paused || !snap.isCurrent(this)
                || (expectedNode != null && !snap.matches(expectedNode))) {
                gesturePending = false;
                restoreOverlay();
                return;
            }
            boolean accepted = dispatchGesture(g, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription description) {
                    gesturePending = false;
                    restoreOverlay();
                    nextAction = Math.max(nextAction, now() + 380);
                }
                @Override public void onCancelled(GestureDescription description) {
                    gesturePending = false;
                    restoreOverlay();
                    if (running) {
                        recoverWhenVisible = true;
                        nextAction = now() + 600;
                        setStatus("Gesture interrupted. Recovering from Comment history…");
                    }
                }
            }, handler);
            if (!accepted) {
                gesturePending = false;
                restoreOverlay();
                if (running) pauseFor("Android did not accept the gesture. Return to history and resume.");
            }
        };
        if (hide) handler.postDelayed(action, 120);
        else action.run();
        return true;
    }

    private boolean touchesOverlay(float x, float y) {
        if (overlay == null || overlay.getVisibility() != View.VISIBLE) return false;
        int[] location = new int[2];
        overlay.getLocationOnScreen(location);
        return x >= location[0] && x < location[0] + overlay.getWidth()
            && y >= location[1] && y < location[1] + overlay.getHeight();
    }
    private void restoreOverlay() {
        if (overlay != null) overlay.setVisibility(View.VISIBLE);
    }

    private boolean persist() {
        if (session == null) return false;
        session.status = status;
        return SessionStore.save(getSharedPreferences(PREFS, MODE_PRIVATE), session);
    }

    private void remember(Snapshot snapshot, String reason) {
        // Retained only on-device. The user can explicitly copy this snapshot
        // from the app if they want to share it for troubleshooting.
        UiRules.Tree t = snapshot.tree;
        StringBuilder detail = new StringBuilder("Comment Cleanup 2.1\n");
        detail.append(reason).append("\nStage: ").append(stage)
            .append(" · Delete attempts: ").append(deleteAttempts)
            .append(" · Long-press attempts: ").append(holdAttempts)
            .append("\nHistory: ").append(UiRules.isHistory(t))
            .append(" · Comments panel: ").append(UiRules.commentsPanel(t))
            .append(" · Comment menu: ").append(UiRules.commentDeleteMenu(t) != null)
            .append("\nScreen: ").append(t.width).append(" × ").append(t.height).append("\n");
        if (target != null) detail.append("History text: ").append(target.body).append("\n");
        int lines = 0;
        for (UiRules.Node node : t.nodes) {
            if (!node.occupiesScreen() || node.label().isEmpty()) continue;
            String text = node.label();
            if (text.length() > 150) text = text.substring(0, 150) + "…";
            detail.append(node.id).append(" (").append(node.left).append(',').append(node.top)
                .append("–").append(node.right).append(',').append(node.bottom).append(") ")
                .append(node.clickable ? "click " : "").append(node.longClickable ? "hold " : "")
                .append(node.className).append(" ").append(text).append('\n');
            if (++lines >= 70 || detail.length() >= 10000) break;
        }
        lastDiagnostic = detail.toString();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("diagnostic", lastDiagnostic).apply();
    }

    private void setStatus(String message) {
        if (!status.equals(message)) {
            status = message;
        }
        updateOverlay();
    }

    private void showOverlay() {
        removeOverlay();
        if (windows == null) return;
        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(dp(12), dp(9), dp(12), dp(9));
        overlay.setBackground(round(0xF21D292A, 0xFF4B6960, 15));
        overlay.setElevation(dp(7));
        overlayCount = new TextView(this);
        overlayCount.setTextColor(0xFFAAE9C5);
        overlayCount.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        overlayCount.setTextSize(13);
        overlay.addView(overlayCount);
        overlayStatus = new TextView(this);
        overlayStatus.setTextColor(0xFFF0F5F2);
        overlayStatus.setTextSize(11);
        overlayStatus.setMaxLines(4);
        overlayStatus.setPadding(0, dp(4), 0, dp(4));
        overlay.addView(overlayStatus);
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        pauseButton = overlayButton("Pause", v -> togglePause());
        skipButton = overlayButton("Skip", v -> skipCurrent());
        stopButton = overlayButton("Stop", v -> stop(running ? "Stopped by you." : status));
        controls.addView(pauseButton, new LinearLayout.LayoutParams(0, dp(38), 1));
        controls.addView(skipButton, new LinearLayout.LayoutParams(0, dp(38), 1));
        controls.addView(stopButton, new LinearLayout.LayoutParams(0, dp(38), 1));
        overlay.addView(controls);
        overlayParams = new WindowManager.LayoutParams(dp(244), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT);
        overlayParams.gravity = Gravity.TOP | Gravity.RIGHT;
        overlayParams.x = dp(8);
        overlayParams.y = dp(5);
        overlayCount.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX(); downY = event.getRawY();
                        startX = overlayParams.x; startY = overlayParams.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        DisplayMetrics dm = getResources().getDisplayMetrics();
                        overlayParams.x = Math.max(0, Math.min(dm.widthPixels - overlay.getWidth(),
                            startX - Math.round(event.getRawX() - downX)));
                        overlayParams.y = Math.max(0, Math.min(dm.heightPixels - overlay.getHeight() - dp(25),
                            startY + Math.round(event.getRawY() - downY)));
                        windows.updateViewLayout(overlay, overlayParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.performClick();
                        return true;
                }
                return true;
            }
        });
        try {
            windows.addView(overlay, overlayParams);
            updateOverlay();
        } catch (RuntimeException error) {
            overlay = null;
            running = false;
            status = "The floating Stop control could not be shown. Re-enable the service and retry.";
            persist();
        }
    }

    private Button overlayButton(String label, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11);
        b.setTextColor(0xFFAAE9C5);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(3), 0, dp(3), 0);
        b.setBackground(round(0xFF30403E, 0xFF465B54, 7));
        b.setOnClickListener(action);
        return b;
    }

    private void updateOverlay() {
        if (overlay == null) return;
        overlayCount.setText(deleted + " deleted  ·  " + skipped + " skipped");
        overlayStatus.setText(status);
        pauseButton.setText(paused ? "Resume" : "Pause");
        skipButton.setEnabled(running && !paused && target != null && !attemptedDelete);
        skipButton.setAlpha(skipButton.isEnabled() ? 1f : .45f);
    }

    private void removeOverlay() {
        if (overlay != null && windows != null) {
            try { windows.removeViewImmediate(overlay); } catch (RuntimeException ignored) {}
        }
        overlay = null;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private static final class Snapshot {
        final UiRules.Tree tree;
        final List<AccessibilityNodeInfo> refs;
        final String packageName;

        Snapshot(UiRules.Tree tree, List<AccessibilityNodeInfo> refs, String packageName) {
            this.tree = tree;
            this.refs = refs;
            this.packageName = packageName;
        }

        static Snapshot read(CleanupService service) {
            AccessibilityNodeInfo root = foregroundRoot(service);
            if (root == null || !isTikTok(root.getPackageName())) return null;
            String packageName = root.getPackageName().toString();
            DisplayMetrics metrics = new DisplayMetrics();
            service.windows.getDefaultDisplay().getRealMetrics(metrics);
            List<AccessibilityNodeInfo> refs = new ArrayList<>();
            UiRules.Node model = copy(root, refs, 0);
            return new Snapshot(new UiRules.Tree(model, metrics.widthPixels, metrics.heightPixels), refs, packageName);
        }

        private static UiRules.Node copy(AccessibilityNodeInfo source, List<AccessibilityNodeInfo> refs, int depth) {
            Rect b = new Rect();
            source.getBoundsInScreen(b);
            int index = refs.size();
            refs.add(source);
            UiRules.Node n = new UiRules.Node(index, UiRules.clean(source.getText()), UiRules.clean(source.getContentDescription()),
                UiRules.clean(source.getClassName()), source.getViewIdResourceName(), b.left, b.top, b.right, b.bottom,
                source.isVisibleToUser(), source.isClickable(), source.isLongClickable(), source.isScrollable());
            if (depth < 50 && refs.size() < 4500) {
                for (int i = 0; i < source.getChildCount(); i++) {
                    AccessibilityNodeInfo child = source.getChild(i);
                    if (child != null) n.add(copy(child, refs, depth + 1));
                    if (refs.size() >= 4500) break;
                }
            }
            return n;
        }

        boolean isCurrent(CleanupService service) {
            AccessibilityNodeInfo root = foregroundRoot(service);
            return root != null && root.getPackageName() != null
                && packageName.contentEquals(root.getPackageName());
        }

        boolean action(UiRules.Node node, int action) {
            if (!matches(node)) return false;
            return refs.get(node.id).performAction(action);
        }

        boolean actionLike(UiRules.Node node) {
            for (UiRules.Node n = node; n != null; n = n.parent) {
                if (n != node && n.height() > tree.height * .24) return false;
                if (n.clickable && matches(n)) return true;
                if (n.longClickable) return false;
            }
            return false;
        }

        boolean matches(UiRules.Node node) {
            if (node == null || node.id < 0 || node.id >= refs.size()) return false;
            AccessibilityNodeInfo nativeNode = refs.get(node.id);
            if (!nativeNode.refresh() || !nativeNode.isVisibleToUser()) return false;
            if (!node.text.equals(UiRules.clean(nativeNode.getText()))
                || !node.description.equals(UiRules.clean(nativeNode.getContentDescription()))) return false;
            Rect b = new Rect();
            nativeNode.getBoundsInScreen(b);
            int tolerance = Math.max(8, tree.width / 45);
            return Math.abs(node.left - b.left) < tolerance && Math.abs(node.top - b.top) < tolerance
                && Math.abs(node.right - b.right) < tolerance && Math.abs(node.bottom - b.bottom) < tolerance;
        }

        private static AccessibilityNodeInfo foregroundRoot(CleanupService service) {
            AccessibilityNodeInfo root = service.getRootInActiveWindow();
            if (root != null && isTikTok(root.getPackageName())) return root;
            if (root != null) {
                AccessibilityWindowInfo active = root.getWindow();
                if (active == null || active.getType() != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
                    || root.getPackageName() == null || !service.getPackageName().contentEquals(root.getPackageName())) return null;
            }
            // The app's floating accessibility overlay may temporarily be active,
            // even though TikTok still owns the underlying focused app window.
            List<AccessibilityWindowInfo> all = service.getWindows();
            for (AccessibilityWindowInfo window : all) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isFocused()) continue;
                AccessibilityNodeInfo candidate = window.getRoot();
                if (candidate != null && isTikTok(candidate.getPackageName())) return candidate;
            }
            return null;
        }
    }
}
