
package com.codecommitai.codechunk.service;

import com.codecommitai.codechunk.entity.CodeChunk;
import com.codecommitai.codechunk.parser.CodeUnitExtractor;
import com.codecommitai.codechunk.parser.CodeUnitProcessingService;
import com.codecommitai.codechunk.parser.CodeUnitSplitter;
import com.codecommitai.codechunk.parser.JavaSourceParser;
import com.codecommitai.codechunk.repository.CodeChunkRepository;
import com.codecommitai.repositoryfile.entity.RepositoryFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CodeChunkServiceTest {

    @Mock
    private CodeChunkRepository codeChunkRepository;

    @Mock
    private CodeUnitProcessingService codeUnitProcessingService;

    @InjectMocks
    private CodeChunkService codeChunkService;

    private UUID repositoryFileId;
    private RepositoryFile repositoryFile;

    @BeforeEach
    void setUp() {

        repositoryFileId = UUID.randomUUID();

        repositoryFile = new RepositoryFile();
        repositoryFile.setId(repositoryFileId);
        repositoryFile.setPath("src/main/java/PaymentService.java");
        repositoryFile.setFileName("PaymentService.java");
        repositoryFile.setExtension("java");
        repositoryFile.setContent("""
                package com.example;

                public class PaymentService {

                    public void processPayment() {
                        System.out.println("Payment processed");
                    }
                }
                """);
    }

    @Test
    void chunkFile_shouldUseSyntaxAwareProcessingForJavaFiles() {

        JavaSourceParser.ParsedCodeUnit typeContext =
                new JavaSourceParser.ParsedCodeUnit(
                        "TYPE_CONTEXT",
                        "PaymentService",
                        null,
                        3,
                        8,
                        "class PaymentService {}",
                        "com.example.PaymentService",
                        0
                );

        JavaSourceParser.ParsedCodeUnit method =
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD",
                        "processPayment",
                        "com.example.PaymentService",
                        5,
                        7,
                        "void processPayment() {}",
                        "com.example.PaymentService.processPayment()",
                        0
                );

        when(codeUnitProcessingService.process(repositoryFile.getContent()))
                .thenReturn(List.of(typeContext, method));

        int result = replace(codeChunkService);

        assertEquals(2, result);

        ArgumentCaptor<List<CodeChunk>> captor =
                ArgumentCaptor.forClass(List.class);

        verify(codeChunkRepository).saveAll(captor.capture());

        List<CodeChunk> savedChunks = captor.getValue();

        assertEquals(2, savedChunks.size());

        CodeChunk savedContext = savedChunks.get(0);

        assertEquals("TYPE_CONTEXT", savedContext.getChunkType());
        assertEquals("PaymentService", savedContext.getSymbolName());
        assertEquals(
                "com.example.PaymentService",
                savedContext.getQualifiedName()
        );
        assertEquals(0, savedContext.getSegmentIndex());

        CodeChunk savedMethod = savedChunks.get(1);

        assertEquals("METHOD", savedMethod.getChunkType());
        assertEquals("processPayment", savedMethod.getSymbolName());
        assertEquals(
                "com.example.PaymentService",
                savedMethod.getParentSymbol()
        );
        assertEquals(
                "com.example.PaymentService.processPayment()",
                savedMethod.getQualifiedName()
        );
        assertEquals(0, savedMethod.getSegmentIndex());

        verify(codeUnitProcessingService)
                .process(repositoryFile.getContent());
    }

    @Test
    void chunkFile_shouldUseFixedSizeChunkingForNonJavaFiles() {

        repositoryFile.setPath("src/main/resources/application.yml");
        repositoryFile.setFileName("application.yml");
        repositoryFile.setExtension("yml");

        String content = generateLines(105);
        repositoryFile.setContent(content);

        int result = replace(codeChunkService);

        assertEquals(2, result);

        ArgumentCaptor<List<CodeChunk>> captor =
                ArgumentCaptor.forClass(List.class);

        verify(codeChunkRepository).saveAll(captor.capture());

        List<CodeChunk> savedChunks = captor.getValue();

        assertEquals(2, savedChunks.size());

        assertNull(savedChunks.get(0).getChunkType());
        assertNull(savedChunks.get(0).getQualifiedName());

        assertEquals(1, savedChunks.get(0).getStartLine());
        assertEquals(100, savedChunks.get(0).getEndLine());

        assertEquals(91, savedChunks.get(1).getStartLine());
        assertEquals(105, savedChunks.get(1).getEndLine());

        assertEquals(0, savedChunks.get(0).getSegmentIndex());

        verifyNoInteractions(codeUnitProcessingService);
    }

    @Test
    void chunkFile_shouldFallbackWhenJavaParsingFails() {

        repositoryFile.setContent(generateLines(105));

        when(codeUnitProcessingService.process(repositoryFile.getContent()))
                .thenThrow(
                        new JavaSourceParser.JavaSourceParsingException(
                                "Invalid Java source"
                        )
                );

        int result = replace(codeChunkService);

        assertEquals(2, result);

        ArgumentCaptor<List<CodeChunk>> captor =
                ArgumentCaptor.forClass(List.class);

        verify(codeChunkRepository).saveAll(captor.capture());

        List<CodeChunk> savedChunks = captor.getValue();

        assertEquals(2, savedChunks.size());

        assertNull(savedChunks.get(0).getChunkType());
        assertNull(savedChunks.get(0).getSymbolName());
        assertNull(savedChunks.get(0).getQualifiedName());

        assertEquals(0, savedChunks.get(0).getSegmentIndex());
    }

    @Test
    void chunkFile_shouldFallbackWhenProcessorReturnsNoUnits() {
        when(codeUnitProcessingService.process(repositoryFile.getContent()))
                .thenReturn(List.of());

        assertEquals(1, replace(codeChunkService));
        assertSingleFixedSizeChunk();
    }

    @ParameterizedTest(name = "Real Java parser fallback for {0}")
    @CsvSource({
            "Comments.java, // Documentation only",
            "package-info.java, package com.example;",
            "module-info.java, module com.example {}"
    })
    void chunkFile_shouldPreserveSourceWhenRealParserFindsNoUnits(String filename, String source) {
        repositoryFile.setFileName(filename);
        repositoryFile.setPath(filename);
        repositoryFile.setContent(source);
        CodeUnitProcessingService processor = new CodeUnitProcessingService(
                new JavaSourceParser(), new CodeUnitExtractor(), new CodeUnitSplitter());
        CodeChunkService service = new CodeChunkService(
                codeChunkRepository, processor);

        assertTrue(processor.process(source).isEmpty());
        assertEquals(1, replace(service));
        assertSingleFixedSizeChunk();
    }

    private void assertSingleFixedSizeChunk() {
        ArgumentCaptor<List<CodeChunk>> captor = ArgumentCaptor.forClass(List.class);
        verify(codeChunkRepository).saveAll(captor.capture());
        List<CodeChunk> chunks = captor.getValue();
        assertEquals(1, chunks.size());
        CodeChunk chunk = chunks.get(0);
        List<String> lines = repositoryFile.getContent().lines().toList();
        assertEquals(String.join(System.lineSeparator(), lines), chunk.getContent());
        assertEquals(1, chunk.getStartLine());
        assertEquals(lines.size(), chunk.getEndLine());
        assertEquals(0, chunk.getChunkIndex());
        assertEquals(0, chunk.getSegmentIndex());
        assertNull(chunk.getChunkType());
        assertNull(chunk.getSymbolName());
        assertNull(chunk.getQualifiedName());
        assertNull(chunk.getParentSymbol());
    }

    @Test
    void chunkFile_shouldFallbackWhenUnitsContainOnlyBlankContent() {
        var blankUnit = new JavaSourceParser.ParsedCodeUnit(
                "METHOD", "example", null, 1, 1, " ");
        when(codeUnitProcessingService.process(repositoryFile.getContent()))
                .thenReturn(List.of(blankUnit));

        assertEquals(1, replace(codeChunkService));
        assertSingleFixedSizeChunk();
    }

    @Test
    void chunkFile_shouldPropagateUnexpectedFailureBeforeDeletingExistingChunks() {
        var failure = new IllegalStateException("processing failed");
        when(codeUnitProcessingService.process(repositoryFile.getContent())).thenThrow(failure);

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> replace(codeChunkService)));
        verifyNoInteractions(codeChunkRepository);
    }

    @Test
    void chunkFile_shouldGenerateCandidatesBeforeReplacingExistingChunks() {

        JavaSourceParser.ParsedCodeUnit method =
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD",
                        "processPayment",
                        "com.example.PaymentService",
                        5,
                        7,
                        "void processPayment() {}",
                        "com.example.PaymentService.processPayment()",
                        0
                );

        when(codeUnitProcessingService.process(repositoryFile.getContent()))
                .thenReturn(List.of(method));

        replace(codeChunkService);

        InOrder inOrder = inOrder(codeUnitProcessingService, codeChunkRepository);

        inOrder.verify(codeUnitProcessingService).process(repositoryFile.getContent());

        inOrder.verify(codeChunkRepository)
                .deleteAllByRepositoryFileId(repositoryFileId);

        inOrder.verify(codeChunkRepository).flush();

        inOrder.verify(codeChunkRepository).saveAll(anyList());

        inOrder.verify(codeChunkRepository).flush();
    }

    @Test
    void fixedSizeFallbackSkipsWhitespaceOnlyWindowsBeforeEmbedding() {
        repositoryFile.setContent("\n".repeat(120) + "// retained");
        when(codeUnitProcessingService.process(repositoryFile.getContent())).thenReturn(List.of());
        assertEquals(1, replace(codeChunkService));
        ArgumentCaptor<List<CodeChunk>> captor = ArgumentCaptor.forClass(List.class);
        verify(codeChunkRepository).saveAll(captor.capture());
        CodeChunk chunk = captor.getValue().getFirst();
        assertEquals(0, chunk.getChunkIndex());
        assertEquals(91, chunk.getStartLine());
        assertEquals(121, chunk.getEndLine());
        assertTrue(chunk.getContent().endsWith("// retained"));
    }

    private int replace(CodeChunkService service) {
        var candidates = service.prepare(repositoryFile);
        service.replace(repositoryFile, candidates);
        return candidates.size();
    }

    private String generateLines(int count) {

        StringBuilder content = new StringBuilder();

        for (int i = 1; i <= count; i++) {
            content.append("Line ")
                    .append(i)
                    .append(System.lineSeparator());
        }

        return content.toString();
    }
}
