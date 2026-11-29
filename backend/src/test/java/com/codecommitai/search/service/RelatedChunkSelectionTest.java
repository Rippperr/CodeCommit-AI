package com.codecommitai.search.service;

import com.codecommitai.ai.dto.SourceReference;
import com.codecommitai.ai.service.CodebasePromptBuilder;
import com.codecommitai.search.dto.SearchResult;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RelatedChunkSelectionTest extends PostgresIntegrationTest {
    @Autowired private RelatedChunkService service;
    @Autowired private CodebasePromptBuilder builder;

    @ParameterizedTest
    @ValueSource(strings = {"METHOD", "CONSTRUCTOR"})
    void splitCallableUsesFullSignatureAndImmediateOwner(String kind) {
        UUID repo = newRepository();
        String path = "Outer.java";
        UUID file = file(repo, path);
        String owner = "demo.Outer.Inner";
        String member = owner + ("METHOD".equals(kind) ? ".apply" : ".Inner");
        chunk(file, 0, "TYPE_CONTEXT", "demo.Outer", null, 0, "class Outer {");
        chunk(file, 1, "TYPE_CONTEXT", owner, "demo.Outer", 0, "class Inner {");
        chunk(file, 2, kind, member + "(int)", owner, 0, "begin int");
        chunk(file, 3, kind, member + "(String)", owner, 0, "begin String");
        chunk(file, 4, kind, member + "(int)", owner, 1, "middle int");
        chunk(file, 5, kind, member + "(String)", owner, 2, "end String");
        chunk(file, 6, kind, member + "(int)", owner, 2, "end int");
        chunk(file, 7, kind, member + "(int)", owner, 3, "distant segment");
        chunk(file, 8, "TYPE_CONTEXT", owner, "demo.Outer", 1, "later type context");

        for (UUID other : List.of(file(newRepository(), path), file(repo, "Other.java"))) {
            chunk(other, 1, "TYPE_CONTEXT", owner, "demo.Outer", 0, "foreign context");
            chunk(other, 2, kind, member + "(int)", owner, 0, "foreign body");
        }

        var original = hit(path, 4, "middle int");
        var expanded = service.expand(repo, List.of(original));
        assertEquals(List.of("middle int", "begin int", "end int", "class Inner {"),
                expanded.stream().map(SearchResult::content).toList());
        assertSame(original, expanded.getFirst());
        assertEquals(expanded, service.expand(repo, List.of(original)));
        // Under the three-per-file cap the callable continuations win over the earlier type header.
        assertEquals(List.of(new SourceReference(path, 5, 5, "S1"),
                        new SourceReference(path, 3, 3, "S2"), new SourceReference(path, 7, 7, "S3")),
                builder.buildPrompt("Explain", expanded).sources());

        assertEquals(List.of("class Inner {", "later type context", "class Outer {"),
                service.expand(repo, List.of(hit(path, 1, "class Inner {"))).stream().map(SearchResult::content).toList());
    }

    @Test
    void fixedSizeJavaFallbackKeepsOnlyImmediatePositionalNeighbors() {
        UUID repo = newRepository();
        UUID file = file(repo, "Fallback.java");
        for (int i = 0; i < 5; i++) {
            chunk(file, i, null, null, null, 0, "line " + i);
        }
        var original = hit("Fallback.java", 2, "line 2");
        assertEquals(List.of("line 2", "line 1", "line 3"), service.expand(repo, List.of(original))
                .stream().map(SearchResult::content).toList());
        var stale = hit("Fallback.java", 2, "old content");
        assertEquals(List.of(stale), service.expand(repo, List.of(stale)));
    }

    private UUID file(UUID repo, String path) {
        UUID id = UUID.randomUUID();
        db.update("insert into repository_files(id,repository_id,path,file_name) values (?,?,?,?)", id, repo, path, path);
        return id;
    }

    private void chunk(UUID file, int index, String kind, String name, String parent, int segment, String content) {
        db.update("""
                insert into code_chunks(repository_file_id,chunk_index,start_line,end_line,content,
                                        chunk_type,qualified_name,parent_symbol,segment_index)
                values (?,?,?,?,?,?,?,?,?)
                """, file, index, index + 1, index + 1, content, kind, name, parent, segment);
    }

    private SearchResult hit(String path, int index, String content) {
        return new SearchResult(path, path, index, index + 1, index + 1, content, 1.0, 1.0, null);
    }
}
