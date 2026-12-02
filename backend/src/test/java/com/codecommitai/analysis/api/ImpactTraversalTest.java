package com.codecommitai.analysis.api;

import com.codecommitai.analysis.dependency.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static com.codecommitai.analysis.dependency.DependencyGraph.*;
import static org.junit.jupiter.api.Assertions.*;

class ImpactTraversalTest {
    @Test void diamondCycleAndDuplicateSitesHaveOneDeterministicShortestWitness() {
        UUID repo = UUID.randomUUID();
        var sources = new ArrayList<DependencyAnalysis.Source>();
        var texts = List.of("class Clock { static void now(){ Clock.now(); Top.go(); } }",
                "class Invoice { static void due(){ Clock.now(); Clock.now(); } }",
                "class Another { static void due(){ Clock.now(); } }",
                "class Top { static void go(){ Invoice.due(); Another.due(); } void idle(){} }");
        for (int i = 0; i < texts.size(); i++)
            sources.add(new DependencyAnalysis.Source(repo, new UUID(0,i), "F"+i+".java", texts.get(i)));
        var graph = new DependencyAnalysis().build(repo, sources, DependencyAnalysis.Limits.DEFAULT, true);
        var data = new AnalysisView(graph,"s",false);
        var seed = graph.nodes().stream().map(Declaration::id).filter(i -> i.qualified().equals("Clock.now()")).findFirst().orElseThrow();
        var bounds = ImpactTraversal.Bounds.DEFAULT;
        var full = new ImpactTraversal(data,bounds).run(seed,6,false);
        assertEquals(2, full.direct().size());
        assertEquals(1, full.indirect().size());
        var top = full.indirect().getFirst();
        assertEquals(2, top.distance());
        assertEquals(full.direct().getFirst().node().id(), top.path().getFirst().to());
        assertEquals(data.node(seed).id(), top.path().getLast().to());
        assertEquals(ImpactTraversal.Status.EXHAUSTED, full.status());
        assertEquals(full, new ImpactTraversal(data,bounds).run(seed,6,false));
        assertEquals(full, new ImpactTraversal(data,new ImpactTraversal.Bounds(4,100,3,4)).run(seed,6,false));
        var visitedLimit = new ImpactTraversal(data,new ImpactTraversal.Bounds(3,100,3,4)).run(seed,6,false);
        assertEquals(ImpactTraversal.Status.WORK_LIMIT,visitedLimit.status());
        assertEquals(2,visitedLimit.direct().size());
        assertTrue(visitedLimit.indirect().isEmpty());
        assertEquals(ImpactTraversal.Status.DEPTH_LIMIT, new ImpactTraversal(data,bounds).run(seed,1,false).status());
        assertEquals(ImpactTraversal.Status.WORK_LIMIT, new ImpactTraversal(data,new ImpactTraversal.Bounds(10,1,10,10)).run(seed,6,false).status());
        assertEquals(ImpactTraversal.Status.RESPONSE_LIMIT, new ImpactTraversal(data,new ImpactTraversal.Bounds(10,100,1,10)).run(seed,6,false).status());
        assertEquals(ImpactTraversal.Status.RESPONSE_LIMIT, new ImpactTraversal(data,new ImpactTraversal.Bounds(10,100,10,2)).run(seed,6,false).status());
    }

    @Test void filteredOccurrencesConsumeWorkAndAnExactDepthBoundaryCanExhaustNaturally() {
        UUID repo = UUID.randomUUID();
        var sources = List.of(
                new DependencyAnalysis.Source(repo, new UUID(0,1), "A.java", "class A { static void a(int n){} }"),
                new DependencyAnalysis.Source(repo, new UUID(0,2), "B.java", "class B { void b(){ A.a(1); A.a(2); } }"));
        var graph = new DependencyAnalysis().build(repo, sources, DependencyAnalysis.Limits.DEFAULT, true);
        var view = new AnalysisView(graph, "s", false);
        for (var seed : graph.nodes().stream().map(Declaration::id)
                .filter(id -> List.of("A.a(int)", "A.java").contains(id.qualified())).toList()) {
            var filtered = new ImpactTraversal(view, new ImpactTraversal.Bounds(10,1,10,10)).run(seed,1,false);
            assertTrue(filtered.direct().isEmpty());
            // The file index needs one representative from the single heuristic group.
            assertEquals(seed.kind() == Kind.FILE ? ImpactTraversal.Status.EXHAUSTED : ImpactTraversal.Status.WORK_LIMIT,
                    filtered.status());
            var reached = new ImpactTraversal(view, ImpactTraversal.Bounds.DEFAULT).run(seed,1,true);
            assertEquals(1, reached.direct().size());
            assertEquals(ImpactTraversal.Status.EXHAUSTED, reached.status());
        }
    }

    @Test void confidenceFollowsTheReturnedPathInBothViews() {
        UUID repo = UUID.randomUUID();
        List<DependencyAnalysis.Source> sources = List.of(
                new DependencyAnalysis.Source(repo, UUID.randomUUID(),"A.java","class A { static void a(int i){} }"),
                new DependencyAnalysis.Source(repo, UUID.randomUUID(),"B.java","class B { static void b(){ A.a(1); } }"),
                new DependencyAnalysis.Source(repo, UUID.randomUUID(),"C.java","class C { void c(){ B.b(); } }"));
        var graph = new DependencyAnalysis().build(repo,sources,DependencyAnalysis.Limits.DEFAULT,true);
        var data = new AnalysisView(graph,"s",false);
        for (var seed : graph.nodes().stream().map(Declaration::id)
                .filter(id -> List.of("A.a(int)","A.java").contains(id.qualified())).toList()) {
            var bounds = ImpactTraversal.Bounds.DEFAULT;
            assertTrue(new ImpactTraversal(data,bounds).run(seed,6,false).direct().isEmpty());
            var optIn = new ImpactTraversal(data,bounds).run(seed,6,true);
            assertEquals(Confidence.HEURISTIC,optIn.indirect().getFirst().confidence());
            assertEquals(Confidence.CONFIRMED,optIn.indirect().getFirst().path().getFirst().confidence());
            assertEquals(seed.kind() == Kind.FILE ? Relation.DEPENDS_ON : Relation.CALLS,
                    optIn.direct().getFirst().path().getFirst().kind());
        }
    }
}
