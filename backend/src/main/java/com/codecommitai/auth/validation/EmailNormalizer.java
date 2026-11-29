package com.codecommitai.auth.validation;

import java.util.Locale;
import java.util.regex.Pattern;

public final class EmailNormalizer {

    public static final int MAX_LENGTH = 254;

    private static final String ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final String DOMAIN_LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    public static final String FORMAT =
            "(?=[^@]{1,64}@)" + ATOM + "(?:\\." + ATOM + ")*@" + DOMAIN_LABEL + "(?:\\." + DOMAIN_LABEL + "){1,126}";
    private static final Pattern EMAIL = Pattern.compile(FORMAT);
    private static final Pattern SURROUNDING_WHITESPACE = Pattern.compile("(?U)\\A\\s++|(?<!\\s)\\s++\\z");

    private EmailNormalizer() {
    }

    /** Prepare request input for field validation. Invalid input is retained for validation. */
    public static String canonicalize(String email) {
        if (email == null) {
            return null;
        }
        String stripped = SURROUNDING_WHITESPACE.matcher(email).replaceAll("");
        // Keep non-ASCII characters visible to validation, even when lowercasing could turn them into ASCII.
        return stripped.chars().allMatch(character -> character <= 127)
                ? stripped.toLowerCase(Locale.ROOT)
                : stripped;
    }

    /** Normalize and validate when called outside Bean Validation. */
    public static String normalize(String email) {
        String normalized = canonicalize(email);
        if (normalized == null || normalized.length() > MAX_LENGTH || !EMAIL.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Enter a valid email address of at most 254 characters");
        }
        return normalized;
    }
}
