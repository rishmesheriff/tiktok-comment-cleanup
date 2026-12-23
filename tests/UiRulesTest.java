package com.commentcleaner.android;

import java.util.List;

/** Local fixtures for history parsing, exact ownership, and deletion controls. */
public final class UiRulesTest {
    private static int nextId;
    private static final UiRules.Account ACCOUNT = new UiRules.Account("Sample Name", "@sample");

    private static UiRules.Node node(String text, int x, int y, int w, int h) {
        return node(text, "", "android.widget.TextView", x, y, w, h, false, false, false);
    }

    private static UiRules.Node node(String text, String desc, String cls, int x, int y, int w, int h,
                                     boolean clickable, boolean longClickable, boolean scrollable) {
        return new UiRules.Node(nextId++, text, desc, cls, "", x, y, x + w, y + h,
            true, clickable, longClickable, scrollable);
    }

    private static UiRules.Node root() {
        return node("", "", "android.widget.FrameLayout", 0, 0, 360, 800, false, false, false);
    }

    private static UiRules.Tree tree(UiRules.Node root) { return new UiRules.Tree(root, 360, 800); }

    private static UiRules.Node group(int y, int h, boolean click) {
        return node("", "", "android.view.ViewGroup", 8, y, 344, h, click, false, false);
    }

    private static UiRules.Node historyRoot() {
        UiRules.Node root = root();
        root.add(node("Comment history", 100, 28, 160, 31));
        root.add(node("Newest to oldest", 12, 70, 125, 24));
        return root;
    }

    private static UiRules.Node historyRow(String author, String body, String date, int y) {
        UiRules.Node row = group(y, 64, true);
        row.add(node(author, 55, y + 4, 120, 20));
        row.add(node(body, 55, y + 26, 185, 30));
        if (date != null) row.add(node(date, 250, y + 27, 82, 25));
        return row;
    }

    private static UiRules.Node timedHistoryRow(String author, String body, String time, int y) {
        UiRules.Node row = new UiRules.Node(nextId++, "", "", "android.view.View", "commentZone",
            15, y, 294, y + 80, true, true, false, false);
        row.add(node(author, 62, y + 2, 120, 17));
        row.add(node(body, 62, y + 24, 220, 38));
        row.add(node(time, 62, y + 62, 220, 18));
        return row;
    }

    private static UiRules.Node panelRoot() {
        UiRules.Node root = root();
        root.add(node("Comments 3", 20, 255, 100, 30));
        root.add(node("Likes 2", 140, 255, 85, 30));
        root.add(node("Add comment…", 52, 745, 228, 40));
        return root;
    }

    private static UiRules.Node videoComment(String author, String body, int y) {
        UiRules.Node row = group(y, 106, false);
        row.add(node(author, 50, y + 5, 120, 22));
        row.add(node(body, 50, y + 30, 245, 36));
        row.add(node("Reply", 85, y + 74, 48, 22));
        return row;
    }

    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        System.out.println("PASS " + name);
    }

    public static void main(String[] args) {
        UiRules.Node activity = root();
        activity.add(node("Activity center", 80, 28, 180, 31));
        activity.add(node("Comment history", 20, 140, 150, 36));
        check(!UiRules.isHistory(tree(activity)), "Activity center menu is not a history list");

        UiRules.Node history = historyRoot();
        history.add(historyRow("Sample Name", "test Jan 9", null, 110));
        history.add(historyRow("@sample", "🥰", "Nov 20, 2025", 180));
        history.add(historyRow("Sample Name", "100", "Jun 18, 2025", 250));
        history.add(historyRow("Sample Name", "Reply", "Jun 19, 2025", 320));
        history.add(historyRow("Other user", "someone else's comment", "Jan 9", 390));
        List<UiRules.Entry> entries = UiRules.historyEntries(tree(history), ACCOUNT);
        check(entries.size() == 4, "Only the four owned history rows are found");
        check(entries.get(0).body.equals("test") && entries.get(0).date.equals("Jan 9"), "Inline date is removed from comment body");
        check(entries.get(1).body.equals("🥰"), "Emoji-only comment is preserved");
        check(entries.get(2).body.equals("100"), "Numeric comment is preserved");
        check(entries.get(3).body.equals("Reply"), "Comment text resembling a control is preserved");

        UiRules.Node clippedHistory = historyRoot();
        UiRules.Node back = node("", "", "android.widget.Button", 8, 25, 38, 36, true, false, false);
        clippedHistory.add(back);
        UiRules.Node viewport = node("", "", "android.view.View", 0, 120, 360, 560, false, false, false);
        UiRules.Node list = new UiRules.Node(nextId++, "", "", "android.view.View", "scrollableDiv",
            0, 0, 360, 420, true, false, false, false);
        clippedHistory.add(viewport);
        viewport.add(list);
        list.add(historyRow("Sample Name", "Behind the header", "Jan 9", 65));
        list.add(historyRow("Sample Name", "Visible entry", "Jan 9", 140));
        list.add(historyRow("Sample Name", "Below the viewport", "Jan 9", 650));
        UiRules.Tree clippedTree = tree(clippedHistory);
        List<UiRules.Entry> visibleEntries = UiRules.historyEntries(clippedTree, ACCOUNT);
        check(visibleEntries.size() == 1 && visibleEntries.get(0).body.equals("Visible entry"),
            "Rows exposed outside the WebView's visible history viewport are excluded");
        check(UiRules.historyContentTop(clippedTree) == 120 && UiRules.historyContentBottom(clippedTree) == 680,
            "Scroll bounds use the actual history viewport rather than the hidden WebView list bounds");
        check(UiRules.historyBack(clippedTree) == back, "An unlabelled history Back button is recognized at the header's left edge");

        UiRules.Node groupedHistory = root();
        groupedHistory.add(node("Comment history", 100, 28, 160, 31));
        groupedHistory.add(node("Oldest to newest", 12, 70, 125, 24));
        UiRules.Node groupedViewport = node("", "", "android.view.View", 0, 100, 360, 620, false, false, true);
        UiRules.Node groupedList = new UiRules.Node(nextId++, "", "", "android.view.View", "scrollableDiv",
            0, 100, 360, 720, true, false, false, false);
        groupedHistory.add(groupedViewport);
        groupedViewport.add(groupedList);
        groupedList.add(node("May 7, 2022", 15, 110, 330, 24));
        groupedList.add(timedHistoryRow("Sample Name", "Same comment", "11:57 AM", 145));
        groupedList.add(timedHistoryRow("Sample Name", "Same comment", "12:34 PM", 240));
        groupedList.add(node("May 10, 2022", 15, 340, 330, 24));
        groupedList.add(timedHistoryRow("Sample Name", "12:34 AM", "1:59 AM", 380));
        groupedList.add(timedHistoryRow("Other user", "Other comment", "2:50 AM", 475));
        List<UiRules.Entry> groupedEntries = UiRules.historyEntries(tree(groupedHistory), ACCOUNT);
        check(groupedEntries.size() == 3, "Date-section history exposes the three owned timed rows");
        check(groupedEntries.get(0).body.equals("Same comment") && groupedEntries.get(0).date.equals("May 7, 2022"),
            "The separate posting time is excluded from the comment and its section date is retained");
        check(!groupedEntries.get(0).key.equals(groupedEntries.get(1).key), "Duplicate comments on the same day keep distinct posting-time keys");
        check(groupedEntries.get(2).body.equals("12:34 AM") && groupedEntries.get(2).date.equals("May 10, 2022"),
            "A comment that looks like a time remains intact under the next date heading");
        UiRules.Node dateLike = historyRoot();
        dateLike.add(historyRow("Sample Name", "I arrive Jan 9", "Dec 12", 110));
        List<UiRules.Entry> dateEntries = UiRules.historyEntries(tree(dateLike), ACCOUNT);
        check(dateEntries.size() == 1 && dateEntries.get(0).body.equals("I arrive Jan 9"),
            "A date typed in the comment is preserved when the posting date is separate");

        UiRules.Node composite = historyRoot();
        composite.add(node("", "Sample Name, another comment Jan 9", "android.view.View",
            12, 110, 300, 65, true, false, false));
        List<UiRules.Entry> compositeEntries = UiRules.historyEntries(tree(composite), ACCOUNT);
        check(compositeEntries.size() == 1 && compositeEntries.get(0).body.equals("another comment"),
            "A combined accessibility description is parsed");

        UiRules.Node empty = historyRoot();
        empty.add(node("No comment history", 60, 390, 240, 25));
        check(UiRules.emptyHistory(tree(empty)), "Explicit empty screen is recognized");

        UiRules.Node video = panelRoot();
        UiRules.Node other = videoComment("Other user", "test", 295);
        UiRules.Node mine = videoComment("Sample Name", "test", 405);
        video.add(other);
        video.add(mine);
        UiRules.Comment found = UiRules.findComment(tree(video), ACCOUNT, entries.get(0));
        check(found != null && found.body.id == mine.children.get(1).id,
            "Identical text by another user cannot take priority over the owner's comment");

        UiRules.Node noOwner = panelRoot();
        noOwner.add(videoComment("Sample Name", "unrelated comment", 295));
        noOwner.add(videoComment("Other user", "test", 405));
        check(UiRules.findComment(tree(noOwner), ACCOUNT, entries.get(0)) == null,
            "Matching text owned by another account cannot be deleted");

        UiRules.Node mentionPanel = panelRoot();
        UiRules.Node mentionRow = group(295, 120, false);
        mentionRow.add(node("Sample Name", 50, 300, 120, 22));
        UiRules.Node linkedBody = node("@example @another", "", "android.widget.TextView", 50, 325, 245, 36, true, true, false);
        mentionRow.add(linkedBody);
        UiRules.Node linkedDate = node("2022-05-07", 50, 369, 90, 24);
        mentionRow.add(linkedDate);
        mentionRow.add(node("Reply", 150, 369, 48, 22));
        mentionPanel.add(mentionRow);
        UiRules.Entry mentionEntry = new UiRules.Entry("@example @another", "May 7, 2022", null, null);
        UiRules.Comment mentionMatch = UiRules.findComment(tree(mentionPanel), ACCOUNT, mentionEntry);
        check(mentionMatch != null && mentionMatch.body == linkedBody && mentionMatch.pressNode == linkedDate,
            "A verified mention comment opens its menu from the matching date rather than the clickable name");

        UiRules.Node recyclerRoot = panelRoot();
        UiRules.Node recycler = node("", "", "androidx.recyclerview.widget.RecyclerView",
            0, 290, 360, 220, false, false, true);
        recycler.add(videoComment("Sample Name", "unrelated comment", 295));
        recycler.add(videoComment("Other user", "test", 405));
        recyclerRoot.add(recycler);
        check(UiRules.findComment(tree(recyclerRoot), ACCOUNT, entries.get(0)) == null,
            "Ownership cannot be inferred across rows of a list");

        UiRules.Node wrongScreen = root();
        wrongScreen.add(videoComment("Sample Name", "test", 295));
        check(UiRules.findComment(tree(wrongScreen), ACCOUNT, entries.get(0)) == null,
            "A matching string outside the comment panel is ignored");
        UiRules.Node compoundVideo = panelRoot();
        compoundVideo.add(node("", "Sample Name, test, Jan 9, Reply, 12 likes", "android.view.View",
            20, 360, 325, 82, false, true, false));
        check(UiRules.findComment(tree(compoundVideo), ACCOUNT, entries.get(0)) != null,
            "A compound comment row with exact author, body, and metadata is supported");
        UiRules.Node longerComment = panelRoot();
        longerComment.add(node("", "Sample Name, testing longer text, Jan 9, Reply", "android.view.View",
            20, 360, 325, 82, false, true, false));
        check(UiRules.findComment(tree(longerComment), ACCOUNT, entries.get(0)) == null,
            "A prefix match of another comment body is rejected");
        UiRules.Node headerless = root();
        headerless.add(node("Write a comment", 52, 745, 228, 40));
        headerless.add(videoComment("Sample Name", "test", 300));
        check(UiRules.findComment(tree(headerless), ACCOUNT, entries.get(0)) != null,
            "A comment panel with an accessible input and reply works even without its header");
        UiRules.Node flat = panelRoot();
        flat.add(node("Sample Name", 50, 355, 120, 22));
        flat.add(node("test", 50, 381, 245, 36));
        flat.add(node("Reply", 85, 426, 48, 22));
        check(UiRules.findComment(tree(flat), ACCOUNT, entries.get(0)) != null,
            "Adjacent author, comment and reply nodes in an ungrouped list are supported");
        UiRules.Node flatWrong = panelRoot();
        flatWrong.add(node("Sample Name", 50, 330, 120, 20));
        flatWrong.add(node("Other user", 50, 354, 120, 23));
        flatWrong.add(node("test", 50, 381, 245, 36));
        flatWrong.add(node("Reply", 85, 426, 48, 22));
        check(UiRules.findComment(tree(flatWrong), ACCOUNT, entries.get(0)) == null,
            "An intervening author's name blocks ownership inferred from proximity");
        UiRules.Node avatarLabel = panelRoot();
        avatarLabel.add(videoComment("Profile of @sample", "test", 295));
        check(UiRules.findComment(tree(avatarLabel), ACCOUNT, entries.get(0)) != null,
            "A profile accessibility label can verify the account");
        UiRules.Entry longHistory = new UiRules.Entry("This is a much longer comment that has all of the original words in history",
            "Jan 9", entries.get(0).row, entries.get(0).bodyNode);
        UiRules.Node collapsed = panelRoot();
        collapsed.add(videoComment("Sample Name", "This is a much longer comment that has all… more", 300));
        check(UiRules.findComment(tree(collapsed), ACCOUNT, longHistory) != null,
            "A collapsed long TikTok comment matches its full history entry when the owner is verified");
        UiRules.Node collapsedWithoutMarker = panelRoot();
        collapsedWithoutMarker.add(videoComment("Sample Name", "This is a much longer comment that has all", 300));
        check(UiRules.findComment(tree(collapsedWithoutMarker), ACCOUNT, longHistory) != null,
            "Clipped long accessibility text can match the beginning of its full owned history entry");
        UiRules.Node wrongCollapsed = panelRoot();
        wrongCollapsed.add(videoComment("Other user", "This is a much longer comment that has all… more", 300));
        check(UiRules.findComment(tree(wrongCollapsed), ACCOUNT, longHistory) == null,
            "A collapsed long comment by another user is still rejected");
        UiRules.Node replyHistory = historyRoot();
        UiRules.Node replyRow = group(110, 112, true);
        replyRow.add(node("Sample Name ▸ Someone else", 55, 113, 200, 20));
        replyRow.add(node("My reply text", 55, 139, 200, 24));
        replyRow.add(node("Jan 9", 250, 140, 75, 24));
        replyRow.add(node("The parent comment preview", 55, 172, 240, 28));
        replyHistory.add(replyRow);
        List<UiRules.Entry> replyEntries = UiRules.historyEntries(tree(replyHistory), ACCOUNT);
        check(replyEntries.size() == 1 && replyEntries.get(0).body.equals("My reply text"),
            "Reply history reads the reply, not the quoted parent comment");

        UiRules.Entry stickerHistory = new UiRules.Entry("[Sticker] A reply", "Jan 9", replyRow, replyRow);
        UiRules.Node stickerPanel = panelRoot();
        stickerPanel.add(videoComment("Sample Name", "A reply", 300));
        check(UiRules.findComment(tree(stickerPanel), ACCOUNT, stickerHistory) != null,
            "A sticker prefix present only in history is removed when matching owned text");
        UiRules.Node otherStickerPanel = panelRoot();
        otherStickerPanel.add(videoComment("Other user", "A reply", 300));
        check(UiRules.findComment(tree(otherStickerPanel), ACCOUNT, stickerHistory) == null,
            "Sticker history cannot match text from another account");
        UiRules.Node unavailablePanel = panelRoot();
        unavailablePanel.add(node("Comment isn’t available", 72, 48, 216, 47));
        check(UiRules.unavailableComment(tree(unavailablePanel)), "TikTok unavailable-comment notice is recognized");
        check(UiRules.explicitCommentUnavailable(tree(unavailablePanel)),
            "A comment-specific unavailable notice above the panel is distinguished from a missing video");
        check(UiRules.isCommentUnavailableNotice("Comment isn't available"), "The plain apostrophe notice is recognized");
        UiRules.Node ordinaryNoticeText = panelRoot();
        ordinaryNoticeText.add(videoComment("Other Person", "Comment isn’t available", 300));
        check(!UiRules.explicitCommentUnavailable(tree(ordinaryNoticeText)),
            "An ordinary comment using the notice text does not mark the target unavailable");
        UiRules.Node emptyPanel = panelRoot();
        emptyPanel.add(node("Be the first to comment on this video", 36, 502, 288, 30));
        check(UiRules.emptyCommentPanel(tree(emptyPanel)), "An empty video comments panel is recognized");
        UiRules.Node privatePost = root();
        privatePost.add(node("Post unavailable", 80, 380, 200, 30));
        check(UiRules.unavailableComment(tree(privatePost)), "A private or deleted post screen is recognized immediately");
        check(!UiRules.explicitCommentUnavailable(tree(privatePost)), "A post notice does not establish that the comment is unavailable");
        UiRules.Node lockedHistory = historyRoot();
        UiRules.Node lockedRow = historyRow("Sample Name", "Unavailable example", "Jan 9", 110);
        lockedRow.add(node("", "Private video", "android.widget.ImageView", 305, 118, 35, 40, false, false, false));
        lockedHistory.add(lockedRow);
        List<UiRules.Entry> lockedEntries = UiRules.historyEntries(tree(lockedHistory), ACCOUNT);
        check(lockedEntries.size() == 1 && UiRules.historyEntryUnavailable(tree(lockedHistory), lockedEntries.get(0)),
            "A distinct private thumbnail identifies a locked post for further checking");
        UiRules.Node ordinaryHistory = historyRoot();
        ordinaryHistory.add(historyRow("Sample Name", "Private video", "Jan 9", 110));
        List<UiRules.Entry> ordinaryEntries = UiRules.historyEntries(tree(ordinaryHistory), ACCOUNT);
        check(ordinaryEntries.size() == 1 && !UiRules.historyEntryUnavailable(tree(ordinaryHistory), ordinaryEntries.get(0)),
            "A comment body resembling an unavailable label is not a locked thumbnail");

        UiRules.Node blankVideo = root();
        blankVideo.add(node("Video isn't available", 60, 40, 240, 30));
        blankVideo.add(node("1 comment", 140, 250, 80, 31));
        blankVideo.add(node("", "Close", "android.widget.ImageView", 325, 250, 25, 30, true, false, false));
        blankVideo.add(node("Sample Name", 55, 302, 150, 20));
        blankVideo.add(node("test", 55, 325, 130, 24));
        blankVideo.add(node("10-05", 55, 352, 75, 20));
        check(UiRules.commentsPanel(tree(blankVideo)), "A count and adjacent Close control identify the read-only comment sheet");
        check(UiRules.findComment(tree(blankVideo), ACCOUNT, entries.get(0)) != null,
            "An owned flat comment with a date can be matched on a blank video without Reply or input controls");

        UiRules.Node stickerOnlyPanel = root();
        stickerOnlyPanel.add(node("1 comment", 140, 250, 80, 31));
        stickerOnlyPanel.add(node("", "Close", "android.widget.ImageView", 325, 250, 25, 30, true, false, false));
        UiRules.Node stickerRow = group(282, 182, false);
        stickerRow.add(node("Sample Name", 55, 290, 150, 20));
        stickerRow.add(node("", "", "android.widget.ImageView", 55, 314, 115, 115, true, true, false));
        UiRules.Node stickerDate = node("06-13", 55, 435, 55, 20);
        stickerRow.add(stickerDate);
        stickerOnlyPanel.add(stickerRow);
        UiRules.Entry sticker = new UiRules.Entry("[Sticker]", "Jun 13", null, null);
        UiRules.Comment stickerMatch = UiRules.findComment(tree(stickerOnlyPanel), ACCOUNT, sticker);
        check(stickerMatch != null && stickerMatch.body == stickerDate,
            "An owned sticker with a matching date is long-pressed on its date rather than its image");
        check(UiRules.findComment(tree(stickerOnlyPanel), ACCOUNT, new UiRules.Entry("[Sticker]", "Jun 14", null, null)) == null,
            "A sticker with a different posting date is rejected");
        check(UiRules.findComment(tree(stickerOnlyPanel), new UiRules.Account("Other user", "other"), sticker) == null,
            "A sticker owned by another author is rejected");
        UiRules.Node secondSticker = group(480, 182, false);
        secondSticker.add(node("Sample Name", 55, 488, 150, 20));
        secondSticker.add(node("", "", "android.widget.ImageView", 55, 512, 115, 115, true, true, false));
        secondSticker.add(node("06-13", 55, 633, 55, 20));
        stickerOnlyPanel.add(secondSticker);
        check(UiRules.findComment(tree(stickerOnlyPanel), ACCOUNT, sticker) == null,
            "Two matching stickers on the same date are treated as ambiguous");
        UiRules.Node wrongBlank = root();
        wrongBlank.add(node("1 comment", 140, 250, 80, 31));
        wrongBlank.add(node("", "Close", "android.widget.ImageView", 325, 250, 25, 30, true, false, false));
        wrongBlank.add(node("Other user", 55, 302, 150, 20));
        wrongBlank.add(node("test", 55, 325, 130, 24));
        wrongBlank.add(node("10-05", 55, 352, 75, 20));
        check(UiRules.findComment(tree(wrongBlank), ACCOUNT, entries.get(0)) == null,
            "A matching comment on a blank video is rejected if another account owns it");
        UiRules.Node unrelatedClose = root();
        unrelatedClose.add(node("1 comment", 140, 250, 80, 31));
        unrelatedClose.add(node("", "Close", "android.widget.ImageView", 325, 40, 25, 30, true, false, false));
        unrelatedClose.add(node("Sample Name", 55, 302, 150, 20));
        unrelatedClose.add(node("test", 55, 325, 130, 24));
        unrelatedClose.add(node("10-05", 55, 352, 75, 20));
        check(UiRules.findComment(tree(unrelatedClose), ACCOUNT, entries.get(0)) == null,
            "An unrelated Close control cannot establish a read-only comment sheet");
        UiRules.Node emptyLocked = root();
        emptyLocked.add(node("1 comment", 140, 250, 80, 31));
        emptyLocked.add(node("", "Close", "android.widget.ImageView", 325, 250, 25, 30, true, false, false));
        emptyLocked.add(node("Be the first to comment on this video", 30, 490, 300, 28));
        check(UiRules.commentsPanel(tree(emptyLocked)) && UiRules.emptyCommentPanel(tree(emptyLocked))
            && UiRules.findComment(tree(emptyLocked), ACCOUNT, entries.get(0)) == null,
            "A genuinely empty read-only sheet exposes no deletable comment");

        UiRules.Node menu = root();
        menu.add(node("Delete", 45, 500, 100, 45));
        menu.add(node("Copy", 45, 550, 100, 45));
        check(UiRules.commentDeleteMenu(tree(menu)) != null, "Comment menu with Delete is recognized");
        UiRules.Node samsungMenu = root();
        UiRules.Node sameDeleteRow = node("", "", "android.widget.FrameLayout",
            12, 500, 336, 58, true, false, false);
        sameDeleteRow.add(node("", "Delete", "android.widget.ImageView",
            27, 518, 20, 20, false, false, false));
        UiRules.Node deleteText = node("Delete", "", "android.widget.TextView",
            53, 518, 43, 20, false, false, false);
        sameDeleteRow.add(deleteText);
        samsungMenu.add(sameDeleteRow);
        samsungMenu.add(node("Copy", 53, 575, 45, 20));
        samsungMenu.add(node("Reply with video", 53, 630, 140, 20));
        check(UiRules.commentDeleteMenu(tree(samsungMenu)) == deleteText,
            "Observed S24 TikTok duplicate icon/text controls resolve to one clickable Delete row");
        UiRules.Node distinctDeleteRow = node("", "", "android.widget.FrameLayout",
            12, 660, 336, 58, true, false, false);
        distinctDeleteRow.add(node("Delete", 53, 679, 45, 20));
        samsungMenu.add(distinctDeleteRow);
        check(UiRules.commentDeleteMenu(tree(samsungMenu)) == null,
            "Delete labels on two genuinely different action rows remain ambiguous");
        UiRules.Node unknown = root();
        unknown.add(node("Delete", 45, 500, 100, 45));
        check(UiRules.commentDeleteMenu(tree(unknown)) == null, "Unrelated Delete button is ignored");
        UiRules.Node minimalMenu = root();
        minimalMenu.add(node("Delete comment", "", "android.widget.Button", 45, 500, 155, 44, true, false, false));
        check(UiRules.deleteAfterVerifiedLongPress(tree(minimalMenu), true) != null,
            "The specific action can appear on a minimal native comment menu");
        check(UiRules.deleteAfterVerifiedLongPress(tree(minimalMenu), false) == null,
            "Minimal action is ignored without an observed menu change after the comment long-press");
        unknown.add(node("Cancel", 45, 555, 100, 45));
        unknown.add(node("Delete account?", 45, 400, 240, 45));
        check(UiRules.commentDeleteConfirmation(tree(unknown)) == null, "Account-deletion confirmation cannot be used");
        UiRules.Node confirmation = root();
        confirmation.add(node("Are you sure you want to delete this comment?", 25, 390, 310, 50));
        confirmation.add(node("Delete", 45, 500, 100, 45));
        confirmation.add(node("Cancel", 160, 500, 100, 45));
        check(UiRules.commentDeleteConfirmation(tree(confirmation)) != null, "Explicit comment-deletion confirmation is recognized");
        UiRules.Node genericConfirmation = root();
        genericConfirmation.add(node("Are you sure you want to delete?", 25, 390, 310, 50));
        genericConfirmation.add(node("Yes", 45, 500, 100, 45));
        genericConfirmation.add(node("Cancel", 160, 500, 100, 45));
        check(UiRules.confirmationAfterVerifiedDelete(tree(genericConfirmation)) != null,
            "A generic confirmation is usable immediately after the matched comment Delete action");
        UiRules.Node notice = root();
        notice.add(node("Deleted", 145, 360, 70, 30));
        check(UiRules.deletedNotice(tree(notice)), "Centered deletion notice is recognized");
        System.out.println("All local UI rule checks passed.");
    }
}
