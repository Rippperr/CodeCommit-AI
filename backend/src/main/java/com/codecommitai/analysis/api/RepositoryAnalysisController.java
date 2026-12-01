package com.codecommitai.analysis.api;

import com.codecommitai.analysis.dependency.DependencyGraph.Relation;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/repositories/{id}")
public class RepositoryAnalysisController {
    private final RepositoryAnalysisService service;
    public RepositoryAnalysisController(RepositoryAnalysisService service) { this.service = service; }

    @GetMapping("/dependencies")
    AnalysisView.Exploration dependencies(@PathVariable UUID id,
            @RequestParam(defaultValue="SYMBOL") AnalysisView.View view,
            @RequestParam(defaultValue="FORWARD") AnalysisView.Direction direction,
            @RequestParam(required=false) String node, @RequestParam(required=false) String snapshot,
            @RequestParam(required=false) Relation kind, @RequestParam(defaultValue="false") boolean includeHeuristic,
            @RequestParam(defaultValue="128") int limit) {
        return service.load(id).explore(view, direction, node, snapshot, kind, includeHeuristic, limit);
    }
    record Request(String snapshot, String node, Integer maxDepth, Boolean includeHeuristic) {
        @JsonAnySetter public void unknown(String key, Object value) { throw AnalysisView.invalid(); }
    }
    @PostMapping("/impact-analysis")
    ImpactTraversal.Result impact(@PathVariable UUID id, @RequestBody Request request) {
        var view = service.load(id);
        var seed = view.select(request.node(), request.snapshot());
        return new ImpactTraversal(view, ImpactTraversal.Bounds.DEFAULT).run(seed,
                request.maxDepth() == null ? 6 : request.maxDepth(), Boolean.TRUE.equals(request.includeHeuristic()));
    }
}
