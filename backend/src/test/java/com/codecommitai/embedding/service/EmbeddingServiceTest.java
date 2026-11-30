package com.codecommitai.embedding.service;

import com.codecommitai.codechunk.entity.CodeChunk;
import com.codecommitai.embedding.provider.EmbeddingProvider;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmbeddingServiceTest {
    private final EmbeddingProvider provider = mock();
    private final EmbeddingService service = new EmbeddingService(null, null, provider, null, null, null);

    private List<CodeChunk> chunks(int count) {
        var file = new RepositoryFile();
        file.setPath("Fixture.java");
        file.setContent("class Fixture {}");
        return IntStream.range(0, count).mapToObj(i -> {
            var c = new CodeChunk();
            c.setRepositoryFile(file);
            c.setContent("class Type" + i + " {}");
            return c;
        }).toList();
    }

    private void configure() {
        when(provider.getDimensions()).thenReturn(1536);
        when(provider.getModelName()).thenReturn("fixture");
    }

    @Test void preparesOrderedVectorsAcrossBatchBoundaries() {
        configure();
        var chunks = chunks(101);
        when(provider.generateEmbeddings(anyList())).thenAnswer(i -> i.<List<String>>getArgument(0).stream().map(s -> {
            float[] vector = new float[1536];
            vector[0] = s.hashCode();
            return vector;
        }).toList());
        var embeddings = service.prepare(chunks);
        assertEquals(101, embeddings.size());
        for (int i = 0; i < embeddings.size(); i++) {
            assertSame(chunks.get(i), embeddings.get(i).getCodeChunk());
            assertEquals((float) chunks.get(i).getContent().hashCode(), embeddings.get(i).getEmbedding()[0]);
            assertEquals("fixture", embeddings.get(i).getModel());
        }
        verify(provider, times(2)).generateEmbeddings(anyList());
    }
    @Test void rejectsStorageDimensionMismatchBeforeCallingProvider() {
        when(provider.getDimensions()).thenReturn(768);
        when(provider.getModelName()).thenReturn("fixture");
        assertThrows(IllegalStateException.class, () -> service.prepare(chunks(1)));
        verify(provider, never()).generateEmbeddings(anyList());
    }
    @Test void rejectsMissingVectors() {
        configure();
        when(provider.generateEmbeddings(anyList())).thenReturn(List.of());
        assertThrows(IllegalStateException.class, () -> service.prepare(chunks(1)));
    }
    @Test void rejectsUnsearchableVectors() {
        configure();
        float[] invalid = new float[1536];
        invalid[3] = Float.NaN;
        for (float[] vector : List.of(new float[12], new float[1536], invalid)) {
            when(provider.generateEmbeddings(anyList())).thenReturn(List.of(vector));
            assertThrows(IllegalStateException.class, () -> service.prepare(chunks(1)));
        }
    }
    @Test void emptyFileRequiresNoEmbeddingCall() {
        assertTrue(service.prepare(List.of()).isEmpty());
        verifyNoInteractions(provider);
    }
}
