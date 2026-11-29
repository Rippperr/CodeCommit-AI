
package com.codecommitai.codechunk.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Position;
import com.github.javaparser.Range;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.AnnotationDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.EnumConstantDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public class JavaSourceParser {

    private JavaParser newParser() {
        ParserConfiguration configuration = new ParserConfiguration();

        // AST columns are used as string offsets on shared declaration lines.
        configuration.setTabSize(1);
        configuration.setLanguageLevel(
                ParserConfiguration.LanguageLevel.BLEEDING_EDGE
        );

        return new JavaParser(configuration);
    }

    public List<ParsedCodeUnit> parse(String sourceCode) {

        if (sourceCode == null || sourceCode.isBlank()) {
            return List.of();
        }

        try {
            ParseResult<CompilationUnit> parseResult =
                    newParser().parse(sourceCode);

            CompilationUnit compilationUnit =
                    parseResult.getResult()
                            .orElseThrow(() ->
                                    new JavaSourceParsingException(
                                            "Java source could not be parsed"
                                    )
                            );

            if (!parseResult.isSuccessful()) {
                throw new JavaSourceParsingException(
                        "Java source contains parsing problems: "
                                + parseResult.getProblems()
                );
            }

            String packageName =
                    compilationUnit.getPackageDeclaration()
                            .map(declaration ->
                                    declaration.getNameAsString()
                            )
                            .orElse("");

            List<ParsedCodeUnit> codeUnits = new ArrayList<>();

            List<String> lines = Arrays.asList(sourceCode.split("\\r\\n|\\r|\\n", -1));
            extractTypes(
                    compilationUnit,
                    lines,
                    packageName,
                    codeUnits
            );

            extractMethods(
                    compilationUnit,
                    lines,
                    packageName,
                    codeUnits
            );

            extractConstructors(
                    compilationUnit,
                    lines,
                    packageName,
                    codeUnits
            );

            // V3 limits are PostgreSQL character counts. Use the existing whole-file
            // fallback if an identity cannot be stored without losing information.
            for (ParsedCodeUnit unit : codeUnits) {
                if (exceedsLimit(unit.symbolName(), 255) || exceedsLimit(unit.parentSymbol(), 500)
                        || exceedsLimit(unit.qualifiedName(), 1000)) {
                    throw new JavaSourceParsingException("Java identity exceeds chunk metadata limits");
                }
            }
            return List.copyOf(codeUnits);

        } catch (JavaSourceParsingException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new JavaSourceParsingException(
                    "Failed to parse Java source code",
                    exception
            );
        }
    }

    private boolean exceedsLimit(String value, int maximum) {
        return value != null && value.codePointCount(0, value.length()) > maximum;
    }

    private void extractTypes(
            CompilationUnit compilationUnit,
            List<String> lines,
            String packageName,
            List<ParsedCodeUnit> codeUnits
    ) {

        List<TypeDeclaration> types =
                compilationUnit.findAll(TypeDeclaration.class);

        for (TypeDeclaration<?> type : types) {

            String chunkType = determineTypeKind(type);

            String parentName = enclosingTypeName(type, packageName);
            String qualifiedName = typeName(type, parentName, packageName);

            addTypeContext(
                    type,
                    type == compilationUnit.getType(0),
                    lines,
                    type.getNameAsString(),
                    chunkType,
                    parentName,
                    qualifiedName,
                    codeUnits
            );
        }
    }

    private String determineTypeKind(TypeDeclaration<?> type) {

        if (type instanceof ClassOrInterfaceDeclaration declaration) {
            return declaration.isInterface()
                    ? "INTERFACE"
                    : "CLASS";
        }

        if (type instanceof EnumDeclaration) {
            return "ENUM";
        }

        if (type instanceof RecordDeclaration) {
            return "RECORD";
        }

        if (type instanceof AnnotationDeclaration) {
            return "ANNOTATION";
        }

        return "TYPE";
    }

    private void addTypeContext(
            TypeDeclaration<?> type,
            boolean includeFileHeader,
            List<String> lines,
            String symbolName,
            String chunkType,
            String parentName,
            String qualifiedName,
            List<ParsedCodeUnit> codeUnits
    ) {

        Range range = type.getRange().orElseThrow();
        Position cursor = includeFileHeader ? new Position(1, 1) : range.begin;
        List<Range> excluded = new ArrayList<>();
        collectExcludedRanges(type, excluded);
        excluded.sort(Comparator.comparing(member -> member.begin));

        BitSet contextLines = new BitSet();
        for (Range member : excluded) {
            markContextGap(lines, contextLines, cursor, member.begin);
            cursor = member.end.right(1);
        }
        markContextGap(lines, contextLines, cursor, range.end.right(1));

        int segment = 0;
        for (int start = contextLines.nextSetBit(1); start >= 0; ) {
            int end = contextLines.nextClearBit(start) - 1;
            String content = sourceSlice(lines, start, end);
            if (!content.isBlank()) {
                codeUnits.add(new ParsedCodeUnit(chunkType, symbolName, parentName,
                        start, end, content, qualifiedName, segment++));
            }
            start = contextLines.nextSetBit(end + 1);
        }
    }

    private void collectExcludedRanges(Node parent, List<Range> excluded) {
        for (Node child : parent.getChildNodes()) {
            if (child instanceof MethodDeclaration || child instanceof ConstructorDeclaration
                    || child instanceof CompactConstructorDeclaration || child instanceof TypeDeclaration<?>) {
                excluded.add(child.getRange().orElseThrow());
            } else {
                collectExcludedRanges(child, excluded);
            }
        }
    }

    // Mark whole lines touched by context between excluded AST ranges [from, to).
    // Shared lines are citable in both chunks. Indentation alone does not include a member.
    private void markContextGap(List<String> lines, BitSet selected, Position from, Position to) {
        for (int line = from.line; line <= to.line; line++) {
            String text = lines.get(line - 1);
            int start = line == from.line ? from.column - 1 : 0;
            int end = line == to.line ? to.column - 1 : text.length();
            if ((line > from.line && line < to.line) || !text.substring(start, end).isBlank()) {
                selected.set(line);
            }
        }
    }

    private void extractMethods(
            CompilationUnit compilationUnit,
            List<String> lines,
            String packageName,
            List<ParsedCodeUnit> codeUnits
    ) {

        List<MethodDeclaration> methods =
                compilationUnit.findAll(MethodDeclaration.class);

        for (MethodDeclaration method : methods) {

            String parentName = enclosingTypeName(method, packageName);
            String qualifiedName = callableName(parentName, method.getNameAsString(), method.getParameters());

            addCodeUnit(
                    method,
                    lines,
                    method.getNameAsString(),
                    "METHOD",
                    parentName,
                    qualifiedName,
                    codeUnits
            );
        }
    }

    private void extractConstructors(
            CompilationUnit compilationUnit,
            List<String> lines,
            String packageName,
            List<ParsedCodeUnit> codeUnits
    ) {

        compilationUnit.walk(constructor -> {
            String name;
            List<Parameter> parameters;
            if (constructor instanceof ConstructorDeclaration ordinary) {
                name = ordinary.getNameAsString();
                parameters = ordinary.getParameters();
            } else if (constructor instanceof CompactConstructorDeclaration compact) {
                name = compact.getNameAsString();
                RecordDeclaration record = compact.getParentNode().map(RecordDeclaration.class::cast).orElseThrow();
                parameters = record.getParameters();
            } else {
                return;
            }

            String parentName = enclosingTypeName(constructor, packageName);
            String qualifiedName = callableName(parentName, name, parameters);

            addCodeUnit(
                    constructor,
                    lines,
                    name,
                    "CONSTRUCTOR",
                    parentName,
                    qualifiedName,
                    codeUnits
            );
        });
    }

    private String callableName(String owner, String name, List<Parameter> parameters) {
        String types = parameters.stream()
                .map(p -> p.getType().asString().replace(", ", ",") + (p.isVarArgs() ? "[]" : ""))
                .collect(Collectors.joining(",", "(", ")"));
        return qualify(owner, name + types);
    }

    private String enclosingTypeName(Node node, String packageName) {
        Node child = node;
        while (child.getParentNode().isPresent()) {
            Node parent = child.getParentNode().orElseThrow();
            if (parent instanceof TypeDeclaration<?> type) {
                return typeName(type, enclosingTypeName(type, packageName), packageName);
            }
            // Only body members belong to the anonymous type. Constructor arguments
            // and the scope of a qualified 'new' are evaluated in the outer scope.
            if (child instanceof BodyDeclaration<?> && (parent instanceof ObjectCreationExpr
                    || parent instanceof EnumConstantDeclaration)) {
                String owner = enclosingTypeName(parent, packageName);
                return qualify(owner, positionMarker("anonymous", parent.getEnd().orElseThrow()));
            }
            child = parent;
        }
        return null;
    }

    private String typeName(TypeDeclaration<?> type, String owner, String packageName) {
        String name = type.getNameAsString();
        if (type.getParentNode().orElseThrow() instanceof Statement) {
            name = positionMarker("local", type.getBegin().orElseThrow()) + "." + name;
        }
        return qualify(owner == null ? packageName : owner, name);
    }

    private String positionMarker(String kind, Position position) {
        return "<" + kind + "@" + position.line + ":" + position.column + ">";
    }

    private String qualify(String owner, String name) {
        return owner == null || owner.isEmpty() ? name : owner + "." + name;
    }

    private void addCodeUnit(
            Node node,
            List<String> lines,
            String symbolName,
            String chunkType,
            String parentSymbol,
            String qualifiedName,
            List<ParsedCodeUnit> codeUnits
    ) {

        Optional<Range> range = node.getRange();

        if (range.isEmpty()) {
            return;
        }

        Position begin = range.get().begin;
        Position end = range.get().end;

        String content = sourceSlice(lines, begin.line, end.line);

        codeUnits.add(
                new ParsedCodeUnit(
                        chunkType,
                        symbolName,
                        parentSymbol,
                        begin.line,
                        end.line,
                        content,
                        qualifiedName,
                        0
                )
        );
    }

    // Normalize physical Java line separators to LF, retaining all characters on each line.
    private String sourceSlice(List<String> lines, int start, int end) {
        return String.join("\n", lines.subList(start - 1, end));
    }

    public record ParsedCodeUnit(
            String chunkType,
            String symbolName,
            String parentSymbol,
            int startLine,
            int endLine,
            String content,
            String qualifiedName,
            int segmentIndex
    ) {

        // Compatibility with existing seven-argument usages.
        public ParsedCodeUnit(
                String chunkType,
                String symbolName,
                String parentSymbol,
                int startLine,
                int endLine,
                String content,
                String qualifiedName
        ) {
            this(
                    chunkType,
                    symbolName,
                    parentSymbol,
                    startLine,
                    endLine,
                    content,
                    qualifiedName,
                    0
            );
        }

        // Compatibility with existing six-argument usages.
        public ParsedCodeUnit(
                String chunkType,
                String symbolName,
                String parentSymbol,
                int startLine,
                int endLine,
                String content
        ) {
            this(
                    chunkType,
                    symbolName,
                    parentSymbol,
                    startLine,
                    endLine,
                    content,
                    parentSymbol == null
                            ? symbolName
                            : parentSymbol + "." + symbolName,
                    0
            );
        }
    }

    public static class JavaSourceParsingException
            extends RuntimeException {

        public JavaSourceParsingException(String message) {
            super(message);
        }

        public JavaSourceParsingException(
                String message,
                Throwable cause
        ) {
            super(message, cause);
        }
    }
}
