package com.codecommitai.auth.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EmailNormalizerTest {

    @Test
    void stripsUnicodeWhitespaceAndPreservesDotsAndPlusTagsAcrossLocales() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("i.name+tag@example.com", EmailNormalizer.normalize("\u00a0\tI.Name+TAG@EXAMPLE.COM\n"));
        } finally {
            Locale.setDefault(original);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "a b@example.com", "a..b@example.com", "a@example",
            "a@-example.com", "a@example..com", "a@@example.com", "\u212A@example.com"})
    void rejectsInvalidAddresses(String email) {
        assertThrows(IllegalArgumentException.class, () -> EmailNormalizer.normalize(email));
    }

    @Test
    void capsNormalizedAddressAt254Characters() {
        String label = "b".repeat(63);
        String email = "a@" + label + "." + label + "." + label + "." + "c".repeat(60);
        assertEquals(254, email.length());
        assertEquals(email, EmailNormalizer.normalize(" " + email + " "));
        assertThrows(IllegalArgumentException.class, () -> EmailNormalizer.normalize(email + "c"));
    }
}
