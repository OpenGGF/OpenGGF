package com.openggf.i18n;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import org.junit.jupiter.api.Test;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Ratchet against new hardcoded English in OpenGGF's own host UI. It parses the real sources and
 * inspects only the arguments of the shared drawing, label, status and command sinks: a string
 * literal with words there bypasses the catalogs. Key caps keep their printed names, and every
 * other surviving literal is a reviewed exception below; stale exceptions fail so the list only
 * shrinks. Message IDs passed through {@code UiMessages} are not literals at these sinks.
 *
 * <p>Limits: text built away from a sink (a field or helper returning English) and single
 * lower-case words, which look like form keys, are not seen; reviewers still own those.
 */
class TestHostUiLiteralGuard {
    /** Methods whose every string argument is displayed text. */
    private static final Set<String> TEXT_SINKS = Set.of(
            "page", "header", "label", "compact", "tag", "button", "toggle", "chip", "centered",
            "setStatus", "setHelp", "holdToast", "drawShadowedText", "fittedText", "showNotification");
    /** Methods whose arguments after the first (a key cap) are displayed text. */
    private static final Set<String> HINT_SINKS = Set.of("hint", "leftRight", "upDown");
    /** Constructors whose first argument is a displayed label. */
    private static final Set<String> LABEL_CONSTRUCTORS = Set.of("HostCommand", "Action");
    /** Canvas-style {@code text(String, x, y, ...)} draws; catalog lookups through UiMessages are excluded. */
    private static final String CANVAS_TEXT = "text";

    /** Key caps and hardware button names keep their printed spelling (translations guide). */
    private static final Set<String> KEY_CAPS = Set.of(
            "Enter", "Esc", "Tab", "Bksp", "Space", "Shift", "Ctrl", "Ctrl S", "Ctrl O", "Ctrl+S", "Del",
            "PgUp", "PgDn", "Home", "End", "A-Z", "F1/R3", "D-Pad", "D-Pad L/R", "D-Pad U/D");
    private static final Pattern FUNCTION_KEY = Pattern.compile("F\\d{1,2}");
    private static final Pattern WORDS = Pattern.compile("\\p{L}{2,}");
    /** Lower-camel or dotted identifiers (form keys, message IDs) are machine values, not displayed words. */
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z][A-Za-z0-9]*(?:[._-][A-Za-z0-9]+)*");

    /** Packages outside OpenGGF's translated host UI: mod host UI has its own lane, tools and debug are developer-only. */
    private static final List<String> OUT_OF_SCOPE = List.of(
            "com/openggf/mods/", "com/openggf/tools/", "com/openggf/debug/", "com/openggf/i18n/");

    /**
     * Reviewed exceptions, as {@code File.java: literal}. Each group states why it stays English;
     * convert an entry rather than adding a new one.
     */
    private static final Set<String> REVIEWED = Set.of(
            // Trace/recording diagnostic readouts (ui-design-language: debug and trace replay exception).
            "TraceHudOverlay.java: TRACE DETAILS", "TraceHudOverlay.java: Page ",
            "TraceHudOverlay.java: PgUp/PgDn: Page   Tab: Close",
            // Route tape engine-fact column heading, paired with the BIZHAWK column; both name the fact source.
            "RouteHud.java: ENGINE",
            // Product name beside its F4 key cap.
            "EditorHudRuntime.java: Stageplay  F4",
            // Hotkey display toasts owned by graphics, which cannot depend on i18n (i18n -> graphics);
            // tracked for semantic notification accessors formatted by the host.
            "DisplayShaderController.java: Shader: ", "DisplayShaderController.java: Shader failed: ");

    @Test
    void hostUiSinksReceiveCatalogTextNotEnglishLiterals() throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "Run catalog guards with the required JDK 25");
        Path root = Path.of("src/main/java");
        List<Path> sources;
        try (var files = Files.walk(root)) {
            sources = files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> OUT_OF_SCOPE.stream().noneMatch(prefix -> root.relativize(p).toString().replace('\\', '/').startsWith(prefix)))
                    .filter(TestHostUiLiteralGuard::mentionsASink).toList();
        }
        Set<String> found = new TreeSet<>();
        try (var manager = compiler.getStandardFileManager(null, Locale.ROOT, null)) {
            var task = (JavacTask) compiler.getTask(null, manager, null, List.of("-proc:none"), null,
                    manager.getJavaFileObjectsFromPaths(sources));
            for (CompilationUnitTree unit : task.parse())
                scan(Path.of(unit.getSourceFile().toUri()).getFileName().toString(), unit, found);
        }
        Set<String> unreviewed = new TreeSet<>(found);
        unreviewed.removeAll(REVIEWED);
        assertTrue(unreviewed.isEmpty(), () -> "Host UI text must come from the ARB source catalogs through UiMessages."
                + " Add an English source message (src/main/resources/i18n/source) and route the call through it:\n  "
                + String.join("\n  ", unreviewed));
        Set<String> stale = new TreeSet<>(REVIEWED);
        stale.removeAll(found);
        assertTrue(stale.isEmpty(), () -> "Reviewed exceptions no longer occur; remove them:\n  " + String.join("\n  ", stale));
    }

    @Test
    void sinkScanCatchesLiteralsConcatenationsAndChoices() throws Exception {
        // A deliberately broken source proves each shape is reported and catalog text is not.
        String source = """
                class Probe {
                    void draw(Object font, boolean open) {
                        MenuChrome.compact(font, "Loading", 1, 2, 3);
                        MenuChrome.hint("Enter", "CONFIRM");
                        status.setStatus("Saved " + 3);
                        canvas.text(open ? "Open" : "Closed", 1, 2, 3);
                        new HostCommand("Import", null);
                        new Action("actor", null);
                        MenuChrome.hint("Esc", UiMessages.text("menu.ok"));
                        MenuChrome.compact(font, "F5", 1, 2, 3);
                        UiMessages.text("menu.id", java.util.Map.of());
                    }
                }""";
        Set<String> found = new TreeSet<>();
        var compiler = ToolProvider.getSystemJavaCompiler();
        var file = new javax.tools.SimpleJavaFileObject(java.net.URI.create("string:///Probe.java"),
                javax.tools.JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) { return source; }
        };
        var task = (JavacTask) compiler.getTask(null, null, null, List.of("-proc:none"), null, List.of(file));
        for (CompilationUnitTree unit : task.parse()) scan("Probe.java", unit, found);
        assertEquals(new TreeSet<>(List.of("Probe.java: CONFIRM", "Probe.java: Closed", "Probe.java: Import",
                "Probe.java: Loading", "Probe.java: Open", "Probe.java: Saved ")), found);
    }

    /** Records each worded literal reaching a display sink, as {@code owner: literal}. */
    private static void scan(String owner, CompilationUnitTree unit, Set<String> found) {
        new TreeScanner<Void, Void>() {
            @Override public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
                String select = call.getMethodSelect().toString();
                String name = select.substring(select.lastIndexOf('.') + 1);
                List<? extends ExpressionTree> args = call.getArguments();
                if (TEXT_SINKS.contains(name)) args.forEach(arg -> collect(owner, arg, found));
                else if (HINT_SINKS.contains(name) && args.size() >= 2)
                    args.subList(1, args.size()).forEach(arg -> collect(owner, arg, found));
                else if (name.equals(CANVAS_TEXT) && !select.contains("UiMessages") && args.size() >= 3)
                    collect(owner, args.getFirst(), found);
                return super.visitMethodInvocation(call, unused);
            }

            @Override public Void visitNewClass(NewClassTree created, Void unused) {
                String type = created.getIdentifier().toString();
                type = type.substring(type.lastIndexOf('.') + 1);
                if (LABEL_CONSTRUCTORS.contains(type) && !created.getArguments().isEmpty())
                    collect(owner, created.getArguments().getFirst(), found);
                return super.visitNewClass(created, unused);
            }
        }.scan(unit, null);
    }

    private static void collect(String owner, ExpressionTree argument, Set<String> found) {
        switch (argument) {
            case LiteralTree literal when literal.getValue() instanceof String text -> {
                if (WORDS.matcher(text).find() && !IDENTIFIER.matcher(text).matches()
                        && !KEY_CAPS.contains(text) && !FUNCTION_KEY.matcher(text).matches())
                    found.add(owner + ": " + text);
            }
            case ParenthesizedTree paren -> collect(owner, paren.getExpression(), found);
            case ConditionalExpressionTree choice -> {
                collect(owner, choice.getTrueExpression(), found);
                collect(owner, choice.getFalseExpression(), found);
            }
            case BinaryTree join when join.getKind() == Tree.Kind.PLUS -> {
                collect(owner, join.getLeftOperand(), found);
                collect(owner, join.getRightOperand(), found);
            }
            default -> { }
        }
    }

    private static boolean mentionsASink(Path path) {
        try {
            String text = Files.readString(path);
            return text.contains("MenuChrome") || text.contains("setStatus(") || text.contains("drawShadowedText(")
                    || text.contains("HostCommand(") || text.contains("canvas.text(") || text.contains(".text(")
                    || text.contains("setHelp(") || text.contains("showNotification(");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
