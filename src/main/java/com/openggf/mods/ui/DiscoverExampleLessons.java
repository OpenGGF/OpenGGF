package com.openggf.mods.ui;

import com.openggf.game.MenuStyle;
import com.openggf.i18n.UiMessages;
import com.openggf.version.AppVersion;
import com.openggf.version.BuildIdentity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static com.openggf.game.MenuStyle.COMPACT;

/**
 * Curated offline Creator Kit guidance for a verified subset of bundled first-party examples.
 *
 * <p>Lessons are strictly read-only metadata: this class performs no network I/O, never opens or
 * extracts mod archives, never launches external commands, and never alters installation or trust.
 * Membership requires verified bundled provenance; local, online and same-ID impostor packages
 * never inherit a lesson.
 */
final class DiscoverExampleLessons {
    enum Kind { TITLE, SECTION, FIELD, BODY }
    record Line(String text, Kind kind) { }

    record Lesson(String modId, String baseGame, String firstEditFile, String secondaryEditFile,
                  String relatedGuide) {
        String kitPath() { return "examples/" + modId; }
        String licensePath() { return kitPath() + "/LICENSE"; }
        String editFilesDisplay() {
            return secondaryEditFile.isEmpty() ? firstEditFile : firstEditFile + ", " + secondaryEditFile;
        }

        String guidePath() {
            String guide = "handbook/guides/discover-examples.md";
            return relatedGuide.isEmpty() ? guide : guide + ", handbook/guides/" + relatedGuide;
        }

        String copyCommand() { return "python3 tools/copy_example.py " + modId + " ../" + modId; }
        String buildCommand() { return "python3 tools/build_project.py ../" + modId; }
        String testCommand() { return buildCommand() + " --test --testkit mod-testkit.jar"; }
        String runCommand() {
            String game = "any".equals(baseGame) ? "s2" : baseGame;
            return buildCommand() + " --run --" + game + " /path/to/game.gen";
        }

        String firstEditInstruction() {
            return switch (modId) {
                case "mica-and-talon" -> UiMessages.text("menu.mods.discover.learn.mica_and_talon.first_edit");
                case "stageplay-demo" -> UiMessages.text("menu.mods.discover.learn.stageplay_demo.first_edit");
                case "emerald-remix" -> UiMessages.text("menu.mods.discover.learn.emerald_remix.first_edit");
                case "hello-scene" -> UiMessages.text("menu.mods.discover.learn.hello_scene.first_edit");
                case "flappy-tails" -> UiMessages.text("menu.mods.discover.learn.flappy_tails.first_edit");
                default -> throw new IllegalStateException("No first edit for " + modId);
            };
        }

        String extraCredit() {
            return modId.equals("mica-and-talon")
                    ? UiMessages.text("menu.mods.discover.learn.mica_and_talon.extra_credit") : "";
        }
    }

    private static final List<Lesson> CURATED = List.of(
            new Lesson("mica-and-talon", "any", "src/main/resources/audio/audio-manifest.yaml",
                    "src/main/resources/art/mica/hud-and-screens/s2-hud.png", "original-character/README.md"),
            new Lesson("stageplay-demo", "s2", "src/main/resources/scenes/opening.stageplay", "", ""),
            new Lesson("emerald-remix", "s2", "src/main/resources/remix/ehz1.remix", "", "two-act-campaign.md"),
            new Lesson("hello-scene", "s3k", "src/main/java/hello/HelloScene.java", "", "mod-scenes.md"),
            new Lesson("flappy-tails", "s3k", "src/main/java/flappytails/Zone.java", "", "flappy-tails/README.md"));

    private DiscoverExampleLessons() { }

    static List<Lesson> curated() { return CURATED; }

    /** Called only after the listing's source has been verified by the host. */
    static Optional<Lesson> bundled(String id, String baseGame) {
        return CURATED.stream().filter(lesson -> lesson.modId().equals(id)
                && lesson.baseGame().equals(baseGame)).findFirst();
    }

    /** Formats the running build's Creator Kit identity for matching {@code creator-kit.json}. */
    static String formatKitIdentity(BuildIdentity identity) {
        BuildIdentity resolved = identity == null ? AppVersion.identity() : identity;
        String version = resolved.displayVersion();
        if (resolved.dirty()) {
            return UiMessages.text("menu.mods.discover.learn.kit_match_dirty", Map.of("version", version));
        }
        if (resolved.isPrerelease() && resolved.commit() != null && !resolved.commit().isBlank()) {
            return UiMessages.text("menu.mods.discover.learn.kit_match", Map.of("version", version));
        }
        return UiMessages.text("menu.mods.discover.learn.kit_match_release", Map.of("version", version));
    }

    /** Formats the displayed authors together with any curated example asset/music credits. */
    private static String formatCredits(String authors, Lesson lesson) {
        String extra = lesson.extraCredit();
        if (authors.isEmpty()) return extra;
        if (extra.isEmpty()) return authors;
        return authors + ". " + extra;
    }

    /**
     * Builds the wrapped, styled Creator Kit guidance lines appended to Discover Details.
     * Paths and commands wrap via {@link MenuStyle#wrapPath} so names never split mid-segment.
     */
    static List<Line> detailLines(Lesson lesson, String authors, BuildIdentity identity, int maxWidth) {
        Objects.requireNonNull(lesson, "lesson");
        List<Line> out = new ArrayList<>();
        out.add(new Line("", Kind.BODY));
        List<String> heading = MenuStyle.wrap(UiMessages.text("menu.mods.discover.learn.section_caps"), maxWidth, COMPACT);
        for (int i = 0; i < heading.size(); i++) {
            out.add(new Line(heading.get(i), i == 0 ? Kind.SECTION : Kind.BODY));
        }
        addProse(out, UiMessages.text("menu.mods.discover.learn.intro"), maxWidth);

        String credits = formatCredits(authors, lesson);
        if (!credits.isEmpty()) {
            addFieldProse(out, UiMessages.text("menu.mods.discover.learn.credits_field",
                    Map.of("credits", credits)), maxWidth);
        }
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.licence_field",
                Map.of("licence", UiMessages.text("menu.mods.discover.learn.licence_mit",
                        Map.of("path", lesson.licensePath())))), maxWidth);
        addFieldProse(out, UiMessages.text("menu.mods.discover.learn.kit_field",
                Map.of("identity", formatKitIdentity(identity))), maxWidth);
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.path_field",
                Map.of("path", lesson.kitPath())), maxWidth);
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.edit_file_field",
                Map.of("path", lesson.editFilesDisplay())), maxWidth);
        addFieldProse(out, UiMessages.text("menu.mods.discover.learn.first_edit_field",
                Map.of("instruction", lesson.firstEditInstruction())), maxWidth);
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.copy_field",
                Map.of("command", lesson.copyCommand())), maxWidth);
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.build_field",
                Map.of("command", lesson.buildCommand())), maxWidth);
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.test_field",
                Map.of("command", lesson.testCommand())), maxWidth);
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.run_field",
                Map.of("command", lesson.runCommand())), maxWidth);
        addFieldPath(out, UiMessages.text("menu.mods.discover.learn.guide_field",
                Map.of("path", lesson.guidePath())), maxWidth);
        return List.copyOf(out);
    }

    private static void addProse(List<Line> out, String text, int maxWidth) {
        for (String wrapped : MenuStyle.wrap(text, maxWidth, COMPACT)) {
            out.add(new Line(wrapped, Kind.BODY));
        }
    }

    private static void addFieldProse(List<Line> out, String text, int maxWidth) {
        List<String> wrapped = MenuStyle.wrap(text, maxWidth, COMPACT);
        for (int i = 0; i < wrapped.size(); i++) {
            out.add(new Line(wrapped.get(i), i == 0 ? Kind.FIELD : Kind.BODY));
        }
    }

    private static void addFieldPath(List<Line> out, String text, int maxWidth) {
        List<String> wrapped = MenuStyle.wrapPath(text, maxWidth, COMPACT);
        for (int i = 0; i < wrapped.size(); i++) {
            out.add(new Line(wrapped.get(i), i == 0 ? Kind.FIELD : Kind.BODY));
        }
    }
}
