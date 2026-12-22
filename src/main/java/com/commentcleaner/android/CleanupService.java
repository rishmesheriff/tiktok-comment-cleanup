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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class CleanupService extends AccessibilityService {
    static final String[] TIKTOK_PACKAGES = {
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"
    };
    static final String PREFS = "cleanup";
    private static CleanupService instance;
    private static final long TICK = 420;
    private static final long ACTION_SETTLE = 780;
    private enum Stage { NAVIGATE, HISTORY, OPEN, MENU, VERIFY, RETURN, VERIFY_HISTORY }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> deferredKeys = new HashSet<>();
    private final Runnable tick = this::runTick;
    private UiRules.Account account;
    private UiRules.Entry target;
    private Stage stage;
    private long stageStarted, nextAction;
    private int deleted, skipped, deletionLimit, beforeCount, findScrolls, returnBacks;
    private int holdAttempts, deleteAttempts, confirmationAttempts;
    private int navigationAttempts, sameScrolls, missingChecks;
    private boolean running, paused, sawHistory, deleteNotice, commentGone, attemptedDelete;
    private boolean deleteVisibleBeforeHold;
    private boolean unavailableNotice;
    private boolean startedInTikTok, gesturePending, scrollPending;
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
    int deleted() { return deleted; }
    int skipped() { return skipped; }
    String status() { return status; }

    void start(String displayName, String username, int limit) {
        if (running) stop("Stopped");
        account = new UiRules.Account(displayName, username);
        deferredKeys.clear();
        deleted = 0;
        skipped = 0;
        deletionLimit = limit;
        running = true;
        paused = false;
        target = null;
        attemptedDelete = false;
        holdAttempts = 0;
        deleteAttempts = 0;
        confirmationAttempts = 0;
        lastDiagnostic = "";
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove("diagnostic").apply();
        unavailableNotice = false;
        startedInTikTok = false;
        sawHistory = false;
        gesturePending = false;
        sameScrolls = 0;
        scrollPending = false;
        navigationAttempts = 0;
        lastNavSignature = "";
        stage = Stage.NAVIGATE;
        stageStarted = now();
        nextAction = 0;
        showOverlay();
        if (!running) return;
        setStatus("Opening TikTok…");
        Log.i("CommentCleanup", "Started with deletion limit=" + deletionLimit);
        persist();
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    void stop(String message) {
        running = false;
        paused = false;
        handler.removeCallbacks(tick);
        target = null;
        status = message;
        persist();
        removeOverlay();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!running || paused || !isTikTok(event.getPackageName())) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            for (CharSequence value : event.getText()) {
                String notice = UiRules.lower(value);
                if (attemptedDelete && (notice.equals("deleted") || notice.equals("comment deleted")
                    || notice.equals("comment deleted successfully"))) deleteNotice = true;
                if (stage == Stage.OPEN && (notice.equals("comment isn't available")
                    || notice.equals("comment isn’t available") || notice.equals("comment is unavailable"))) {
                    unavailableNotice = true;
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
        try {
            if (!paused && !gesturePending && now() >= nextAction) {
                Snapshot snapshot = Snapshot.read(this);
                if (snapshot == null) {
                    if (startedInTikTok) {
                        pauseFor("TikTok is no longer in the foreground. Return to Comment history, then resume.");
                    } else setStatus("Open TikTok and sign in first.");
                } else {
                    startedInTikTok = true;
                    step(snapshot);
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
        }
    }

    private void navigate(Snapshot snap) {
        UiRules.Tree t = snap.tree;
        if (UiRules.isHistory(t)) {
            navigationAttempts = 0;
            if (target == null) transition(Stage.HISTORY, "Reading Comment history…", 500);
            else transition(Stage.VERIFY_HISTORY, "Checking the history after deletion…", 850);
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
        for (UiRules.Entry entry : entries) {
            if (deferredKeys.contains(entry.key)) continue;
            target = entry;
            beforeCount = countKey(entries, entry.key);
            deleteNotice = false;
            unavailableNotice = false;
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
                transition(Stage.OPEN, "Locating your comment on the video…", 1100);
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
        if (sameScrolls >= 2) {
            finish("Reached the end of the available history.");
            return;
        }
        historySignature = signature;
        UiRules.Node header = t.topLabel("Comment history");
        int top = header == null ? t.height / 7 : header.bottom;
        scrollPending = true;
        if (!scrollWithin(snap, top, t.height - dp(35))) sameScrolls++;
        setStatus("Checking older history entries…");
        nextAction = now() + 1000;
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
        if (unavailableNotice || UiRules.unavailableComment(t)
            || (elapsed() >= 2200 && UiRules.emptyCommentPanel(t))) {
            skipAndReturn("TikTok reports this comment is unavailable. Moving to the next one.");
            return;
        }
        UiRules.Comment comment = UiRules.findComment(t, account, target);
        if (comment != null) {
            setStatus("Matched your name and comment text.");
            if (holdAttempts < 3 && openMatchedMenu(snap, comment)) {
                transition(Stage.MENU, "Long-pressing your matched comment…", 600);
            } else if (holdAttempts >= 3 || elapsed() > 11000) {
                remember(snap, "Verified comment could not be long-pressed");
                skipAndReturn("Could not open the verified comment menu.");
            } else {
                nextAction = now() + 450;
            }
            return;
        }
        if (!UiRules.commentsPanel(t)) {
            UiRules.Node button = UiRules.commentsButton(t);
            if (button != null && findScrolls == 0 && elapsed() > 900) {
                findScrolls = 1;
                tap(snap, button, null);
                settle();
                return;
            }
        } else if (elapsed() > 2800 && findScrolls < 4) {
            UiRules.Node header = UiRules.commentsHeader(t);
            int panelTop = header == null ? t.height / 3 : header.bottom;
            findScrolls++;
            scrollWithin(snap, panelTop, t.height - dp(85));
            nextAction = now() + 950;
            return;
        }
        if (elapsed() > 11500) {
            remember(snap, "Comment or its author was not readable on the video");
            skipAndReturn("Could not verify the comment and its owner. Skipping it.");
        } else {
            setStatus("Finding the exact comment from your history…");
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
            attemptedDelete = true;
            if (dispatchPoint(snap, delete, 85) || tap(snap, delete, null)) {
                transition(Stage.VERIFY, "Tapping Delete for your matched comment…", 1050);
            } else {
                attemptedDelete = false;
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
            nextAction = now() + 1350;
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
                nextAction = now() + 1250;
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
            if (running) transition(Stage.RETURN, "TikTok confirmed the deletion. Returning to history…", 350);
            return;
        }
        if (UiRules.isHistory(t)) {
            transition(Stage.VERIFY_HISTORY, "Checking the history after deletion…", 700);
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
            if (target == null) transition(Stage.HISTORY, "Reading the next history entry…", 850);
            else transition(Stage.VERIFY_HISTORY, "Checking the history list…", 850);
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
        nextAction = now() + 900;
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
            if (running) transition(Stage.HISTORY, "Deletion verified. Reading the next comment…", 950);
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
        defer(message);
        returnBacks = 0;
        transition(Stage.RETURN, message, 600);
    }

    private void recordDeletion() {
        deleted++;
        target = null;
        attemptedDelete = false;
        deleteNotice = false;
        persist();
        Log.i("CommentCleanup", "Verified deletion " + deleted + "; skipped=" + skipped);
        if (deletionLimit > 0 && deleted >= deletionLimit) {
            finish("Finished. Reached the requested " + deletionLimit + " confirmed deletions.");
        }
    }

    private void defer(String reason) {
        if (target != null && deferredKeys.add(target.key)) {
            skipped++;
            Log.i("CommentCleanup", "Skipped " + skipped + "; deleted=" + deleted + "; " + reason);
        }
        target = null;
        attemptedDelete = false;
        deleteNotice = false;
        persist();
        setStatus(reason);
    }

    private int countKey(List<UiRules.Entry> list, String key) {
        int count = 0;
        for (UiRules.Entry entry : list) if (key.equals(entry.key)) count++;
        return count;
    }

    private void finish(String message) {
        String result = skipped == 0 ? message : message + " " + skipped + " entry/entries could not be verified.";
        running = false;
        paused = false;
        target = null;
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
            // Resume at the history rather than acting on any intervening menu.
            if (!attemptedDelete) {
                target = null;
                deleteNotice = false;
                commentGone = false;
            }
            paused = false;
            navigationAttempts = 0;
            lastNavSignature = "";
            transition(Stage.NAVIGATE, "Open Comment history. Resuming…", 550);
            updateOverlay();
        }
    }

    private void skipCurrent() {
        if (!running || paused || target == null || attemptedDelete) return;
        skipAndReturn("Skipped by you. Returning to history…");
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
        if (!snap.isCurrent(this) || !snap.matches(comment.body)) return false;
        // TikTok can report a successful native long-click without displaying
        // its menu. Try a real on-screen press first, then the native action,
        // and one alternate in-bounds press if necessary.
        if (attempt == 1) {
            for (UiRules.Node n = comment.body; n != null; n = n.parent) {
                if (n.longClickable && snap.action(n, AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true;
                if (n == comment.row) break;
            }
        }
        UiRules.Node body = comment.body;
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
        if (!snap.isCurrent(this)) return false;
        UiRules.Node scrollable = UiRules.scrollable(snap.tree, top, bottom);
        if (scrollable != null && snap.action(scrollable, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true;
        if (bottom - top < dp(160)) return false;
        int start = bottom - dp(28);
        int end = top + dp(35);
        if (start - end < dp(70)) return false;
        int x = snap.tree.width / 2;
        return gesture(snap, x, start, x, end, 520, null);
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
                    nextAction = Math.max(nextAction, now() + 550);
                }
                @Override public void onCancelled(GestureDescription description) {
                    gesturePending = false;
                    restoreOverlay();
                    if (running) pauseFor("The gesture was interrupted. Return to history and resume.");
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

    private void persist() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putInt("deleted", deleted).putInt("skipped", skipped)
            .putString("status", status).apply();
    }

    private void remember(Snapshot snapshot, String reason) {
        // Retained only on-device. The user can explicitly copy this snapshot
        // from the app if they want to share it for troubleshooting.
        UiRules.Tree t = snapshot.tree;
        StringBuilder detail = new StringBuilder("Comment Cleanup 1.4\n");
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
