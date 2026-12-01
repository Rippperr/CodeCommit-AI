package com.codecommitai.analysis.api;

import java.util.*;
import static com.codecommitai.analysis.api.AnalysisView.*;
import static com.codecommitai.analysis.dependency.DependencyGraph.*;

final class ImpactTraversal {
    enum Status { EXHAUSTED, DEPTH_LIMIT, WORK_LIMIT, RESPONSE_LIMIT, INCOMPLETE }
    record Dependent(Node node, int distance, Confidence confidence, List<Step> path) {}
    record Result(String snapshot, Node seed, List<Dependent> direct, List<Dependent> indirect,
                  List<String> relatedFiles, Coverage coverage, Status status) {}
    record Bounds(int visited, int work, int returned, int pathSteps) {
        static final Bounds DEFAULT = new Bounds(257, 4096, 128, 512);
    }
    private record Frontier(Id id, int depth) {}
    private record Link(Id next, Step step) {}
    private final AnalysisView data;
    private final Bounds bounds;
    private final Map<Id,Link> predecessors = new HashMap<>();
    private final Deque<Frontier> queue = new ArrayDeque<>();
    private final List<Dependent> direct = new ArrayList<>(), indirect = new ArrayList<>();
    private final Set<String> files = new LinkedHashSet<>();
    private int examined, steps;
    private Status status = Status.EXHAUSTED;

    ImpactTraversal(AnalysisView data, Bounds bounds) { this.data = data; this.bounds = bounds; }

    Result run(Id seed, int maxDepth, boolean heuristic) {
        if (maxDepth < 1 || maxDepth > 12) throw AnalysisView.invalid();
        View view = seed.kind() == Kind.FILE ? View.FILE : View.SYMBOL;
        predecessors.put(seed, null);
        queue.add(new Frontier(seed, 0));
        if (data.graph.incompleteInput()) status = Status.INCOMPLETE;
        else while (!queue.isEmpty()) {
            var current = queue.remove();
            int distance = current.depth + 1;
            boolean finished = data.neighbors(current.id, view, Direction.REVERSE, false, (neighbor, from, to, kind, evidence) -> {
                if (++examined > bounds.work) return stop(Status.WORK_LIMIT);
                if (!heuristic && evidence.confidence() == Confidence.HEURISTIC || predecessors.containsKey(neighbor)) return true;
                if (distance > maxDepth) { status = Status.DEPTH_LIMIT; return true; }
                if (predecessors.size() >= bounds.visited) return stop(Status.WORK_LIMIT);
                if (direct.size() + indirect.size() >= bounds.returned || steps + distance > bounds.pathSteps)
                    return stop(Status.RESPONSE_LIMIT);
                predecessors.put(neighbor, new Link(current.id, data.step(from, to, kind, evidence)));
                var result = witness(neighbor, seed, distance);
                (distance == 1 ? direct : indirect).add(result);
                files.add(result.node.path());
                steps += distance;
                queue.add(new Frontier(neighbor, distance));
                return true;
            });
            if (!finished) break;
        }
        return new Result(data.snapshot, data.node(seed), List.copyOf(direct), List.copyOf(indirect),
                List.copyOf(files), data.coverage, status);
    }
    private boolean stop(Status reason) { status = reason; return false; }
    private Dependent witness(Id dependent, Id seed, int distance) {
        var path = new ArrayList<Step>(distance);
        var cursor = dependent;
        Confidence confidence = Confidence.CONFIRMED;
        for (int i = 0; i < distance; i++) {
            var link = predecessors.get(cursor);
            if (link == null || !link.step.from().equals(data.node(cursor).id())
                    || !link.step.to().equals(data.node(link.next).id())) throw new IllegalStateException("Invalid path");
            path.add(link.step);
            if (link.step.confidence() == Confidence.HEURISTIC) confidence = Confidence.HEURISTIC;
            cursor = link.next;
        }
        if (!cursor.equals(seed)) throw new IllegalStateException("Invalid path");
        return new Dependent(data.node(dependent), distance, confidence, List.copyOf(path));
    }
}
