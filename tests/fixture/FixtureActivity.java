package com.zhiliaoapp.musically;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Disposable semantic fixture for the accessibility workflow. No network or TikTok code. */
public class FixtureActivity extends Activity {
    private static final String ACCOUNT = "Sample Name";
    private static final String LONG_COMMENT = "This is a long sample comment that can appear collapsed on the video but complete in the original comment history.";
    private static final String RETRY_COMMENT = "Visible when retried";
    private static final String UNAVAILABLE_COMMENT = "Private sample post";
    private static final String BLANK_VIDEO_COMMENT = "Still visible on a locked post";
    private static final String BLANK_FLAT_COMMENT = "Still visible without reply controls";
    private static final String EMPTY_SHEET_COMMENT = "Comment no longer accessible";
    private static final String STICKER_COMMENT = "[Sticker]";
    private static final String MENTION_COMMENT = "@example @another";
    private static final String EXPLICIT_MISSING_COMMENT = "Removed on a public video";
    private static final List<String> INITIAL = Arrays.asList("test first", "100", "🥰", LONG_COMMENT,
        BLANK_VIDEO_COMMENT, BLANK_FLAT_COMMENT, STICKER_COMMENT, MENTION_COMMENT, UNAVAILABLE_COMMENT,
        EMPTY_SHEET_COMMENT, EXPLICIT_MISSING_COMMENT, RETRY_COMMENT);
    private final List<String> comments = new ArrayList<>(INITIAL);
    private final int initialCount = INITIAL.size();
    private String selected;
    private boolean video;
    private int openGeneration;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        comments.removeAll(getSharedPreferences("fixture", MODE_PRIVATE).getStringSet("removed", new HashSet<>()));
        showHistory();
    }

    private void showHistory() {
        openGeneration++;
        video = false;
        selected = null;
        LinearLayout page = base();
        TextView heading = text("Comment history", 21);
        heading.setGravity(Gravity.CENTER);
        page.addView(heading, new LinearLayout.LayoutParams(-1, dp(45)));
        page.addView(text("Newest to oldest", 14));
        if (comments.isEmpty()) {
            page.addView(text("No comment history", 20));
            Log.i("CleanupFixture", "History empty. The other user's comments were never removed.");
            setContentView(page);
            return;
        }
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = base();
        for (String comment : comments) {
            LinearLayout row = base();
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            row.setClickable(true);
            row.addView(text(ACCOUNT, 15));
            row.addView(text(comment + " Jan 9", 17));
            if (BLANK_VIDEO_COMMENT.equals(comment) || BLANK_FLAT_COMMENT.equals(comment)) {
                View thumbnail = new View(this);
                thumbnail.setContentDescription("Private video");
                LinearLayout.LayoutParams preview = new LinearLayout.LayoutParams(dp(44), dp(24));
                preview.gravity = Gravity.RIGHT;
                row.addView(thumbnail, preview);
            }
            row.setOnClickListener(v -> showVideo(comment));
            list.addView(row);
        }
        scroll.addView(list);
        page.addView(scroll);
        setContentView(page);
    }

    private void showVideo(String comment) {
        int generation = ++openGeneration;
        video = true;
        selected = comment;
        LinearLayout page = base();
        if (comments.contains(comment) && (BLANK_VIDEO_COMMENT.equals(comment) || BLANK_FLAT_COMMENT.equals(comment))) {
            if (BLANK_VIDEO_COMMENT.equals(comment)) {
                page.addView(text("Post unavailable", 21));
                page.addView(text("This post is currently set to private or has been removed.", 17));
                setContentView(page);
                Log.i("CleanupFixture", "Waiting 5.5 seconds for unavailable post's comment sheet");
            } else {
                showReadOnlySheet(comment, page, true);
                Log.i("CleanupFixture", "Waiting 5.5 seconds for temporarily empty sheet");
            }
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (video && openGeneration == generation && comment.equals(selected)) {
                    showReadOnlySheet(comment, base());
                }
            }, 5500);
            return;
        }
        if (BLANK_VIDEO_COMMENT.equals(comment) || BLANK_FLAT_COMMENT.equals(comment)
            || EMPTY_SHEET_COMMENT.equals(comment) || STICKER_COMMENT.equals(comment)) {
            showReadOnlySheet(comment, page);
            return;
        }
        if (UNAVAILABLE_COMMENT.equals(comment)) {
            page.addView(text("Post unavailable", 21));
            page.addView(text("This post is currently set to private or has been removed.", 17));
            Log.i("CleanupFixture", "Unavailable entry opened");
            setContentView(page);
            return;
        }
        boolean hiddenFirstAttempt = false;
        if (EXPLICIT_MISSING_COMMENT.equals(comment)) {
            page.addView(text("Comment isn’t available", 17));
            hiddenFirstAttempt = true;
            Log.i("CleanupFixture", "Comment-specific unavailable notice on an otherwise public video");
        }
        if (RETRY_COMMENT.equals(comment)) {
            int openings = getSharedPreferences("fixture", MODE_PRIVATE).getInt("retry_openings", 0);
            getSharedPreferences("fixture", MODE_PRIVATE).edit().putInt("retry_openings", openings + 1).commit();
            hiddenFirstAttempt = openings == 0;
            Log.i("CleanupFixture", "Retry entry opening " + (openings + 1));
        }
        View spacer = new View(this);
        page.addView(spacer, new LinearLayout.LayoutParams(-1, dp(150)));
        page.addView(text("Comments " + (comments.contains(comment) ? 2 : 1), 21));
        // The exact same text belongs to a second account, to catch incorrect matching.
        page.addView(commentRow("Other Person", comment, false));
        if (comments.contains(comment) && !hiddenFirstAttempt) {
            LinearLayout own = commentRow(ACCOUNT, comment, true);
            if ("100".equals(comment)) {
                while (own.getChildCount() > 0) {
                    View child = own.getChildAt(0);
                    own.removeViewAt(0);
                    page.addView(child);
                }
            } else {
                page.addView(own);
            }
        }
        page.addView(text("Add comment…", 16));
        setContentView(page);
    }

    private LinearLayout commentRow(String author, String body, boolean mine) {
        return commentRow(author, body, mine, false);
    }

    private void showReadOnlySheet(String comment, LinearLayout page) {
        showReadOnlySheet(comment, page, false);
    }

    private void showReadOnlySheet(String comment, LinearLayout page, boolean temporaryEmpty) {
        page.addView(text("Video isn't available", 17));
        page.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(100)));
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView count = text(BLANK_FLAT_COMMENT.equals(comment) && comments.contains(comment) ? "2 comments" : "1 comment", 20);
        count.setGravity(Gravity.CENTER);
        header.addView(count, new LinearLayout.LayoutParams(0, dp(40), 1));
        Button close = new Button(this);
        close.setText("×");
        close.setContentDescription("Close");
        close.setOnClickListener(v -> showHistory());
        header.addView(close, new LinearLayout.LayoutParams(dp(44), dp(40)));
        page.addView(header);
        if (temporaryEmpty || EMPTY_SHEET_COMMENT.equals(comment) || !comments.contains(comment)) {
            page.addView(text("Be the first to comment on this video", 16));
        } else if (STICKER_COMMENT.equals(comment)) {
            LinearLayout sticker = base();
            sticker.setPadding(dp(10), dp(5), dp(10), dp(5));
            sticker.addView(text(ACCOUNT, 15));
            ImageView image = new ImageView(this);
            image.setImageResource(android.R.drawable.ic_dialog_email);
            image.setOnLongClickListener(v -> {
                Log.e("CleanupFixture", "ERROR: sticker image was long-pressed instead of its date");
                new AlertDialog.Builder(this).setItems(new String[] {"Save sticker", "Add to set"}, (d, i) -> {}).show();
                return true;
            });
            sticker.addView(image, new LinearLayout.LayoutParams(dp(100), dp(100)));
            TextView date = text("01-09", 13);
            date.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setItems(new String[] {"Delete"}, (d, i) -> removeComment(comment)).show();
                return true;
            });
            sticker.addView(date);
            page.addView(sticker);
        } else if (BLANK_FLAT_COMMENT.equals(comment)) {
            page.addView(commentRow("Other Person", comment, false, true));
            LinearLayout own = commentRow(ACCOUNT, comment, true, true);
            while (own.getChildCount() > 0) {
                View child = own.getChildAt(0);
                own.removeViewAt(0);
                page.addView(child);
            }
        } else {
            page.addView(commentRow(ACCOUNT, comment, true, true));
        }
        Log.i("CleanupFixture", "Read-only comment sheet opened");
        setContentView(page);
    }

    private LinearLayout commentRow(String author, String body, boolean mine, boolean readOnly) {
        LinearLayout row = base();
        row.setPadding(dp(10), dp(5), dp(10), dp(5));
        row.addView(text(author, 15));
        TextView content = text(LONG_COMMENT.equals(body) ? "This is a long sample comment that can appear collapsed… more" : body, 17);
        if (MENTION_COMMENT.equals(body)) {
            content.setTextColor(0xFF275AC3);
            content.setOnLongClickListener(view -> {
                Log.e("CleanupFixture", "ERROR: linked mention was long-pressed instead of its date");
                new AlertDialog.Builder(this).setMessage("Open profile").setPositiveButton("Close", null).show();
                return true;
            });
            row.addView(content);
            TextView date = text("01-09", 13);
            date.setOnLongClickListener(view -> {
                if (mine) new AlertDialog.Builder(this).setItems(new String[] {"Copy", "Delete"},
                    (d, i) -> { if (i == 1) removeComment(body); }).show();
                else Log.e("CleanupFixture", "ERROR: long pressed another author's mention date");
                return true;
            });
            row.addView(date);
            row.addView(text("Reply", 13));
            return row;
        }
        content.setOnLongClickListener(view -> {
            if (!mine) {
                Log.e("CleanupFixture", "ERROR: long pressed another user's comment");
                new AlertDialog.Builder(this).setItems(new String[] {"Report", "Copy"}, (d, i) -> {}).show();
            } else {
                boolean minimal = "🥰".equals(body);
                String[] actions = minimal ? new String[] {"Delete comment"}
                    : readOnly ? new String[] {"Copy", "Delete"} : new String[] {"Copy", "Delete", "Add to Favorites"};
                new AlertDialog.Builder(this).setItems(actions, (d, i) -> {
                    if ((minimal && i == 0) || (!minimal && i == 1)) {
                        if ("100".equals(body)) {
                            new AlertDialog.Builder(this).setMessage("Are you sure you want to delete?")
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Delete", (dialog, which) -> removeComment(body)).show();
                        } else removeComment(body);
                    }
                }).show();
            }
            return true;
        });
        row.addView(content);
        row.addView(text(readOnly ? "10-05" : "Reply", 13));
        return row;
    }

    private void removeComment(String comment) {
        if (comments.remove(comment)) {
            Log.i("CleanupFixture", "VERIFIED REMOVAL: " + comment);
            Set<String> removed = new HashSet<>(INITIAL);
            removed.removeAll(comments);
            getSharedPreferences("fixture", MODE_PRIVATE).edit().putInt("deleted", initialCount - comments.size())
                .putStringSet("removed", removed).commit();
            Toast.makeText(this, "Deleted", Toast.LENGTH_LONG).show();
        }
        showVideo(comment);
    }

    @Override public void onBackPressed() {
        if (video) showHistory(); else super.onBackPressed();
    }

    private LinearLayout base() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundColor(Color.WHITE);
        return row;
    }
    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(Color.BLACK);
        t.setTextSize(size);
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        return t;
    }
    private int dp(int value) { return (int) (getResources().getDisplayMetrics().density * value + .5f); }
}
