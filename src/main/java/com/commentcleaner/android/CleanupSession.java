package com.commentcleaner.android;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** Account-scoped cleanup progress, independent of Android views and gestures. */
final class CleanupSession {
    private static final int MAX_AUTOMATIC_RETRIES = 2;

    enum Reason {
        UNAVAILABLE("Unavailable"), UNVERIFIED("Needs verification"), MANUAL("Skipped by you");

        final String label;
        Reason(String label) { this.label = label; }
    }

    static final class SkippedEntry {
        final String key, body, date, detail;
        final Reason reason;
        final boolean retried;
        final int retryAttempts;

        SkippedEntry(String key, String body, String date, Reason reason, String detail, boolean retried,
                     int retryAttempts) {
            this.key = key;
            this.body = body;
            this.date = date;
            this.reason = reason;
            this.detail = detail;
            this.retried = retried;
            this.retryAttempts = retryAttempts;
        }

        SkippedEntry withRetry(boolean attempted, String message) {
            return new SkippedEntry(key, body, date, reason, message, attempted, retryAttempts);
        }

        SkippedEntry resetRetries() {
            return new SkippedEntry(key, body, date, reason, detail, false, 0);
        }
    }

    final String accountKey;
    final Map<String, SkippedEntry> skips = new LinkedHashMap<>();
    int deleted, limit, sweepStartDeleted;
    boolean completed, retryPass, rewindPending, sweepAll;
    String status = "Ready to start.";
    String pendingKey = "", pendingBody = "", pendingDate = "";

    CleanupSession(String key, int limit) {
        accountKey = key;
        this.limit = Math.max(0, limit);
    }

    static String accountKey(String display, String username) {
        String handle = UiRules.lower(username);
        while (handle.startsWith("@")) handle = handle.substring(1).trim();
        return handle.isEmpty() ? "name:" + UiRules.lower(display) : "handle:" + handle;
    }

    boolean canResume() { return !completed && !limitReached(); }
    boolean limitReached() { return limit > 0 && deleted >= limit; }
    int skipped() { return skips.size(); }
    int count(Reason reason) {
        int count = 0;
        for (SkippedEntry entry : skips.values()) if (entry.reason == reason) count++;
        return count;
    }

    List<SkippedEntry> entries() { return new ArrayList<>(skips.values()); }

    boolean shouldVisit(String key) {
        SkippedEntry previous = skips.get(key);
        if (!retryPass) return previous == null;
        if (previous == null) return sweepAll;
        return previous.reason != Reason.MANUAL && !previous.retried;
    }

    boolean hasRetryCandidates() { return count(Reason.UNVERIFIED) > 0; }

    int manualRetryCount() { return count(Reason.UNVERIFIED) + count(Reason.UNAVAILABLE); }

    boolean hasManualRetryCandidates() { return manualRetryCount() > 0; }

    boolean hasUntriedRetryCandidates() {
        for (SkippedEntry entry : skips.values()) {
            if (entry.reason != Reason.MANUAL && !entry.retried) return true;
        }
        return false;
    }

    void beginRetry(boolean manual) {
        retryPass = true;
        sweepAll = false;
        rewindPending = true;
        completed = false;
        if (manual) {
            limit = 0;
            for (Map.Entry<String, SkippedEntry> record : skips.entrySet()) {
                SkippedEntry entry = record.getValue();
                if (entry.reason != Reason.MANUAL) record.setValue(entry.resetRetries());
            }
        }
    }

    void beginSweep() {
        beginRetry(true);
        sweepAll = true;
        sweepStartDeleted = deleted;
    }

    void beginAutomaticSweep() {
        beginRetry(false);
        sweepAll = true;
        sweepStartDeleted = deleted;
    }

    boolean repeatSweepAfterProgress() {
        if (!sweepAll || deleted <= sweepStartDeleted) return false;
        sweepStartDeleted = deleted;
        rewindPending = true;
        for (Map.Entry<String, SkippedEntry> record : skips.entrySet()) {
            SkippedEntry entry = record.getValue();
            if (entry.reason == Reason.UNVERIFIED && entry.retryAttempts < MAX_AUTOMATIC_RETRIES) {
                record.setValue(entry.withRetry(false, entry.detail));
            }
        }
        return true;
    }

    private static SkippedEntry recheckUnavailable(SkippedEntry entry) {
        return new SkippedEntry(entry.key, entry.body, entry.date, Reason.UNVERIFIED,
            "Previously marked unavailable; checking for a comment sheet that may load later. Previous result: " + entry.detail, false, 0);
    }

    void skip(String key, String body, String date, Reason reason, String detail) {
        if (key.isEmpty()) return;
        SkippedEntry previous = skips.get(key);
        int attempts = previous == null ? 0 : Math.min(MAX_AUTOMATIC_RETRIES,
            previous.retryAttempts + (retryPass ? 1 : 0));
        skips.put(key, new SkippedEntry(key, body, date, reason, detail, retryPass, attempts));
        clearPending();
    }

    void requestDeletion(String key, String body, String date) {
        pendingKey = key;
        pendingBody = body;
        pendingDate = date;
    }

    void clearPending() { pendingKey = pendingBody = pendingDate = ""; }

    void recoverPending() {
        if (!pendingKey.isEmpty()) skip(pendingKey, pendingBody, pendingDate, Reason.UNVERIFIED,
            "The previous run ended before this deletion could be confirmed.");
    }

    void verified(String key) {
        deleted++;
        skips.remove(key);
        clearPending();
    }

    void finishRetry() {
        if (!retryPass) return;
        for (Map.Entry<String, SkippedEntry> record : skips.entrySet()) {
            SkippedEntry entry = record.getValue();
            if (entry.reason != Reason.MANUAL && !entry.retried) {
                String message = entry.detail.startsWith("Entry was not found during the retry pass.") ? entry.detail
                    : "Entry was not found during the retry pass. Previous result: " + entry.detail;
                record.setValue(entry.withRetry(true, message));
            }
        }
        rewindPending = false;
    }

    String encode() {
        Properties properties = new Properties();
        properties.setProperty("schema", "3");
        properties.setProperty("account", accountKey);
        properties.setProperty("deleted", Integer.toString(deleted));
        properties.setProperty("limit", Integer.toString(limit));
        properties.setProperty("completed", Boolean.toString(completed));
        properties.setProperty("retryPass", Boolean.toString(retryPass));
        properties.setProperty("sweepAll", Boolean.toString(sweepAll));
        properties.setProperty("sweepStartDeleted", Integer.toString(sweepStartDeleted));
        properties.setProperty("rewindPending", Boolean.toString(rewindPending));
        properties.setProperty("status", status);
        properties.setProperty("pending.key", pendingKey);
        properties.setProperty("pending.body", pendingBody);
        properties.setProperty("pending.date", pendingDate);
        properties.setProperty("skips", Integer.toString(skips.size()));
        int index = 0;
        for (SkippedEntry entry : skips.values()) {
            String prefix = "skip." + index++ + ".";
            properties.setProperty(prefix + "key", entry.key);
            properties.setProperty(prefix + "body", entry.body);
            properties.setProperty(prefix + "date", entry.date);
            properties.setProperty(prefix + "reason", entry.reason.name());
            properties.setProperty(prefix + "detail", entry.detail);
            properties.setProperty(prefix + "retried", Boolean.toString(entry.retried));
            properties.setProperty(prefix + "retryAttempts", Integer.toString(entry.retryAttempts));
        }
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            properties.store(output, null);
            // Properties' byte format escapes control characters and Unicode,
            // so SharedPreferences' XML can safely retain arbitrary comments.
            return new String(output.toByteArray(), StandardCharsets.ISO_8859_1);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static CleanupSession decode(String encoded, String accountKey) {
        if (encoded == null || encoded.isEmpty()) return null;
        try {
            Properties properties = new Properties();
            properties.load(new ByteArrayInputStream(encoded.getBytes(StandardCharsets.ISO_8859_1)));
            String schema = properties.getProperty("schema");
            boolean previousVersion = "1".equals(schema) || "2".equals(schema);
            if ((!previousVersion && !"3".equals(schema)) || !accountKey.equals(properties.getProperty("account"))) return null;
            CleanupSession session = new CleanupSession(accountKey, Integer.parseInt(properties.getProperty("limit", "0")));
            session.deleted = Math.max(0, Integer.parseInt(properties.getProperty("deleted", "0")));
            session.completed = Boolean.parseBoolean(properties.getProperty("completed"));
            session.retryPass = Boolean.parseBoolean(properties.getProperty("retryPass"));
            session.sweepAll = Boolean.parseBoolean(properties.getProperty("sweepAll"));
            session.sweepStartDeleted = Integer.parseInt(properties.getProperty("sweepStartDeleted", Integer.toString(session.deleted)));
            session.rewindPending = Boolean.parseBoolean(properties.getProperty("rewindPending"));
            session.status = properties.getProperty("status", "Ready to start.");
            session.pendingKey = properties.getProperty("pending.key", "");
            session.pendingBody = properties.getProperty("pending.body", "");
            session.pendingDate = properties.getProperty("pending.date", "");
            int count = Integer.parseInt(properties.getProperty("skips", "0"));
            for (int index = 0; index < count; index++) {
                String prefix = "skip." + index + ".";
                String key = properties.getProperty(prefix + "key", "");
                if (key.isEmpty()) continue;
                Reason reason = Reason.valueOf(properties.getProperty(prefix + "reason"));
                String detail = properties.getProperty(prefix + "detail", "");
                boolean retried = Boolean.parseBoolean(properties.getProperty(prefix + "retried"));
                int retryAttempts = Math.max(0, Math.min(MAX_AUTOMATIC_RETRIES,
                    Integer.parseInt(properties.getProperty(prefix + "retryAttempts", retried ? "1" : "0"))));
                // Earlier versions could mark a locked post unavailable before
                // checking its read-only comment sheet. Revisit those records
                // exactly once with the new matching rules, preserving the reason.
                SkippedEntry entry = new SkippedEntry(key, properties.getProperty(prefix + "body", ""),
                    properties.getProperty(prefix + "date", ""), reason, detail, retried, retryAttempts);
                session.skips.put(key, previousVersion && reason == Reason.UNAVAILABLE ? recheckUnavailable(entry) : entry);
            }
            return session;
        } catch (IOException | RuntimeException invalid) {
            return null;
        }
    }
}
