package com.factsofplay.dungeonrush.engine;

import java.nio.charset.StandardCharsets;

/**
 * The GitHub "new issue" page with the bug report form's fields filled in. GitHub fills an issue form field from a
 * query parameter named as the field's id (docs.github.com, "Creating an issue from a URL query"); the ids are
 * those of .github/ISSUE_TEMPLATE/bug_report.yml. Only these three values are in clear text; the rest of the report
 * is in the encrypted file. Opening the link is the browser's job: the app has no internet permission.
 */
public final class IssueLink {
    private IssueLink() {}

    public static final String NEW_ISSUE = "https://github.com/factsofplay/facts-of-dungeon-rush/issues/new";
    public static final String TEMPLATE = "bug_report.yml";
    /** Each value is cut to this many characters: the URL stays far below what GitHub refuses with 414. */
    static final int MAX_VALUE = 100;

    public static String url(String appVersion, String gameVersion, String device) {
        StringBuilder sb = new StringBuilder(NEW_ISSUE).append("?template=").append(encode(TEMPLATE));
        param(sb, "app-version", appVersion);
        param(sb, "game-version", gameVersion);
        param(sb, "device", device);
        return sb.toString();
    }

    private static void param(StringBuilder sb, String id, String value) {
        if (value == null) return;
        value = value.trim();
        if (value.isEmpty()) return;
        if (value.length() > MAX_VALUE) value = value.substring(0, MAX_VALUE);
        sb.append('&').append(id).append('=').append(encode(value));
    }

    /** Percent-encoding of everything outside RFC 3986's unreserved characters (a space is %20, not '+'). */
    static String encode(String s) {
        StringBuilder sb = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_' || c == '~')
                sb.append((char) c);
            else sb.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                    .append(Character.toUpperCase(Character.forDigit(c & 15, 16)));
        }
        return sb.toString();
    }
}
