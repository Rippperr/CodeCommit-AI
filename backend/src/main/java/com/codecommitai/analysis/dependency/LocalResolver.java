package com.codecommitai.analysis.dependency;

import java.util.*;

import static com.codecommitai.analysis.dependency.DependencyGraph.*;
import static com.codecommitai.analysis.dependency.DependencyAnalysis.*;

/** Indexes only the current build. Lists preserve ambiguity, including duplicate qualified types. */
final class LocalResolver {
    private record MemberKey(Id owner, String name, Kind kind) {}
    private final Facts facts;
    private final Map<String, List<Declaration>> types = new HashMap<>();
    private final Map<MemberKey, List<Declaration>> callables = new HashMap<>();
    private final Set<String> topNames = new HashSet<>();

    LocalResolver(Facts facts) {
        this.facts = facts;
        for (var d : facts.nodes) {
            switch (d.id().kind()) {
                case FILE -> { }
                case METHOD, CONSTRUCTOR -> callables.computeIfAbsent(new MemberKey(d.owner(), d.name(), d.id().kind()),
                        key -> new ArrayList<>()).add(d);
                default -> {
                    types.computeIfAbsent(d.id().qualified(), key -> new ArrayList<>()).add(d);
                    if (d.owner().kind() == Kind.FILE) topNames.add(d.name());
                }
            }
        }
    }
    DependencyGraph graph(UUID repository, boolean complete) {
        List<Binding> results = new ArrayList<>();
        long edges = 0;
        for (Occurrence site : facts.sites) {
            Binding binding = complete ? resolve(site) : null;
            if (binding == null) binding = new Binding(site, null, Confidence.UNRESOLVED,
                    complete ? Reason.NO_SUPPORTED_BINDING : Reason.INCOMPLETE_INPUT);
            else check(++edges, facts.limits.edges());
            results.add(binding);
        }
        return new DependencyGraph(repository, facts.nodes, results, !complete);
    }
    private Binding resolve(Occurrence ref) {
        Scope context = facts.scopes.get(ref.source().file());
        return switch (ref.form()) {
            case UNSUPPORTED, WILDCARD_IMPORT, STATIC_WILDCARD_IMPORT -> null;
            case IMPORT -> confirmed(ref, absoluteType(context, ref.name()), Reason.EXACT_TYPE);
            case STATIC_IMPORT -> {
                int dot = ref.name().lastIndexOf('.');
                if (dot < 1) yield null;
                var owner = absoluteType(context, ref.name().substring(0, dot));
                yield member(context, ref, owner, ref.name().substring(dot + 1), Kind.METHOD, true);
            }
            case TYPE -> {
                var target = lookup(context, ref.name(), ref);
                if (target == null) yield null;
                if (ref.kind() == Relation.IMPLEMENTS && target.id().kind() != Kind.INTERFACE) yield null;
                if (ref.kind() == Relation.EXTENDS) {
                    Kind expected = ref.source().kind() == Kind.INTERFACE ? Kind.INTERFACE : Kind.CLASS;
                    if (target.id().kind() != expected) yield null;
                }
                yield confirmed(ref, target, Reason.EXACT_TYPE);
            }
            case STATIC_CALL, NEW -> {
                boolean constructor = ref.form() == Form.NEW;
                if (!constructor && context.valueShadows.contains(ref.receiver())) yield null;
                var owner = lookup(context, ref.receiver(), ref);
                if (owner == null) yield null;
                yield member(context, ref, owner, constructor ? owner.name() : ref.name(),
                        constructor ? Kind.CONSTRUCTOR : Kind.METHOD, false);
            }
        };
    }
    private Declaration lookup(Scope scope, String name, Occurrence ref) {
        String first = name.split("\\.", 2)[0];
        if (scope.typeShadows.contains(first) || scope.openImports) return null;
        boolean topHeader = (ref.kind() == Relation.EXTENDS || ref.kind() == Relation.IMPLEMENTS)
                && types.getOrDefault(ref.source().qualified(), List.of()).stream()
                    .allMatch(d -> d.owner().kind() == Kind.FILE);
        if (scope.inheritedScope && !topHeader) return null;
        if (name.contains(".")) {
            if (topNames.contains(first) || scope.imports.containsKey(first)) return null;
            return absoluteType(scope, name);
        }
        Set<String> imports = scope.imports.get(name);
        if (imports != null) return imports.size() == 1 ? absoluteType(scope, imports.iterator().next()) : null;
        return absoluteType(scope, scope.pkg.isEmpty() ? name : scope.pkg + "." + name);
    }
    private Declaration absoluteType(Scope scope, String qualified) {
        var matches = types.getOrDefault(qualified, List.of());
        if (matches.size() != 1) return null;
        var type = matches.getFirst();
        if (type.owner().kind() != Kind.FILE || !accessible(scope, type)) return null;
        return type;
    }
    private boolean accessible(Scope scope, Declaration declaration) {
        var info = facts.members.get(declaration.id());
        return info.publicAccess() || (!info.privateAccess()
                && scope.pkg.equals(facts.scopes.get(declaration.id().file()).pkg));
    }
    private Binding member(Scope scope, Occurrence ref, Declaration owner, String name, Kind kind, boolean importing) {
        if (owner == null || facts.members.get(owner.id()).hasParents()) return null;
        if (kind == Kind.CONSTRUCTOR && facts.members.get(owner.id()).isAbstract()) return null;
        var matches = callables.getOrDefault(new MemberKey(owner.id(), name, kind), List.of());
        if (matches.size() != 1) return null;
        var target = matches.getFirst();
        var info = facts.members.get(target.id());
        if (!accessible(scope, target) || (kind == Kind.METHOD && !info.isStatic())) return null;
        if (importing) return confirmed(ref, target, Reason.EXPLICIT_STATIC_IMPORT);
        if (info.varargs() || info.parameters() != ref.arguments()) return null;
        if (ref.arguments() == 0) return confirmed(ref, target, Reason.EXACT_ZERO_ARGUMENT_CALL);
        return new Binding(ref, target.id(), Confidence.HEURISTIC, Reason.UNCHECKED_ARGUMENT_TYPES);
    }
    private Binding confirmed(Occurrence occurrence, Declaration target, Reason reason) {
        return target == null ? null : new Binding(occurrence, target.id(), Confidence.CONFIRMED, reason);
    }
}
