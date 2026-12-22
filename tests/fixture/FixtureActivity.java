package com.zhiliaoapp.musically;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Disposable semantic fixture for the accessibility workflow. No network or TikTok code. */
public class FixtureActivity extends Activity {
    private static final String ACCOUNT = "Sample Name";
    private static final String LONG_COMMENT = "This is a long sample comment that can appear collapsed on the video but complete in the original comment history.";
    private final List<String> comments = new ArrayList<>(Arrays.asList("test first", "100", "🥰", LONG_COMMENT));
    private final int initialCount = comments.size();
    private String selected;
    private boolean video;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        showHistory();
    }

    private void showHistory() {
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
            row.setOnClickListener(v -> showVideo(comment));
            list.addView(row);
        }
        scroll.addView(list);
        page.addView(scroll);
        setContentView(page);
    }

    private void showVideo(String comment) {
        video = true;
        selected = comment;
        LinearLayout page = base();
        View spacer = new View(this);
        page.addView(spacer, new LinearLayout.LayoutParams(-1, dp(150)));
        page.addView(text("Comments " + (comments.contains(comment) ? 2 : 1), 21));
        // The exact same text belongs to a second account, to catch incorrect matching.
        page.addView(commentRow("Other Person", comment, false));
        if (comments.contains(comment)) {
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
        LinearLayout row = base();
        row.setPadding(dp(10), dp(5), dp(10), dp(5));
        row.addView(text(author, 15));
        TextView content = text(LONG_COMMENT.equals(body) ? "This is a long sample comment that can appear collapsed… more" : body, 17);
        content.setOnLongClickListener(view -> {
            if (!mine) {
                Log.e("CleanupFixture", "ERROR: long pressed another user's comment");
                new AlertDialog.Builder(this).setItems(new String[] {"Report", "Copy"}, (d, i) -> {}).show();
            } else {
                boolean minimal = "🥰".equals(body);
                String[] actions = minimal ? new String[] {"Delete comment"} : new String[] {"Copy", "Delete", "Add to Favorites"};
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
        row.addView(text("Reply", 13));
        return row;
    }

    private void removeComment(String comment) {
        if (comments.remove(comment)) {
            Log.i("CleanupFixture", "VERIFIED REMOVAL: " + comment);
            getSharedPreferences("fixture", MODE_PRIVATE).edit().putInt("deleted", initialCount - comments.size()).apply();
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
