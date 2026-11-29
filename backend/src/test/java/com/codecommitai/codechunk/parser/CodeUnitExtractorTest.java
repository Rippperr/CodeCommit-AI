
package com.codecommitai.codechunk.parser;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CodeUnitExtractorTest {

    private CodeUnitExtractor codeUnitExtractor;

    @BeforeEach
    void setUp() {
        codeUnitExtractor = new CodeUnitExtractor();
    }

    @Test
    void extract_shouldKeepTypeContextMethodsAndConstructors() {

        List<JavaSourceParser.ParsedCodeUnit> parsedUnits = List.of(
                new JavaSourceParser.ParsedCodeUnit(
                        "CLASS", "PaymentService", null,
                        1, 20, "class PaymentService {}"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD", "processPayment", "PaymentService",
                        3, 8, "void processPayment() {}"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "CONSTRUCTOR", "PaymentService", "PaymentService",
                        2, 2, "PaymentService() {}"
                )
        );

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitExtractor.extract(parsedUnits);

        assertEquals(3, result.size());

        assertTrue(result.stream().anyMatch(unit ->
                unit.chunkType().equals("TYPE_CONTEXT")
        ));

        assertTrue(result.stream().anyMatch(unit ->
                unit.chunkType().equals("METHOD")
        ));

        assertTrue(result.stream().anyMatch(unit ->
                unit.chunkType().equals("CONSTRUCTOR")
        ));
    }

    @Test
    void extract_shouldConvertClassToTypeContextWhenMethodsExist() {

        List<JavaSourceParser.ParsedCodeUnit> parsedUnits = List.of(
                new JavaSourceParser.ParsedCodeUnit(
                        "CLASS", "PaymentService", null,
                        1, 20, "class PaymentService {}",
                        "com.example.PaymentService"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD", "processPayment",
                        "com.example.PaymentService",
                        3, 8, "void processPayment() {}",
                        "com.example.PaymentService.processPayment()"
                )
        );

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitExtractor.extract(parsedUnits);

        assertEquals(2, result.size());

        assertEquals("TYPE_CONTEXT", result.get(0).chunkType());
        assertEquals("METHOD", result.get(1).chunkType());
    }

    @Test
    void extract_shouldRetainTypeWithoutMethods() {

        JavaSourceParser.ParsedCodeUnit classUnit =
                new JavaSourceParser.ParsedCodeUnit(
                        "CLASS", "PaymentService", null,
                        1, 5, "class PaymentService {}",
                        "com.example.PaymentService"
                );

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitExtractor.extract(List.of(classUnit));

        assertEquals(1, result.size());
        assertEquals("TYPE_CONTEXT", result.get(0).chunkType());
    }

    @Test
    void extract_shouldReturnEmptyListForEmptyInput() {

        assertTrue(
                codeUnitExtractor.extract(List.of()).isEmpty()
        );
    }

    @Test
    void extract_shouldReturnEmptyListForNullInput() {

        assertTrue(
                codeUnitExtractor.extract(null).isEmpty()
        );
    }

    @Test
    void extract_shouldHandleMultipleClassesIndependently() {

        List<JavaSourceParser.ParsedCodeUnit> parsedUnits = List.of(
                new JavaSourceParser.ParsedCodeUnit(
                        "CLASS", "PaymentService", null,
                        1, 5, "class PaymentService {}",
                        "com.example.PaymentService"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD", "processPayment", "PaymentService",
                        2, 3, "void processPayment() {}",
                        "com.example.PaymentService.processPayment()"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "CLASS", "RefundService", null,
                        7, 12, "class RefundService {}",
                        "com.example.RefundService"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD", "processRefund", "RefundService",
                        8, 9, "void processRefund() {}",
                        "com.example.RefundService.processRefund()"
                )
        );

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitExtractor.extract(parsedUnits);

        assertEquals(4, result.size());

        assertEquals(
                2,
                result.stream()
                        .filter(unit -> unit.chunkType().equals("TYPE_CONTEXT"))
                        .count()
        );

        assertEquals(
                2,
                result.stream()
                        .filter(unit -> unit.chunkType().equals("METHOD"))
                        .count()
        );
    }

    @Test
    void extract_shouldHandleNestedTypesUsingQualifiedNames() {

        List<JavaSourceParser.ParsedCodeUnit> parsedUnits = List.of(
                new JavaSourceParser.ParsedCodeUnit(
                        "CLASS", "PaymentService", null,
                        1, 10, "class PaymentService {}",
                        "com.example.PaymentService"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD", "processPayment",
                        "com.example.PaymentService",
                        2, 3, "void processPayment() {}",
                        "com.example.PaymentService.processPayment()"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "CLASS", "Validator",
                        "com.example.PaymentService",
                        5, 9, "class Validator {}",
                        "com.example.PaymentService.Validator"
                ),
                new JavaSourceParser.ParsedCodeUnit(
                        "METHOD", "validate",
                        "com.example.PaymentService.Validator",
                        6, 7, "void validate() {}",
                        "com.example.PaymentService.Validator.validate()"
                )
        );

        List<JavaSourceParser.ParsedCodeUnit> result =
                codeUnitExtractor.extract(parsedUnits);

        assertEquals(4, result.size());

        assertTrue(result.stream().anyMatch(unit ->
                unit.chunkType().equals("TYPE_CONTEXT")
                        && unit.qualifiedName().equals(
                                "com.example.PaymentService"
                        )
        ));

        assertTrue(result.stream().anyMatch(unit ->
                unit.chunkType().equals("TYPE_CONTEXT")
                        && unit.qualifiedName().equals(
                                "com.example.PaymentService.Validator"
                        )
        ));

        assertTrue(result.stream().anyMatch(unit ->
                unit.qualifiedName().equals(
                        "com.example.PaymentService.processPayment()"
                )
        ));

        assertTrue(result.stream().anyMatch(unit ->
                unit.qualifiedName().equals(
                        "com.example.PaymentService.Validator.validate()"
                )
        ));
    }
}
