package com.codecommitai.analysis.api;

import com.codecommitai.analysis.dependency.DependencyGraph;
import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import static com.codecommitai.analysis.dependency.DependencyGraph.*;

/** Request-local selector index and DTO projection shared by both reads. */
final class AnalysisView {
    enum View { SYMBOL, FILE }
    enum Direction { FORWARD, REVERSE }
    record Node(String id, Kind kind, String qualified, String path, Span range) {}
    record Step(String from, String to, Relation kind, Relation contribution, Confidence confidence,
                Reason reason, String path, Span range) {}
    record Coverage(String scope, String status, boolean bindingsAvailable, int declarations, int resolved,
                    int unresolved, List<String> limitations) {}
    record Exploration(String snapshot, View view, List<Node> nodes, List<Step> edges, Coverage coverage, boolean limited) {}
    final DependencyGraph graph;
    final String snapshot;
    final Coverage coverage;
    private final Map<Id,Node> nodes = new LinkedHashMap<>();
    private final Map<String,Id> selectors = new HashMap<>();

    AnalysisView(DependencyGraph graph, String snapshot, boolean unsupported) {
        this.graph = graph;
        this.snapshot = snapshot;
        for (Declaration declaration : graph.nodes()) {
            Id id = declaration.id();
            if (!SensitiveSourcePolicy.safeText(id.qualified())
                    || !SensitiveSourcePolicy.safeText(declaration.path() + " " + id.qualified()))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
            String selector = AnalysisSnapshot.hash(List.of(id.repository().toString(), id.file().toString(),
                    id.kind().name(), id.qualified()));
            nodes.put(id, new Node(selector, id.kind(), id.qualified(), declaration.path(), declaration.range()));
            selectors.put(selector, id);
        }
        int unresolved = (int) graph.bindings().stream().filter(b -> b.target() == null).count();
        String status = graph.incompleteInput() ? "INCOMPLETE" : nodes.isEmpty() ? "EMPTY" : "COMPLETE";
        coverage = new Coverage("STORED_JAVA", status, !graph.incompleteInput(), nodes.size(),
                graph.bindings().size() - unresolved, unresolved,
                unsupported ? List.of("UNSUPPORTED_JAVA") : graph.incompleteInput() ? List.of("STORED_INPUT_INCOMPLETE") : List.of());
    }
    Id select(String selector, String expected) {
        if (!validId(selector) || !validId(expected)) throw invalid();
        if (!snapshot.equals(expected)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        Id id = selectors.get(selector);
        if (id == null) throw new ResourceNotFoundException("Node unavailable");
        return id;
    }
    static boolean validId(String value) { return value != null && value.matches("[0-9a-f]{64}"); }
    static InvalidRequestException invalid() { return new InvalidRequestException("Invalid analysis request"); }
    Node node(Id id) { return nodes.get(id); }

    // Walk one adjacency bucket in the engine's stable order. A false return ends the scan immediately.
    interface Visitor { boolean visit(Id neighbor, Id from, Id to, Relation kind, Binding evidence); }
    boolean neighbors(Id id, View view, Direction direction, boolean allOccurrences, Visitor visit) {
        boolean reverse = direction == Direction.REVERSE;
        if (view == View.FILE) {
            var neighbors = reverse ? graph.files().reverse(id) : graph.files().forward(id);
            for (var entry : neighbors.entrySet()) for (Summary summary : entry.getValue()) {
                for (Binding b : summary.evidence()) {
                    if (!visit.visit(entry.getKey(), summary.source(), summary.target(), summary.kind(), b)) return false;
                    if (!allOccurrences) break;
                }
            }
        } else {
            var neighbors = reverse ? graph.symbols().reverse(id) : graph.symbols().forward(id);
            for (var entry : neighbors.entrySet()) for (Binding b : entry.getValue())
                if (!visit.visit(entry.getKey(), b.occurrence().source(), b.target(), b.occurrence().kind(), b)) return false;
        }
        return true;
    }
    Step step(Id from, Id to, Relation kind, Binding b) {
        return new Step(node(from).id(), node(to).id(), kind, b.occurrence().kind(), b.confidence(), b.reason(),
                node(b.occurrence().source()).path(), b.occurrence().range());
    }
    Exploration explore(View view, Direction direction, String selector, String expected, Relation kind,
                        boolean heuristic, int limit) {
        if (limit < 1 || limit > 256 || (selector == null && expected != null)) throw invalid();
        Id seed = selector == null ? null : select(selector, expected);
        if (view == View.FILE && seed != null && seed.kind() != Kind.FILE) throw invalid();
        Map<Id,Node> result = new LinkedHashMap<>();
        List<Step> edges = new ArrayList<>();
        boolean limited = false;
        for (Id id : seed == null ? nodes.keySet() : List.of(seed)) {
            if (view == View.FILE && id.kind() != Kind.FILE) continue;
            if (!result.containsKey(id) && result.size() >= limit) { limited = true; break; }
            result.put(id, node(id));
            boolean finished = neighbors(id, view, direction, true, (neighbor, from, to, relation, binding) -> {
                if ((!heuristic && binding.confidence() == Confidence.HEURISTIC)
                        || (kind != null && kind != relation && kind != binding.occurrence().kind())) return true;
                if (edges.size() >= limit || (!result.containsKey(neighbor) && result.size() >= limit)) return false;
                result.put(neighbor, node(neighbor));
                edges.add(step(from, to, relation, binding));
                return true;
            });
            if (!finished) { limited = true; break; }
        }
        return new Exploration(snapshot, view, List.copyOf(result.values()), List.copyOf(edges), coverage, limited);
    }
}
