package com.commentcleaner.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int BACKGROUND = 0xFFF5F6F0;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int INK = 0xFF172E28;
    private static final int MUTED = 0xFF62766D;
    private static final int LINE = 0xFFD9E1D9;
    private static final int GREEN = 0xFF1B7259;
    private static final int DEEP_GREEN = 0xFF163F35;
    private static final int MINT = 0xFFCAE6D6;
    private static final int PALE = 0xFFE5EEE7;
    private static final int AMBER = 0xFF8C601C;
    private static final int AMBER_BG = 0xFFFDF2DB;
    private static final int RED = 0xFF9F483D;
    private static final int RED_BG = 0xFFF9EAE5;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = new Runnable() {
        @Override public void run() {
            updateStatus();
            handler.postDelayed(this, 650);
        }
    };
    private SharedPreferences prefs;
    private EditText displayName, username;
    private TextView permissionState, deletedCount, skippedCount, status, runChip, savedState, footerStatus;
    private TextView diagnosticHint;
    private Button permissionButton, startButton, stopButton, diagnosticButton, saveButton, reviewButton;
    private Button resetButton, checkAllButton;
    private Button cleanupTab, guideTab;
    private ScrollView dashboardScroll, guideScroll;
    private LinearLayout footer;
    private boolean showingGuide, fieldsLocked, initializingFields;
    private String cachedSessionKey = "", cachedSessionValue = "";
    private CleanupSession cachedSession;
    private enum RunChoice { NEXT_100, ALL, RESUME, RETRY, SWEEP }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(CleanupService.PREFS, MODE_PRIVATE);
        if (!prefs.contains("legacy.account") && !prefs.getBoolean("journal_initialized", false)) {
            prefs.edit().putString("legacy.account", CleanupSession.accountKey(prefs.getString("displayName", ""), prefs.getString("username", "")))
                .putInt("legacy.deleted", prefs.getInt("deleted", 0)).putInt("legacy.skipped", prefs.getInt("skipped", 0))
                .putString("legacy.status", prefs.getString("status", "Ready to start.")).apply();
        }
        configureWindow();
        build();
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(update);
        update.run();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(update);
        saveAccount(false);
        super.onPause();
    }

    private void configureWindow() {
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(WHITE);
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void build() {
        LinearLayout root = column();
        root.setBackgroundColor(BACKGROUND);
        root.setFocusableInTouchMode(true);
        setContentView(root);

        root.addView(header(), new LinearLayout.LayoutParams(-1, -2));
        root.addView(tabs(), new LinearLayout.LayoutParams(-1, -2));

        FrameLayout body = new FrameLayout(this);
        dashboardScroll = scroll();
        LinearLayout dashboard = column();
        dashboard.setPadding(dp(20), dp(17), dp(20), dp(18));
        dashboardScroll.addView(dashboard, new ScrollView.LayoutParams(-1, -2));
        buildDashboard(dashboard);
        body.addView(dashboardScroll, new FrameLayout.LayoutParams(-1, -1));

        guideScroll = scroll();
        LinearLayout guide = column();
        guide.setPadding(dp(20), dp(17), dp(20), dp(24));
        guideScroll.addView(guide, new ScrollView.LayoutParams(-1, -2));
        buildGuide(guide);
        body.addView(guideScroll, new FrameLayout.LayoutParams(-1, -1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        footer = buildFooter();
        root.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        showGuide(false);
        root.requestFocus();
        updateStatus();
    }

    private LinearLayout header() {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(20), dp(13), dp(20), dp(14));
        ImageView icon = new ImageView(this);
        int resource = getResources().getIdentifier("ic_launcher", "drawable", getPackageName());
        if (resource != 0) icon.setImageResource(resource);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        icon.setBackground(shape(DEEP_GREEN, DEEP_GREEN, 14));
        icon.setClipToOutline(true);
        h.addView(icon, new LinearLayout.LayoutParams(dp(43), dp(43)));
        LinearLayout brand = column();
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(0, -2, 1);
        brandParams.leftMargin = dp(12);
        h.addView(brand, brandParams);
        TextView title = text("Comment Cleanup", 21, INK, true);
        title.setLetterSpacing(-.028f);
        brand.addView(title);
        brand.addView(text("Manage your TikTok comments", 12, MUTED, false));
        TextView version = text("v2.2", 12, GREEN, true);
        version.setGravity(Gravity.CENTER);
        version.setPadding(dp(9), dp(5), dp(9), dp(5));
        version.setBackground(shape(PALE, PALE, 9));
        h.addView(version);
        return h;
    }

    private LinearLayout tabs() {
        LinearLayout container = new LinearLayout(this);
        container.setPadding(dp(20), 0, dp(20), dp(4));
        LinearLayout strip = new LinearLayout(this);
        strip.setPadding(dp(4), dp(4), dp(4), dp(4));
        strip.setBackground(shape(0xFFE8EDE7, 0xFFE8EDE7, 14));
        cleanupTab = button("Cleanup", false, view -> showGuide(false));
        guideTab = button("Setup guide", false, view -> showGuide(true));
        strip.addView(cleanupTab, new LinearLayout.LayoutParams(0, dp(42), 1));
        LinearLayout.LayoutParams guideParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        guideParams.leftMargin = dp(4);
        strip.addView(guideTab, guideParams);
        container.addView(strip, new LinearLayout.LayoutParams(-1, -2));
        return container;
    }

    private void showGuide(boolean guide) {
        showingGuide = guide;
        if (dashboardScroll != null) dashboardScroll.setVisibility(guide ? View.GONE : View.VISIBLE);
        if (guideScroll != null) guideScroll.setVisibility(guide ? View.VISIBLE : View.GONE);
        if (footer != null) footer.setVisibility(guide ? View.GONE : View.VISIBLE);
        styleTab(cleanupTab, !guide);
        styleTab(guideTab, guide);
    }

    private void styleTab(Button tab, boolean active) {
        if (tab == null) return;
        tab.setTextColor(active ? GREEN : MUTED);
        tab.setBackground(ripple(active ? WHITE : 0xFFE8EDE7, active ? WHITE : 0xFFE8EDE7, 10));
        tab.setSelected(active);
        tab.setContentDescription(tab.getText() + (active ? ", selected" : ""));
    }

    private void buildDashboard(LinearLayout dashboard) {
        dashboard.addView(progressCard(), margin(0, 0, 0, 18));
        dashboard.addView(accountCard(), margin(0, 0, 0, 16));
        dashboard.addView(accessCard(), margin(0, 0, 0, 16));
        dashboard.addView(troubleshootingCard(), margin(0, 0, 0, 2));
    }

    private LinearLayout progressCard() {
        LinearLayout p = column();
        p.setPadding(dp(18), dp(15), dp(18), dp(16));
        p.setBackground(shape(DEEP_GREEN, DEEP_GREEN, 22));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Cleanup progress", 15, WHITE, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        runChip = text("Ready", 11, DEEP_GREEN, true);
        runChip.setGravity(Gravity.CENTER);
        runChip.setPadding(dp(10), dp(5), dp(10), dp(5));
        runChip.setBackground(shape(MINT, MINT, 12));
        top.addView(runChip);
        p.addView(top);

        LinearLayout counters = new LinearLayout(this);
        counters.setGravity(Gravity.CENTER_VERTICAL);
        counters.setPadding(0, dp(15), 0, dp(14));
        LinearLayout first = column(), second = column();
        deletedCount = text("0", 42, 0xFFE5FAEE, true);
        deletedCount.setLetterSpacing(-.055f);
        deletedCount.setIncludeFontPadding(false);
        first.addView(deletedCount);
        first.addView(text("Deleted", 13, MINT, false));
        second.addView(skippedCount = text("0", 34, WHITE, true));
        skippedCount.setIncludeFontPadding(false);
        skippedCount.setLetterSpacing(-.04f);
        second.addView(text("Skipped", 13, MINT, false));
        counters.addView(first, new LinearLayout.LayoutParams(0, -2, 1.15f));
        View divider = new View(this);
        divider.setBackgroundColor(0xFF497468);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(dp(1), dp(43));
        line.setMargins(0, 0, dp(17), 0);
        counters.addView(divider, line);
        counters.addView(second, new LinearLayout.LayoutParams(0, -2, .85f));
        p.addView(counters);
        status = text("Ready to start.", 12, 0xFFBDD5C9, false);
        status.setLineSpacing(dp(2), 1f);
        p.addView(status);
        reviewButton = button("Review skipped comments", false, v -> showSkippedReport());
        reviewButton.setTextColor(DEEP_GREEN);
        reviewButton.setBackground(ripple(0xFFDDEDE3, 0xFFDDEDE3, 10));
        reviewButton.setVisibility(View.GONE);
        p.addView(reviewButton, margin(0, 12, 0, 0, 42));
        LinearLayout progressActions = new LinearLayout(this);
        progressActions.setGravity(Gravity.CENTER_VERTICAL);
        checkAllButton = button("Check all remaining", false, v -> requestRetry(true));
        checkAllButton.setTextColor(MINT);
        checkAllButton.setBackground(ripple(0xFF29574A, 0xFF497468, 10));
        checkAllButton.setVisibility(View.GONE);
        progressActions.addView(checkAllButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        resetButton = button("Reset progress", false, v -> requestReset());
        resetButton.setTextColor(MINT);
        resetButton.setBackground(ripple(DEEP_GREEN, 0xFF497468, 10));
        resetButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        resetParams.leftMargin = dp(6);
        progressActions.addView(resetButton, resetParams);
        p.addView(progressActions, margin(0, 9, 0, 0, -2));
        return p;
    }

    private LinearLayout accountCard() {
        LinearLayout card = card();
        card.addView(text("TikTok account", 19, INK, true));
        card.addView(text("Enter the account you want to clean up. You can change it any time between runs.", 13, MUTED, false),
            margin(0, 5, 0, 15));
        card.addView(text("Username", 12, INK, true), margin(0, 0, 0, 6));
        username = input("yourusername", cleanHandle(prefs.getString("username", "")));
        username.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        username.setContentDescription("TikTok username");
        LinearLayout userRow = new LinearLayout(this);
        userRow.setGravity(Gravity.CENTER_VERTICAL);
        userRow.setBackground(shape(0xFFF7F9F5, LINE, 12));
        TextView prefix = text("@", 19, GREEN, true);
        prefix.setGravity(Gravity.CENTER);
        prefix.setPadding(dp(12), 0, dp(4), 0);
        userRow.addView(prefix, new LinearLayout.LayoutParams(-2, dp(49)));
        username.setBackgroundColor(0x00000000);
        username.setPadding(dp(3), 0, dp(12), 0);
        userRow.addView(username, new LinearLayout.LayoutParams(0, dp(49), 1));
        card.addView(userRow);

        card.addView(text("Display name shown on comments", 12, INK, true), margin(0, 14, 0, 6));
        displayName = input("Your profile display name", prefs.getString("displayName", ""));
        displayName.setContentDescription("TikTok comment display name");
        card.addView(displayName, new LinearLayout.LayoutParams(-1, dp(49)));
        card.addView(text("Include any emoji or symbols in your name. TikTok may show this instead of your @username.", 12, MUTED, false),
            margin(0, 8, 0, 10));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean existingAccount = !prefs.getString("username", "").isEmpty()
            || !prefs.getString("displayName", "").isEmpty();
        savedState = text(existingAccount ? "Account saved" : "Changes saved when you start.", 12,
            existingAccount ? GREEN : MUTED, false);
        row.addView(savedState, new LinearLayout.LayoutParams(0, -2, 1));
        saveButton = button("Save account", false, v -> saveAccount(true));
        saveButton.setTextColor(GREEN);
        saveButton.setPadding(dp(14), 0, dp(14), 0);
        saveButton.setBackground(ripple(PALE, PALE, 10));
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-2, dp(42));
        saveParams.leftMargin = dp(8);
        row.addView(saveButton, saveParams);
        card.addView(row);
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!initializingFields && !fieldsLocked) {
                    savedState.setText("Unsaved changes");
                    savedState.setTextColor(AMBER);
                }
            }
            @Override public void afterTextChanged(Editable editable) {}
        };
        username.addTextChangedListener(watcher);
        displayName.addTextChangedListener(watcher);
        return card;
    }

    private LinearLayout accessCard() {
        LinearLayout card = card();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(text("Accessibility", 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        permissionState = text("Check access", 11, MUTED, true);
        permissionState.setGravity(Gravity.CENTER);
        permissionState.setPadding(dp(9), dp(5), dp(9), dp(5));
        header.addView(permissionState);
        card.addView(header);
        card.addView(text("The service reads and taps TikTok’s comment controls during cleanup. Your login and screen contents stay on your phone.", 13, MUTED, false),
            margin(0, 8, 0, 13));
        permissionButton = button("Enable accessibility", false, v -> openAccessibility());
        permissionButton.setBackground(ripple(PALE, PALE, 11));
        card.addView(permissionButton, new LinearLayout.LayoutParams(-1, dp(48)));
        return card;
    }

    private LinearLayout troubleshootingCard() {
        LinearLayout card = card();
        card.addView(text("Need help?", 18, INK, true));
        diagnosticHint = text("The setup guide explains installation, permissions and skipped comments.", 13, MUTED, false);
        card.addView(diagnosticHint, margin(0, 6, 0, 13));
        Button help = button("Read the setup guide", false, v -> showGuide(true));
        card.addView(help, new LinearLayout.LayoutParams(-1, dp(46)));
        diagnosticButton = button("Copy troubleshooting details", false, v -> copyDiagnostic());
        card.addView(diagnosticButton, margin(0, 8, 0, 0, 46));
        return card;
    }

    private LinearLayout buildFooter() {
        LinearLayout bar = column();
        bar.setPadding(dp(20), dp(10), dp(20), dp(12));
        bar.setBackgroundColor(WHITE);
        View line = new View(this);
        line.setBackgroundColor(LINE);
        bar.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
        footerStatus = text("Keep TikTok open while cleaning.", 12, MUTED, false);
        footerStatus.setGravity(Gravity.CENTER);
        bar.addView(footerStatus, margin(0, 8, 0, 7));
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        startButton = button("Start cleanup", true, v -> startRequested());
        actions.addView(startButton, new LinearLayout.LayoutParams(0, dp(50), 1));
        stopButton = button("Stop", false, v -> {
            CleanupService service = CleanupService.get();
            if (service != null && service.isRunning()) service.stop("Stopped by you.");
            updateStatus();
        });
        stopButton.setTextColor(RED);
        stopButton.setBackground(ripple(RED_BG, RED_BG, 11));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(dp(84), dp(50));
        stopParams.leftMargin = dp(8);
        actions.addView(stopButton, stopParams);
        bar.addView(actions);
        return bar;
    }

    private void buildGuide(LinearLayout guide) {
        TextView title = text("Set up in seven steps", 26, INK, true);
        title.setLetterSpacing(-.04f);
        guide.addView(title);
        guide.addView(text("Follow these instructions on your Android phone. Menus can differ slightly by manufacturer and Android version.",
            14, MUTED, false), margin(0, 7, 0, 18));

        LinearLayout install = guideCard("1", "Install the APK", "Samsung Galaxy and other Android phones",
            "Download the Comment Cleanup APK to your phone. Open it using My Files, Files or the browser that downloaded it.",
            "On a Samsung phone, if Auto Blocker prevents installation or an update, open Settings › Security and privacy › Auto Blocker. Temporarily switch it off and confirm if your phone asks.",
            "In Settings, search for Install unknown apps. Choose the browser or file manager you opened the APK with, and allow installation from that source.",
            "Open the APK again and select Install. Install updates over the existing app to keep your account settings.",
            "You can restore Auto Blocker after installation and turn off the install permission when you no longer need it.");
        addGuideLink(install, "Samsung installation help", "https://www.samsung.com/us/support/troubleshoot/TSG10001914/");
        guide.addView(install, margin(0, 0, 0, 13));

        LinearLayout restricted = guideCard("2", "Allow restricted settings", "Only if Android blocks Accessibility",
            "On Android 13 or newer, a manually installed APK may be prevented from enabling Accessibility until you approve its restricted settings.",
            "Open Settings › Apps › Comment Cleanup. Tap the three-dot More menu on the app information screen.",
            "If Allow restricted settings is shown, select it and follow the phone’s prompt. Only allow this for the app you trust. Return to Comment Cleanup.");
        addGuideAction(restricted, "Open app information", v -> startActivity(new Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        addGuideLink(restricted, "Android restricted settings help", "https://support.google.com/android/answer/12623953");
        guide.addView(restricted, margin(0, 0, 0, 13));

        LinearLayout access = guideCard("3", "Enable the Accessibility service", null,
            "Open Settings › Accessibility. On Samsung, choose Installed apps. Other phones may call this Downloaded apps or Installed services.",
            "Select Comment Cleanup for TikTok, turn the service on, and approve Android’s permission prompt.",
            "Return to the app. The Accessibility card should show Connected. The service reads TikTok screens and performs taps only when you start a cleanup.");
        addGuideAction(access, "Open Accessibility settings", v -> openAccessibility());
        guide.addView(access, margin(0, 0, 0, 13));

        LinearLayout account = guideCard("4", "Choose the TikTok account", null,
            "Open the TikTok app and check the account shown on your Profile. Log in to or switch to the account you want to clean up.",
            "On the Cleanup screen, enter the TikTok @username and the exact display name shown beside your comments. Include decorative emoji if your display name has them.",
            "Tap Save account. You can enter a different account later after stopping the current cleanup.",
            "The automation uses English screen labels. If needed, change TikTok’s app language to English in its settings.");
        addGuideAction(account, "Edit account details", v -> {
            showGuide(false);
            username.requestFocus();
            dashboardScroll.smoothScrollTo(0, username.getTop());
        });
        guide.addView(account, margin(0, 0, 0, 13));

        guide.addView(guideCard("5", "Start deleting comments", null,
            "Return to Cleanup and tap Start cleanup. Review the account, then choose Delete 100 or Delete all. TikTok will permanently delete the matched comments, one at a time.",
            "The app opens TikTok and tries to navigate to Comment history. If it stops at the profile or settings screen, follow this path yourself: Profile › ☰ menu › Settings and privacy › Activity center › Comment history.",
            "Once the history list appears, the app visits comments one by one, checks the account and text, opens the comment menu, taps Delete and checks the result.",
            "Keep TikTok open and the screen unlocked. Let the app operate the screen without tapping TikTok yourself."), margin(0, 0, 0, 13));

        guide.addView(guideCard("6", "Use the floating controls", null,
            "The floating panel shows how many deletions were verified and how many history entries were skipped. Drag the counter at the top of the panel to move it out of the way.",
            "Pause temporarily stops the automation. Return to TikTok and tap Resume. If a brief notification interrupts a run, cleanup waits for TikTok to return before safely reopening Comment history.",
            "Skip moves past the comment currently being checked. Stop saves this account’s unfinished session. You can resume it from the Cleanup screen even after the app restarts.",
            "Review skipped comments shows the reason for each skip. The app checks locked or unavailable posts for comments that are still visible, including comment sheets with no video or Reply button.",
            "The app waits for comments to load on unavailable posts and retries skipped entries. Use Check all remaining to include every history entry, or Reset progress to clear the saved counts and start a new cleanup."), margin(0, 0, 0, 13));

        LinearLayout debug = guideCard("7", "Troubleshooting", "Optional USB debugging for support",
            "If the counter does not move, verify the selected TikTok account, display name, English language and Accessibility connection. Check that Comment history is open.",
            "When an automation step fails, use Copy troubleshooting details on the Cleanup screen. The copied text may contain information visible in TikTok. Review it before sharing.",
            "To connect to a PC for debugging on Samsung, open Settings › About phone › Software information and tap Build number seven times. Return to Settings › Developer options and enable USB debugging.",
            "Connect with a USB data cable, unlock the phone and approve the USB debugging prompt for the computer you trust. If Auto Blocker prevents USB debugging, check the Samsung setting described in step 1.",
            "USB debugging is optional for everyday cleanup. When your debugging session ends, you can turn USB debugging off and restore Auto Blocker.");
        addGuideLink(debug, "Android USB debugging help", "https://developer.android.com/studio/debug/dev-options");
        guide.addView(debug);
    }

    private LinearLayout guideCard(String number, String title, String note, String... steps) {
        LinearLayout card = card();
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.TOP);
        TextView marker = text(number, 14, GREEN, true);
        marker.setGravity(Gravity.CENTER);
        marker.setBackground(shape(PALE, PALE, 11));
        heading.addView(marker, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout headText = column();
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, -2, 1);
        hp.leftMargin = dp(11);
        heading.addView(headText, hp);
        headText.addView(text(title, 17, INK, true));
        if (note != null) headText.addView(text(note, 12, GREEN, false), margin(0, 2, 0, 0));
        card.addView(heading, margin(0, 0, 0, 13));
        for (int i = 0; i < steps.length; i++) {
            LinearLayout point = new LinearLayout(this);
            point.setGravity(Gravity.TOP);
            TextView dot = text("•", 16, GREEN, true);
            dot.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            point.addView(dot, new LinearLayout.LayoutParams(dp(17), -2));
            TextView detail = text(steps[i], 13, INK, false);
            detail.setLineSpacing(dp(2), 1f);
            point.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(point, margin(0, 0, 0, i == steps.length - 1 ? 0 : 11));
        }
        return card;
    }

    private void addGuideAction(LinearLayout card, String label, View.OnClickListener listener) {
        Button b = button(label, false, listener);
        b.setBackground(ripple(PALE, PALE, 10));
        card.addView(b, margin(0, 14, 0, 0, 46));
    }

    private void addGuideLink(LinearLayout card, String label, String url) {
        Button b = button(label, false, v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
            catch (RuntimeException e) { Toast.makeText(this, "Open this help article in your browser.", Toast.LENGTH_SHORT).show(); }
        });
        b.setTextColor(GREEN);
        b.setBackground(ripple(WHITE, LINE, 10));
        card.addView(b, margin(0, 12, 0, 0, 44));
    }

    private void startRequested() {
        saveAccount(false);
        String display = displayName.getText().toString().trim();
        String handle = cleanHandle(username.getText().toString());
        if (display.isEmpty() && handle.isEmpty()) {
            showGuide(false);
            username.requestFocus();
            Toast.makeText(this, "Enter your TikTok username and display name first.", Toast.LENGTH_LONG).show();
            return;
        }
        if (CleanupService.get() == null) {
            new AlertDialog.Builder(this)
                .setTitle("Enable Accessibility first")
                .setMessage("Turn on Comment Cleanup for TikTok in Android Accessibility settings. If the switch is disabled, the Setup guide explains how to allow restricted settings.")
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Setup guide", (dialog, which) -> showGuide(true))
                .setPositiveButton("Open settings", (dialog, which) -> openAccessibility())
                .show();
            return;
        }
        String account = handle.isEmpty() ? display : "@" + handle;
        if (!display.isEmpty() && !handle.isEmpty()) account += " (" + display + ")";
        CleanupSession saved = selectedSession();
        if (saved != null && saved.canResume()) {
            final String accountLabel = account;
            if (saved.retryPass && !saved.sweepAll && saved.limit == 0) {
                new AlertDialog.Builder(this).setTitle("Continue cleanup?")
                    .setMessage("The saved session is checking skipped comments. Check all remaining to include every visible comment in your history.")
                    .setNegativeButton("Cancel", null)
                    .setNeutralButton("Resume skipped", (dialog, which) -> chooseTikTok(display, handle, RunChoice.RESUME))
                    .setPositiveButton("Check all", (dialog, which) -> chooseTikTok(display, handle, RunChoice.SWEEP)).show();
                return;
            }
            new AlertDialog.Builder(this)
                .setTitle("Resume saved cleanup?")
                .setMessage("Account: " + accountLabel + "\n\n" + saved.deleted + " confirmed deletions and "
                    + saved.skipped() + " skipped entries are saved. Resume to continue with the same limit and skip list.")
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Start new", (dialog, which) -> confirmNewRun(display, handle, accountLabel))
                .setPositiveButton("Resume", (dialog, which) -> chooseTikTok(display, handle, RunChoice.RESUME))
                .show();
            return;
        }
        confirmNewRun(display, handle, account);
    }

    private void requestReset() {
        String display = displayName.getText().toString().trim();
        String handle = cleanHandle(username.getText().toString());
        String owner = CleanupSession.accountKey(display, handle);
        new AlertDialog.Builder(this).setTitle("Reset cleanup progress?")
            .setMessage("Clear the saved deletion count and skipped list for this account, and stop any running cleanup. A fresh cleanup will start at zero and check every remaining comment.")
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Reset only", (dialog, which) -> resetProgress(display, handle, owner, false))
            .setPositiveButton("Reset & delete all", (dialog, which) -> resetProgress(display, handle, owner, true))
            .show();
    }

    private void resetProgress(String display, String handle, String owner, boolean start) {
        CleanupService service = CleanupService.get();
        if (service != null && service.isRunning()) service.stop("Stopped by you.");
        if (!SessionStore.reset(prefs, owner)) {
            Toast.makeText(this, "Could not reset progress. Please try again.", Toast.LENGTH_LONG).show();
            return;
        }
        cachedSessionKey = cachedSessionValue = "";
        cachedSession = null;
        updateStatus();
        if (!start) return;
        if (CleanupService.get() == null) {
            openAccessibility();
            return;
        }
        saveAccount(false);
        chooseTikTok(display, handle, RunChoice.ALL);
    }

    private void confirmNewRun(String display, String handle, String account) {
        new AlertDialog.Builder(this)
            .setTitle("Delete your TikTok comments?")
            .setMessage("Account: " + account + "\n\nChoose to remove the next 100 verified comments or all available comments. You can pause or stop at any time with the floating panel.")
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Delete 100", (dialog, which) -> chooseTikTok(display, handle, RunChoice.NEXT_100))
            .setPositiveButton("Delete all", (dialog, which) -> chooseTikTok(display, handle, RunChoice.ALL))
            .show();
    }

    private CleanupSession selectedSession() {
        if (username == null || displayName == null) return null;
        String owner = CleanupSession.accountKey(displayName.getText().toString(), username.getText().toString());
        String key = SessionStore.preferenceKey(owner);
        String value = prefs.getString(key, "");
        if (!key.equals(cachedSessionKey) || !value.equals(cachedSessionValue)) {
            cachedSessionKey = key;
            cachedSessionValue = value;
            cachedSession = CleanupSession.decode(value, owner);
        }
        return cachedSession;
    }

    private void showSkippedReport() {
        CleanupService service = CleanupService.get();
        boolean active = service != null && service.isRunning();
        CleanupSession run = active ? service.session() : selectedSession();
        if (run == null || run.skipped() == 0) {
            new AlertDialog.Builder(this).setTitle("Skipped comments")
                .setMessage("There are no detailed skip records for this account yet.")
                .setPositiveButton("Close", null).show();
            return;
        }
        List<CleanupSession.SkippedEntry> entries = run.entries();
        String[] labels = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            CleanupSession.SkippedEntry entry = entries.get(i);
            labels[i] = entry.reason.label + (entry.retried ? " · Retried" : "")
                + (entry.date.isEmpty() ? "" : " · " + entry.date) + "\n" + entry.body + "\n" + entry.detail;
        }
        String summary = run.count(CleanupSession.Reason.UNAVAILABLE) + " unavailable  ·  "
            + run.count(CleanupSession.Reason.UNVERIFIED) + " unverified  ·  "
            + run.count(CleanupSession.Reason.MANUAL) + " manual";
        LinearLayout content = column();
        content.setPadding(dp(21), dp(8), dp(21), 0);
        content.addView(text(summary, 12, MUTED, false), margin(0, 0, 0, 9));
        android.widget.ListView list = new android.widget.ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(LINE));
        list.setDividerHeight(dp(1));
        list.setAdapter(new android.widget.BaseAdapter() {
            @Override public int getCount() { return entries.size(); }
            @Override public Object getItem(int position) { return entries.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                CleanupSession.SkippedEntry entry = entries.get(position);
                LinearLayout row = column();
                row.setPadding(0, dp(11), 0, dp(11));
                row.addView(text(entry.reason.label + (entry.retried ? " · Retried" : "")
                    + (entry.date.isEmpty() ? "" : " · " + entry.date), 12,
                    entry.reason == CleanupSession.Reason.UNVERIFIED ? AMBER : GREEN, true));
                row.addView(text(entry.body, 15, INK, true), margin(0, 4, 0, 4));
                row.addView(text(entry.detail, 12, MUTED, false));
                return row;
            }
        });
        content.addView(list, new LinearLayout.LayoutParams(-1, dp(Math.min(330, 105 * entries.size() + 45))));
        AlertDialog.Builder report = new AlertDialog.Builder(this)
            .setTitle("Skipped comments (" + run.skipped() + ")")
            .setView(content)
            .setNegativeButton("Close", null);
        if (!active && run.hasManualRetryCandidates()) {
            report.setPositiveButton("Retry skipped", (dialog, which) -> requestRetry(false));
            report.setNeutralButton("Check all remaining", (dialog, which) -> requestRetry(true));
        }
        AlertDialog dialog = report.create();
        list.setOnItemClickListener((parent, view, i, id) -> {
            dialog.dismiss();
            new AlertDialog.Builder(this).setTitle(entries.get(i).reason.label).setMessage(labels[i])
                .setPositiveButton("Back to report", (details, which) -> showSkippedReport()).show();
        });
        dialog.show();
    }

    private void requestRetry(boolean sweepAll) {
        if (CleanupService.get() == null) { openAccessibility(); return; }
        saveAccount(false);
        CleanupSession run = selectedSession();
        if (run == null || (!sweepAll && !run.hasManualRetryCandidates())) return;
        String display = displayName.getText().toString().trim();
        String handle = cleanHandle(username.getText().toString());
        int retryCount = run.manualRetryCount();
        new AlertDialog.Builder(this).setTitle(sweepAll ? "Check all remaining comments?" : "Retry skipped comments?")
            .setMessage(sweepAll ? "Recheck all remaining history entries for this account, including " + retryCount
                + " saved skips. Previously confirmed deletions stay in your total. Comments you manually skipped will be left alone."
                : "Recheck " + retryCount + (retryCount == 1 ? " skipped entry" : " skipped entries")
                    + " for this account, including unavailable posts. Comments you manually skipped will be left alone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Start", (dialog, which) -> chooseTikTok(display, handle, sweepAll ? RunChoice.SWEEP : RunChoice.RETRY)).show();
    }

    private void chooseTikTok(String display, String handle, RunChoice choice) {
        List<Intent> launches = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        PackageManager pm = getPackageManager();
        for (String pkg : CleanupService.TIKTOK_PACKAGES) {
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch == null) continue;
            launches.add(launch);
            try { labels.add(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() + " (" + pkg + ")"); }
            catch (PackageManager.NameNotFoundException e) { labels.add(pkg); }
        }
        if (launches.size() > 1) {
            new AlertDialog.Builder(this).setTitle("Choose TikTok")
                .setItems(labels.toArray(new String[0]), (dialog, i) -> launchCleanup(display, handle, choice, launches.get(i)))
                .setNegativeButton("Cancel", null).show();
        } else if (launches.size() == 1) {
            launchCleanup(display, handle, choice, launches.get(0));
        } else {
            new AlertDialog.Builder(this)
                .setTitle("Open TikTok")
                .setMessage("TikTok could not be launched automatically. Start cleanup and open your logged-in TikTok app manually.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Start", (dialog, which) -> launchCleanup(display, handle, choice, null)).show();
        }
    }

    private void launchCleanup(String display, String handle, RunChoice choice, Intent launch) {
        CleanupService service = CleanupService.get();
        if (service == null) return;
        if (choice == RunChoice.RESUME || choice == RunChoice.RETRY || choice == RunChoice.SWEEP) {
            if (!service.startSaved(display, handle, choice == RunChoice.RETRY, choice == RunChoice.SWEEP)) {
                Toast.makeText(this, "The saved cleanup is no longer available.", Toast.LENGTH_LONG).show();
                updateStatus();
                return;
            }
        } else service.start(display, handle, choice == RunChoice.NEXT_100 ? 100 : 0);
        updateStatus();
        if (!service.isRunning()) return;
        if (launch != null) {
            try { startActivity(launch); }
            catch (RuntimeException e) { Toast.makeText(this, "Open TikTok manually.", Toast.LENGTH_LONG).show(); }
        } else {
            moveTaskToBack(true);
        }
    }

    private void copyDiagnostic() {
        String diagnostic = prefs.getString("diagnostic", "");
        if (diagnostic.isEmpty()) return;
        new AlertDialog.Builder(this)
            .setTitle("Copy troubleshooting details?")
            .setMessage("The details include text visible in TikTok when an automation step failed. You can review and share them yourself.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Copy", (dialog, which) -> {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("Comment Cleanup troubleshooting", diagnostic));
                Toast.makeText(this, "Troubleshooting details copied.", Toast.LENGTH_SHORT).show();
            }).show();
    }

    private void openAccessibility() {
        saveAccount(false);
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private void updateStatus() {
        if (permissionState == null || startButton == null) return;
        CleanupService service = CleanupService.get();
        boolean connected = service != null;
        boolean active = connected && service.isRunning();
        CleanupSession run = active ? service.session() : selectedSession();
        boolean resumable = !active && run != null && run.canResume();
        boolean legacy = run == null && CleanupSession.accountKey(displayName.getText().toString(), username.getText().toString())
            .equals(prefs.getString("legacy.account", ""));
        String latest = active ? service.status() : resumable ? "Saved session. Resume whenever you’re ready."
            : run != null ? run.status : legacy ? prefs.getString("legacy.status", "Ready to start.") : "Ready to start.";
        int removed = active ? service.deleted() : run != null ? run.deleted : legacy ? prefs.getInt("legacy.deleted", 0) : 0;
        int missed = active ? service.skipped() : run != null ? run.skipped() : legacy ? prefs.getInt("legacy.skipped", 0) : 0;
        deletedCount.setText(String.valueOf(removed));
        skippedCount.setText(String.valueOf(missed));
        status.setText(latest);
        runChip.setText(active ? (service.isPaused() ? "Paused" : "Running")
            : resumable ? "Saved" : run != null && run.completed || latest.startsWith("Finished") || latest.startsWith("Reached") ? "Complete" : "Ready");
        reviewButton.setVisibility(run != null && run.skipped() > 0 ? View.VISIBLE : View.GONE);
        if (run != null && run.skipped() > 0) reviewButton.setText(run.skipped() == 1
            ? "Review skipped comment" : "Review " + run.skipped() + " skipped comments");
        checkAllButton.setVisibility(!active && run != null ? View.VISIBLE : View.GONE);
        resetButton.setVisibility(run != null || removed > 0 || missed > 0 ? View.VISIBLE : View.GONE);
        permissionState.setText(connected ? "Connected" : "Access needed");
        permissionState.setTextColor(connected ? GREEN : AMBER);
        permissionState.setBackground(shape(connected ? PALE : AMBER_BG, connected ? PALE : AMBER_BG, 10));
        permissionButton.setText(connected ? "Manage Accessibility" : "Enable Accessibility");
        startButton.setText(active ? "Cleanup running" : resumable ? "Resume cleanup" : "Start cleanup");
        startButton.setEnabled(!active);
        startButton.setAlpha(active ? .65f : 1f);
        stopButton.setVisibility(active ? View.VISIBLE : View.GONE);
        footerStatus.setText(active ? "Use the floating panel in TikTok." : connected
            ? resumable ? "Your progress and skipped entries are saved." : "Review the account above before starting." : "Enable Accessibility to start.");
        if (fieldsLocked != active) {
            fieldsLocked = active;
            displayName.setEnabled(!active);
            username.setEnabled(!active);
            saveButton.setEnabled(!active);
            saveButton.setAlpha(active ? .50f : 1f);
            savedState.setText(active ? "Stop the run to change accounts." : "Changes saved when you start.");
            savedState.setTextColor(MUTED);
        }
        boolean diagnostic = !prefs.getString("diagnostic", "").isEmpty();
        diagnosticButton.setVisibility(diagnostic ? View.VISIBLE : View.GONE);
        diagnosticHint.setText(diagnostic ? "A troubleshooting snapshot is available from the latest failed step."
            : "The setup guide explains installation, permissions and skipped comments.");
    }

    private String cleanHandle(String value) {
        String trimmed = value == null ? "" : value.trim();
        while (trimmed.startsWith("@")) trimmed = trimmed.substring(1).trim();
        return trimmed;
    }

    private void saveAccount(boolean showConfirmation) {
        if (displayName == null || username == null || prefs == null || fieldsLocked) return;
        String display = displayName.getText().toString().trim();
        String handle = cleanHandle(username.getText().toString());
        SharedPreferences.Editor editor = prefs.edit().putString("displayName", display).putString("username", handle);
        boolean saved = showConfirmation ? editor.commit() : true;
        if (!showConfirmation) editor.apply();
        if (!handle.equals(username.getText().toString())) {
            initializingFields = true;
            username.setText(handle);
            username.setSelection(handle.length());
            initializingFields = false;
        }
        if (showConfirmation) {
            savedState.setText(saved ? "Account saved" : "Could not save. Try again.");
            savedState.setTextColor(saved ? GREEN : RED);
        }
    }

    private ScrollView scroll() {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setClipToPadding(false);
        return s;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(17), dp(17), dp(17), dp(17));
        card.setBackground(shape(WHITE, LINE, 17));
        return card;
    }

    private EditText input(String hint, String value) {
        EditText e = new EditText(this);
        e.setTextColor(INK);
        e.setHintTextColor(0xFF85958B);
        e.setTextSize(15);
        e.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setPadding(dp(12), 0, dp(12), 0);
        e.setBackground(shape(0xFFF7F9F5, LINE, 12));
        e.setHint(hint);
        e.setText(value);
        return e;
    }

    private Button button(String label, boolean primary, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(primary ? WHITE : GREEN);
        b.setTextSize(primary ? 16 : 14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setPadding(dp(9), 0, dp(9), 0);
        b.setBackground(ripple(primary ? GREEN : WHITE, primary ? GREEN : LINE, 12));
        b.setOnClickListener(listener);
        return b;
    }

    private TextView text(String value, int sp, int color, boolean medium) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(true);
        return t;
    }

    private GradientDrawable shape(int fill, int border, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), border);
        return d;
    }

    private RippleDrawable ripple(int fill, int line, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x220D6548), shape(fill, line, radius), null);
    }

    private LinearLayout.LayoutParams margin(int l, int t, int r, int b) {
        return margin(l, t, r, b, -2);
    }

    private LinearLayout.LayoutParams margin(int l, int t, int r, int b, int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, height > 0 ? dp(height) : height);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
