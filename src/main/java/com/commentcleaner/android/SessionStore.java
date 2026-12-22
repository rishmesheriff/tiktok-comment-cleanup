package com.commentcleaner.android;

import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.StandardCharsets;

/** Stores a separate journal for each configured account. */
final class SessionStore {
    static String preferenceKey(String accountKey) {
        return "cleanup.session." + Base64.encodeToString(accountKey.getBytes(StandardCharsets.UTF_8),
            Base64.URL_SAFE | Base64.NO_WRAP);
    }

    static CleanupSession read(SharedPreferences prefs, String display, String username) {
        String key = CleanupSession.accountKey(display, username);
        return CleanupSession.decode(prefs.getString(preferenceKey(key), ""), key);
    }

    static boolean save(SharedPreferences prefs, CleanupSession session) {
        return prefs.edit().putString(preferenceKey(session.accountKey), session.encode())
            .putBoolean("journal_initialized", true)
            .putInt("deleted", session.deleted).putInt("skipped", session.skipped())
            .putString("status", session.status).commit();
    }
}
