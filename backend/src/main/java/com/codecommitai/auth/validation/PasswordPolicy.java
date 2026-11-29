package com.codecommitai.auth.validation;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {

    public static final String VALIDATION_MESSAGE =
            "Password must contain at least 15 Unicode characters, fit within 72 UTF-8 bytes, "
                    + "and contain non-whitespace text without NUL or malformed Unicode";

    private static final int MIN_CODE_POINTS = 15;
    private static final int MAX_UTF8_BYTES = 72;

    private PasswordPolicy() {
    }

    public static boolean isValid(String password) {
        return isValidCredentialInput(password)
                && password.codePointCount(0, password.length()) >= MIN_CODE_POINTS
                && password.codePoints().anyMatch(point -> !Character.isWhitespace(point) && !Character.isSpaceChar(point));
    }

    public static boolean isValidCredentialInput(String password) {
        return password != null
                && !password.isEmpty()
                && password.length() <= MAX_UTF8_BYTES
                && password.indexOf('\0') < 0
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= MAX_UTF8_BYTES;
    }
}
