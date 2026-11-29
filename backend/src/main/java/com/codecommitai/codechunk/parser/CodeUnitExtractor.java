
package com.codecommitai.codechunk.parser;

import java.util.ArrayList;
import java.util.List;

public class CodeUnitExtractor {

    private static final List<String> TYPE_DECLARATIONS = List.of(
            "CLASS",
            "INTERFACE",
            "ENUM",
            "RECORD",
            "ANNOTATION"
    );

    private static final List<String> INDEPENDENT_UNITS = List.of(
            "METHOD",
            "CONSTRUCTOR"
    );

    public List<JavaSourceParser.ParsedCodeUnit> extract(
            List<JavaSourceParser.ParsedCodeUnit> parsedCodeUnits
    ) {

        if (parsedCodeUnits == null || parsedCodeUnits.isEmpty()) {
            return List.of();
        }

        List<JavaSourceParser.ParsedCodeUnit> extractedUnits =
                new ArrayList<>();

        for (JavaSourceParser.ParsedCodeUnit codeUnit : parsedCodeUnits) {

            if (codeUnit == null) {
                continue;
            }

            if (TYPE_DECLARATIONS.contains(codeUnit.chunkType())) {

                extractedUnits.add(
                        new JavaSourceParser.ParsedCodeUnit(
                                "TYPE_CONTEXT",
                                codeUnit.symbolName(),
                                codeUnit.parentSymbol(),
                                codeUnit.startLine(),
                                codeUnit.endLine(),
                                codeUnit.content(),
                                codeUnit.qualifiedName(),
                                codeUnit.segmentIndex()
                        )
                );

            } else if (INDEPENDENT_UNITS.contains(codeUnit.chunkType())
                    || "TYPE_CONTEXT".equals(codeUnit.chunkType())) {

                extractedUnits.add(codeUnit);
            }
        }

        return List.copyOf(extractedUnits);
    }
}
