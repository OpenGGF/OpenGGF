package com.openggf.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Zone Analysis Spec Normalizer (Option 6 in {@code docs/agent-workflow/support-options.md}).
 *
 * <p>Reads a loose / partial S3K zone-analysis Markdown spec (as produced by the
 * {@code s3k-zone-analysis} skill, see {@code .agents/skills/s3k-zone-analysis/SKILL.md})
 * and rewrites it into the STABLE canonical section layout so follow-on implementation
 * agents can consume one feature category without repeating the full disassembly pass.
 *
 * <p>Canonical section order (from Option 6's acceptance criteria):
 * <ol>
 *   <li>Zone Metadata And Zone Set</li>
 *   <li>Events / Dynamic Resize</li>
 *   <li>Parallax / Deform</li>
 *   <li>Animated Tiles / AniPLC</li>
 *   <li>Palette Cycling / AnPal</li>
 *   <li>Palette Mutations</li>
 *   <li>Notable Objects</li>
 *   <li>Route Blockers</li>
 *   <li>Character-Specific Paths</li>
 *   <li>Water / Screen Shake / Boss Gates / Act Transitions / Cutscene State</li>
 *   <li>Confidence Per Feature</li>
 *   <li>Owning Runtime Framework Per Feature</li>
 *   <li>Required Tests And Validation Commands</li>
 * </ol>
 *
 * <p><b>Palette Cycling and Palette Mutations are deliberately distinct sections.</b>
 * Cycling ({@code AnPal_*}) is timer-driven and lives in {@code Sonic3kPaletteCycler};
 * mutation is a one-shot camera-triggered write in a {@code _Resize} routine and lives in
 * the zone event handler. Conflating them is a known analysis mistake.
 *
 * <p>Any canonical section with no matching heading in the input is emitted with an explicit
 * {@code (not analyzed)} placeholder so gaps are visible rather than silently dropped.
 *
 * <p>The normalization is a pure {@link #normalize(String)} (String -&gt; String) function with
 * no ROM, filesystem, or OpenGL dependencies, so it is directly unit-testable.
 *
 * <p>Usage:
 * <pre>
 *   mvn exec:java "-Dexec.mainClass=com.openggf.tools.ZoneSpecNormalizerTool" "-Dexec.args=docs/architecture/research/s3k-zones/hcz-analysis.md"
 *   mvn exec:java "-Dexec.mainClass=com.openggf.tools.ZoneSpecNormalizerTool" "-Dexec.args=docs/architecture/research/s3k-zones/hcz-analysis.md -o docs/architecture/research/s3k-zones/hcz-normalized.md"
 * </pre>
 */
public final class ZoneSpecNormalizerTool {

    /** Placeholder body emitted for any canonical section absent from the input. */
    public static final String NOT_ANALYZED = "(not analyzed)";

    private static final String NOTICE = "<!-- Normalized by com.openggf.tools.ZoneSpecNormalizerTool. "
            + "Sections marked \"" + NOT_ANALYZED + "\" still need a disassembly pass. -->";
    private static final String UNCLASSIFIED = "Unclassified Notes";

    /**
     * Canonical sections in stable order. Each entry pairs the emitted heading title with the
     * lowercase keyword fragments that, when present in a loose input heading, route that
     * heading's body into this section. Order of declaration is the emitted output order.
     */
    private enum Section {
        ZONE_METADATA("Zone Metadata And Zone Set",
                "zone metadata", "zone set", "metadata", "summary", "zone index", "zone overview"),
        EVENTS("Events / Dynamic Resize",
                "event", "dynamic resize", "dynamic_resize", "_resize", "resize", "eventroutine"),
        PARALLAX("Parallax / Deform",
                "parallax", "deform", "scroll", "hscroll", "band"),
        ANIMATED_TILES("Animated Tiles / AniPLC",
                "animated tile", "aniplc", "animated tiles", "tile animation"),
        PALETTE_CYCLING("Palette Cycling / AnPal",
                "palette cycling", "palette cycle", "anpal", "color cycling", "colour cycling"),
        // Palette mutations MUST stay separate from palette cycling.
        PALETTE_MUTATIONS("Palette Mutations",
                "palette mutation", "palette mutations", "palette write", "one-shot palette",
                "event palette"),
        NOTABLE_OBJECTS("Notable Objects",
                "notable object", "objects", "object inventory", "badnik"),
        ROUTE_BLOCKERS("Route Blockers",
                "route blocker", "blocker", "traversal blocker", "progression blocker"),
        CHARACTER_PATHS("Character-Specific Paths",
                "character-specific", "character specific", "character path", "knuckles path",
                "player_mode", "character branching", "knuckles difference"),
        CROSS_CUTTING("Water / Screen Shake / Boss Gates / Act Transitions / Cutscene State",
                "cross-cutting", "cross cutting", "water", "screen shake", "boss gate", "boss",
                "act transition", "cutscene", "screen shake/boss"),
        CONFIDENCE("Confidence Per Feature",
                "confidence per feature", "confidence", "known risk", "risk"),
        FRAMEWORK("Owning Runtime Framework Per Feature",
                "owning runtime framework", "framework routing", "framework", "runtime owner",
                "owner per feature"),
        TESTS("Required Tests And Validation Commands",
                "required tests", "validation command", "tests and validation", "tests",
                "validation", "test commands");

        final String title;
        final String[] keywords;

        Section(String title, String... keywords) {
            this.title = title;
            this.keywords = keywords;
        }
    }

    private ZoneSpecNormalizerTool() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0 || isHelp(args[0])) {
            printUsage();
            return;
        }

        Path input = Path.of(args[0]);
        Path output = null;
        for (int i = 1; i < args.length - 1; i++) {
            if ("-o".equals(args[i]) || "--output".equals(args[i])) {
                output = Path.of(args[i + 1]);
            }
        }

        String normalized = normalize(Files.readString(input, StandardCharsets.UTF_8));
        if (output != null) {
            Path target = output.toAbsolutePath();
            Path staged = Files.createTempFile(target.getParent(), ".zone-spec-", ".tmp");
            try {
                Files.writeString(staged, normalized, StandardCharsets.UTF_8);
                Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(staged);
            }
            System.out.println("Normalized zone spec written to: " + output.toAbsolutePath());
        } else {
            System.out.print(normalized);
        }
    }

    /**
     * Pure normalization: loose Markdown spec -&gt; canonical ordered Markdown spec.
     *
     * <p>Parses every top-level ({@code #}) and second-level ({@code ##}) heading in the input,
     * routes each heading's body text to the best-matching canonical {@link Section} by keyword,
     * and re-emits all sections in canonical order. Sections that received no input content are
     * emitted with the {@link #NOT_ANALYZED} placeholder. Content that matched no section is kept
     * under an "Unclassified Notes" appendix so nothing is silently lost.
     *
     * @param raw the raw Markdown spec text (may be empty, partial, or out of order)
     * @return the normalized Markdown spec text
     */
    public static String normalize(String raw) {
        Document document = parse(raw == null ? "" : raw);

        // Accumulate routed body content per canonical section (preserve insertion order).
        Map<Section, StringBuilder> bodies = new LinkedHashMap<>();
        for (Section s : Section.values()) {
            bodies.put(s, new StringBuilder());
        }
        StringBuilder unclassified = new StringBuilder();

        for (Heading h : document.headings()) {
            if (h.body.isBlank()) continue;
            Section target = routeHeading(h.text);
            StringBuilder sb = target == null ? unclassified : bodies.get(target);
            // A canonical heading already wraps its original subheadings on a second pass.
            if (!h.text.equals(target == null ? UNCLASSIFIED : target.title)) {
                sb.append("### ").append(h.text).append('\n');
            }
            sb.append(h.body.strip()).append("\n\n");
        }

        StringBuilder out = new StringBuilder();
        out.append("# ").append(document.title()).append("\n\n").append(NOTICE).append("\n\n");
        String introduction = document.introduction();
        String generated = "\n" + NOTICE + "\n\n";
        if (introduction.startsWith(generated)) {
            introduction = introduction.substring(generated.length());
        }
        if (!introduction.isBlank()) {
            out.append(introduction.stripTrailing()).append("\n\n");
        }

        for (Section s : Section.values()) {
            out.append("## ").append(s.title).append("\n\n");
            String body = bodies.get(s).toString().strip();
            if (body.isEmpty()) {
                out.append(NOT_ANALYZED).append("\n\n");
            } else {
                out.append(body).append("\n\n");
            }
        }

        String extra = unclassified.toString().strip();
        if (!extra.isEmpty()) {
            out.append("## ").append(UNCLASSIFIED).append("\n\n");
            out.append(extra).append("\n\n");
        }

        // Single trailing newline.
        String result = out.toString().stripTrailing();
        return result + "\n";
    }

    /** Route a loose heading title to the first canonical section whose keyword it contains. */
    private static Section routeHeading(String headingText) {
        String h = headingText.toLowerCase(Locale.ROOT).strip();
        Section best = null;
        int bestLen = -1;
        // Prefer the longest matching keyword so "palette mutations" wins over "palette".
        for (Section s : Section.values()) {
            for (String kw : s.keywords) {
                if (h.contains(kw) && kw.length() > bestLen) {
                    best = s;
                    bestLen = kw.length();
                }
            }
        }
        return best;
    }

    private record Document(String title, String introduction, List<Heading> headings) {}

    /** Recognise the document title and section headings in the same pass, outside code fences. */
    private static Document parse(String raw) {
        List<Heading> headings = new ArrayList<>();
        String title = null;
        String section = null;
        StringBuilder introduction = new StringBuilder();
        StringBuilder body = introduction;
        String fence = null;

        for (String line : raw.split("\n", -1)) {
            String trimmed = line.stripLeading();
            if (fence != null) {
                body.append(line).append('\n');
                if (trimmed.startsWith(fence) && trimmed.substring(fenceLength(trimmed)).isBlank()) {
                    fence = null;
                }
                continue;
            }
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                int length = fenceLength(trimmed);
                // Markdown forbids backticks in the info string of a backtick fence.
                if (trimmed.charAt(0) != '`' || trimmed.indexOf('`', length) < 0) {
                    fence = trimmed.substring(0, length);
                }
            }
            int level = headingLevel(trimmed);
            if (level == 1 && title == null) {
                title = trimmed.substring(1).strip();
            } else if (level == 1 || level == 2) {
                if (section != null) headings.add(new Heading(section, body.toString()));
                section = trimmed.substring(level).strip();
                body = new StringBuilder();
            } else {
                body.append(line).append('\n');
            }
        }
        if (section != null) headings.add(new Heading(section, body.toString()));
        if (title == null || title.isBlank()) title = "S3K Zone Analysis (normalized)";
        return new Document(title, introduction.toString(), headings);
    }

    private static int fenceLength(String line) {
        int length = 1;
        while (length < line.length() && line.charAt(length) == line.charAt(0)) length++;
        return length;
    }

    /** Returns the heading depth (1, 2, 3...) for a line starting with '#', else 0. */
    private static int headingLevel(String trimmed) {
        if (!trimmed.startsWith("#")) {
            return 0;
        }
        int i = 0;
        while (i < trimmed.length() && trimmed.charAt(i) == '#') {
            i++;
        }
        // Require a space after the hashes to count as a heading.
        if (i < trimmed.length() && trimmed.charAt(i) == ' ') {
            return i;
        }
        return 0;
    }

    private static boolean isHelp(String arg) {
        return "-h".equals(arg) || "--help".equals(arg);
    }

    private static void printUsage() {
        System.out.println("Zone Analysis Spec Normalizer (Option 6)");
        System.out.println();
        System.out.println("Usage:");
        System.out.println("  ZoneSpecNormalizerTool <spec.md> [-o|--output <out.md>]");
        System.out.println();
        System.out.println("Reads a loose/partial S3K zone-analysis Markdown spec and rewrites it into the");
        System.out.println("canonical section layout. Missing sections are emitted as \"" + NOT_ANALYZED + "\".");
        System.out.println("Palette cycling and palette mutations are kept as separate sections.");
        System.out.println("Without -o the normalized spec is printed to stdout.");
    }

    /** A loose input heading and the body text beneath it. */
    private record Heading(String text, String body) {
    }
}
