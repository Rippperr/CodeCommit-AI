
package com.codecommitai.codechunk.parser;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class CodeUnitProcessingService {

    private final JavaSourceParser javaSourceParser;
    private final CodeUnitExtractor codeUnitExtractor;
    private final CodeUnitSplitter codeUnitSplitter;

    public CodeUnitProcessingService(
            JavaSourceParser javaSourceParser,
            CodeUnitExtractor codeUnitExtractor,
            CodeUnitSplitter codeUnitSplitter
    ) {
        this.javaSourceParser = javaSourceParser;
        this.codeUnitExtractor = codeUnitExtractor;
        this.codeUnitSplitter = codeUnitSplitter;
    }

    public List<JavaSourceParser.ParsedCodeUnit> process(
            String sourceCode
    ) {

        if (sourceCode == null || sourceCode.isBlank()) {
            return List.of();
        }

        // Stage 1: Parse Java source code.
        List<JavaSourceParser.ParsedCodeUnit> parsedUnits =
                javaSourceParser.parse(sourceCode);

        // Stage 2: Classify source ranges as type contexts or independent callables.
        List<JavaSourceParser.ParsedCodeUnit> extractedUnits =
                codeUnitExtractor.extract(parsedUnits);

        // Stage 3: Split oversized code units.
        List<JavaSourceParser.ParsedCodeUnit> processedUnits =
                new ArrayList<>();

        Map<String, Integer> nextContextSegment = new HashMap<>();
        for (JavaSourceParser.ParsedCodeUnit codeUnit : extractedUnits) {
            if ("TYPE_CONTEXT".equals(codeUnit.chunkType())) {
                int first = nextContextSegment.getOrDefault(codeUnit.qualifiedName(), 0);
                var segments = codeUnitSplitter.split(codeUnit, first);
                processedUnits.addAll(segments);
                nextContextSegment.put(codeUnit.qualifiedName(), first + segments.size());
            } else {
                processedUnits.addAll(codeUnitSplitter.split(codeUnit));
            }
        }

        return List.copyOf(processedUnits);
    }
}
