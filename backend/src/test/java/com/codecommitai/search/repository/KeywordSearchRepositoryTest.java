
package com.codecommitai.search.repository;

import org.junit.jupiter.api.Test;
import com.codecommitai.search.service.HybridSearchService;
import org.springframework.beans.factory.annotation.Autowired;
import com.codecommitai.support.PostgresIntegrationTest;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class KeywordSearchRepositoryTest extends PostgresIntegrationTest {

    private UUID repositoryId;

    @org.junit.jupiter.api.BeforeEach
    void seed() {
        repositoryId = newRepository();
        seedSearchFile(repositoryId, "Included.java");
        seedSearchFile(newRepository(), "Foreign.java");
    }

    @Autowired
    private KeywordSearchRepository keywordSearchRepository;

    @Autowired private HybridSearchService hybrid;

    private void declaration(UUID repo, String path, String symbol, String qualifiedName) {
        UUID file = seedSearchFile(repo, path);
        db.update("update code_chunks set chunk_type='METHOD', symbol_name=?, qualified_name=? where repository_file_id=?",
                symbol, qualifiedName, file);
    }

    @Test
    void overloadLookupUsesDeclarationMetadataBeforeLimitAndSurvivesHybridMerge() {
        declaration(repositoryId, "A.java", "parse", "demo.Parser.parse(int)");
        declaration(repositoryId, "Z.java", "parse", "demo.Parser.parse(java.lang.String,int[])");
        declaration(newRepository(), "Foreign.java", "parse", "demo.Parser.parse(java.lang.String,int[])");

        for (String query : List.of("parse(java.lang.String, int...)", "Parser.parse(java.lang.String,int[])",
                "demo.Parser.parse(java.lang.String,int[])")) {
            var only = keywordSearchRepository.search(repositoryId, query, 1).getFirst();
            assertEquals("Z.java", only.getFilePath());
            assertTrue(only.getExactSymbolMatch());
            // Include both overloads in both candidate lists to exercise the merge.
            var ranked = hybrid.search(repositoryId, query, 10).getFirst();
            assertEquals("Z.java", ranked.filePath());
            assertTrue(ranked.exactSymbolMatch());
            assertNotNull(ranked.semanticScore());
        }
        for (String query : List.of("parse", "Parser.parse", "demo.Parser.parse")) {
            var matches = keywordSearchRepository.search(repositoryId, query, 10);
            assertEquals(List.of("A.java", "Z.java"), matches.stream().filter(KeywordSearchProjection::getExactSymbolMatch)
                    .map(KeywordSearchProjection::getFilePath).toList());
        }
    }

    @Test
    void underscoreIsLiteralAcrossSourcePathAndStructuralMetadata() {
        declaration(repositoryId, "Z.java", "read_user", "demo.Users.read_user()");
        declaration(repositoryId, "readXuser.java", "readXuser", "demo.Users.readXuser()");
        UUID literal = seedSearchFile(repositoryId, "legacy.txt");
        db.update("update code_chunks set content='read_user' where repository_file_id=?", literal);
        var results = keywordSearchRepository.search(repositoryId, "read_user", 10);
        assertEquals(List.of("Z.java", "legacy.txt"), results.stream().map(KeywordSearchProjection::getFilePath).toList());
        assertTrue(results.getFirst().getExactSymbolMatch());
        assertFalse(results.getLast().getExactSymbolMatch());
    }

    @Test
    void search_shouldReturnMatchingChunks() {

        var results =
                keywordSearchRepository.search(
                        repositoryId,
                        "user authentication service",
                        10
                );

        assertNotNull(results);

        assertFalse(
                results.isEmpty(),
                "Keyword search should return matching chunks"
        );

        assertTrue(
                results.size() <= 10,
                "Result count must not exceed the requested limit"
        );

        for (KeywordSearchProjection result : results) {
            assertEquals("Included.java", result.getFilePath());
            assertNotNull(result.getFileName());
            assertNotNull(result.getChunkIndex());
            assertNotNull(result.getStartLine());
            assertNotNull(result.getEndLine());
            assertNotNull(result.getContent());
            assertNotNull(result.getRelevanceScore());
        }
    }

    @Test
    void search_shouldRankHigherTokenMatchesFirst() {

        List<KeywordSearchProjection> results =
                keywordSearchRepository.search(
                        repositoryId,
                        "user authentication service",
                        10
                );

        assertFalse(
                results.isEmpty(),
                "Search should return results"
        );

        for (int i = 0; i < results.size() - 1; i++) {

            double currentScore =
                    results.get(i).getRelevanceScore();

            double nextScore =
                    results.get(i + 1).getRelevanceScore();

            assertTrue(
                    currentScore >= nextScore,
                    "Results should be ordered by relevance score"
            );
        }

        assertTrue(
                results.stream().anyMatch(result ->
                        result.getRelevanceScore() > 0.0
                ),
                "Matching results should have a positive relevance score"
        );
    }

    @Test
    void search_shouldGiveNoResultsWhenNoMeaningfulTokenMatches() {

        List<KeywordSearchProjection> results =
                keywordSearchRepository.search(
                        repositoryId,
                        "the and or",
                        10
                );

        assertTrue(
                results.isEmpty(),
                "A query containing only stop words should return no results"
        );
    }
}
