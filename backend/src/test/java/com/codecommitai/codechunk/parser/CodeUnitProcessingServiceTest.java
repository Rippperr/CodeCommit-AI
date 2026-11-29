
package com.codecommitai.codechunk.parser;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class CodeUnitProcessingServiceTest {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void concurrentCallsMatchSequentialResults(boolean throughPipeline) throws Exception {
        var parser = new JavaSourceParser();
        Function<String, List<JavaSourceParser.ParsedCodeUnit>> parse =
                throughPipeline ? processingService::process : parser::parse;
        List<String> sources = List.of("class A { void a(int x) {} }",
                "record B(String y) { B { y = y.strip(); } }",
                "class C { class D { void d() {} } }");
        var expected = sources.stream().map(parse).toList();
        String invalid = "class Broken { void unfinished(";
        assertThrows(JavaSourceParser.JavaSourceParsingException.class, () -> parse.apply(invalid));
        int workers = sources.size() + 1;
        var pool = Executors.newFixedThreadPool(workers, Thread.ofPlatform().daemon().factory());
        var startRound = new CyclicBarrier(workers);
        try {
            var tasks = new ArrayList<Callable<Void>>();
            for (int worker = 0; worker < workers; worker++) {
                int index = worker;
                tasks.add(() -> {
                    for (int round = 0; round < 12; round++) {
                        startRound.await(5, TimeUnit.SECONDS);
                        if (index == sources.size()) {
                            assertThrows(JavaSourceParser.JavaSourceParsingException.class, () -> parse.apply(invalid));
                        } else {
                            assertEquals(expected.get(index), parse.apply(sources.get(index)));
                        }
                    }
                    return null;
                });
            }
            for (var result : pool.invokeAll(tasks, 20, TimeUnit.SECONDS)) {
                result.get();
            }
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void everyChunkMatchesItsOriginalLines(String newline) {
        List<String> lines = List.of(
                "package demo;", "import java.util.List;", "@Deprecated",
                "class Sample extends Base {", "    List<String> before;",
                "    { before = List.of(); }", "    Sample() {}",
                "    void work() {", "        int n = 1;", "        n++;",
                "        n += 2;", "        n += 3;", "    }",
                "    int after;", "    record Nested(int value) {",
                "        int doubled() { return value * 2; }", "    }", "}");
        String source = String.join(newline, lines);
        var service = new CodeUnitProcessingService(new JavaSourceParser(),
                new CodeUnitExtractor(), new CodeUnitSplitter(4, 1));
        var chunks = service.process(source);
        assertEquals(chunks, service.process(source));
        for (var chunk : chunks) {
            assertEquals(String.join("\n", lines.subList(chunk.startLine() - 1, chunk.endLine())),
                    chunk.content().replace("\r\n", "\n"));
        }
        for (int line = 1; line <= lines.size(); line++) {
            int position = line;
            assertTrue(chunks.stream().anyMatch(c -> c.startLine() <= position
                    && c.endLine() >= position), "Missing line " + line);
        }
        var outer = chunks.stream().filter(c -> c.chunkType().equals("TYPE_CONTEXT")
                && c.qualifiedName().equals("demo.Sample")).toList();
        assertEquals(List.of(1, 4, 14, 18), outer.stream().map(c -> c.startLine()).toList());
        assertEquals(List.of(4, 6, 14, 18), outer.stream().map(c -> c.endLine()).toList());
        assertEquals(IntStream.range(0, outer.size()).boxed().toList(),
                outer.stream().map(c -> c.segmentIndex()).toList());
        var method = chunks.stream().filter(c -> c.qualifiedName().equals("demo.Sample.work()")).toList();
        assertEquals(List.of(8, 11), method.stream().map(c -> c.startLine()).toList());
        assertEquals(List.of(11, 13), method.stream().map(c -> c.endLine()).toList());
        assertTrue(chunks.stream().anyMatch(c -> c.chunkType().equals("CONSTRUCTOR")
                && c.startLine() == 7 && c.endLine() == 7));
        assertTrue(chunks.stream().anyMatch(c -> c.qualifiedName().equals("demo.Sample.Nested")
                && c.startLine() == 15 && c.endLine() == 15));
    }

    @Test
    void nestedCompactConstructorKeepsItsSourceAndIdentityAcrossSegments() {
        List<String> lines = List.of("package demo;", "class Container {", "    @Deprecated",
                "    record Name(String value) {", "        Name {", "            value = value.strip();",
                "            if (value.isEmpty()) {", "                throw new IllegalArgumentException();",
                "            }", "        }", "    }", "}");
        String source = String.join("\r\n", lines);
        var service = new CodeUnitProcessingService(new JavaSourceParser(),
                new CodeUnitExtractor(), new CodeUnitSplitter(4, 1));
        var chunks = service.process(source);
        assertEquals(chunks, service.process(source));
        var segments = chunks.stream().filter(c -> c.chunkType().equals("CONSTRUCTOR")).toList();
        assertEquals(2, segments.size());
        assertEquals(5, segments.get(0).startLine());
        assertEquals(8, segments.get(0).endLine());
        assertEquals(8, segments.get(1).startLine());
        assertEquals(10, segments.get(1).endLine());
        for (int i = 0; i < segments.size(); i++) {
            var segment = segments.get(i);
            assertEquals(i, segment.segmentIndex());
            assertEquals("Name", segment.symbolName());
            assertEquals("demo.Container.Name", segment.parentSymbol());
            assertEquals("demo.Container.Name.Name(String)", segment.qualifiedName());
        }
        for (var chunk : chunks) {
            assertEquals(String.join("\n", lines.subList(chunk.startLine() - 1, chunk.endLine())), chunk.content());
            if (chunk.chunkType().equals("TYPE_CONTEXT")) {
                assertTrue(chunk.endLine() < 5 || chunk.startLine() > 10);
            }
        }
        assertTrue(chunks.stream().anyMatch(c -> c.chunkType().equals("TYPE_CONTEXT")
                && c.qualifiedName().equals("demo.Container.Name")
                && c.startLine() == 3 && c.endLine() == 4));
    }

    @Test
    void declarationsSharingALineRetainTheWholeLineInEachCitation() {
        String source = "class A { int x; A() {} int get() { return x; } class B {} }";
        var chunks = processingService.process(source);
        assertEquals(List.of("A", "A.B", "A.get()", "A.A()"),
                chunks.stream().map(c -> c.qualifiedName()).toList());
        for (var chunk : chunks) {
            assertEquals(1, chunk.startLine());
            assertEquals(1, chunk.endLine());
            assertEquals(source, chunk.content());
        }
    }

    private CodeUnitProcessingService processingService;

    @BeforeEach
    void setUp() {

        JavaSourceParser parser = new JavaSourceParser();
        CodeUnitExtractor extractor = new CodeUnitExtractor();
        CodeUnitSplitter splitter = new CodeUnitSplitter(100, 10);

        processingService = new CodeUnitProcessingService(
                parser,
                extractor,
                splitter
        );
    }

    @Test
    void process_shouldReturnEmptyListForEmptySource() {

        List<JavaSourceParser.ParsedCodeUnit> result =
                processingService.process("");

        assertTrue(result.isEmpty());
    }

    @Test
    void process_shouldExtractMethodsFromJavaClass() {

        String sourceCode = """
                package com.example;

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
                processingService.process(sourceCode);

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

        assertTrue(result.stream().anyMatch(unit ->
                unit.symbolName().equals("processPayment")
        ));

        assertTrue(result.stream().anyMatch(unit ->
                unit.symbolName().equals("refundPayment")
        ));

        assertTrue(result.stream().anyMatch(unit ->
                unit.chunkType().equals("TYPE_CONTEXT")
                        && unit.symbolName().equals("PaymentService")
        ));
    }

    @Test
    void process_shouldSplitLargeMethod() {

        StringBuilder sourceCode = new StringBuilder();

        sourceCode.append("""
                package com.example;

                public class PaymentService {

                    public void processPayment() {
                """);

        for (int i = 1; i <= 220; i++) {
            sourceCode.append(
                    "        System.out.println(\"Line ")
                    .append(i)
                    .append("\");")
                    .append(System.lineSeparator());
        }

        sourceCode.append("""
                    }
                }
                """);

        List<JavaSourceParser.ParsedCodeUnit> result =
                processingService.process(sourceCode.toString());

        List<JavaSourceParser.ParsedCodeUnit> methodChunks =
                result.stream()
                        .filter(unit -> unit.chunkType().equals("METHOD"))
                        .toList();

        List<JavaSourceParser.ParsedCodeUnit> contextChunks =
                result.stream()
                        .filter(unit -> unit.chunkType().equals("TYPE_CONTEXT"))
                        .toList();

        assertEquals(3, methodChunks.size());
        assertEquals(2, contextChunks.size());

        assertTrue(methodChunks.stream().allMatch(unit ->
                unit.symbolName().equals("processPayment")
        ));

        assertTrue(methodChunks.stream().allMatch(unit ->
                "com.example.PaymentService".equals(unit.parentSymbol())
        ));

        assertTrue(methodChunks.stream().allMatch(unit ->
                unit.segmentIndex() >= 0
        ));
    }

    @Test
    void process_shouldPreserveQualifiedNames() {

        String sourceCode = """
                package com.example;

                public class PaymentService {

                    public void processPayment() {
                        System.out.println("Payment processed");
                    }
                }
                """;

        List<JavaSourceParser.ParsedCodeUnit> result =
                processingService.process(sourceCode);

        assertEquals(3, result.size());

        JavaSourceParser.ParsedCodeUnit methodUnit =
                result.stream()
                        .filter(unit -> unit.chunkType().equals("METHOD"))
                        .findFirst()
                        .orElseThrow();

        JavaSourceParser.ParsedCodeUnit contextUnit =
                result.stream()
                        .filter(unit -> unit.chunkType().equals("TYPE_CONTEXT"))
                        .findFirst()
                        .orElseThrow();

        assertEquals(
                "com.example.PaymentService.processPayment()",
                methodUnit.qualifiedName()
        );

        assertEquals(
                "com.example.PaymentService",
                contextUnit.qualifiedName()
        );
    }
}
