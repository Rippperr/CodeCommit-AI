package com.codecommitai.analysis.dependency;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.codecommitai.analysis.dependency.DependencyAnalysis.*;
import static com.codecommitai.analysis.dependency.DependencyGraph.*;
import static org.junit.jupiter.api.Assertions.*;

class DependencyAnalysisTest {
    private static final UUID REPO = new UUID(1, 2);
    private static Source source(String path, String text) {
        return new Source(REPO, UUID.nameUUIDFromBytes(path.getBytes(StandardCharsets.UTF_8)), path, text);
    }
    private static DependencyGraph build(Source... sources) {
        return new DependencyAnalysis().build(REPO, List.of(sources), Limits.DEFAULT);
    }
    private static Id node(DependencyGraph graph, String qualified) {
        return graph.nodes().stream().map(Declaration::id).filter(i -> i.qualified().equals(qualified))
                .findFirst().orElseThrow();
    }
    private static List<Binding> calls(DependencyGraph graph, String caller) {
        return graph.bindings().stream().filter(b -> b.occurrence().source().qualified().equals(caller)
                && b.occurrence().kind() == Relation.CALLS).toList();
    }

    @Test void acceptanceChainHasExactRangesAndStableBidirectionalIndexes() {
        var clock = source("Clock.java", """
                package demo;
                final class Clock {
                    static long now() {
                        return 0L;
                    }
                }
                """);
        var invoice = source("Invoice.java", """
                package demo;
                final class Invoice {
                    static long due() {
                        return Clock.now();
                    }
                }
                """);
        var reminder = source("Reminder.java", """
                package demo;
                final class Reminder {
                    long deadline() {
                        return Invoice.due();
                    }
                }
                """);
        var graph = build(clock, invoice, reminder);
        var reversed = build(reminder, invoice, clock);
        assertEquals(graph.nodes(), reversed.nodes());
        assertEquals(graph.bindings(), reversed.bindings());
        assertEquals(2, graph.bindings().size());
        var now = new Id(REPO, clock.file(), Kind.METHOD, "demo.Clock.now()");
        var due = new Id(REPO, invoice.file(), Kind.METHOD, "demo.Invoice.due()");
        var deadline = new Id(REPO, reminder.file(), Kind.METHOD, "demo.Reminder.deadline()");
        for (var pair : List.of(List.of(deadline, due), List.of(due, now))) {
            var from = pair.getFirst();
            var to = pair.getLast();
            var edges = graph.symbols().forward(from).get(to);
            assertEquals(edges, graph.symbols().reverse(to).get(from));
            assertEquals(1, edges.size());
            var edge = edges.getFirst();
            assertEquals(Confidence.CONFIRMED, edge.confidence());
            assertEquals(Relation.CALLS, edge.occurrence().kind());
            assertEquals(new Span(4, 16, 4, from.equals(due) ? 26 : 28), edge.occurrence().range());
            var sourceFile = graph.nodes().stream().map(Declaration::id)
                    .filter(i -> i.kind() == Kind.FILE && i.file().equals(from.file())).findFirst().orElseThrow();
            var targetFile = graph.nodes().stream().map(Declaration::id)
                    .filter(i -> i.kind() == Kind.FILE && i.file().equals(to.file())).findFirst().orElseThrow();
            var summary = graph.files().forward(sourceFile).get(targetFile).getFirst();
            assertEquals(Relation.DEPENDS_ON, summary.kind());
            assertEquals(edges, summary.evidence());
            assertEquals(List.of(summary), graph.files().reverse(targetFile).get(sourceFile));
            assertTrue(graph.symbols().forward(sourceFile).isEmpty());
        }
    }

    @Test void declarationIdsSurviveLineMovesAndDistinguishOwnersAndSignatures() {
        String text = """
                package a;
                interface Port {}
                enum State implements Port { READY }
                record Key(int n) implements Port { Key {} }
                class Box {
                    Box() {} Box(int n) {}
                    void open(int[] a) {} void open(String... a) {}
                    class Inner { void open() {} }
                }
                """;
        var other = source("other/Box.java", "package b; class Box {}");
        var first = build(source("Box.java", text), other);
        var moved = build(source("Box.java", "\n" + text), other);
        assertEquals(first.nodes().stream().map(Declaration::id).toList(), moved.nodes().stream().map(Declaration::id).toList());
        assertEquals(Kind.INTERFACE, node(first, "a.Port").kind());
        assertEquals(Kind.ENUM, node(first, "a.State").kind());
        assertEquals(Kind.RECORD, node(first, "a.Key").kind());
        for (String q : List.of("a.Box.Box()", "a.Box.Box(int)", "a.Key.Key(int)"))
            assertEquals(Kind.CONSTRUCTOR, node(first, q).kind());
        for (String q : List.of("a.Box.open(int[])", "a.Box.open(String[])", "a.Box.Inner.open()"))
            assertEquals(Kind.METHOD, node(first, q).kind());
        assertNotEquals(node(first, "a.Box"), node(first, "b.Box"));
        assertEquals(2, first.bindings().stream().filter(b -> b.occurrence().kind() == Relation.IMPLEMENTS
                && node(first, "a.Port").equals(b.target())).count());
    }

    @Test void extractsImportsInheritanceAndStructuredTypeUses() {
        var graph = build(source("T.java", "package p; public class T { public static void run() {} }"),
                source("Base.java", "package q; import p.T; class Base extends T {}"),
                source("Ports.java", "package q; interface P {} interface Q extends P {}"),
                source("Other.java", "package q; import static p.T.run; class Other {}"),
                source("Use.java", """
                        package q;
                        import p.T;
                        class Use {
                            java.util.List<? extends T[]> field;
                            Use(T a) {}
                            p.T result(T[] a) { return null; }
                        }
                        """));
        assertEquals(4, graph.bindings().stream().filter(b -> b.occurrence().kind() == Relation.USES
                && node(graph, "p.T").equals(b.target())).count());
        assertEquals(3, graph.bindings().stream().filter(b -> b.occurrence().kind() == Relation.IMPORTS
                && b.confidence() == Confidence.CONFIRMED && b.occurrence().source().kind() == Kind.FILE).count());
        assertTrue(graph.bindings().stream().anyMatch(b -> b.reason() == Reason.EXPLICIT_STATIC_IMPORT
                && b.target().equals(node(graph, "p.T.run()"))));
        assertEquals(2, graph.bindings().stream().filter(b -> b.occurrence().kind() == Relation.EXTENDS
                && b.confidence() == Confidence.CONFIRMED).count());
        assertTrue(graph.bindings().stream().anyMatch(b -> b.target() == null && b.occurrence().name().equals("java.util.List")));
    }

    @Test void preservesCallSitesWithoutAttributingNestedExecutionToOuterMethod() {
        var graph = build(source("Tool.java", "class Tool { Tool() {} static void go() {} static void take(int i) {} }"),
                source("Use.java", """
                        class Use {
                            { Tool.go(); }
                            void use() {
                                Tool.go(); Tool.go(); // Tool.go()
                                String s = "Tool.go()";
                                Runnable r = () -> Tool.go();
                                class Local { void inner() { Tool.go(); } }
                                Object x = new Object() { void inner() { Tool.go(); } };
                                new Tool(); Tool.take(1);
                            }
                            class Nested { void call() { Tool.go(); } }
                        }
                        """));
        var use = node(graph, "Use.use()");
        var go = node(graph, "Tool.go()");
        var evidence = graph.symbols().forward(use).get(go);
        assertEquals(List.of(new Span(4, 9, 4, 17), new Span(4, 20, 4, 28)),
                evidence.stream().map(b -> b.occurrence().range()).toList());
        assertEquals(2, graph.symbols().reverse(go).size());
        assertTrue(graph.symbols().reverse(go).containsKey(node(graph, "Use.Nested.call()")));
        assertEquals(Confidence.CONFIRMED, graph.symbols().forward(use).get(node(graph, "Tool.Tool()")).getFirst().confidence());
        var summaries = graph.files().forward(node(graph, "Use.java")).get(node(graph, "Tool.java"));
        assertEquals(2, summaries.size());
        for (var s : summaries) assertTrue(s.evidence().stream().allMatch(e -> e.confidence() == s.confidence()));
        var heuristic = graph.symbols().forward(use).get(node(graph, "Tool.take(int)")).getFirst();
        assertEquals(Confidence.HEURISTIC, heuristic.confidence());
        assertEquals(Reason.UNCHECKED_ARGUMENT_TYPES, heuristic.reason());
    }

    @Test void unsupportedGenericInvocationsAndAbstractConstructionStayUnresolved() {
        var graph = build(source("Tool.java", """
                class Tool<N extends Number> {
                    <T extends Number> Tool() {}
                    static <T extends Number> void run() {}
                }
                abstract class Base { Base() {} }
                class Use {
                    void f() { Tool.<String>run(); new <String>Tool(); new Tool<String>(); new Tool<>(); new Base(); }
                }
                """));
        var results = calls(graph, "Use.f()");
        assertFalse(graph.incompleteInput());
        assertEquals(5, results.size());
        assertTrue(results.stream().allMatch(b -> b.confidence() == Confidence.UNRESOLVED && b.target() == null));
        assertTrue(graph.symbols().forward(node(graph, "Use.f()")).isEmpty());
    }

    @Test void rejectsFalseBindingsFromShadowingAmbiguityOrMissingEvidence() {
        var target = source("T.java", "package p; class T { static void run() {} static void arg(int a) {} static void arg(long a) {} }");
        for (String body : List.of("void f(T T) { T.run(); }", "void f() { T.arg(1); }",
                "void f() { other.Unknown.run(); }", "void f() { new T().run(); }")) {
            var graph = build(target, source("C.java", "package p; class C {" + body + "}"));
            assertTrue(graph.bindings().stream().filter(b -> b.occurrence().kind() == Relation.CALLS)
                    .allMatch(b -> b.target() == null && b.confidence() == Confidence.UNRESOLVED));
        }
        var user = source("C.java", "package p; class C { void f() { T.run(); } }");
        var duplicate = build(target, user, source("another/T.java", "package p; class T {}"));
        assertNull(calls(duplicate, "p.C.f()").getFirst().target());
        var wildcard = build(target, source("C.java", "package p; import x.*; class C { void f() { T.run(); } }"));
        assertTrue(wildcard.bindings().stream().allMatch(b -> b.target() == null));
        assertEquals(Form.WILDCARD_IMPORT, wildcard.bindings().getFirst().occurrence().form());
        var invalidHierarchy = build(target, source("C.java", "package p; class C implements T {}"));
        assertNull(invalidHierarchy.bindings().getFirst().target());
        assertThrows(IllegalArgumentException.class, () -> build(source("D.java", "class D { void f() {} void f() {} }")));
    }

    @Test void retainsCyclesRecursionAndIsolatedFilesWithoutInventingContainmentEdges() {
        var graph = build(source("A.java", "class A { static void a() { B.b(); A.a(); } void idle() {} }"),
                source("B.java", "class B { static void b() { A.a(); } }"), source("empty.java", ""));
        var a = node(graph, "A.a()");
        var b = node(graph, "B.b()");
        assertEquals(Set.of(a, b), graph.symbols().forward(a).keySet());
        assertEquals(Set.of(a, b), graph.symbols().reverse(a).keySet());
        assertTrue(graph.symbols().reverse(node(graph, "A.idle()")).isEmpty());
        assertTrue(graph.files().forward(node(graph, "empty.java")).isEmpty());
        var summaries = graph.files().forward(node(graph, "A.java"));
        assertEquals(Set.of(node(graph, "B.java")), summaries.keySet());
        assertThrows(UnsupportedOperationException.class, () -> summaries.clear());
        assertThrows(UnsupportedOperationException.class, () -> graph.symbols().reverse(a).get(b).clear());
        assertThrows(UnsupportedOperationException.class, () -> graph.nodes().clear());
        var edge = graph.symbols().forward(a).get(b).getFirst();
        var invalid = new Binding(edge.occurrence(), new Id(REPO, a.file(), Kind.METHOD, "missing"),
                edge.confidence(), edge.reason());
        assertThrows(IllegalArgumentException.class, () -> new DependencyGraph(REPO, graph.nodes(), List.of(invalid), false));
        assertThrows(IllegalArgumentException.class, () -> new Span(1, 8, 1, 7));
    }

    @Test void excludedOrMalformedInputCannotLeakOrBridgeAPath() {
        var good = source("A.java", "class A { static void a() { A.a(); } }");
        String synthetic = "ghp_" + "Z".repeat(36);
        // Each excluded file leaves only the safe nodes and disables all resolution.
        for (var excluded : List.of(source(".ssh/Hidden.java", "class Hidden {}"),
                source("Hidden.java", "class Hidden { /* " + synthetic + " */ }"),
                source("Hidden.java", "class Hidden {"))) {
            var graph = build(good, excluded);
            assertTrue(graph.incompleteInput());
            assertTrue(graph.nodes().stream().allMatch(n -> n.id().file().equals(good.file())));
            assertEquals(Reason.INCOMPLETE_INPUT, graph.bindings().getFirst().reason());
            assertTrue(graph.symbols().forward(node(graph, "A.a()")).isEmpty());
            assertFalse(graph.nodes().toString().contains("Hidden"));
            assertFalse((graph.bindings().toString() + excluded).contains(synthetic));
        }
        var oversized = source("Private.java", " ".repeat(1_048_577));
        var error = assertThrows(LimitExceeded.class, () -> build(oversized));
        assertEquals("Dependency graph build limit exceeded", error.getMessage());
    }

    @Test void rejectsMixedRepositoriesAndEveryBuildBudgetWithoutPartialOutput() {
        var file = source("A.java", "class A { static void a() { A.a(); } }");
        var exact = new Limits(1, file.content().length(), 3, 1, 1);
        var graph = new DependencyAnalysis().build(REPO, List.of(file), exact, true);
        assertEquals(Confidence.CONFIRMED, graph.bindings().getFirst().confidence());
        assertThrows(IllegalArgumentException.class, () -> build(file, new Source(new UUID(9, 9),
                UUID.randomUUID(), "B.java", "class B {}")));
        for (var limit : List.of(new Limits(0, 1000, 3, 1, 1), new Limits(1, 4, 3, 1, 1),
                new Limits(1, 1000, 2, 1, 1), new Limits(1, 1000, 3, 0, 1), new Limits(1, 1000, 3, 1, 0)))
            assertThrows(LimitExceeded.class, () -> new DependencyAnalysis().build(REPO, List.of(file), limit));
        var incomplete = new DependencyAnalysis().build(REPO, List.of(file), Limits.DEFAULT, false);
        assertNull(incomplete.bindings().getFirst().target());
    }
}
