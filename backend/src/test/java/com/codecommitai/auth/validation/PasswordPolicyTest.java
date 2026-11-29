package com.codecommitai.auth.validation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordPolicyTest {

    @Test
    void enforcesMinimumCodePointsAndMaximumUtf8BytesWithoutCharacterCategories() {
        String emoji = Character.toString(0x1f512);
        assertFalse(PasswordPolicy.isValid(emoji.repeat(14)));
        assertTrue(PasswordPolicy.isValid(emoji.repeat(15)));
        assertTrue(PasswordPolicy.isValid(emoji.repeat(18)));
        assertFalse(PasswordPolicy.isValid(emoji.repeat(18) + "a"));
        assertTrue(PasswordPolicy.isValid("a".repeat(72)));
        assertFalse(PasswordPolicy.isValid("a".repeat(73)));
    }

    @Test
    void rejectsMissingBlankNulAndMalformedUnicodePasswords() {
        assertFalse(PasswordPolicy.isValid(null));
        assertFalse(PasswordPolicy.isValid(""));
        assertFalse(PasswordPolicy.isValid(" \t\u00a0".repeat(5)));
        assertFalse(PasswordPolicy.isValid("a".repeat(15) + '\0'));
        assertFalse(PasswordPolicy.isValid("a".repeat(15) + '\uD800'));
        assertFalse(PasswordPolicy.isValid("a".repeat(15) + '\uDC00'));
    }
}
