package com.codecommitai.analysis.dependency;

import com.codecommitai.codechunk.parser.JavaSourceParser;
import com.codecommitai.security.source.SensitiveSourcePolicy;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.codecommitai.analysis.dependency.DependencyGraph.*;

/** Pure build over one caller-supplied repository. Snapshot provenance belongs to the caller. */
public final class DependencyAnalysis {
    public record Source(UUID repository, UUID file, String path, String content) {
        @Override public String toString() { return "Dependency source"; }
    }
    public record Limits(int files, long bytes, int declarations, int occurrences, int edges) {
        public static final Limits DEFAULT = new Limits(512, 8L << 20, 40_000, 100_000, 100_000);
        public Limits {
            if (files < 0 || bytes < 0 || declarations < 0 || occurrences < 0 || edges < 0)
                throw new IllegalArgumentException("Invalid graph limits");
        }
    }
    public static final class LimitExceeded extends RuntimeException {
        LimitExceeded() { super("Dependency graph build limit exceeded"); }
    }
    static void check(long count, long limit) {
        if (count > limit) throw new LimitExceeded();
    }
    static final class Facts {
        final Limits limits;
        final List<Declaration> nodes = new ArrayList<>();
        final List<Occurrence> sites = new ArrayList<>();
        final Map<Id, Member> members = new HashMap<>();
        final Map<UUID, Scope> scopes = new HashMap<>();
        final Set<Id> identities = new HashSet<>();
        Facts(Limits limits) { this.limits = limits; }
        void declare(Declaration declaration, Member member) {
            check(nodes.size() + 1L, limits.declarations);
            if (!identities.add(declaration.id())) throw new IllegalArgumentException("Duplicate declaration identity");
            nodes.add(declaration);
            members.put(declaration.id(), member);
        }
        void reference(Occurrence site) {
            check(sites.size() + 1L, limits.occurrences);
            sites.add(site);
        }
    }
    record Member(boolean publicAccess, boolean privateAccess, boolean isStatic, boolean varargs,
                  int parameters, boolean hasParents, boolean isAbstract) {}
    static final class Scope {
        final String pkg;
        final Map<String, Set<String>> imports = new HashMap<>();
        final Set<String> typeShadows = new HashSet<>();
        final Set<String> valueShadows = new HashSet<>();
        boolean openImports;
        boolean inheritedScope;
        Scope(String pkg) { this.pkg = pkg; }
    }

    public DependencyGraph build(UUID repository, List<Source> sources, Limits limits) {
        return build(repository, sources, limits, true);
    }

    public DependencyGraph build(UUID repository, List<Source> sources, Limits limits, boolean completeInput) {
        Objects.requireNonNull(repository);
        check(sources.size(), limits.files);
        long total = 0;
        Set<UUID> files = new HashSet<>();
        Set<String> paths = new HashSet<>();
        List<Source> eligible = new ArrayList<>();
        for (Source source : sources) {
            if (!repository.equals(source.repository) || source.file == null || !files.add(source.file))
                throw new IllegalArgumentException("Invalid repository input");
            if (source.content != null) {
                // UTF-16 length is a lower bound for well-formed UTF-8; avoid a large temporary allocation.
                check(total + source.content.length(), limits.bytes);
                if (source.content.length() > SensitiveSourcePolicy.MAX_SOURCE_BYTES) {
                    throw new LimitExceeded();
                }
                total += source.content.getBytes(StandardCharsets.UTF_8).length;
                check(total, limits.bytes);
            }
            if (!SensitiveSourcePolicy.safeSource(source.path, source.content)
                    || !source.path.endsWith(".java")) completeInput = false;
            else {
                if (!paths.add(source.path)) throw new IllegalArgumentException("Duplicate file path");
                eligible.add(source);
            }
        }
        eligible.sort(Comparator.comparing(Source::file));
        Facts facts = new Facts(limits);
        JavaSourceParser parser = new JavaSourceParser();
        for (Source source : eligible) {
            try {
                var unit = parser.parseCompilationUnit(source.content);
                new JavaFacts(source, facts, unit).extract(unit);
            } catch (JavaSourceParser.JavaSourceParsingException failure) {
                completeInput = false;
            } catch (StackOverflowError tooDeep) {
                throw new LimitExceeded();
            }
        }
        return new LocalResolver(facts).graph(repository, completeInput);
    }
}
