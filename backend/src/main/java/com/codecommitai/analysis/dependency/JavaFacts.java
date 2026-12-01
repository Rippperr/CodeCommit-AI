package com.codecommitai.analysis.dependency;

import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers;
import com.github.javaparser.ast.type.*;

import java.util.*;
import java.util.stream.Collectors;

import static com.codecommitai.analysis.dependency.DependencyGraph.*;
import static com.codecommitai.analysis.dependency.DependencyAnalysis.*;

/** ASTs live only during extraction of one file. */
final class JavaFacts {
    private final Source input;
    private final Facts facts;
    private final Scope scope;
    private final Id file;

    JavaFacts(Source input, Facts facts, CompilationUnit unit) {
        this.input = input;
        this.facts = facts;
        scope = new Scope(unit.getPackageDeclaration().map(p -> p.getNameAsString()).orElse(""));
        facts.scopes.put(input.file(), scope);
        file = id(Kind.FILE, input.path());
    }

    private Id id(Kind kind, String qualified) {
        // Bound repeated owner prefixes as well as the number of declarations.
        check(qualified.length(), 4096);
        return new Id(input.repository(), input.file(), kind, qualified);
    }
    private static Span span(Node n) {
        var r = n.getRange().orElseThrow(() -> new IllegalArgumentException("Missing source range"));
        return new Span(r.begin.line, r.begin.column, r.end.line, r.end.column);
    }
    void extract(CompilationUnit unit) {
        // Empty compilation units have no reliable token coordinates.
        Span range = input.content().isBlank() ? new Span(1, 1, 1, 1) : span(unit);
        facts.declare(new Declaration(file, input.path(), input.path(), null, "", range), null);
        for (var imp : unit.getImports()) {
            String name = imp.getNameAsString();
            Form form = imp.isStatic() ? Form.STATIC_IMPORT : Form.IMPORT;
            if (imp.isAsterisk()) form = imp.isStatic() ? Form.STATIC_WILDCARD_IMPORT : Form.WILDCARD_IMPORT;
            if (imp.isStatic() || imp.isAsterisk()) scope.openImports = true;
            else scope.imports.computeIfAbsent(imp.getName().getIdentifier(), k -> new HashSet<>()).add(name);
            occurrence(file, Relation.IMPORTS, imp, name, "", -1, form);
        }
        // Deliberately file-wide: a false shadow suppresses a binding rather than selecting a wrong target.
        unit.walk(n -> {
            if (n instanceof Parameter p) scope.valueShadows.add(p.getNameAsString());
            if (n instanceof VariableDeclarator v) scope.valueShadows.add(v.getNameAsString());
            if (n instanceof TypePatternExpr p) scope.valueShadows.add(p.getNameAsString());
            if (n instanceof EnumConstantDeclaration e) scope.valueShadows.add(e.getNameAsString());
            if (n instanceof TypeParameter t) scope.typeShadows.add(t.getNameAsString());
            if (n instanceof TypeDeclaration<?> t && !(t.getParentNode().orElse(null) instanceof CompilationUnit))
                scope.typeShadows.add(t.getNameAsString());
        });
        for (var type : unit.getTypes()) type(type, file, scope.pkg);
    }
    private void type(TypeDeclaration<?> type, Id owner, String prefix) {
        Kind kind = switch (type) {
            case ClassOrInterfaceDeclaration c -> c.isInterface() ? Kind.INTERFACE : Kind.CLASS;
            case EnumDeclaration ignored -> Kind.ENUM;
            case RecordDeclaration ignored -> Kind.RECORD;
            case AnnotationDeclaration ignored -> Kind.ANNOTATION;
            default -> throw new IllegalArgumentException("Unsupported declaration");
        };
        String name = type.getNameAsString();
        Id symbol = id(kind, prefix.isEmpty() ? name : prefix + "." + name);
        boolean parents = type instanceof ClassOrInterfaceDeclaration c
                && (!c.getExtendedTypes().isEmpty() || !c.getImplementedTypes().isEmpty())
                || type instanceof EnumDeclaration || type instanceof RecordDeclaration;
        scope.inheritedScope |= parents;
        declare(symbol, name, owner, "", type, type, -1, false, parents);
        if (type instanceof ClassOrInterfaceDeclaration c) {
            c.getExtendedTypes().forEach(t -> typeRef(symbol, Relation.EXTENDS, t));
            c.getImplementedTypes().forEach(t -> typeRef(symbol, Relation.IMPLEMENTS, t));
        }
        if (type instanceof EnumDeclaration e) e.getImplementedTypes().forEach(t -> typeRef(symbol, Relation.IMPLEMENTS, t));
        if (type instanceof RecordDeclaration r) {
            r.getImplementedTypes().forEach(t -> typeRef(symbol, Relation.IMPLEMENTS, t));
            r.getParameters().forEach(p -> uses(symbol, p.getType()));
        }
        for (var member : type.getMembers()) {
            if (member instanceof TypeDeclaration<?> nested) type(nested, symbol, symbol.qualified());
            if (member instanceof FieldDeclaration field)
                field.getVariables().forEach(v -> uses(symbol, v.getType()));
            if (member instanceof CallableDeclaration<?> c)
                callable(symbol, c, c, c.getParameters(), c instanceof MethodDeclaration);
            if (member instanceof CompactConstructorDeclaration c && type instanceof RecordDeclaration r)
                callable(symbol, c, c, r.getParameters(), false);
        }
    }
    private void declare(Id symbol, String name, Id owner, String signature, Node n, NodeWithModifiers<?> mods,
                         int parameters, boolean varargs, boolean parents) {
        var info = new Member(mods.hasModifier(Modifier.Keyword.PUBLIC), mods.hasModifier(Modifier.Keyword.PRIVATE),
                mods.hasModifier(Modifier.Keyword.STATIC), varargs, parameters, parents,
                mods.hasModifier(Modifier.Keyword.ABSTRACT));
        facts.declare(new Declaration(symbol, input.path(), name, owner, signature, span(n)), info);
    }
    private void callable(Id owner, BodyDeclaration<?> n, NodeWithModifiers<?> mods, NodeList<Parameter> params,
                          boolean method) {
        String name = method ? ((MethodDeclaration)n).getNameAsString()
                : owner.qualified().substring(owner.qualified().lastIndexOf('.') + 1);
        String signature = params.stream().map(p -> signatureType(p.getType()) + (p.isVarArgs() ? "[]" : ""))
                .collect(Collectors.joining(",", "(", ")"));
        Kind kind = method ? Kind.METHOD : Kind.CONSTRUCTOR;
        Id symbol = id(kind, owner.qualified() + "." + name + signature);
        declare(symbol, name, owner, signature, n, mods, params.size(), params.stream().anyMatch(Parameter::isVarArgs), false);
        params.forEach(p -> uses(symbol, p.getType()));
        if (n instanceof MethodDeclaration m) {
            uses(symbol, m.getType());
            m.getBody().ifPresent(body -> calls(symbol, body));
        } else if (n instanceof ConstructorDeclaration c) calls(symbol, c.getBody());
        else calls(symbol, ((CompactConstructorDeclaration)n).getBody());
    }
    private static String signatureType(Type type) {
        if (type instanceof ArrayType a) return signatureType(a.getComponentType()) + "[]";
        if (type instanceof ClassOrInterfaceType c) return c.getNameWithScope();
        if (type instanceof PrimitiveType p) return p.getType().asString();
        throw new IllegalArgumentException("Unsupported parameter identity");
    }
    private void typeRef(Id owner, Relation relation, ClassOrInterfaceType type) {
        occurrence(owner, relation, type, type.getNameWithScope(), "", -1, Form.TYPE);
    }
    private void uses(Id owner, Type type) {
        if (type instanceof ArrayType a) uses(owner, a.getComponentType());
        if (type instanceof WildcardType w) {
            w.getExtendedType().ifPresent(t -> uses(owner, t));
            w.getSuperType().ifPresent(t -> uses(owner, t));
        }
        if (type instanceof ClassOrInterfaceType c) {
            typeRef(owner, Relation.USES, c);
            for (var part = c; part != null; part = part.getScope().orElse(null))
                part.getTypeArguments().ifPresent(args -> args.forEach(t -> uses(owner, t)));
        }
    }
    private void calls(Id owner, Node root) {
        Deque<Node> pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            Node n = pending.pop();
            if (n instanceof LambdaExpr || n instanceof BodyDeclaration<?>) continue;
            if (n instanceof MethodCallExpr m) {
                String receiver = m.getScope().filter(NameExpr.class::isInstance)
                        .map(s -> s.asNameExpr().getNameAsString()).orElse("");
                occurrence(owner, Relation.CALLS, m, m.getNameAsString(), receiver, m.getArguments().size(),
                        receiver.isEmpty() || m.getTypeArguments().isPresent() ? Form.UNSUPPORTED : Form.STATIC_CALL);
            }
            if (n instanceof ObjectCreationExpr c) {
                occurrence(owner, Relation.CALLS, c, "<init>", c.getType().getNameWithScope(), c.getArguments().size(),
                        c.getAnonymousClassBody().isEmpty() && c.getScope().isEmpty()
                                && c.getTypeArguments().isEmpty() && c.getType().getTypeArguments().isEmpty()
                                ? Form.NEW : Form.UNSUPPORTED);
            }
            var children = n.getChildNodes();
            for (int i = children.size() - 1; i >= 0; i--) pending.push(children.get(i));
        }
    }
    private void occurrence(Id owner, Relation relation, Node n, String name, String receiver, int args, Form form) {
        facts.reference(new Occurrence(owner, relation, form, name, receiver, args, span(n)));
    }
}
