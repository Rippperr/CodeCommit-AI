package com.codecommitai.ai.provider;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.*;

class GeminiTextGenerationProtectionTest {
    @Test
    void rejectsActualProviderInputWithNoPromptOrCredentialLogging() {
        var provider = new GeminiTextGenerationProvider("nonfunctional-fixture-configuration", "fixture-model");
        var logger = (Logger) LoggerFactory.getLogger(GeminiTextGenerationProvider.class);
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        logger.addAppender(capture);
        try {
            String prompt = "Complete test prompt\npassword=\"nonfunctional-fixture-value\"";
            var failure = assertThrows(IllegalStateException.class, () -> provider.generateText(prompt));
            assertEquals("Provider text rejected by sensitive content policy", failure.getMessage());
            assertTrue(capture.list.isEmpty());
        } finally {
            logger.detachAppender(capture);
            capture.stop();
        }
    }
}
