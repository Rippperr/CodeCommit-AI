package com.codecommitai.auth.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

class PasswordConfigurationTest {

    @Test
    void configuredEncoderUsesBcryptWithCostTwelve() {
        var encoder = new PasswordConfiguration().passwordEncoder();
        assertInstanceOf(BCryptPasswordEncoder.class, encoder);
        String hash = encoder.encode("  sample passphrase  ");
        assertTrue(hash.matches("\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}"));
        assertTrue(encoder.matches("  sample passphrase  ", hash));
    }
}
