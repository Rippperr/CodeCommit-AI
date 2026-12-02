package com.codecommitai.analysis.api;

import com.codecommitai.analysis.dependency.DependencyAnalysis;
import com.codecommitai.analysis.dependency.DependencyGraph;
import com.codecommitai.codechunk.service.FilePublication;
import com.codecommitai.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.ObjectMapper;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit Surefire selector only. The name is outside ordinary test discovery. */
class DependencyAnalysisBenchmark extends PostgresIntegrationTest {
    private static final int WARMUP = 5, SAMPLES = 20;
    @Autowired AnalysisSnapshot snapshots;
    @Autowired ObjectMapper mapper;

    @Test void measureSequentialWorkloads() throws Exception {
        var runtime = Runtime.getRuntime();
        System.out.printf("BENCH env os=%s %s %s java=%s %s cpus=%d maxHeap=%d args=%s%n",
                System.getProperty("os.name"), System.getProperty("os.version"), System.getProperty("os.arch"),
                System.getProperty("java.vendor"), System.getProperty("java.runtime.version"), runtime.availableProcessors(),
                runtime.maxMemory(), ManagementFactory.getRuntimeMXBean().getInputArguments());
        for (int size : List.of(25,100,500)) measure(size);
    }

    private void measure(int size) throws Exception {
        UUID repo = new UUID(10,size);
        db.update("insert into repositories(id,github_id,owner,name,full_name) values (?,?,'bench',?,?)",
                repo,(long) size,"bench"+size,"bench/"+size);
        int bytes = 0;
        for (int i = 0; i < size; i++) {
            int parent = i == 0 ? size - 1 : (i - 1) / 2;
            String path = "N"+i+".java";
            String body = "package bench; final class N"+i+" { static void run(){ N"+parent+".run(); N"+parent+
                    ".run(); N"+parent+".weight(1); Math.abs(-1); } static void weight(int n){} }";
            byte[] source = body.getBytes(StandardCharsets.UTF_8);
            var sha = MessageDigest.getInstance("SHA-1");
            sha.update(("blob "+source.length+"\0").getBytes(StandardCharsets.US_ASCII));
            db.update("""
                    insert into repository_files(id,repository_id,path,file_name,content,file_size_bytes,
                    github_sha,chunker_version,chunking_outcome) values (?,?,?,?,?,?,?,?,'JAVA_SYNTAX')
                    """,new UUID(size,i),repo,path,path,body,(long)source.length,
                    HexFormat.of().formatHex(sha.digest(source)), FilePublication.VERSION);
            bytes += source.length;
        }
        Map<String,List<Long>> timings = new LinkedHashMap<>();
        long highestHeap = 0;
        for (int iteration = -WARMUP; iteration < SAMPLES; iteration++) {
            boolean record = iteration >= 0;
            long start = System.nanoTime();
            var capture = snapshots.capture(repo);
            start = lap(timings,"snapshot",start,record);
            var graph = new DependencyAnalysis().build(repo,capture.sources(),DependencyAnalysis.Limits.DEFAULT,capture.complete());
            start = lap(timings,"build",start,record);
            var view = new AnalysisView(graph,capture.identity(),capture.unsupported());
            start = lap(timings,"view",start,record);
            var deps = view.explore(AnalysisView.View.SYMBOL,AnalysisView.Direction.FORWARD,null,null,null,false,128);
            start = lap(timings,"explore",start,record);
            int depBytes = mapper.writeValueAsBytes(deps).length;
            lap(timings,"exploreJSON",start,record);
            assertEquals("COMPLETE",view.coverage.status());
            if (iteration == 0) {
                long summaries = graph.nodes().stream().filter(d -> d.id().kind()==DependencyGraph.Kind.FILE)
                        .flatMap(d -> graph.files().forward(d.id()).values().stream()).mapToLong(List::size).sum();
                long confirmed = graph.bindings().stream().filter(b -> b.confidence()==DependencyGraph.Confidence.CONFIRMED).count();
                System.out.printf("BENCH graph files=%d bytes=%d nodes=%d occurrences=%d confirmed=%d heuristic=%d unresolved=%d summaries=%d json=%d limited=%s%n",
                        size,bytes,graph.nodes().size(),graph.bindings().size(),confirmed,view.coverage.resolved()-confirmed,
                        view.coverage.unresolved(),summaries,depBytes,deps.limited());
                assertEquals(2L*size,confirmed);
            }
            for (var kind : List.of(DependencyGraph.Kind.FILE, DependencyGraph.Kind.METHOD)) {
                String qualified = kind==DependencyGraph.Kind.FILE ? "N0.java" : "bench.N0.run()";
                var seed = graph.nodes().stream().map(DependencyGraph.Declaration::id)
                        .filter(id -> id.qualified().equals(qualified)).findFirst().orElseThrow();
                start = System.nanoTime();
                var result = new ImpactTraversal(view,ImpactTraversal.Bounds.DEFAULT).run(seed,6,false);
                start = lap(timings,kind.name(),start,record);
                int jsonBytes = mapper.writeValueAsBytes(result).length;
                lap(timings,kind+"JSON",start,record);
                if (iteration == 0) {
                    var reached = new ArrayList<>(result.direct());
                    reached.addAll(result.indirect());
                    System.out.printf("BENCH impact files=%d seed=%s direct=%d indirect=%d distance=%d steps=%d status=%s json=%d%n",
                            size,kind,result.direct().size(),result.indirect().size(),
                            reached.stream().mapToInt(ImpactTraversal.Dependent::distance).max().orElse(0),
                            reached.stream().mapToInt(d -> d.path().size()).sum(),result.status(),jsonBytes);
                }
            }
            if (record) highestHeap = Math.max(highestHeap,ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
        }
        System.out.printf("BENCH heap files=%d highestIterationEndBytes=%d%n",size,highestHeap);
        timings.forEach((operation,values) -> {
            values.sort(null);
            System.out.printf(Locale.ROOT,"BENCH ms files=%d op=%s min=%.4f p50=%.4f p95=%.4f max=%.4f%n",
                    size,operation,values.getFirst()/1e6,values.get(9)/1e6,values.get(18)/1e6,values.getLast()/1e6);
        });
    }

    private static long lap(Map<String,List<Long>> timings, String name, long start, boolean record) {
        long end = System.nanoTime();
        if (record) timings.computeIfAbsent(name, ignored -> new ArrayList<>()).add(end-start);
        return System.nanoTime();
    }
}
