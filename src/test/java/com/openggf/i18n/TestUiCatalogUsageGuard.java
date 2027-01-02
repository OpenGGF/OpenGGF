package com.openggf.i18n;

import com.openggf.configuration.ConfigCatalog;
import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Checks real parsed callers; catalog edits cannot silently rename parameters used by Java. */
class TestUiCatalogUsageGuard {
    private static final Set<String> DYNAMIC_ADAPTERS = Set.of(
            "EngineSettingLabels.java", "EditorLabels.java", "EditorCommandPalette.java", "MasterTitleScreen.java",
            "StageplayWorkspace.java", "EngineSettingsScreen.java", "HubSetupChips.java", "LaunchConfigPanel.java",
            "EditorLevelTeams.java", "ObjectPropertyText.java", "SessionText.java", "DisplayHotkeyToasts.java");

    @Test
    void everyLiteralMessageAndNamedArgumentMatchesTheCanonicalCatalog() throws Exception {
        CatalogRepository repository = CatalogRepository.directory(Path.of("src/main/resources/i18n"));
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "Run catalog guards with the required JDK 25");
        List<Path> sources;
        try (var files = Files.walk(Path.of("src/main/java"))) {
            sources = files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().contains("/i18n/"))
                    .filter(p -> {
                        try { return Files.readString(p).contains("UiMessages.text("); }
                        catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
                    }).toList();
        }
        List<String> errors = new ArrayList<>();
        try (var manager = compiler.getStandardFileManager(null, Locale.ROOT, null)) {
            var task = (JavacTask) compiler.getTask(null, manager, null, List.of("-proc:none"), null,
                    manager.getJavaFileObjectsFromPaths(sources));
            for (CompilationUnitTree unit : task.parse()) {
                String owner = Path.of(unit.getSourceFile().toUri()).getFileName().toString();
                new TreeScanner<Void, Void>() {
                    @Override public Void visitLiteral(LiteralTree literal, Void unused) {
                        if (DYNAMIC_ADAPTERS.contains(owner) && literal.getValue() instanceof String id
                                && id.matches("(editor|settings|menu|hub|launch|legal|language|mutator|mod)\\.[a-z0-9_]+(?:\\.[a-z0-9_]+)*")) {
                            if (!repository.ids().contains(id)) errors.add(owner + ": unknown adapter ID " + id);
                            else if (owner.equals("SessionText.java") && !repository.contract(id).isEmpty())
                                errors.add(owner + ": session labels take no arguments, got " + id);
                        }
                        return super.visitLiteral(literal, unused);
                    }

                    @Override public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
                        if (owner.equals("HubSetupChips.java") && call.getMethodSelect().toString().equals("addToggle")) {
                            var labels = literalIds(call.getArguments().get(1));
                            assertNotNull(labels, "Toggle labels must declare their message IDs");
                            for (String label : labels) if (!repository.ids().contains(label + "_summary"))
                                errors.add(owner + ": missing toggle summary for " + label);
                        }
                        if (!call.getMethodSelect().toString().endsWith("UiMessages.text")) return super.visitMethodInvocation(call, unused);
                        Set<String> ids = literalIds(call.getArguments().getFirst());
                        if (ids == null) {
                            if (!DYNAMIC_ADAPTERS.contains(owner)) errors.add(owner + ": undeclared dynamic message ID " + call);
                            return super.visitMethodInvocation(call, unused);
                        }
                        Set<String> arguments = call.getArguments().size() == 1 ? Set.of() : mapNames(call.getArguments().get(1));
                        for (String id : ids) {
                            if (!repository.ids().contains(id)) errors.add(owner + ": unknown ID " + id);
                            else if (arguments != null && !arguments.equals(repository.contract(id).keySet()))
                                errors.add(owner + ": " + id + " expects " + repository.contract(id).keySet() + ", got " + arguments);
                        }
                        return super.visitMethodInvocation(call, unused);
                    }
                }.scan(unit, null);
            }
        }
        assertTrue(errors.isEmpty(), () -> String.join("\n", errors));
    }

    /**
     * A message formats only when the caller passes its declared argument names and kinds: numbers for
     * plural and number arguments, text for the rest. Anything else throws on the player's screen, in
     * every language. Names alone (above) let a {@code Path} through where text was required, so this
     * check reads the caller's types, for OpenGGF and for every first-party mod against its own catalog.
     */
    @Test
    void everyCallerPassesTheDeclaredArgumentNamesAndKinds() throws Exception {
        List<String> errors = new ArrayList<>();
        int checked = 0;
        for (Path module : catalogModules()) checked += checkCallers(module, errors);
        assertTrue(checked > 1000, "Only " + checked + " calls with arguments were found");
        assertTrue(errors.isEmpty(), () -> String.join("\n", errors));
    }

    static List<Path> catalogModules() throws java.io.IOException {
        return catalogModules(Path.of(""));
    }

    /** The host and each project two levels down that ships an English catalog. */
    static List<Path> catalogModules(Path root) throws java.io.IOException {
        List<Path> modules = new ArrayList<>(List.of(root));
        try (var groups = Files.newDirectoryStream(root, Files::isDirectory)) {
            for (Path group : groups) {
                // Each linked checkout has a host catalog at exactly the same depth as a mod.
                if (group.getFileName().toString().equals(".worktrees")) continue;
                try (var projects = Files.newDirectoryStream(group, Files::isDirectory)) {
                    for (Path project : projects)
                        if (Files.isDirectory(project.resolve("src/main/resources/i18n/source"))) modules.add(project);
                }
            }
        }
        Collections.sort(modules);
        return modules;
    }

    @Test
    void catalogDiscoveryStaysInsideThisCheckout(@TempDir Path root) throws Exception {
        Path example = root.resolve("examples/example");
        Path otherGroup = root.resolve("racing/time-attack");
        for (Path project : List.of(example, otherGroup, root.resolve(".worktrees/other-branch"))) {
            Files.createDirectories(project.resolve("src/main/resources/i18n/source"));
        }
        Files.createDirectories(root.resolve("examples/no-catalog/src/main/java"));
        assertEquals(List.of(root, example, otherGroup), catalogModules(root));
    }

    private static final Set<String> MESSAGE_OWNERS = Set.of("com.openggf.i18n.UiMessages",
            "com.openggf.i18n.LocaleView", "com.openggf.mods.ModMessages");

    /** Collection factories and comparisons also hold IDs, without looking a message up. */
    private static final Set<String> NOT_LOOKUPS = Set.of("of", "entry", "equals", "startsWith");

    private static int checkCallers(Path module, List<String> errors) throws Exception {
        CatalogRepository catalog = CatalogRepository.directory(module.resolve("src/main/resources/i18n"));
        List<Path> sources;
        try (var files = Files.walk(module.resolve("src/main/java"))) {
            sources = files.filter(p -> p.toString().endsWith(".java")).filter(p -> {
                try { return !module.toString().isEmpty() || Files.readString(p).contains("UiMessages.text("); }
                catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            }).toList();
        }
        if (sources.isEmpty()) return 0;
        String classPath = System.getProperty("java.class.path") + java.io.File.pathSeparator
                + Path.of(CatalogRepository.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var compiler = ToolProvider.getSystemJavaCompiler();
        // A mod may use another mod's library that is not on this classpath: unknown types are skipped below.
        var ignored = new DiagnosticCollector<JavaFileObject>();
        int[] checked = {0};
        try (var manager = compiler.getStandardFileManager(ignored, Locale.ROOT, null)) {
            var task = (JavacTask) compiler.getTask(null, manager, ignored,
                    List.of("-proc:none", "-cp", classPath, "-XDshould-stop.ifError=ATTR"), null,
                    manager.getJavaFileObjectsFromPaths(sources));
            var trees = Trees.instance(task);
            List<CompilationUnitTree> units = new ArrayList<>();
            task.parse().forEach(units::add);
            task.analyze();
            for (CompilationUnitTree unit : units) new TreePathScanner<Void, Void>() {
                @Override public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
                    TreePath here = getCurrentPath();
                    var target = trees.getElement(here);
                    boolean direct = target != null && target.getSimpleName().contentEquals("text")
                            && target.getEnclosingElement() instanceof TypeElement owner
                            && MESSAGE_OWNERS.contains(owner.getQualifiedName().toString());
                    var arguments = call.getArguments();
                    if (target != null && !NOT_LOOKUPS.contains(target.getSimpleName().toString()))
                        for (int i = 0; i < arguments.size(); i++) {
                            Set<String> ids = messageIds(new TreePath(here, arguments.get(i)));
                            if (ids == null || !direct && !catalog.ids().containsAll(ids)) continue;
                            MethodInvocationTree map = null;
                            for (int j = i + 1; j < arguments.size() && map == null; j++)
                                if (arguments.get(j) instanceof MethodInvocationTree next
                                        && next.getMethodSelect().toString().endsWith("Map.of")) map = next;
                            if (map == null && !(direct && arguments.size() == 1)) continue;
                            checked[0]++;
                            for (String id : ids) check(id, map, here, direct);
                        }
                    return super.visitMethodInvocation(call, unused);
                }

                private void check(String id, MethodInvocationTree map, TreePath here, boolean direct) {
                    String where = Path.of(unit.getSourceFile().toUri()).getFileName() + ":" + unit.getLineMap()
                            .getLineNumber(trees.getSourcePositions().getStartPosition(unit, here.getLeaf())) + ": " + id;
                    if (!catalog.ids().contains(id)) { errors.add(where + " is not in the catalog"); return; }
                    var contract = catalog.contract(id);
                    Map<String, TreePath> given = new TreeMap<>();
                    if (map != null) {
                        TreePath path = new TreePath(here, map);
                        for (int i = 0; i + 1 < map.getArguments().size(); i += 2) {
                            Set<String> name = messageIds(new TreePath(path, map.getArguments().get(i)));
                            if (name == null || name.size() != 1) return;
                            given.put(name.iterator().next(), new TreePath(path, map.getArguments().get(i + 1)));
                        }
                    }
                    if (!given.keySet().equals(contract.keySet())) {
                        errors.add(where + " expects " + contract.keySet() + ", got " + given.keySet());
                        return;
                    }
                    given.forEach((name, value) -> {
                        TypeMirror type = trees.getTypeMirror(value);
                        if (!accepts(contract.get(name), type, direct))
                            errors.add(where + ": " + name + " must be " + contract.get(name) + ", got " + type);
                    });
                }

                /** Unknown types pass, and so does a wrapper's own argument type, which it converts itself. */
                private boolean accepts(CatalogPattern.Kind kind, TypeMirror type, boolean direct) {
                    if (type == null) return true;
                    if (type.getKind().isPrimitive()) return kind == CatalogPattern.Kind.NUMBER
                            && type.getKind() != TypeKind.BOOLEAN && type.getKind() != TypeKind.CHAR;
                    if (type.getKind() != TypeKind.DECLARED) return true;
                    if (is(type, "java.lang.Number")) return kind == CatalogPattern.Kind.NUMBER;
                    if (is(type, "java.lang.CharSequence")) return kind == CatalogPattern.Kind.TEXT;
                    String name = task.getTypes().erasure(type).toString();
                    return name.equals("java.lang.Object") || !direct && !name.startsWith("java.");
                }

                private boolean is(TypeMirror type, String expected) {
                    var types = task.getTypes();
                    return types.isAssignable(types.erasure(type), task.getElements().getTypeElement(expected).asType());
                }

                private Set<String> messageIds(TreePath path) {
                    if (path.getLeaf() instanceof SwitchExpressionTree choices) {
                        Set<String> all = new HashSet<>();
                        for (CaseTree choice : choices.getCases()) {
                            if (!(choice.getBody() instanceof ExpressionTree body)) return null;
                            if (body.getKind() == Tree.Kind.METHOD_INVOCATION) return null;
                            Set<String> ids = messageIds(new TreePath(new TreePath(path, choice), body));
                            if (ids == null) return null;
                            all.addAll(ids);
                        }
                        return all;
                    }
                    if (trees.getElement(path) instanceof VariableElement variable)
                        return variable.getConstantValue() instanceof String text ? Set.of(text) : null;
                    return literalIds((ExpressionTree) path.getLeaf());
                }
            }.scan(unit, null);
        }
        return checked[0];
    }

    @Test
    void dynamicSettingAdaptersCoverEveryPersistedKeyAndEnumValue() throws Exception {
        var repository = CatalogRepository.directory(Path.of("src/main/resources/i18n"));
        List<String> missing = new ArrayList<>();
        for (var key : ConfigCatalog.emitOrder()) {
            String prefix = "settings.key." + key.name().toLowerCase(Locale.ROOT);
            if (!repository.ids().contains(prefix + ".label")) missing.add(prefix + ".label");
            if (!repository.ids().contains(prefix + ".help")) missing.add(prefix + ".help");
            for (String value : ConfigCatalog.meta(key).allowedValues()) {
                if (key == com.openggf.configuration.SonicConfiguration.DISPLAY_HUD_ANCHOR) continue;
                if (!repository.ids().contains("settings.value." + value)) missing.add("settings.value." + value);
            }
        }
        assertTrue(missing.isEmpty(), () -> "Missing dynamic adapter contracts: " + missing);
        for (var choice : com.openggf.editor.project.EditorLevelTeams.choices())
            assertFalse(choice.label().isBlank(), "Each team preset resolves its declared catalog ID");
    }

    /**
     * The subtype property panel reads labels and choices by schema key, field id and value. Every stock
     * schema field and named choice must have its message, and the English source must equal the schema's
     * authoring text beside its ROM citation, so the two cannot drift apart.
     */
    @Test
    void objectPropertyAdapterCoversEveryStockSchemaFieldAndChoice() throws Exception {
        var repository = CatalogRepository.directory(Path.of("src/main/resources/i18n"));
        var english = repository.view("en", 0);
        List<String> problems = new ArrayList<>();
        Map<String, com.openggf.level.metadata.ObjectPropertySchema> schemas = new LinkedHashMap<>();
        List<java.util.function.IntFunction<com.openggf.level.metadata.ObjectPropertySchema>> games = List.of(
                com.openggf.game.sonic1.objects.Sonic1ObjectProperties::schema,
                com.openggf.game.sonic2.objects.Sonic2ObjectProperties::schema,
                com.openggf.game.sonic3k.objects.Sonic3kObjectProperties::schema);
        for (var game : games) for (int id = 0; id < 256; id++) {
            var schema = game.apply(id);
            var previous = schemas.putIfAbsent(schema.key(), schema);
            if (previous != null && previous != schema) problems.add("schema key reused: " + schema.key());
        }
        for (var schema : schemas.values()) for (var field : schema.fields()) {
            String label = com.openggf.editor.properties.ObjectPropertyText.labelId(schema, field);
            if (!repository.ids().contains(label)) problems.add("missing " + label);
            else if (!english.text(label).equals(field.label())) problems.add(label + " differs from its schema label");
            for (var choice : field.choices().entrySet()) {
                String id = com.openggf.editor.properties.ObjectPropertyText.choiceId(schema, field, choice.getKey());
                if (!repository.ids().contains(id)) problems.add("missing " + id);
                else if (!english.text(id).equals(choice.getValue())) problems.add(id + " differs from its schema choice");
            }
        }
        assertTrue(schemas.size() > 40, "the stock schemas were found");
        assertTrue(problems.isEmpty(), () -> String.join("\n", problems));
    }

    private static Set<String> literalIds(ExpressionTree expression) {
        if (expression instanceof LiteralTree literal && literal.getValue() instanceof String text) return Set.of(text);
        if (expression instanceof ParenthesizedTree paren) return literalIds(paren.getExpression());
        if (expression instanceof ConditionalExpressionTree choice) {
            var yes = literalIds(choice.getTrueExpression()); var no = literalIds(choice.getFalseExpression());
            if (yes == null || no == null) return null;
            var both = new HashSet<>(yes); both.addAll(no); return both;
        }
        return null;
    }

    private static Set<String> mapNames(ExpressionTree expression) {
        if (!(expression instanceof MethodInvocationTree map) || !map.getMethodSelect().toString().endsWith("Map.of")) return null;
        Set<String> names = new HashSet<>();
        for (int i = 0; i < map.getArguments().size(); i += 2) {
            var key = literalIds(map.getArguments().get(i));
            if (key == null || key.size() != 1) return null;
            if (!names.add(key.iterator().next())) throw new AssertionError("Duplicate message argument: " + expression);
        }
        return names;
    }
}
