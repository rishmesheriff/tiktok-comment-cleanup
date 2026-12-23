package com.commentcleaner.android;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The rules operate on a fresh, visible accessibility tree on every step. */
final class UiRules {
    private static final Pattern DATE = Pattern.compile(
        "(?i)(?:today|yesterday|just now|now|\\d+\\s*(?:s|m|h|d|w|mo|y|min(?:utes?)?|hours?|days?|weeks?|months?|years?)\\s+ago" +
        "|(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\\s+\\d{1,2}(?:,?\\s+\\d{4})?" +
        "|\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|\\d{1,2}[-/]\\d{1,2}(?:[-/]\\d{2,4})?)"
    );
    private static final Pattern DATE_SUFFIX = Pattern.compile("(?i)^(.+?)\\s+(?:" + DATE.pattern() + ")$");
    private static final Pattern POSTING_TIME = Pattern.compile("(?i)(?:[01]?\\d|2[0-3]):[0-5]\\d(?:\\s*(?:AM|PM))?");
    private static final Pattern COMMENTS_HEADER = Pattern.compile(
        "(?i)(?:comments?(?:[ ,:]+[\\d.,kmb]+)?|[\\d.,kmb]+\\s+comments?)");
    private static final Pattern COMMENTS_BUTTON = Pattern.compile(
        "(?i)(?:(?:view|read|open|show)\\s+comments?(?:[ ,:]+[\\d.,kmb]+)?|comments?(?:[ ,:]+[\\d.,kmb]+)?|[\\d.,kmb]+\\s+comments?)");
    private static final Pattern COMMENT_META = Pattern.compile(
        "(?i)(?:(?:" + DATE.pattern() + ")|reply|like|liked|unlike|[\\d.,kmb]+\\s+likes?|[\\d.,kmb]+\\s+repl(?:y|ies))");
    private static final String[] NON_BODY = {
        "Comment history", "Activity center", "Newest to oldest", "Oldest to newest",
        "Profile picture", "Avatar", "Profile photo", "Back", "Reply", "Creator",
        "Author", "You", "Delete", "Copy", "Report", "Menu", "More options",
        "View profile", "Comment", "Comments", "Settings and privacy"
    };

    static final class Node {
        final int id;
        final String text, description, className, resourceId;
        final int left, top, right, bottom;
        final boolean visible, clickable, longClickable, scrollable;
        Node parent;
        final List<Node> children = new ArrayList<>();

        Node(int id, String text, String description, String className, String resourceId,
             int left, int top, int right, int bottom, boolean visible, boolean clickable,
             boolean longClickable, boolean scrollable) {
            this.id = id;
            this.text = clean(text);
            this.description = clean(description);
            this.className = clean(className);
            this.resourceId = clean(resourceId);
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.visible = visible;
            this.clickable = clickable;
            this.longClickable = longClickable;
            this.scrollable = scrollable;
        }

        void add(Node child) {
            children.add(child);
            child.parent = this;
        }

        int width() { return Math.max(0, right - left); }
        int height() { return Math.max(0, bottom - top); }
        int cx() { return (left + right) / 2; }
        int cy() { return (top + bottom) / 2; }
        boolean occupiesScreen() { return visible && width() > 0 && height() > 0; }
        String label() { return text.isEmpty() ? description : text; }
        List<String> labels() {
            List<String> labels = new ArrayList<>();
            if (!text.isEmpty()) labels.add(text);
            if (!description.isEmpty() && !text.equals(description)) labels.add(description);
            return labels;
        }
        boolean contains(Node other) {
            for (Node n = other; n != null; n = n.parent) if (n == this) return true;
            return false;
        }
    }

    static final class Tree {
        final int width, height;
        final Node root;
        final List<Node> nodes = new ArrayList<>();
        Tree(Node root, int width, int height) {
            this.root = root;
            this.width = width;
            this.height = height;
            flatten(root, nodes);
        }
        private static void flatten(Node n, List<Node> out) {
            if (n == null) return;
            out.add(n);
            for (Node child : n.children) flatten(child, out);
        }
        List<Node> descendants(Node n) {
            List<Node> result = new ArrayList<>();
            flatten(n, result);
            return result;
        }
        boolean has(String... labels) { return exact(labels) != null; }
        Node exact(String... labels) {
            List<Node> matches = exactAll(labels);
            return matches.isEmpty() ? null : matches.get(0);
        }
        List<Node> exactAll(String... labels) {
            List<Node> result = new ArrayList<>();
            for (Node n : nodes) {
                if (!n.occupiesScreen()) continue;
                if (matches(n, labels)) addDistinct(result, n);
            }
            return result;
        }
        Node topLabel(String... labels) {
            for (Node n : exactAll(labels)) {
                if (n.top < height * .20 && n.bottom < height * .28) return n;
            }
            return null;
        }
        boolean containsText(String fragment) {
            String wanted = lower(fragment);
            for (Node n : nodes) {
                if (!n.occupiesScreen()) continue;
                for (String label : n.labels()) if (lower(label).contains(wanted)) return true;
            }
            return false;
        }
        String signature() {
            StringBuilder b = new StringBuilder();
            for (Node n : nodes) {
                if (n.occupiesScreen() && !n.label().isEmpty())
                    b.append(n.label()).append('@').append(n.top / 8).append('|');
            }
            return b.toString();
        }
    }

    static final class Account {
        final String displayName, username;
        Account(String displayName, String username) {
            this.displayName = name(displayName);
            this.username = name(username);
        }
        boolean matches(String value) {
            String input = name(value);
            if (input.isEmpty()) return false;
            if (same(input)) return true;
            for (String suffix : new String[] {" · creator", ", creator", " · author", ", author",
                    " (you)", ", you", "'s profile", "’s profile", " profile picture"}) {
                if (input.endsWith(suffix) && same(input.substring(0, input.length() - suffix.length()))) return true;
            }
            for (String prefix : new String[] {"profile of ", "profile picture of ", "avatar for ",
                    "avatar of ", "view profile for ", "author: "}) {
                if (input.startsWith(prefix) && same(name(input.substring(prefix.length())))) return true;
            }
            for (String marker : new String[] {" ▸ ", " ▶ ", " › ", " > ", " replied to "}) {
                int separator = input.indexOf(marker);
                if (separator > 0 && same(input.substring(0, separator))) return true;
            }
            return false;
        }
        private boolean same(String input) {
            if (!username.isEmpty() && name(input).equals(username)) return true;
            if (displayName.isEmpty()) return false;
            if (input.equals(displayName)) return true;
            // Some versions omit decorative emoji from the accessibility label.
            String plainName = stripEdgeDecorations(displayName);
            String plainInput = stripEdgeDecorations(input);
            return plainName.length() >= 3 && plainName.equals(plainInput)
                && (plainName.equals(displayName) || plainInput.equals(input));
        }
        boolean matches(Node n) {
            for (String label : n.labels()) if (matches(label)) return true;
            return false;
        }
    }

    static final class Entry {
        final String body, date, key;
        final Node row, bodyNode;
        Entry(String body, String date, Node row, Node bodyNode) {
            this(body, date, "", row, bodyNode);
        }
        Entry(String body, String date, String time, Node row, Node bodyNode) {
            this.body = body;
            this.date = date;
            this.key = lower(body) + "\u0001" + lower(date) + (time.isEmpty() ? "" : "\u0001" + lower(time));
            this.row = row;
            this.bodyNode = bodyNode;
        }
    }

    static final class Comment {
        final Node body, row, pressNode;
        final int confidence;
        Comment(Node body, Node row) { this(body, row, 2); }
        Comment(Node body, Node row, int confidence) {
            this(body, row, body, confidence);
        }
        Comment(Node body, Node row, Node pressNode, int confidence) {
            this.body = body;
            this.row = row;
            this.pressNode = pressNode;
            this.confidence = confidence;
        }
    }

    private static final class Piece {
        final String body, date;
        final Node source;
        Piece(String body, String date, Node source) {
            this.body = body;
            this.date = date;
            this.source = source;
        }
    }

    static boolean isHistory(Tree tree) {
        if (tree.topLabel("Comment history") == null) return false;
        if (tree.has("Newest to oldest", "Oldest to newest") || emptyHistory(tree)) return true;
        return tree.topLabel("Activity center", "Activity centre", "Settings and privacy") == null;
    }

    static boolean emptyHistory(Tree tree) {
        if (tree.topLabel("Comment history") == null) return false;
        return tree.has("No comments", "No comments yet", "No comment history", "No comment history yet",
            "Your comments will appear here", "Your comment history will appear here",
            "Comments you post will appear here", "No results")
            || tree.containsText("haven't commented yet")
            || tree.containsText("have not commented yet");
    }

    static List<Entry> historyEntries(Tree tree, Account account) {
        List<Entry> entries = new ArrayList<>();
        if (!isHistory(tree)) return entries;
        Node heading = tree.topLabel("Comment history");
        int titleBottom = heading == null ? 0 : heading.bottom;
        for (Node author : tree.nodes) {
            if (!author.occupiesScreen() || author.bottom <= titleBottom || !account.matches(author)) continue;
            for (Node group = author.parent; group != null; group = group.parent) {
                if (!smallGroup(group, tree)) break;
                Entry candidate = entryInGroup(tree, group, author, account);
                if (candidate != null) {
                    addEntry(entries, candidate);
                    break;
                }
            }
        }
        // Some TikTok versions expose a whole row through one content description.
        for (Node n : tree.nodes) {
            if (!n.occupiesScreen() || n.top < titleBottom || !smallGroup(n, tree)) continue;
            for (String label : n.labels()) {
                Piece combined = compositeHistory(label, account, n);
                if (combined != null) addEntry(entries, new Entry(combined.body, combined.date, n, n));
            }
        }
        int contentTop = historyContentTop(tree);
        int contentBottom = historyContentBottom(tree);
        // The history WebView can retain rows behind its fixed header and
        // below the scroll viewport. Only choose a row with a visible tap point.
        entries.removeIf(entry -> entry.bodyNode.cy() < contentTop || entry.bodyNode.cy() >= contentBottom);
        entries.sort(Comparator.comparingInt((Entry e) -> e.row.top).thenComparingInt(e -> e.row.left));
        return entries;
    }

    private static Node historyViewport(Tree tree) {
        for (Node node : tree.nodes) {
            if (!node.resourceId.endsWith("scrollableDiv") || node.parent == null) continue;
            Node viewport = node.parent;
            if (viewport.occupiesScreen() && viewport.width() >= tree.width * .9
                && viewport.height() >= tree.height * .4 && viewport.top > tree.height / 20) return viewport;
        }
        return null;
    }

    static int historyContentTop(Tree tree) {
        Node viewport = historyViewport(tree);
        if (viewport != null) return viewport.top;
        Node sort = tree.topLabel("Newest to oldest", "Oldest to newest");
        if (sort != null) return sort.bottom;
        Node heading = tree.topLabel("Comment history");
        return heading == null ? tree.height / 7 : heading.bottom;
    }

    static int historyContentBottom(Tree tree) {
        Node viewport = historyViewport(tree);
        return viewport != null ? viewport.bottom : tree.height - tree.height / 20;
    }

    static Node historyBack(Tree tree) {
        if (!isHistory(tree)) return null;
        Node labelled = tree.topLabel("Back", "Go back");
        if (labelled != null && labelled.cx() < tree.width / 4) return labelled;
        Node title = tree.topLabel("Comment history");
        if (title == null) return null;
        List<Node> unlabeled = new ArrayList<>();
        for (Node node : tree.nodes) {
            if (node.occupiesScreen() && node.clickable && node.className.endsWith("Button")
                && node.label().isEmpty() && node.right < tree.width / 4
                && Math.abs(node.cy() - title.cy()) < tree.height / 30
                && node.height() <= tree.height / 8) addDistinct(unlabeled, node);
        }
        return unlabeled.size() == 1 ? unlabeled.get(0) : null;
    }

    private static Entry entryInGroup(Tree tree, Node group, Node author, Account account) {
        Entry grouped = groupedHistoryEntry(tree, group, author, account);
        if (grouped != null) return grouped;
        List<Node> members = tree.descendants(group);
        List<Node> authors = new ArrayList<>();
        String date = "";
        Node dateNode = null;
        List<Piece> bodies = new ArrayList<>();
        for (Node n : members) {
            if (!n.occupiesScreen()) continue;
            if (account.matches(n)) {
                addDistinct(authors, n);
                continue;
            }
            if (n == group && !n.children.isEmpty()) continue;
            if (n.bottom < author.top || n.right <= author.left) continue;
            String label = n.text.isEmpty() ? n.description : n.text;
            if (label.isEmpty()) continue;
            if (isDate(label)) {
                date = label;
                dateNode = n;
                continue;
            }
            Piece combined = compositeHistory(label, account, n);
            if (combined != null) {
                addPiece(bodies, combined);
                continue;
            }
            Piece split = splitDate(label, n);
            if (split != null) {
                addPiece(bodies, split);
                continue;
            }
            // A history entry can consist of a single emoji, a number, or even
            // a word that resembles a UI control. Prefer actual text in this row.
            if (n.text.isEmpty() && (nonBody(label) || commentControl(label))) continue;
            if (!n.children.isEmpty() || n.top < author.top - 4) continue;
            if (n.top < author.bottom - 2 && n.left >= author.right - 2) continue;
            addPiece(bodies, new Piece(label, "", n));
        }
        if (authors.size() != 1 || bodies.isEmpty()) return null;
        List<Piece> dated = new ArrayList<>();
        for (Piece piece : bodies) if (!piece.date.isEmpty()) dated.add(piece);
        Piece chosen;
        if (dated.size() == 1) chosen = dated.get(0);
        else if (dated.size() > 1) return null;
        else if (bodies.size() == 1 && (!date.isEmpty() || group.clickable)) chosen = bodies.get(0);
        else if (dateNode != null) {
            // A reply history card may also expose a preview of the parent
            // comment beneath the reply's date. The user's text is above it.
            List<Piece> beforeDate = new ArrayList<>();
            for (Piece piece : bodies) if (piece.source.top < dateNode.bottom) beforeDate.add(piece);
            if (beforeDate.size() != 1) return null;
            chosen = beforeDate.get(0);
        }
        else return null;
        if (chosen.body.isEmpty()) return null;
        if (!date.isEmpty() && !chosen.date.isEmpty() && !date.equalsIgnoreCase(chosen.date)
            && !chosen.source.text.isEmpty() && compositeHistory(chosen.source.text, account, chosen.source) == null) {
            // The date was also exposed separately. A date at the end of the
            // actual comment is part of its text when it differs from that metadata.
            return new Entry(chosen.source.text, date, group, chosen.source);
        }
        return new Entry(chosen.body, chosen.date.isEmpty() ? date : chosen.date, group, chosen.source);
    }

    private static Entry groupedHistoryEntry(Tree tree, Node row, Node author, Account account) {
        // Newer TikTok history uses a separate section heading (e.g. May 7,
        // 2022) followed by clickable commentZone rows with a posting time.
        if (!row.resourceId.endsWith("commentZone") || !row.clickable) return null;
        List<Node> members = tree.descendants(row);
        List<Node> owners = new ArrayList<>();
        Node time = null;
        for (Node member : members) {
            if (!member.occupiesScreen()) continue;
            if (account.matches(member)) addDistinct(owners, member);
            if (member.top >= author.bottom - 2 && member.cx() >= author.left
                && POSTING_TIME.matcher(member.label()).matches()
                && (time == null || member.top > time.top)) time = member;
        }
        if (owners.size() != 1 || time == null) return null;
        List<Node> bodies = new ArrayList<>();
        for (Node member : members) {
            if (member == time || member == author || !member.occupiesScreen() || !member.children.isEmpty()
                || member.label().isEmpty() || member.top < author.bottom - 2
                || member.bottom > time.top + 2 || member.right <= author.left) continue;
            addDistinct(bodies, member);
        }
        if (bodies.size() != 1) return null;
        Node body = bodies.get(0);
        // The section header can be above the visible viewport but still
        // present as a sibling in the accessibility tree. Its date, and the
        // row's own time, distinguish repeated comments on different days.
        String sectionDate = "";
        if (row.parent != null) {
            int index = row.parent.children.indexOf(row);
            for (int i = index - 1; i >= 0; i--) {
                Node previous = row.parent.children.get(i);
                if (!previous.clickable && previous.className.endsWith("TextView")
                    && isDate(previous.label()) && (!previous.occupiesScreen() || previous.width() >= tree.width * .65)) {
                    sectionDate = previous.label();
                    break;
                }
            }
        }
        return new Entry(body.label(), sectionDate, time.label(), row, body);
    }

    private static Piece compositeHistory(String value, Account account, Node node) {
        // Newlines often separate the author's label and the comment in an accessible row.
        for (int i = Math.min(value.length() - 2, 140); i >= 1; i--) {
            char c = value.charAt(i);
            if (c != ',' && c != ':' && c != '·' && c != ' ' && c != '\n') continue;
            if (!account.matches(value.substring(0, i))) continue;
            String rest = clean(value.substring(i + 1));
            while (!rest.isEmpty() && (rest.charAt(0) == ',' || rest.charAt(0) == ':'
                    || rest.charAt(0) == '·')) rest = clean(rest.substring(1));
            return splitDate(rest, node);
        }
        return null;
    }

    static Comment findComment(Tree tree, Account account, Entry entry) {
        if (entry == null || isHistory(tree) || !commentsPanel(tree)) return null;
        String wanted = clean(entry.body);
        List<Comment> result = new ArrayList<>();
        Node header = commentsHeader(tree);
        int panelTop = header == null ? tree.height / 30 : header.top;
        if (wanted.equalsIgnoreCase("[Sticker]")) return findStickerComment(tree, account, entry, panelTop);
        for (Node body : tree.nodes) {
            if (!body.occupiesScreen() || body.cy() <= panelTop) continue;
            int confidence = bodyConfidence(body, wanted);
            if (confidence == 0) continue;
            boolean matched = false;
            for (Node group = body.parent; group != null; group = group.parent) {
                if (!smallGroup(group, tree)) break;
                if (ownsBody(tree, group, body, account)) {
                    addComment(result, new Comment(body, group, confidence));
                    matched = true;
                    break;
                }
            }
            // Some native TikTok rows expose their author and text as separate
            // siblings of a list. Require a directly adjacent account label,
            // no intervening text, and a reply control or read-only row date.
            if (!matched && nearbyOwner(tree, body, account)) {
                addComment(result, new Comment(body, body, confidence));
            }
        }
        // Accessible compound rows need a separately delimited author and the exact history text.
        for (Node n : tree.nodes) {
            if (!n.occupiesScreen() || n.cy() <= panelTop || !smallGroup(n, tree)) continue;
            for (String label : n.labels()) {
                Piece compound = compositeHistory(label, account, n);
                if ((compound != null && clean(compound.body).equals(wanted))
                    || exactCompoundComment(label, account, wanted)) {
                    addComment(result, new Comment(n, n));
                }
            }
        }
        result.sort(Comparator.comparingInt((Comment c) -> c.confidence).reversed()
            .thenComparingInt(c -> c.body.top));
        if (result.isEmpty()) return null;
        if (result.get(0).confidence == 1 && result.size() > 1) return null;
        Comment selected = result.get(0);
        if (wanted.matches("(?s).*?(?:^|\\s)@[\\p{L}\\p{N}_.]+.*")) {
            Node date = commentActionDate(tree, selected, entry.date);
            if (date != null) return new Comment(selected.body, selected.row, date, selected.confidence);
        }
        return selected;
    }

    private static Node commentActionDate(Tree tree, Comment comment, String postingDate) {
        // Pressing linked @mentions can navigate to a profile. The posting
        // date beneath the verified comment exposes the comment's own menu.
        List<Node> dates = new ArrayList<>();
        Node body = comment.body;
        for (Node node : tree.nodes) {
            if (!node.occupiesScreen() || node.top < body.bottom - 3
                || node.top - body.bottom > tree.height / 20
                || Math.abs(node.left - body.left) > tree.width / 12) continue;
            boolean confirmed = postingDate.isEmpty() ? comment.row.contains(node) && isDate(node.label())
                : samePostingDate(postingDate, node.label());
            if (confirmed) addDistinct(dates, node);
        }
        return dates.size() == 1 ? dates.get(0) : null;
    }

    private static Comment findStickerComment(Tree tree, Account account, Entry entry, int panelTop) {
        List<Comment> matches = new ArrayList<>();
        for (Node image : tree.nodes) {
            if (!image.occupiesScreen() || image.top <= panelTop || !image.longClickable
                || !image.className.endsWith("ImageView") || !image.label().isEmpty()
                || image.width() < tree.width / 10 || image.height() < tree.width / 10) continue;
            for (Node row = image.parent; row != null && smallGroup(row, tree); row = row.parent) {
                if (!ownsBody(tree, row, image, account)) continue;
                List<Node> dates = new ArrayList<>();
                for (Node member : tree.descendants(row)) {
                    if (!member.occupiesScreen() || member.top < image.bottom - 2
                        || member.top - image.bottom > tree.height / 20
                        || Math.abs(member.left - image.left) > tree.width / 12) continue;
                    if (samePostingDate(entry.date, member.label())) addDistinct(dates, member);
                }
                if (dates.size() == 1) {
                    // Long-press the date, which opens the comment menu. The
                    // sticker image itself opens a different Save sticker menu.
                    addComment(matches, new Comment(dates.get(0), row));
                    break;
                }
            }
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static boolean samePostingDate(String history, String visible) {
        if (!isDate(history) || !isDate(visible)) return false;
        if (lower(history).equals(lower(visible))) return true;
        int[] first = calendarDate(history);
        int[] second = calendarDate(visible);
        return first != null && second != null && first[1] == second[1] && first[2] == second[2]
            && (first[0] == 0 || second[0] == 0 || first[0] == second[0]);
    }

    private static int[] calendarDate(String value) {
        String date = lower(value);
        Matcher iso = Pattern.compile("(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})").matcher(date);
        if (iso.matches()) return new int[] { Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)) };
        Matcher shortDate = Pattern.compile("(\\d{1,2})[-/](\\d{1,2})(?:[-/](\\d{4}))?").matcher(date);
        if (shortDate.matches()) return new int[] { shortDate.group(3) == null ? 0 : Integer.parseInt(shortDate.group(3)),
            Integer.parseInt(shortDate.group(1)), Integer.parseInt(shortDate.group(2)) };
        Matcher named = Pattern.compile("([a-z]+) (\\d{1,2})(?:,? (\\d{4}))?").matcher(date);
        if (!named.matches()) return null;
        String[] months = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};
        for (int i = 0; i < months.length; i++) {
            if (named.group(1).startsWith(months[i])) return new int[] { named.group(3) == null ? 0 : Integer.parseInt(named.group(3)),
                i + 1, Integer.parseInt(named.group(2)) };
        }
        return null;
    }

    private static boolean exactCompoundComment(String label, Account account, String body) {
        if (body.isEmpty()) return false;
        for (int i = Math.min(label.length() - 2, 140); i >= 1; i--) {
            char separator = label.charAt(i);
            if (separator != ',' && separator != ':' && separator != '·' && separator != ' ') continue;
            if (!account.matches(label.substring(0, i))) continue;
            String remaining = label.substring(i + 1).replaceFirst("^[\\s,:·]+", "");
            if (!remaining.regionMatches(true, 0, body, 0, body.length())) continue;
            String tail = remaining.substring(body.length());
            if (tail.isEmpty()) return true;
            if (!Character.isWhitespace(tail.charAt(0)) && tail.charAt(0) != ','
                && tail.charAt(0) != '·' && tail.charAt(0) != ':') continue;
            // The target's body must end here. Allow only recognized trailing
            // comment metadata, never additional arbitrary comment text.
            tail = tail.replaceFirst("^[\\s,:·]+", "");
            if (tail.isEmpty()) return true;
            for (int parts = 0; parts < 5 && !tail.isEmpty(); parts++) {
                Matcher meta = COMMENT_META.matcher(tail);
                if (!meta.lookingAt()) break;
                String rest = tail.substring(meta.end());
                if (!rest.isEmpty() && " ,:·".indexOf(rest.charAt(0)) == -1) break;
                tail = rest.replaceFirst("^[\\s,:·]+", "");
            }
            if (tail.isEmpty()) return true;
        }
        return false;
    }

    private static boolean ownsBody(Tree tree, Node group, Node body, Account account) {
        List<Node> members = tree.descendants(group);
        List<Node> owners = new ArrayList<>();
        List<Node> replies = new ArrayList<>();
        for (Node n : members) {
            if (!n.occupiesScreen()) continue;
            if (account.matches(n) && n != body) addDistinct(owners, n);
            if (matches(n, "Reply")) addDistinct(replies, n);
        }
        if (owners.size() != 1 || replies.size() > 1) return false;
        Node author = owners.get(0);
        if (author.top > body.top + tree.height / 40 || body.top - author.bottom > tree.height / 9) return false;
        if (Math.abs(author.left - body.left) > tree.width * .28) return false;
        // If an unrelated visible label sits between the author's label and the comment,
        // the ancestor may span multiple rows. Do not treat that as verified ownership.
        for (Node n : members) {
            if (!n.occupiesScreen() || n == body || n == author || n.contains(body) || n.contains(author)) continue;
            if (n.top >= author.bottom - 1 && n.bottom <= body.top + 1 && !n.label().isEmpty()
                && !nonBody(n.label()) && !isDate(n.label()) && !commentControl(n.label())
                && !account.matches(n) && Math.abs(n.left - body.left) < tree.width * .2) {
                return false;
            }
        }
        return true;
    }

    private static boolean nearbyOwner(Tree tree, Node body, Account account) {
        List<Node> owners = new ArrayList<>();
        for (Node n : tree.nodes) {
            if (!n.occupiesScreen() || n == body || n.contains(body) || body.contains(n)
                || !account.matches(n) || n.top >= body.top) continue;
            int gap = body.top - n.bottom;
            if (gap >= -tree.height / 100 && gap <= tree.height / 28
                && Math.abs(n.left - body.left) < tree.width * .18) addDistinct(owners, n);
        }
        if (owners.size() != 1) return false;
        Node owner = owners.get(0);
        boolean reply = false, date = false;
        for (Node n : tree.nodes) {
            if (!n.occupiesScreen() || n == body || n == owner || n.contains(body)
                || n.contains(owner) || body.contains(n) || owner.contains(n)) continue;
            String label = n.label();
            if (label.isEmpty() || n.left < body.left - tree.width * .19
                || n.left > body.left + tree.width * .40) continue;
            if (n.top >= owner.bottom - 2 && n.bottom <= body.top + 2) {
                if (!matches(n, "Creator", "Author", "You") && !account.matches(n)) return false;
            }
            if (n.top >= body.bottom - 3 && n.top - body.bottom <= tree.height / 13
                && (matches(n, "Reply") || lower(label).startsWith("reply to "))) reply = true;
            if (n.top >= body.bottom - 3 && n.top - body.bottom <= tree.height / 20
                && Math.abs(n.left - body.left) < tree.width * .12 && isDate(label)) date = true;
        }
        return reply || (date && readOnlyCommentsPanel(tree));
    }

    static Node commentsHeader(Tree tree) {
        for (Node n : tree.nodes) {
            if (!n.occupiesScreen() || n.left >= tree.width * .65) continue;
            for (String label : n.labels()) {
                if (COMMENTS_HEADER.matcher(label).matches() && n.top >= 0
                    && n.top < tree.height * .75) return n;
            }
        }
        return null;
    }

    static boolean commentsPanel(Tree tree) {
        boolean header = commentsHeader(tree) != null;
        boolean input = false, reply = false, extraLabel = false;
        for (Node n : tree.nodes) {
            if (!n.occupiesScreen()) continue;
            String text = lower(n.label());
            if (text.startsWith("add comment") || text.startsWith("add a comment")
                || text.startsWith("write a comment") || text.startsWith("type a comment")
                || text.startsWith("replying to") || text.startsWith("say something")
                || text.startsWith("leave a comment") || text.startsWith("enter a comment")
                || (lower(n.resourceId).contains("comment") && lower(n.className).contains("edittext"))) input = true;
            if (matches(n, "Reply") || text.startsWith("reply to ")) reply = true;
            if (text.startsWith("comments will appear here") || matches(n, "Likes", "Comments")) extraLabel = true;
        }
        return (header && (input || reply || extraLabel)) || (input && reply) || readOnlyCommentsPanel(tree);
    }

    static boolean readOnlyCommentsPanel(Tree tree) {
        Node heading = commentsHeader(tree);
        if (heading == null || isHistory(tree)) return false;
        for (Node close : tree.exactAll("Close", "Close comments", "Close comment panel")) {
            // A blank/unavailable video may show a comment sheet with only a
            // count, a Close button and existing comments. Its close control
            // is on the same header row at the far right of the screen.
            if (close.cx() >= tree.width * .83 && Math.abs(close.cy() - heading.cy()) <= tree.height / 28
                && close.height() <= tree.height * .16 && close.width() <= tree.width * .19) return true;
        }
        return false;
    }

    static boolean unavailableComment(Tree tree) {
        for (Node node : tree.nodes) {
            if (!node.occupiesScreen()) continue;
            for (String label : node.labels()) if (isUnavailableNotice(label)) return true;
        }
        return false;
    }

    static boolean isUnavailableNotice(String label) {
        if (isCommentUnavailableNotice(label)) return true;
        switch (lower(label)) {
            case "video unavailable":
            case "video isn’t available":
            case "video isn't available":
            case "this video is unavailable":
            case "this video is private":
            case "post unavailable":
            case "this post is currently set to private or has been removed.":
                return true;
            default:
                return false;
        }
    }

    static boolean isCommentUnavailableNotice(String label) {
        String value = lower(label);
        return value.equals("comment isn’t available") || value.equals("comment isn't available")
            || value.equals("comment is unavailable");
    }

    static boolean explicitCommentUnavailable(Tree tree) {
        // TikTok shows this transient notice above the comment panel. A
        // comment containing the same words inside the panel is ordinary text.
        Node header = commentsHeader(tree);
        for (Node node : tree.nodes) {
            if (!node.occupiesScreen() || node.bottom >= tree.height * .25
                || (header != null && node.bottom >= header.top)) continue;
            for (String label : node.labels()) if (isCommentUnavailableNotice(label)) return true;
        }
        return false;
    }

    static boolean historyEntryUnavailable(Tree tree, Entry entry) {
        // Only use a distinct, accessible thumbnail/status label. A comment
        // body that happens to contain these words remains a normal entry.
        for (Node node : tree.descendants(entry.row)) {
            if (node == entry.bodyNode || node == entry.row || node.contains(entry.bodyNode)
                || !node.occupiesScreen() || node.cx() < tree.width * .72) continue;
            if (matches(node, "Post unavailable", "Video unavailable", "Private video",
                "This video is private", "This video is unavailable", "Video has been removed")) return true;
        }
        return false;
    }

    static boolean emptyCommentPanel(Tree tree) {
        return commentsHeader(tree) != null && tree.has("Be the first to comment on this video",
            "Be the first to comment", "No comments yet");
    }

    static Node profileTab(Tree tree) {
        for (Node n : tree.exactAll("Profile")) {
            if (n.top > tree.height * .80 && n.cx() > tree.width * .60) return n;
        }
        return null;
    }

    static Node commentsButton(Tree tree) {
        List<Node> hits = new ArrayList<>();
        for (Node n : tree.nodes) {
            if (!n.occupiesScreen() || n.cx() < tree.width * .78 || n.cy() < tree.height * .17
                || n.cy() > tree.height * .90) continue;
            for (String label : n.labels()) {
                if (COMMENTS_BUTTON.matcher(label).matches()) addDistinct(hits, n);
            }
        }
        return hits.size() == 1 ? hits.get(0) : null;
    }

    static Node commentDeleteMenu(Tree tree) {
        if (nonCommentDeletion(tree)) return null;
        if (!tree.has("Copy", "Copy text", "Copy comment", "Reply with video", "Reply with a video",
                "Add to Favorites", "Add to favourites", "Manage multiple comments", "Manage comments",
                "Share comment", "Pin comment", "Unpin comment", "Send to", "Share with")) return null;
        return uniqueExact(tree, "Delete", "Delete comment", "Delete this comment");
    }

    static Node deleteAfterVerifiedLongPress(Tree tree, boolean menuChanged) {
        Node normal = commentDeleteMenu(tree);
        if (normal != null) return normal;
        if (!menuChanged || isHistory(tree) || nonCommentDeletion(tree)) return null;
        // A native action sheet may expose only one accessible action label.
        // The service uses this rule solely after a verified comment long-press.
        Node explicit = uniqueExact(tree, "Delete comment", "Delete this comment");
        if (explicit != null) return explicit;
        return uniqueExact(tree, "Delete");
    }

    private static boolean nonCommentDeletion(Tree tree) {
        return tree.has("Delete account", "Delete post", "Delete video", "Delete story")
            || tree.containsText("delete your account") || tree.containsText("delete this video")
            || tree.containsText("delete this post") || tree.containsText("delete this story");
    }

    static Node commentDeleteConfirmation(Tree tree) {
        if (nonCommentDeletion(tree) || !tree.has("Cancel", "No", "Keep", "Go back")) return null;
        boolean explicit = tree.containsText("delete this comment")
            || tree.containsText("delete your comment") || tree.containsText("delete comment")
            || tree.containsText("comment will be deleted") || tree.containsText("delete the comment");
        // TikTok may use "Delete comment" as the confirmation button itself.
        if (!explicit) return null;
        return uniqueExact(tree, "Delete", "Delete comment", "Delete this comment", "Confirm", "Yes", "OK");
    }

    static Node confirmationAfterVerifiedDelete(Tree tree) {
        Node normal = commentDeleteConfirmation(tree);
        if (normal != null) return normal;
        if (nonCommentDeletion(tree) || !tree.has("Cancel", "No") || commentDeleteMenu(tree) != null) return null;
        if (!tree.containsText("are you sure you want to delete")
            && !tree.containsText("are you sure to delete")) return null;
        return uniqueExact(tree, "Delete", "Confirm", "Yes", "OK");
    }

    static boolean deletedNotice(Tree tree) {
        for (Node node : tree.exactAll("Deleted", "Comment deleted", "Comment deleted successfully")) {
            // Match the transient notice, not a different user's comment text.
            if (lower(node.className).contains("toast") || lower(node.resourceId).contains("toast")) return true;
            if (node.cx() > tree.width * .36 && node.cx() < tree.width * .64
                && node.cy() > tree.height * .20 && node.cy() < tree.height * .80
                && node.width() < tree.width * .48 && node.height() < tree.height * .12) return true;
        }
        return false;
    }

    static Node uniqueExact(Tree tree, String... labels) {
        List<Node> list = tree.exactAll(labels);
        if (list.size() == 1) return list.get(0);
        if (list.isEmpty()) return null;

        // TikTok's action sheet exposes both the icon's content description
        // and the adjacent text label (for example two separate "Delete"
        // nodes). They activate the same clickable row. Deduplicate only on
        // that actual shared action, never by label or approximate position.
        Node action = nearestAction(list.get(0), tree);
        if (action == null) return null;
        for (Node candidate : list) if (nearestAction(candidate, tree) != action) return null;
        for (Node candidate : list) {
            if (!candidate.text.isEmpty()) return candidate;
        }
        return list.get(0);
    }

    private static Node nearestAction(Node label, Tree tree) {
        for (Node n = label; n != null; n = n.parent) {
            if (n != label && (n.scrollable || n.height() > tree.height * .30)) break;
            if (n.clickable) return n;
        }
        return null;
    }

    static Node scrollable(Tree tree, int minTop, int maxBottom) {
        Node best = null;
        int area = 0;
        for (Node node : tree.nodes) {
            if (!node.occupiesScreen() || !node.scrollable || node.width() < tree.width * .45) continue;
            int usable = Math.max(0, Math.min(node.bottom, maxBottom) - Math.max(node.top, minTop));
            if (usable < tree.height * .15 || node.top < minTop - tree.height * .12) continue;
            int nextArea = usable * Math.min(tree.width, node.width());
            if (nextArea > area) { area = nextArea; best = node; }
        }
        return best;
    }

    static String clean(CharSequence value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
            .replaceAll("[\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFE0E\\uFE0F]", "")
            .replaceAll("[\\s\\p{Z}]+", " ").trim();
    }
    static String lower(CharSequence value) { return clean(value).toLowerCase(Locale.ROOT); }
    private static String name(String value) {
        String n = lower(value);
        return n.startsWith("@") ? n.substring(1).trim() : n;
    }
    private static String stripEdgeDecorations(String text) {
        return text.replaceFirst("^[^\\p{L}\\p{N}]+", "")
            .replaceFirst("[^\\p{L}\\p{N}]+$", "").trim();
    }
    static boolean matches(Node node, String... labels) {
        for (String actual : node.labels())
            for (String label : labels) if (lower(actual).equals(lower(label))) return true;
        return false;
    }
    private static int bodyConfidence(Node node, String wanted) {
        int confidence = 0;
        for (String actual : node.labels()) {
            if (actual.equalsIgnoreCase(wanted)) return 2;
            Piece dated = splitDate(actual, node);
            if (dated != null && dated.body.equalsIgnoreCase(wanted)) return 2;
            String a = lower(actual).replaceFirst("[,:·]+$", "").trim();
            String b = lower(wanted).replaceFirst("[,:·]+$", "").trim();
            if (!a.isEmpty() && a.equals(b)) confidence = 1;
            // TikTok describes a sticker attachment in Comment history but
            // shows the sticker separately from its text on the video.
            if (b.startsWith("[sticker] ") && a.equals(b.substring(10).trim()) && !a.isEmpty()) confidence = 1;
            if (b.endsWith("…") || b.endsWith("...")) {
                String prefix = b.replaceFirst("(?:…|\\.\\.\\.)$", "").trim();
                if (prefix.length() >= 12 && a.startsWith(prefix)) confidence = 1;
            }
            // A long comment often appears collapsed on the actual video,
            // while the history card contains its complete text.
            String collapsed = a.replaceFirst("(?:…|\\.{2,})(?:\\s*(?:see more|read more|more))?$", "").trim();
            if (!collapsed.equals(a) && collapsed.length() >= 24 && b.startsWith(collapsed)) confidence = 1;
            if (a.length() >= 40 && b.length() - a.length() >= 5 && b.startsWith(a)) confidence = 1;
        }
        return confidence;
    }
    private static boolean smallGroup(Node node, Tree tree) {
        return node.occupiesScreen() && !node.scrollable
            && !lower(node.className).contains("recyclerview")
            && !lower(node.className).contains("listview")
            && node.height() <= tree.height * .45
            && node.width() <= tree.width * 1.03;
    }
    private static boolean isDate(String text) { return DATE.matcher(clean(text)).matches(); }
    private static Piece splitDate(String label, Node source) {
        Matcher matcher = DATE_SUFFIX.matcher(clean(label));
        if (!matcher.matches()) return null;
        String body = clean(matcher.group(1));
        String date = clean(label.substring(matcher.group(1).length()));
        return body.isEmpty() ? null : new Piece(body, date, source);
    }
    private static boolean nonBody(String text) {
        for (String s : NON_BODY) if (lower(s).equals(lower(text))) return true;
        String value = lower(text);
        return value.startsWith("profile picture") || value.startsWith("avatar")
            || value.startsWith("profile photo") || value.startsWith("open profile")
            || value.startsWith("view profile") || value.startsWith("view more replies");
    }
    private static boolean commentControl(String text) {
        String value = lower(text);
        return value.matches("[\\d.,kmb]+\\s*(?:likes?|replies|comments?)?")
            || value.matches("(?:like|liked|unlike|view)\\s+[\\d.,kmb]+(?:\\s+replies)?")
            || value.startsWith("reply to ") || value.startsWith("add comment")
            || value.startsWith("like comment") || value.startsWith("more options");
    }
    private static boolean sameLocation(Node a, Node b) {
        return Math.abs(a.cx() - b.cx()) <= 8 && Math.abs(a.cy() - b.cy()) <= 8
            || ((a.contains(b) || b.contains(a)) && Math.abs(a.top - b.top) <= 8
                && Math.abs(a.bottom - b.bottom) <= 8);
    }
    private static void addDistinct(List<Node> nodes, Node n) {
        for (Node old : nodes) if (sameLocation(old, n)) return;
        nodes.add(n);
    }
    private static void addPiece(List<Piece> pieces, Piece piece) {
        for (Piece old : pieces) {
            if (old.body.equals(piece.body) && (old.date.equals(piece.date)
                || sameLocation(old.source, piece.source))) return;
        }
        pieces.add(piece);
    }
    private static void addEntry(List<Entry> entries, Entry entry) {
        for (Entry old : entries) {
            if (old.key.equals(entry.key) && (sameLocation(old.bodyNode, entry.bodyNode)
                || old.row.contains(entry.row) || entry.row.contains(old.row))) return;
        }
        entries.add(entry);
    }
    private static void addComment(List<Comment> comments, Comment next) {
        for (Comment old : comments) if (sameLocation(old.body, next.body)
            || old.row.contains(next.row) || next.row.contains(old.row)) return;
        comments.add(next);
    }
}
