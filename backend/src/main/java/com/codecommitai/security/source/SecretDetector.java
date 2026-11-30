package com.codecommitai.security.source;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Local signatures only. Results contain categories and never retain input or matches. */
public final class SecretDetector {
    public enum Category { PRIVATE_KEY, GITHUB_TOKEN, AWS_ACCESS_KEY, GOOGLE_API_KEY, CONNECTION_CREDENTIAL,
        CREDENTIAL_ASSIGNMENT, BEARER, JWT }

    private static final Pattern PRIVATE_KEY = Pattern.compile("-----BEGIN (?:[A-Z0-9]++ ){0,4}PRIVATE KEY-----");
    private static final Pattern GITHUB = Pattern.compile("\\b(?:gh[pousr]_[A-Za-z0-9]{30,255}|github_pat_[A-Za-z0-9_]{30,255})");
    private static final Pattern AWS = Pattern.compile("\\b(?:AKIA|ASIA)[A-Z0-9]{16}\\b");
    private static final Pattern GOOGLE = Pattern.compile("\\bAIza[A-Za-z0-9_-]{35}\\b");
    private static final Pattern JWT = Pattern.compile("\\beyJ[A-Za-z0-9_-]{4,1024}\\.[A-Za-z0-9_-]{4,8192}\\.[A-Za-z0-9_-]{8,2048}");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bBearer[ \\t]+([A-Za-z0-9_./+=~-]{16,256})");
    private static final Pattern AUTHORIZATION_HEADER = Pattern.compile(
            "(?i)\\bAuthorization[ \\t]*:[ \\t]*Bearer[ \\t]+([A-Za-z0-9_./+=~-]{4,256})");
    private static final Pattern CONNECTION = Pattern.compile(
            "(?i)\\b(?:https?|postgres(?:ql)?|mysql|mariadb|mongodb(?:\\+srv)?|redis(?:s)?|amqps?|ftp)://"
                    + "[^\\s/@]{0,128}:([^\\s/@]{1,256})@");
    private static final String KEY = "(?:[\\w.-]{0,128}[._-])?(?:password|passwd|pwd|(?:api|secret|access)[_-]?key"
            + "|(?:access|auth|github|refresh)[_-]?token|client[_-]?secret|aws[_-]?secret[_-]?access[_-]?key)";
    private static final Pattern QUOTED = Pattern.compile(
            "(?i)\\b" + KEY + "[\"']?[ \\t]*+[=:]\\s{0,32}(\"[^\"\\r\\n]*+\"?|'[^'\\r\\n]*+'?)");
    private static final Pattern PROPERTY = Pattern.compile(
            "(?im)^[ \\t]*+" + KEY + "[ \\t]*+[=:][ \\t]*+"
                    + "([^ \\t\\r\\n\"';]{256}|[^ \\t\\r\\n\"';]{1,255}(?=$|[ \\t]))");
    private static final Pattern DOTTED_PROPERTY = Pattern.compile(
            "(?im)^[ \\t]*+(?=[\\w.-]{0,128}\\.)" + KEY + "[ \\t]*+=[ \\t]*+"
                    + "([^ \\t\\r\\n\"']{1,256})");
    private static final Pattern ENVIRONMENT = Pattern.compile(
            "\\$\\{[A-Za-z_][A-Za-z0-9_]*(?::)?}|\\$[A-Z_][A-Z0-9_]*|\\{\\{[A-Z_][A-Z0-9_]*}}");
    private static final Pattern ENV_ACCESS = Pattern.compile(
            "(?:process\\.env|import\\.meta\\.env)\\.[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern PROPERTY_TAIL = Pattern.compile("[ \\t]*(?:#[^\\r\\n]*)?(?=\\r?\\n|$)");
    private static final Pattern PROPERTIES_FILE_TAIL = Pattern.compile("[ \\t]*(?=\\r?\\n|$)");
    private static final Pattern QUOTED_CONTINUATION = Pattern.compile("[ \\t]*[+.?]");
    private static final Set<String> PLACEHOLDERS = Set.of("placeholder", "changeme", "change-me", "replace-me",
            "your-password", "your-api-key", "your-token", "<password>", "<api-key>", "<token>", "<access-token>");
    private static final Set<String> NON_STRING_VALUES = Set.of("null", "true", "false");

    private SecretDetector() {}

    public static Set<Category> detect(String text) {
        var found = EnumSet.noneOf(Category.class);
        if (PRIVATE_KEY.matcher(text).find()) found.add(Category.PRIVATE_KEY);
        if (GITHUB.matcher(text).find()) found.add(Category.GITHUB_TOKEN);
        if (AWS.matcher(text).find()) found.add(Category.AWS_ACCESS_KEY);
        if (GOOGLE.matcher(text).find()) found.add(Category.GOOGLE_API_KEY);
        if (JWT.matcher(text).find()) found.add(Category.JWT);
        if (hasLiteral(CONNECTION, text)) found.add(Category.CONNECTION_CREDENTIAL);
        if (hasLiteral(BEARER, text) || hasLiteral(AUTHORIZATION_HEADER, text)) found.add(Category.BEARER);
        if (hasLiteral(QUOTED, text) || hasLiteral(DOTTED_PROPERTY, text) || hasLiteral(PROPERTY, text)) {
            found.add(Category.CREDENTIAL_ASSIGNMENT);
        }
        return Set.copyOf(found);
    }

    private static boolean hasLiteral(Pattern pattern, String text) {
        var matches = pattern.matcher(text);
        while (matches.find()) {
            int start = matches.start(1);
            int end = matches.end(1);
            if (pattern == QUOTED) {
                char quote = text.charAt(start++);
                if (start == end || text.charAt(--end) != quote) return true;
            }
            if (end - start >= 256) return true;
            String value = text.substring(start, end).strip();
            String normalized = value.toLowerCase(Locale.ROOT);
            boolean placeholder = value.isEmpty() || PLACEHOLDERS.contains(normalized)
                    || ENVIRONMENT.matcher(value).matches();
            if (pattern == PROPERTY || pattern == DOTTED_PROPERTY) {
                Pattern tail = pattern == PROPERTY ? PROPERTY_TAIL : PROPERTIES_FILE_TAIL;
                placeholder = (placeholder || ENV_ACCESS.matcher(value).matches() || NON_STRING_VALUES.contains(normalized))
                        && tail.matcher(text).region(end, text.length()).lookingAt();
            } else if (pattern == QUOTED) {
                placeholder = placeholder && !QUOTED_CONTINUATION.matcher(text)
                        .region(matches.end(), text.length()).lookingAt();
            }
            if (!placeholder) return true;
        }
        return false;
    }
}
