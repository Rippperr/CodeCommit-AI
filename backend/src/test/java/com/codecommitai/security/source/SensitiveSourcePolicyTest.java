package com.codecommitai.security.source;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class SensitiveSourcePolicyTest {
    @ParameterizedTest
    @ValueSource(strings = {".env", "nested/.Env.template", "foo\\.AWS\\credentials", ".ssh/id_ed25519",
            "certs/server.P12", "keys/private.pem", "state/prod.tfstate.backup", "nested/dev-service-account.json",
            ".npmrc", ".netrc", ".pypirc", ".git-credentials", ".docker/config.json", ".config/gcloud/auth.json"})
    void excludesCredentialPaths(String path) {
        assertEquals(SensitiveSourcePolicy.PathDecision.EXCLUDED_SENSITIVE_PATH, SensitiveSourcePolicy.pathDecision(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../info.java", "dir/../info.java", "dir//info.js", "/etc/info", "C:\\config.json",
            "dir/ /script.ts", "dir/info.java "})
    void rejectsAmbiguousPaths(String path) {
        assertEquals(SensitiveSourcePolicy.PathDecision.EXCLUDED_MALFORMED_PATH, SensitiveSourcePolicy.pathDecision(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"src/main/App.java", "src/app.ts", "src/app.js", "application.yml", "application.properties",
            "config.json", "package.json", "dir/file with spaces.ts"})
    void ordinarySourceAndConfigurationRemainEligible(String path) {
        assertTrue(SensitiveSourcePolicy.allowedPath(path));
    }

    @Test
    void httpRejectsEncodedAliasesAndBackslashes() {
        assertFalse(SensitiveSourcePolicy.allowedHttpPath("src/%2e%2e/file.java"));
        assertFalse(SensitiveSourcePolicy.allowedHttpPath("src\\Main.java"));
        assertTrue(SensitiveSourcePolicy.allowedPath("src/file%20.txt"));
        assertTrue(SensitiveSourcePolicy.allowedHttpPath("src/file 20.txt"));
    }

    @Test
    void boundedSourceRejectsUnscannedRemaindersAndMultibyteOverflow() {
        assertTrue(SensitiveSourcePolicy.safeSource("One.txt", "x".repeat(SensitiveSourcePolicy.MAX_SOURCE_BYTES)));
        assertFalse(SensitiveSourcePolicy.safeSource("One.txt", "x".repeat(SensitiveSourcePolicy.MAX_SOURCE_BYTES) + "z"));
        assertFalse(SensitiveSourcePolicy.safeSource("One.txt", "é".repeat(SensitiveSourcePolicy.MAX_SOURCE_BYTES / 2 + 1)));
        assertFalse(SensitiveSourcePolicy.safeSource("One.txt", null));
    }

    @Test
    void rejectsUnpairedSurrogatesAndPreservesSupplementaryCharacters() {
        String unpairedHigh = String.valueOf((char) 0xD800);
        String unpairedLow = String.valueOf((char) 0xDC00);
        for (String malformed : new String[]{unpairedHigh, unpairedLow, unpairedHigh + "a"}) {
            assertFalse(SensitiveSourcePolicy.safeText(malformed));
            assertEquals(SensitiveSourcePolicy.PathDecision.EXCLUDED_MALFORMED_PATH,
                    SensitiveSourcePolicy.pathDecision("src/" + malformed + ".java"));
        }
        String supplementary = Character.toString(0x1F600);
        assertTrue(SensitiveSourcePolicy.safeSource("src/" + supplementary + ".java", supplementary));
    }
}
