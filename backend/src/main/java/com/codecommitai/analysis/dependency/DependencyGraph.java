package com.codecommitai.analysis.dependency;

import java.util.*;

public final class DependencyGraph {
    public enum Kind { FILE, CLASS, INTERFACE, RECORD, ENUM, ANNOTATION, METHOD, CONSTRUCTOR }
    public enum Relation { IMPORTS, EXTENDS, IMPLEMENTS, CALLS, USES, DEPENDS_ON }
    public enum Confidence { CONFIRMED, HEURISTIC, UNRESOLVED }
    public enum Form { TYPE, IMPORT, STATIC_IMPORT, WILDCARD_IMPORT, STATIC_WILDCARD_IMPORT, STATIC_CALL, NEW, UNSUPPORTED }
    public enum Reason { EXACT_TYPE, EXPLICIT_STATIC_IMPORT, EXACT_ZERO_ARGUMENT_CALL,
        UNCHECKED_ARGUMENT_TYPES, NO_SUPPORTED_BINDING, INCOMPLETE_INPUT }
    public record Id(UUID repository, UUID file, Kind kind, String qualified) {}
    public record Span(int line, int column, int endLine, int endColumn) {
        public Span {
            if (line < 1 || column < 1 || endColumn < 1 || endLine < line
                    || (line == endLine && endColumn < column)) throw new IllegalArgumentException("Invalid range");
        }
    }
    public record Declaration(Id id, String path, String name, Id owner, String signature, Span range) {}
    public record Occurrence(Id source, Relation kind, Form form, String name, String receiver, int arguments, Span range) {}
    public record Binding(Occurrence occurrence, Id target, Confidence confidence, Reason reason) {}
    public record Summary(Id source, Id target, Relation kind, Confidence confidence, List<Binding> evidence) {
        public Summary { evidence = List.copyOf(evidence); }
    }

    /** Each inner map has one entry per neighbor; its list retains all supporting evidence. */
    public static final class Adjacency<T> {
        private final Map<Id, Map<Id, List<T>>> forward;
        private final Map<Id, Map<Id, List<T>>> reverse;

        private Adjacency(List<T> edges, java.util.function.Function<T, Id> source,
                          java.util.function.Function<T, Id> target) {
            forward = index(edges, source, target);
            reverse = index(edges, target, source);
        }
        private static <T> Map<Id, Map<Id, List<T>>> index(List<T> edges,
                java.util.function.Function<T, Id> from, java.util.function.Function<T, Id> to) {
            Map<Id, Map<Id, List<T>>> result = new LinkedHashMap<>();
            for (T edge : edges) result.computeIfAbsent(from.apply(edge), k -> new LinkedHashMap<>())
                    .computeIfAbsent(to.apply(edge), k -> new ArrayList<>()).add(edge);
            result.replaceAll((id, neighbors) -> {
                neighbors.replaceAll((key, evidence) -> List.copyOf(evidence));
                return Collections.unmodifiableMap(neighbors);
            });
            return Collections.unmodifiableMap(result);
        }
        public Map<Id, List<T>> forward(Id id) { return forward.getOrDefault(id, Map.of()); }
        public Map<Id, List<T>> reverse(Id id) { return reverse.getOrDefault(id, Map.of()); }
    }

    private final List<Declaration> nodes;
    private final List<Binding> bindings;
    private final Adjacency<Binding> symbols;
    private final Adjacency<Summary> files;
    private final boolean incompleteInput;

    DependencyGraph(UUID repository, List<Declaration> declarations, List<Binding> results, boolean incomplete) {
        nodes = List.copyOf(declarations);
        bindings = List.copyOf(new LinkedHashSet<>(results));
        incompleteInput = incomplete;
        Set<Id> ids = new HashSet<>();
        Map<UUID, Id> fileIds = new HashMap<>();
        for (var node : nodes) {
            if (!repository.equals(node.id.repository) || !ids.add(node.id))
                throw new IllegalArgumentException("Invalid declaration");
            if (node.id.kind == Kind.FILE) fileIds.put(node.id.file, node.id);
        }
        record Group(Id from, Id to, Confidence confidence) {}
        Map<Group, List<Binding>> groups = new LinkedHashMap<>();
        List<Binding> resolved = new ArrayList<>();
        for (var binding : bindings) {
            var occurrence = binding.occurrence;
            if (!ids.contains(occurrence.source) || occurrence.range == null || binding.reason == null
                    || binding.confidence == null || occurrence.kind == null || occurrence.kind == Relation.DEPENDS_ON
                    || (binding.target == null) != (binding.confidence == Confidence.UNRESOLVED))
                throw new IllegalArgumentException("Invalid occurrence");
            if (binding.target == null) continue;
            if (!ids.contains(binding.target)) throw new IllegalArgumentException("Unknown endpoint");
            resolved.add(binding);
            var from = fileIds.get(occurrence.source.file);
            var to = fileIds.get(binding.target.file);
            if (from == null || to == null) throw new IllegalArgumentException("Missing file");
            if (!from.equals(to)) groups.computeIfAbsent(new Group(from, to, binding.confidence),
                    key -> new ArrayList<>()).add(binding);
        }
        symbols = new Adjacency<>(resolved, b -> b.occurrence.source, Binding::target);
        List<Summary> summaries = new ArrayList<>();
        groups.forEach((key, evidence) -> summaries.add(new Summary(key.from, key.to,
                Relation.DEPENDS_ON, key.confidence, evidence)));
        files = new Adjacency<>(summaries, Summary::source, Summary::target);
    }

    public List<Declaration> nodes() { return nodes; }
    public List<Binding> bindings() { return bindings; }
    public Adjacency<Binding> symbols() { return symbols; }
    public Adjacency<Summary> files() { return files; }
    public boolean incompleteInput() { return incompleteInput; }
}
