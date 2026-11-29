
package com.codecommitai.codechunk.parser;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CodeUnitSplitterTest {

    private CodeUnitSplitter codeUnitSplitter;

    @BeforeEach
    void setUp() {
        codeUnitSplitter = new CodeUnitSplitter(100, 10);
    }

    @Test
    void split_shouldKeepSmallCodeUnitIntact() {

        JavaSourceParser.ParsedCodeUnit codeUnit =
                createCodeUnit(50);

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(codeUnit);

        assertEquals(1, result.size());
        assertEquals(codeUnit, result.get(0));
        assertEquals(0, result.get(0).segmentIndex());
    }

    @Test
    void split_shouldSplitLargeCodeUnit() {

        JavaSourceParser.ParsedCodeUnit codeUnit =
                createCodeUnit(220);

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(codeUnit);

        assertEquals(3, result.size());

        assertEquals(100, result.get(0).content().lines().count());
        assertEquals(100, result.get(1).content().lines().count());
        assertEquals(40, result.get(2).content().lines().count());
    }

    @Test
    void split_shouldPreserveOverlapBetweenChunks() {

        JavaSourceParser.ParsedCodeUnit codeUnit =
                createCodeUnit(220);

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(codeUnit);

        assertTrue(result.get(0).content().contains("line-91"));
        assertTrue(result.get(1).content().contains("line-91"));

        assertTrue(result.get(1).content().contains("line-181"));
        assertTrue(result.get(2).content().contains("line-181"));
    }

    @Test
    void split_shouldPreserveOriginalLineNumbers() {

        JavaSourceParser.ParsedCodeUnit codeUnit =
                createCodeUnit(220);

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(codeUnit);

        assertEquals(10, result.get(0).startLine());
        assertEquals(109, result.get(0).endLine());

        assertEquals(100, result.get(1).startLine());
        assertEquals(199, result.get(1).endLine());

        assertEquals(190, result.get(2).startLine());
        assertEquals(229, result.get(2).endLine());
    }

    @Test
    void split_shouldPreserveSymbolMetadata() {

        JavaSourceParser.ParsedCodeUnit codeUnit =
                createCodeUnit(220);

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(codeUnit);

        for (JavaSourceParser.ParsedCodeUnit chunk : result) {

            assertEquals("METHOD", chunk.chunkType());
            assertEquals("processPayment", chunk.symbolName());

            assertEquals(
                    "com.example.PaymentService",
                    chunk.parentSymbol()
            );

            assertEquals(
                    "com.example.PaymentService.processPayment()",
                    chunk.qualifiedName()
            );
        }
    }

    @Test
    void split_shouldAssignSequentialSegmentIndexes() {

        JavaSourceParser.ParsedCodeUnit codeUnit =
                createCodeUnit(220);

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(codeUnit);

        assertEquals(0, result.get(0).segmentIndex());
        assertEquals(1, result.get(1).segmentIndex());
        assertEquals(2, result.get(2).segmentIndex());
    }

    @Test
    void split_shouldReturnEmptyListForNullInput() {

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(null);

        assertTrue(result.isEmpty());
    }

    @Test
    void split_shouldReturnEmptyListForBlankContent() {

        JavaSourceParser.ParsedCodeUnit codeUnit =
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD",
                        "processPayment",
                        "com.example.PaymentService",
                        10,
                        10,
                        "   ",
                        "com.example.PaymentService.processPayment()"
                );

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitSplitter.split(codeUnit);

        assertTrue(result.isEmpty());
    }

    @Test
    void constructor_shouldRejectInvalidChunkSize() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new CodeUnitSplitter(0, 10)
        );
    }

    @Test
    void constructor_shouldRejectInvalidOverlap() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new CodeUnitSplitter(100, 100)
        );
    }

    private JavaSourceParser.ParsedCodeUnit createCodeUnit(
            int lineCount
    ) {

        StringBuilder content = new StringBuilder();

        for (int i = 1; i <= lineCount; i++) {
            content.append("line-").append(i);

            if (i < lineCount) {
                content.append(System.lineSeparator());
            }
        }

        return new JavaSourceParser.ParsedCodeUnit(
                "METHOD",
                "processPayment",
                "com.example.PaymentService",
                10,
                9 + lineCount,
                content.toString(),
                "com.example.PaymentService.processPayment()"
        );
    }
}
