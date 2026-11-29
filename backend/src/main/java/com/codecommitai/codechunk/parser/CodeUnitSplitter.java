
package com.codecommitai.codechunk.parser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class CodeUnitSplitter {

    private static final int DEFAULT_CHUNK_SIZE = 100;
    private static final int DEFAULT_CHUNK_OVERLAP = 10;

    private final int chunkSize;
    private final int chunkOverlap;

    public CodeUnitSplitter() {
        this(DEFAULT_CHUNK_SIZE, DEFAULT_CHUNK_OVERLAP);
    }

    public CodeUnitSplitter(int chunkSize, int chunkOverlap) {

        if (chunkSize <= 0) {
            throw new IllegalArgumentException(
                    "Chunk size must be greater than zero"
            );
        }

        if (chunkOverlap < 0 || chunkOverlap >= chunkSize) {
            throw new IllegalArgumentException(
                    "Chunk overlap must be between zero and chunk size"
            );
        }

        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    public List<JavaSourceParser.ParsedCodeUnit> split(
            JavaSourceParser.ParsedCodeUnit codeUnit
    ) {
        return split(codeUnit, codeUnit == null ? 0 : codeUnit.segmentIndex());
    }

    List<JavaSourceParser.ParsedCodeUnit> split(
            JavaSourceParser.ParsedCodeUnit codeUnit, int firstSegmentIndex
    ) {
        if (codeUnit == null
                || codeUnit.content() == null
                || codeUnit.content().isBlank()) {
            return List.of();
        }

        String[] lines = codeUnit.content().split("\\r\\n|\\r|\\n", -1);

        if (lines.length <= chunkSize) {
            return List.of(
                    new JavaSourceParser.ParsedCodeUnit(
                            codeUnit.chunkType(),
                            codeUnit.symbolName(),
                            codeUnit.parentSymbol(),
                            codeUnit.startLine(),
                            codeUnit.endLine(),
                            codeUnit.content(),
                            codeUnit.qualifiedName(),
                            firstSegmentIndex
                    )
            );
        }

        List<JavaSourceParser.ParsedCodeUnit> chunks =
                new ArrayList<>();

        int relativeStart = 0;
        int segmentIndex = firstSegmentIndex;

        while (relativeStart < lines.length) {

            int relativeEnd = Math.min(
                    relativeStart + chunkSize,
                    lines.length
            );

            String chunkContent = String.join(
                    "\n",
                    Arrays.copyOfRange(
                            lines,
                            relativeStart,
                            relativeEnd
                    )
            );

            int absoluteStartLine =
                    codeUnit.startLine() + relativeStart;

            int absoluteEndLine =
                    absoluteStartLine
                            + (relativeEnd - relativeStart) - 1;

            chunks.add(
                    new JavaSourceParser.ParsedCodeUnit(
                            codeUnit.chunkType(),
                            codeUnit.symbolName(),
                            codeUnit.parentSymbol(),
                            absoluteStartLine,
                            absoluteEndLine,
                            chunkContent,
                            codeUnit.qualifiedName(),
                            segmentIndex
                    )
            );

            segmentIndex++;

            if (relativeEnd >= lines.length) {
                break;
            }

            relativeStart = relativeEnd - chunkOverlap;
        }

        return List.copyOf(chunks);
    }
}
