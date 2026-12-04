package com.openggf.docs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every relative Markdown link in the curated live documentation must reach an existing file, and
 * every fragment on a link to a Markdown file must name one of its headings (GitHub anchor rules)
 * or an explicit {@code <a id>}/{@code <a name>} anchor.
 *
 * <p>The live set is the root entry documents plus the maintained documentation trees. Archived
 * history ({@code docs/archive/}), dated plans, audits and research under {@code docs/architecture/}
 * subdirectories, and the disassembly submodules are not part of it. The append-only
 * {@code docs/status/trace-frontier-log.md} is excluded as a link source; links into it are still
 * checked. Targets inside a git submodule are skipped because hosted CI does not check submodules
 * out, and their content is pinned by another repository.
 */
class TestLiveDocumentationLinksGuard {
    static final List<String> ROOT_DOCUMENTS = List.of(
            "README.md", "CONTRIBUTING.md", "AGENTS.md", "AGENTS_S3K.md", "CHANGELOG.md",
            "CONFIGURATION.md", "docs/README.md");
    /** Walked recursively. */
    static final List<String> LIVE_TREES = List.of(
            "docs/guide", "docs/modding", "docs/project", "docs/agent-workflow", "docs/status");
    /** Only the Markdown files directly inside; dated subdirectories are history. */
    static final List<String> LIVE_FLAT_DIRECTORIES = List.of("docs/architecture");
    static final Set<String> EXCLUDED_SOURCES = Set.of("docs/status/trace-frontier-log.md");

    @Test
    void everyRelativeLinkAndAnchorInLiveDocumentationResolves() throws IOException {
        Path root = Path.of("").toAbsolutePath().normalize();
        List<Path> sources = liveDocuments(root);
        List<String> dead = new LinkChecker(root, submodulePaths(root)).check(sources);
        assertTrue(dead.isEmpty(), () -> dead.size() + " dead relative links or anchors in live documentation:\n"
                + String.join("\n", dead));
    }

    @Test
    void liveSetCoversEntryDocumentsAndExcludesHistoryAndDisassemblies() throws IOException {
        Path root = Path.of("").toAbsolutePath().normalize();
        List<String> sources = liveDocuments(root).stream().map(path -> relative(root, path)).toList();
        assertTrue(sources.containsAll(ROOT_DOCUMENTS), "every root entry document is checked");
        assertTrue(sources.contains("docs/architecture/engine-map.md"));
        assertTrue(sources.stream().anyMatch(path -> path.startsWith("docs/guide/")));
        assertTrue(sources.stream().anyMatch(path -> path.startsWith("docs/status/")));
        for (String path : sources) {
            assertFalse(path.startsWith("docs/archive/"), path);
            assertFalse(path.matches("docs/(s1|s2|sk|scd|kis2)disasm/.*"), path);
            assertFalse(path.matches("docs/architecture/[^/]+/.*"), path);
            assertFalse(EXCLUDED_SOURCES.contains(path), path);
        }
    }

    @Test
    void checkerReportsMissingFilesAndAnchorsAndIgnoresCode(@TempDir Path root) throws IOException {
        write(root, ".gitmodules", "[submodule \"docs/fake\"]\n\tpath = docs/fake\n\turl = ../fake\n");
        write(root, "docs/target.md", """
                # Target Page
                ## Duplicate
                ## Duplicate
                ## Trace F2590 — `CATCH_UP_FLIGHT` (FIXED), see [rules](x.md)
                <a id="explicit-anchor"></a>
                ```markdown
                ## Fenced heading
                ```
                """);
        write(root, "README.md", """
                [ok](docs/target.md) [ok](docs/target.md#target-page) [ok](<docs/target.md#duplicate-1>)
                [ok](docs/target.md#trace-f2590--catch_up_flight-fixed-see-rules "title")
                [ok](docs/target.md#explicit-anchor) [ok](#local) [ok](/docs/target.md) [ok](docs/)
                [ok](https://example.com/missing.md) [ok](mailto:x@example.com) [ok](docs/fake/absent.md)
                ## Local
                `[code](missing-in-code-span.md)`
                ```
                [code](missing-in-fence.md)
                ```
                [ref]: docs/missing-ref.md
                [bad](docs/missing.md) [bad](docs/target.md#duplicate-2) [bad](docs/target.md#fenced-heading)
                [bad](#nowhere)
                """);
        LinkChecker checker = new LinkChecker(root, submodulePaths(root));
        List<String> dead = checker.check(List.of(root.resolve("README.md")));
        assertEquals(List.of(
                "README.md:10 -> docs/missing-ref.md (missing file)",
                "README.md:11 -> docs/missing.md (missing file)",
                "README.md:11 -> docs/target.md#duplicate-2 (missing anchor)",
                "README.md:11 -> docs/target.md#fenced-heading (missing anchor)",
                "README.md:12 -> #nowhere (missing anchor)"), dead);
    }

    @Test
    void slugsFollowGitHubHeadingAnchors() {
        assertEquals("7-skills--agentsskills----trailer-skills",
                LinkChecker.slug("7. Skills — `.agents/skills/`  →  trailer `Skills`"));
        assertEquals("seamless-fade-release-clock--2026-12-02",
                LinkChecker.slug("Seamless fade release clock — 2026-12-02"));
        assertEquals("sky-sanctuary-act-1-background-window--fixed-and-the-symptom",
                LinkChecker.slug("Sky Sanctuary Act 1 Background Window — **fixed**, and the symptom"));
    }

    static List<Path> liveDocuments(Path root) throws IOException {
        Set<Path> files = new LinkedHashSet<>();
        for (String document : ROOT_DOCUMENTS) {
            files.add(root.resolve(document));
        }
        for (String tree : LIVE_TREES) {
            try (Stream<Path> walk = Files.walk(root.resolve(tree))) {
                walk.filter(TestLiveDocumentationLinksGuard::isMarkdown).sorted().forEach(files::add);
            }
        }
        for (String directory : LIVE_FLAT_DIRECTORIES) {
            try (Stream<Path> list = Files.list(root.resolve(directory))) {
                list.filter(TestLiveDocumentationLinksGuard::isMarkdown).sorted().forEach(files::add);
            }
        }
        return files.stream().filter(path -> !EXCLUDED_SOURCES.contains(relative(root, path))).toList();
    }

    static Set<String> submodulePaths(Path root) throws IOException {
        Path modules = root.resolve(".gitmodules");
        Set<String> paths = new HashSet<>();
        if (!Files.isRegularFile(modules)) return paths;
        Matcher matcher = Pattern.compile("(?m)^\\s*path\\s*=\\s*(\\S+)\\s*$").matcher(Files.readString(modules));
        while (matcher.find()) paths.add(matcher.group(1));
        return paths;
    }

    private static boolean isMarkdown(Path path) {
        return Files.isRegularFile(path) && path.getFileName().toString().endsWith(".md");
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    private static void write(Path root, String relative, String text) throws IOException {
        Path path = root.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }

    /** CommonMark-shaped link scan: fenced code and inline code spans are not links. */
    static final class LinkChecker {
        private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})");
        // Link text may nest one level of brackets; the destination is <...> or has balanced parentheses.
        private static final Pattern INLINE_LINK = Pattern.compile(
                "!?\\[(?:[^\\[\\]]|\\[[^\\[\\]]*+])*+]\\(\\s*+(<[^<>]*+>|[^\\s()]*+(?:\\([^\\s()]*+\\)[^\\s()]*+)*+)"
                        + "(?:\\s++\"[^\"]*+\"|\\s++'[^']*+')?\\s*+\\)");
        private static final Pattern REFERENCE_DEFINITION = Pattern.compile("^ {0,3}\\[[^\\]]++]:\\s*+(<[^<>]*+>|\\S++)");
        private static final Pattern ATX_HEADING = Pattern.compile("^ {0,3}#{1,6}(?:[ \\t]++(.*?))?[ \\t]*+(?:#++[ \\t]*+)?$");
        private static final Pattern SETEXT_UNDERLINE = Pattern.compile("^ {0,3}(?:=++|-++)[ \\t]*+$");
        private static final Pattern NOT_SETEXT_TEXT = Pattern.compile("^\\s*+(?:$|[#>|]|[-*+]\\s|\\d++[.)]\\s)");
        private static final Pattern HTML_ANCHOR = Pattern.compile("<a\\s[^>]*?\\b(?:id|name)\\s*=\\s*\"([^\"]+)\"");
        private static final Pattern CODE_SPAN = Pattern.compile("(`++)(.+?)\\1");
        private static final Pattern INLINE_LINK_TEXT = Pattern.compile("!?\\[([^\\]]*+)]\\([^)]*+\\)");
        private static final Pattern HTML_TAG = Pattern.compile("<[^>]++>");
        private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*+:");

        private final Path root;
        private final Set<String> submodules;
        private final Map<Path, Set<String>> anchors = new HashMap<>();

        LinkChecker(Path root, Set<String> submodules) {
            this.root = root.toAbsolutePath().normalize();
            this.submodules = submodules;
        }

        List<String> check(List<Path> sources) throws IOException {
            List<String> dead = new ArrayList<>();
            for (Path source : sources) {
                List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
                boolean[] code = codeLines(lines);
                for (int i = 0; i < lines.size(); i++) {
                    if (code[i]) continue;
                    String line = blankCodeSpans(lines.get(i));
                    List<String> targets = new ArrayList<>();
                    Matcher links = INLINE_LINK.matcher(line);
                    while (links.find()) targets.add(links.group(1));
                    Matcher definition = REFERENCE_DEFINITION.matcher(line);
                    if (definition.find()) targets.add(definition.group(1));
                    for (String target : targets) {
                        String problem = problem(source, target);
                        if (problem != null) {
                            dead.add(relative(root, source) + ":" + (i + 1) + " -> " + unwrap(target) + " (" + problem + ")");
                        }
                    }
                }
            }
            return dead;
        }

        private String problem(Path source, String rawTarget) {
            String value = unwrap(rawTarget);
            if (value.isEmpty() || value.startsWith("//") || SCHEME.matcher(value).find()) return null;
            int hash = value.indexOf('#');
            String pathPart = hash < 0 ? value : value.substring(0, hash);
            String fragment = hash < 0 ? "" : decode(value.substring(hash + 1));
            int query = pathPart.indexOf('?');
            if (query >= 0) pathPart = pathPart.substring(0, query);
            pathPart = decode(pathPart);
            Path target;
            if (pathPart.isEmpty()) {
                target = source.toAbsolutePath().normalize();
            } else if (pathPart.startsWith("/")) {
                target = root.resolve(pathPart.substring(1)).normalize();
            } else {
                target = source.toAbsolutePath().getParent().resolve(pathPart).normalize();
            }
            if (insideSubmodule(target)) return null;
            if (!Files.exists(target)) return "missing file";
            if (fragment.isEmpty() || !isMarkdown(target)) return null;
            Set<String> known = anchors(target);
            return known.contains(fragment) || known.contains(fragment.toLowerCase(Locale.ROOT)) ? null : "missing anchor";
        }

        private boolean insideSubmodule(Path target) {
            if (!target.startsWith(root)) return false;
            String path = relative(root, target);
            for (String submodule : submodules) {
                if (path.equals(submodule) || path.startsWith(submodule + "/")) return true;
            }
            return false;
        }

        private Set<String> anchors(Path file) {
            return anchors.computeIfAbsent(file, path -> {
                try {
                    return collectAnchors(Files.readAllLines(path, StandardCharsets.UTF_8));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }

        private static Set<String> collectAnchors(List<String> lines) {
            Set<String> found = new HashSet<>();
            boolean[] code = codeLines(lines);
            for (int i = 0; i < lines.size(); i++) {
                if (code[i]) continue;
                String line = lines.get(i);
                Matcher html = HTML_ANCHOR.matcher(line);
                while (html.find()) found.add(html.group(1));
                String heading = null;
                Matcher atx = ATX_HEADING.matcher(line);
                if (atx.matches()) {
                    heading = atx.group(1) == null ? "" : atx.group(1);
                } else if (i > 0 && !code[i - 1] && SETEXT_UNDERLINE.matcher(line).matches()
                        && !NOT_SETEXT_TEXT.matcher(lines.get(i - 1)).find()
                        && !ATX_HEADING.matcher(lines.get(i - 1)).matches()) {
                    heading = lines.get(i - 1).trim();
                }
                if (heading == null) continue;
                String base = slug(heading);
                String candidate = base;
                for (int n = 1; found.contains(candidate); n++) candidate = base + "-" + n;
                found.add(candidate);
            }
            return found;
        }

        /** GitHub heading anchor: rendered text, lower case, letters/digits/marks/'_'/'-' kept, spaces to '-'. */
        static String slug(String heading) {
            String text = INLINE_LINK_TEXT.matcher(heading).replaceAll("$1");
            text = HTML_TAG.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
            StringBuilder slug = new StringBuilder(text.length());
            text.codePoints().forEach(cp -> {
                if (cp == ' ') {
                    slug.append('-');
                } else if (cp == '-' || Character.isLetterOrDigit(cp) || isKeptCategory(Character.getType(cp))) {
                    slug.appendCodePoint(cp);
                }
            });
            return slug.toString();
        }

        private static boolean isKeptCategory(int type) {
            return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                    || type == Character.COMBINING_SPACING_MARK || type == Character.CONNECTOR_PUNCTUATION
                    || type == Character.LETTER_NUMBER || type == Character.OTHER_NUMBER;
        }

        private static boolean[] codeLines(List<String> lines) {
            boolean[] code = new boolean[lines.size()];
            String fence = null;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                Matcher marker = FENCE.matcher(line);
                boolean isMarker = marker.find();
                if (fence != null) {
                    code[i] = true;
                    String run = isMarker ? marker.group(1) : "";
                    if (isMarker && run.charAt(0) == fence.charAt(0) && run.length() >= fence.length()
                            && line.substring(marker.end()).isBlank()) {
                        fence = null;
                    }
                } else if (isMarker) {
                    code[i] = true;
                    fence = marker.group(1);
                }
            }
            return code;
        }

        private static String blankCodeSpans(String line) {
            if (line.indexOf('`') < 0) return line;
            Matcher spans = CODE_SPAN.matcher(line);
            StringBuilder out = new StringBuilder(line.length());
            while (spans.find()) spans.appendReplacement(out, " ".repeat(spans.group().length()));
            spans.appendTail(out);
            return out.toString();
        }

        private static String unwrap(String target) {
            String value = target.trim();
            return value.startsWith("<") && value.endsWith(">") ? value.substring(1, value.length() - 1).trim() : value;
        }

        private static String decode(String value) {
            if (value.indexOf('%') < 0) return value;
            try {
                return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return value;
            }
        }
    }
}
