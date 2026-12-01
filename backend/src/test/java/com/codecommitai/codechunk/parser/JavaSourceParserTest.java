
package com.codecommitai.codechunk.parser;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JavaSourceParserTest {

    private JavaSourceParser javaSourceParser;

    @BeforeEach
    void setUp() {
        javaSourceParser = new JavaSourceParser();
    }

    @Test
    void sharedAstRetainsChunkCoordinatesAndIsFreshForEachConsumer() {
        String source = "class Box {\r\n\tvoid work() {}\r\n}";
        var ast = javaSourceParser.parseCompilationUnit(source);
        var method = ast.getType(0).getMethods().getFirst();
        assertEquals(2, method.getBegin().orElseThrow().column);
        method.setName("mutated");
        var chunk = javaSourceParser.parse(source).stream()
                .filter(unit -> "METHOD".equals(unit.chunkType())).findFirst().orElseThrow();
        assertEquals("Box.work()", chunk.qualifiedName());
        assertEquals(2, chunk.startLine());
        assertEquals(2, chunk.endLine());
        assertEquals("\tvoid work() {}", chunk.content());
    }

    @Test
    void distinguishesOverloadsUsingDeclaredTypesInOrder() {
        String source = """
                package demo;
                class Pay {
                    Pay() {}
                    Pay(String id) {}
                    void pay() {}
                    void pay(int n) {}
                    void pay(String id, int n) {}
                    void pay(java.util.Map < String, java.util.List<Integer[]> > entries, long... ids) {}
                }
                """;
        var units = javaSourceParser.parse(source);
        assertEquals(List.of("demo.Pay.pay()", "demo.Pay.pay(int)", "demo.Pay.pay(String,int)",
                        "demo.Pay.pay(java.util.Map<String,java.util.List<Integer[]>>,long[])",
                        "demo.Pay.Pay()", "demo.Pay.Pay(String)"),
                units.stream().filter(u -> !"CLASS".equals(u.chunkType()))
                        .map(JavaSourceParser.ParsedCodeUnit::qualifiedName).toList());
        assertTrue(units.stream().filter(u -> "METHOD".equals(u.chunkType()))
                .allMatch(u -> u.symbolName().equals("pay") && u.parentSymbol().equals("demo.Pay")));
    }

    @Test
    void canonicalConstructorFormsAndVarargsHaveEquivalentSignatures() {
        for (String source : List.of(
                "record R(int n, String... names) { R {} }",
                "record R(int n, String[] names) { R(int n, String[] names) { this.n=n; this.names=names; } }")) {
            var constructors = javaSourceParser.parse(source).stream()
                    .filter(u -> u.chunkType().equals("CONSTRUCTOR")).toList();
            assertEquals(List.of("R.R(int,String[])"),
                    constructors.stream().map(JavaSourceParser.ParsedCodeUnit::qualifiedName).toList());
        }
    }

    @Test
    void localAndAnonymousMethodsHaveDistinctLexicalOwners() {
        String source = """
                class Outer {
                    void left()  { class Local { void run() {} } }
                    void right() { class Local { void run() {} } }
                    Runnable one = new Runnable() { public void run() {} };
                    Runnable two = new Runnable() { public void run() {} };
                }
                """;
        var units = javaSourceParser.parse(source);
        var methods = units.stream().filter(u -> u.symbolName().equals("run")).toList();
        var locals = units.stream().filter(u -> u.symbolName().equals("Local")).toList();
        assertEquals(2, locals.size());
        assertEquals(4, methods.size());
        assertEquals(4L, methods.stream().map(JavaSourceParser.ParsedCodeUnit::parentSymbol).distinct().count());
        for (int i = 0; i < methods.size(); i++) {
            var method = methods.get(i);
            assertEquals(i + 2, method.startLine());
            assertEquals(i + 2, method.endLine());
            assertEquals(source.lines().toList().get(i + 1), method.content());
            assertTrue(method.parentSymbol().startsWith(i < 2 ? "Outer.<local@" : "Outer.<anonymous@"));
            if (i < 2) assertEquals(locals.get(i).qualifiedName(), method.parentSymbol());
            assertEquals(method.parentSymbol() + ".run()", method.qualifiedName());
        }
        assertEquals(units, javaSourceParser.parse(source));
    }

    @Test
    void oversizedIdentitiesSignalTheExistingFileFallback() {
        String type = "T".repeat(250);
        String source = "class A { void f(" + type + " a," + type + " b," + type + " c," + type + " d) {} }";
        assertThrows(JavaSourceParser.JavaSourceParsingException.class, () -> javaSourceParser.parse(source));
    }

    @Test
    void parse_shouldExtractClass() {

        String sourceCode = """
                public class PaymentService {

                }
                """;

        List<JavaSourceParser.ParsedCodeUnit> result =
                javaSourceParser.parse(sourceCode);

        assertEquals(1, result.size());

        JavaSourceParser.ParsedCodeUnit codeUnit =
                result.get(0);

        assertEquals("CLASS", codeUnit.chunkType());
        assertEquals("PaymentService", codeUnit.symbolName());
        assertEquals(1, codeUnit.startLine());
        assertEquals(3, codeUnit.endLine());
    }

    @Test
    void parse_shouldExtractMultipleMethods() {

        String sourceCode = """
                public class PaymentService {

                    public void processPayment() {
                        System.out.println("Payment processed");
                    }

                    public void refundPayment() {
                        System.out.println("Payment refunded");
                    }
                }
                """;

        List<JavaSourceParser.ParsedCodeUnit> result =
                javaSourceParser.parse(sourceCode);

        List<JavaSourceParser.ParsedCodeUnit> methods =
                result.stream()
                        .filter(unit ->
                                unit.chunkType().equals("METHOD")
                        )
                        .toList();

        assertEquals(2, methods.size());

        assertTrue(
                methods.stream().anyMatch(unit ->
                        unit.symbolName().equals("processPayment")
                )
        );

        assertTrue(
                methods.stream().anyMatch(unit ->
                        unit.symbolName().equals("refundPayment")
                )
        );

        assertTrue(
                methods.stream().allMatch(unit ->
                        unit.parentSymbol().equals("PaymentService")
                )
        );
    }

    @Test
    void parse_shouldExtractConstructor() {

        String sourceCode = """
                public class PaymentService {

                    public PaymentService() {
                    }
                }
                """;

        List<JavaSourceParser.ParsedCodeUnit> result =
                javaSourceParser.parse(sourceCode);

        JavaSourceParser.ParsedCodeUnit constructor =
                result.stream()
                        .filter(unit ->
                                unit.chunkType().equals("CONSTRUCTOR")
                        )
                        .findFirst()
                        .orElseThrow();

        assertEquals(
                "PaymentService",
                constructor.symbolName()
        );

        assertEquals(
                "PaymentService",
                constructor.parentSymbol()
        );
    }

    @Test
    void parse_shouldExtractCompactAndExplicitCanonicalConstructors() {
        String source = """
                package demo;
                record Name(String value) {
                    Name {
                        if (value.isBlank()) throw new IllegalArgumentException();
                        value = value.strip();
                    }
                }
                record Count(int value) {
                    Count(int value) {
                        this.value = value;
                    }
                }
                """;
        var constructors = javaSourceParser.parse(source).stream()
                .filter(unit -> unit.chunkType().equals("CONSTRUCTOR")).toList();
        assertEquals(List.of("demo.Name.Name(String)", "demo.Count.Count(int)"),
                constructors.stream().map(JavaSourceParser.ParsedCodeUnit::qualifiedName).toList());
        assertEquals(List.of("Name", "Count"),
                constructors.stream().map(JavaSourceParser.ParsedCodeUnit::symbolName).toList());
        assertEquals(List.of("demo.Name", "demo.Count"),
                constructors.stream().map(JavaSourceParser.ParsedCodeUnit::parentSymbol).toList());
        var lines = source.lines().toList();
        assertEquals(List.of(3, 9), constructors.stream().map(JavaSourceParser.ParsedCodeUnit::startLine).toList());
        assertEquals(List.of(6, 11), constructors.stream().map(JavaSourceParser.ParsedCodeUnit::endLine).toList());
        for (var unit : constructors) {
            assertEquals(String.join("\n", lines.subList(unit.startLine() - 1, unit.endLine())), unit.content());
        }
    }

    @Test
    void parse_shouldReturnEmptyListForEmptySource() {

        List<JavaSourceParser.ParsedCodeUnit> result =
                javaSourceParser.parse("");

        assertTrue(result.isEmpty());
    }

    @Test
    void parse_shouldThrowExceptionForInvalidJavaCode() {

        String sourceCode = """
                public class PaymentService {
                    public void processPayment( {
                """;

        assertThrows(
                JavaSourceParser.JavaSourceParsingException.class,
                () -> javaSourceParser.parse(sourceCode)
        );
    }

    @Test
    void parse_shouldPreserveOriginalCommentsAndFormatting() {

        String sourceCode = """
                public class PaymentService {

                    // Processes a customer payment.
                    public void processPayment() {
                        System.out.println("Payment processed");
                    }
                }
                """;

        List<JavaSourceParser.ParsedCodeUnit> result =
                javaSourceParser.parse(sourceCode);

        JavaSourceParser.ParsedCodeUnit method =
                result.stream()
                        .filter(unit ->
                                unit.chunkType().equals("METHOD")
                        )
                        .findFirst()
                        .orElseThrow();

        // Leading comments are outside the method AST range.
        assertFalse(
                method.content().contains(
                        "// Processes a customer payment."
                )
        );

        assertTrue(
                method.content().contains(
                        "System.out.println(\"Payment processed\");"
                )
        );

        // The extracted method starts at the declaration itself.
        assertTrue(
                method.content().contains(
                        "public void processPayment()"
                )
        );

        // Indentation inside the method body is preserved.
        assertTrue(
                method.content().contains(
                        "        System.out.println"
                )
        );
    }

@Test
void parse_shouldExtractNestedClassesAndMethodsWithQualifiedNames() {

    String sourceCode = """
            package com.example;

            public class PaymentService {

                public void processPayment() {}

                class Validator {

                    public void validate() {}
                }
            }
            """;

    List<JavaSourceParser.ParsedCodeUnit> result =
            javaSourceParser.parse(sourceCode);

    JavaSourceParser.ParsedCodeUnit validator =
            result.stream()
                    .filter(unit ->
                            unit.symbolName().equals("Validator")
                                    && unit.chunkType().equals("CLASS")
                    )
                    .findFirst()
                    .orElseThrow();

    assertEquals(
            "com.example.PaymentService.Validator",
            validator.qualifiedName()
    );

    assertEquals(
            "com.example.PaymentService",
            validator.parentSymbol()
    );

    JavaSourceParser.ParsedCodeUnit validateMethod =
            result.stream()
                    .filter(unit ->
                            unit.symbolName().equals("validate")
                    )
                    .findFirst()
                    .orElseThrow();

    assertEquals(
            "com.example.PaymentService.Validator",
            validateMethod.parentSymbol()
    );

    assertEquals(
            "com.example.PaymentService.Validator.validate()",
            validateMethod.qualifiedName()
    );
}

@Test
void parse_shouldExtractDifferentJavaTypeDeclarations() {

    String sourceCode = """
            package com.example;

            interface PaymentProcessor {}

            enum PaymentStatus {
                PENDING, COMPLETED
            }

            record Payment(String id, double amount) {}

            @interface Auditable {}
            """;

    List<JavaSourceParser.ParsedCodeUnit> result =
            javaSourceParser.parse(sourceCode);

    assertTrue(result.stream().anyMatch(unit ->
            unit.symbolName().equals("PaymentProcessor")
                    && unit.chunkType().equals("INTERFACE")
    ));

    assertTrue(result.stream().anyMatch(unit ->
            unit.symbolName().equals("PaymentStatus")
                    && unit.chunkType().equals("ENUM")
    ));

    assertTrue(result.stream().anyMatch(unit ->
            unit.symbolName().equals("Payment")
                    && unit.chunkType().equals("RECORD")
    ));

    assertTrue(result.stream().anyMatch(unit ->
            unit.symbolName().equals("Auditable")
                    && unit.chunkType().equals("ANNOTATION")
    ));
}

}
