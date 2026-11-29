package com.codecommitai.embedding.provider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Explicitly selected, opted-in provider check. No Spring context or database. */
@EnabledIfEnvironmentVariable(named = "CODECOMMIT_LIVE_GEMINI_SMOKE", matches = "true")
class LiveEmbeddingSmokeIT {
    @Test void embedsSyntheticText() {
        var provider = new GeminiEmbeddingProvider(System.getenv("GEMINI_API_KEY"),
                System.getenv("GEMINI_EMBEDDING_MODEL"), 1536);
        assertEquals(1536, provider.generateEmbedding("class Example {}").length);
    }
}
