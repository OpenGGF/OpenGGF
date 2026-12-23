package com.openggf.tools.modsdk;

import com.openggf.io.ModInputLimits;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * {@code ggfmod preview}: in-place local audio and sprite/playable-art preview with live reload.
 * Uses the production converters, decoders and bounded limits without launching the game,
 * rebuilding a JAR, loading creator Java code, or modifying installed/development snapshots.
 */
public final class CreatorPreview {
    static final long DEFAULT_WATCH_DEBOUNCE_MILLIS = 100L;

    private static final Set<String> AUDIO_VALUE_FLAGS = Set.of(
            "--project", "--manifest", "--root", "--owner", "--track", "--sfx");
    private static final Set<String> AUDIO_BOOLEAN_FLAGS = Set.of(
            "--watch", "--no-watch", "--once", "--no-audio");
    private static final Set<String> SPRITE_VALUE_FLAGS = Set.of(
            "--project", "--image", "--sheet", "--out", "--scale", "--frame", "--animation");
    private static final Set<String> SPRITE_BOOLEAN_FLAGS = Set.of(
            "--playable", "--watch", "--no-watch", "--once", "--ansi");

    private CreatorPreview() {
    }

    /** Entrypoint invoked by {@code GgfModCli} with arguments excluding {@code "preview"}. */
    static int run(String[] args, PrintStream out) throws IOException {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        return run(args, out, input, OpenAlAudioPreviewOutput::open,
                ModInputLimits.production(), DEFAULT_WATCH_DEBOUNCE_MILLIS);
    }

    static int run(String[] args,
                   PrintStream out,
                   BufferedReader in,
                   AudioPreviewOutput.Factory audioFactory,
                   ModInputLimits limits,
                   long debounceMillis) throws IOException {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(in, "in");
        Objects.requireNonNull(audioFactory, "audioFactory");
        Objects.requireNonNull(limits, "limits");
        if (args.length == 0 || "--help".equals(args[0]) || "-h".equals(args[0])) {
            return usage(out);
        }
        return switch (args[0]) {
            case "audio" -> runAudio(args, out, in, audioFactory, limits, debounceMillis);
            case "sprite" -> runSprite(args, out, in, limits, debounceMillis);
            default -> usage(out);
        };
    }

    private static int runAudio(String[] args,
                                PrintStream out,
                                BufferedReader in,
                                AudioPreviewOutput.Factory audioFactory,
                                ModInputLimits limits,
                                long debounceMillis) throws IOException {
        ParsedFlags parsed = parseFlags(args, 1, AUDIO_VALUE_FLAGS, AUDIO_BOOLEAN_FLAGS, "preview audio");
        boolean once = parsed.hasFlag("--once");
        boolean watch = !once && !parsed.hasFlag("--no-watch");
        if (parsed.hasFlag("--watch") && parsed.hasFlag("--no-watch")) {
            throw new IllegalArgumentException("Cannot combine --watch and --no-watch");
        }
        boolean noAudio = once || parsed.hasFlag("--no-audio");

        boolean hasProject = parsed.hasValue("--project");
        boolean hasManifest = parsed.hasValue("--manifest");
        boolean hasRoot = parsed.hasValue("--root");
        if (hasProject && (hasManifest || hasRoot)) {
            throw new IllegalArgumentException("Choose either --project or --manifest with --root");
        }
        Path root;
        Path manifest;
        if (hasProject) {
            Path project = Path.of(parsed.value("--project")).toAbsolutePath().normalize();
            root = project.resolve("src/main/resources");
            manifest = root.resolve("audio/audio-manifest.yaml");
        } else if (hasManifest && hasRoot) {
            root = Path.of(parsed.value("--root")).toAbsolutePath().normalize();
            manifest = Path.of(parsed.value("--manifest"));
        } else {
            throw new IllegalArgumentException(
                    "preview audio requires --project <dir> or both --manifest <yaml> and --root <dir>");
        }

        if (parsed.hasValue("--track") && parsed.hasValue("--sfx")) {
            throw new IllegalArgumentException("Select at most one of --track or --sfx");
        }
        AudioPreviewSession.Selection selection = parsed.hasValue("--track")
                ? AudioPreviewSession.Selection.track(parsed.value("--track"))
                : parsed.hasValue("--sfx")
                ? AudioPreviewSession.Selection.sfx(parsed.value("--sfx"))
                : AudioPreviewSession.Selection.auto();

        String ownerId = parsed.hasValue("--owner")
                ? parsed.value("--owner")
                : resolveOwnerSafely(root, limits, out);

        AudioPreviewOutput opened = null;
        if (!noAudio) {
            try {
                opened = audioFactory.open(warning -> {
                    synchronized (out) {
                        out.println("WARNING " + warning);
                    }
                });
            } catch (IOException unavailable) {
                synchronized (out) {
                    out.println("WARNING " + safeMessage(unavailable)
                            + " (continuing without speaker playback)");
                }
            }
        }
        boolean liveAudio = opened != null;
        AudioPreviewOutput outputDevice = liveAudio ? opened
                : AudioPreviewOutput.silent(AudioPreviewOutput.DEFAULT_SAMPLE_RATE);

        try (AudioPreviewSession session = new AudioPreviewSession(
                ownerId, manifest, root, selection, limits, outputDevice)) {
            AudioPreviewSession.ReloadOutcome initial = session.reload();
            printAudioOutcome(out, initial, false, liveAudio);
            if (once) {
                return initial instanceof AudioPreviewSession.ReloadOutcome.Updated ? 0 : 1;
            }

            AtomicBoolean hadError = new AtomicBoolean(initial instanceof AudioPreviewSession.ReloadOutcome.Failed);
            PreviewFileWatcher watcher = null;
            try {
                if (watch) {
                    watcher = new PreviewFileWatcher(session.watchedFiles(), debounceMillis, active -> {
                        AudioPreviewSession.ReloadOutcome outcome = session.reload();
                        updateWatcherSafely(active, session.watchedFiles(), out);
                        boolean wasErrored = hadError.get();
                        if (outcome instanceof AudioPreviewSession.ReloadOutcome.Updated updated) {
                            hadError.set(false);
                            if (updated.contentChanged() || wasErrored) {
                                printAudioOutcome(out, outcome, true, liveAudio);
                            }
                        } else {
                            hadError.set(true);
                            printAudioOutcome(out, outcome, true, liveAudio);
                        }
                    });
                }
                synchronized (out) {
                    out.println("Audio preview active"
                            + (watch ? " (watching files)" : " (manual reload)")
                            + ". Commands: [Enter/r] reload, [p] replay, [s] stop, [l] loop, "
                            + "[t <id>] track, [sfx <id>] sfx, [list] entries, [q] quit");
                }
                runAudioCommands(session, watcher, in, out, hadError, liveAudio);
            } finally {
                if (watcher != null) {
                    watcher.close();
                }
            }
            return 0;
        }
    }

    private static void runAudioCommands(AudioPreviewSession session,
                                         PreviewFileWatcher watcher,
                                         BufferedReader in,
                                         PrintStream out,
                                         AtomicBoolean hadError,
                                         boolean liveAudio) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || "r".equalsIgnoreCase(trimmed) || "reload".equalsIgnoreCase(trimmed)) {
                AudioPreviewSession.ReloadOutcome outcome = session.reload();
                hadError.set(outcome instanceof AudioPreviewSession.ReloadOutcome.Failed);
                if (watcher != null) {
                    updateWatcherSafely(watcher, session.watchedFiles(), out);
                }
                printAudioOutcome(out, outcome, true, liveAudio);
            } else if ("q".equalsIgnoreCase(trimmed) || "quit".equalsIgnoreCase(trimmed)
                    || "exit".equalsIgnoreCase(trimmed)) {
                return;
            } else if ("p".equalsIgnoreCase(trimmed) || "play".equalsIgnoreCase(trimmed)
                    || "replay".equalsIgnoreCase(trimmed)) {
                if (session.current().isEmpty()) {
                    synchronized (out) {
                        out.println("No valid audio is loaded yet. Fix the error and save or press r.");
                    }
                } else {
                    session.replay();
                    synchronized (out) {
                        out.println("REPLAY " + session.current().get().entryId());
                    }
                }
            } else if ("s".equalsIgnoreCase(trimmed) || "stop".equalsIgnoreCase(trimmed)) {
                session.stopPlayback();
                synchronized (out) {
                    out.println("STOPPED");
                }
            } else if ("l".equalsIgnoreCase(trimmed) || "loop".equalsIgnoreCase(trimmed)) {
                boolean looping = session.toggleLoop();
                synchronized (out) {
                    out.println("LOOP " + (looping ? "on" : "off"));
                }
            } else if ("list".equalsIgnoreCase(trimmed)) {
                printAudioEntries(session, out);
            } else if (trimmed.toLowerCase(Locale.ROOT).startsWith("t ")
                    || trimmed.toLowerCase(Locale.ROOT).startsWith("track ")) {
                String id = trimmed.substring(trimmed.indexOf(' ') + 1).trim();
                AudioPreviewSession.ReloadOutcome outcome = session.selectTrack(id);
                hadError.set(outcome instanceof AudioPreviewSession.ReloadOutcome.Failed);
                if (watcher != null && outcome instanceof AudioPreviewSession.ReloadOutcome.Updated) {
                    updateWatcherSafely(watcher, session.watchedFiles(), out);
                }
                printAudioOutcome(out, outcome, true, liveAudio);
            } else if (trimmed.toLowerCase(Locale.ROOT).startsWith("sfx ")) {
                String id = trimmed.substring(4).trim();
                AudioPreviewSession.ReloadOutcome outcome = session.selectSfx(id);
                hadError.set(outcome instanceof AudioPreviewSession.ReloadOutcome.Failed);
                if (watcher != null && outcome instanceof AudioPreviewSession.ReloadOutcome.Updated) {
                    updateWatcherSafely(watcher, session.watchedFiles(), out);
                }
                printAudioOutcome(out, outcome, true, liveAudio);
            } else if ("h".equalsIgnoreCase(trimmed) || "help".equalsIgnoreCase(trimmed) || "?".equals(trimmed)) {
                synchronized (out) {
                    out.println("Commands: [Enter/r] reload, [p] replay, [s] stop, [l] loop, "
                            + "[t <id>] track, [sfx <id>] sfx, [list] entries, [q] quit");
                }
            } else {
                synchronized (out) {
                    out.println("Unknown command '" + trimmed + "'. Type 'help' or 'q'.");
                }
            }
        }
    }

    private static int runSprite(String[] args,
                                 PrintStream out,
                                 BufferedReader in,
                                 ModInputLimits limits,
                                 long debounceMillis) throws IOException {
        ParsedFlags parsed = parseFlags(args, 1, SPRITE_VALUE_FLAGS, SPRITE_BOOLEAN_FLAGS, "preview sprite");
        boolean playable = parsed.hasFlag("--playable");
        boolean once = parsed.hasFlag("--once");
        boolean watch = !once && !parsed.hasFlag("--no-watch");
        boolean ansi = parsed.hasFlag("--ansi");
        if (parsed.hasFlag("--watch") && parsed.hasFlag("--no-watch")) {
            throw new IllegalArgumentException("Cannot combine --watch and --no-watch");
        }
        if (parsed.hasValue("--animation") && !playable) {
            throw new IllegalArgumentException("--animation requires --playable");
        }

        boolean hasProject = parsed.hasValue("--project");
        boolean hasImage = parsed.hasValue("--image");
        boolean hasSheet = parsed.hasValue("--sheet");
        if (hasProject && (hasImage || hasSheet)) {
            throw new IllegalArgumentException("Choose either --project or --image with --sheet");
        }
        Path image;
        Path sheet;
        if (hasProject) {
            Path project = Path.of(parsed.value("--project")).toAbsolutePath().normalize();
            Path modDir = project.resolve("src/main/mod");
            if (playable) {
                image = modDir.resolve("runner.png");
                sheet = modDir.resolve("runner-sheet.yaml");
            } else {
                image = modDir.resolve("sample.png");
                sheet = modDir.resolve("sample-sheet.yaml");
                if (!Files.exists(image) && Files.exists(modDir.resolve("runner.png"))) {
                    throw new IllegalArgumentException(
                            "No src/main/mod/sample.png found, but runner.png exists; pass --playable to preview playable art");
                }
            }
        } else if (hasImage && hasSheet) {
            image = Path.of(parsed.value("--image"));
            sheet = Path.of(parsed.value("--sheet"));
        } else {
            throw new IllegalArgumentException(
                    "preview sprite requires --project <dir> or both --image <png> and --sheet <yaml>");
        }

        int scale = parsed.hasValue("--scale")
                ? SpritePreviewSession.requireScale(parseIntFlag("--scale", parsed.value("--scale")))
                : SpritePreviewSession.DEFAULT_SCALE;
        int selectedFrame = parsed.hasValue("--frame")
                ? parseNonNegativeInt("--frame", parsed.value("--frame"))
                : 0;
        String selectedAnimation = parsed.hasValue("--animation")
                ? parsed.value("--animation").toUpperCase(Locale.ROOT) : null;

        Path previewPng;
        boolean ownsTemp;
        if (parsed.hasValue("--out")) {
            previewPng = Path.of(parsed.value("--out"));
            ownsTemp = false;
        } else if (!once) {
            previewPng = Files.createTempFile("ggfmod-sprite-preview-", ".png");
            ownsTemp = true;
        } else {
            previewPng = null;
            ownsTemp = false;
        }

        try (SpritePreviewSession session = new SpritePreviewSession(
                image, sheet, playable, previewPng, ownsTemp, scale, limits)) {
            SpritePreviewSession.ReloadOutcome initial = session.reload();
            var frameHolder = new AtomicInteger(selectedFrame);
            var animationHolder = new AtomicReference<>(selectedAnimation);
            printSpriteOutcome(out, initial, false, frameHolder.get(), animationHolder.get(), ansi);
            if (once) {
                if (initial instanceof SpritePreviewSession.ReloadOutcome.Updated updated) {
                    if (selectedFrame >= updated.snapshot().frameCount()
                            || (selectedAnimation != null && !updated.snapshot().animations().containsKey(selectedAnimation))) {
                        return 1;
                    }
                    return 0;
                }
                return 1;
            }

            AtomicBoolean hadError = new AtomicBoolean(initial instanceof SpritePreviewSession.ReloadOutcome.Failed);
            PreviewFileWatcher watcher = null;
            try {
                if (watch) {
                    watcher = new PreviewFileWatcher(session.watchedFiles(), debounceMillis, active -> {
                        // Register a newly arrived directory before reading its PNG and sheet.
                        updateWatcherSafely(active, session.watchedFiles(), out);
                        SpritePreviewSession.ReloadOutcome outcome = session.reload();
                        boolean wasErrored = hadError.get();
                        if (outcome instanceof SpritePreviewSession.ReloadOutcome.Updated updated) {
                            hadError.set(false);
                            if (updated.contentChanged() || wasErrored) {
                                printSpriteOutcome(out, outcome, true, frameHolder.get(), animationHolder.get(), ansi);
                            }
                        } else {
                            hadError.set(true);
                            printSpriteOutcome(out, outcome, true, frameHolder.get(), animationHolder.get(), ansi);
                        }
                    });
                }
                synchronized (out) {
                    out.println("Sprite preview active"
                            + (watch ? " (watching files)" : " (manual reload)")
                            + ". Commands: [Enter/r] reload, [f <n>] frame, [d] draw ANSI, [s <1..8>] scale"
                            + (playable ? ", [a <name>] animation" : "")
                            + ", [q] quit");
                }
                runSpriteCommands(session, watcher, in, out, hadError, frameHolder, animationHolder, playable, ansi);
            } finally {
                if (watcher != null) {
                    watcher.close();
                }
            }
            return 0;
        }
    }

    private static void runSpriteCommands(SpritePreviewSession session,
                                          PreviewFileWatcher watcher,
                                          BufferedReader in,
                                          PrintStream out,
                                          AtomicBoolean hadError,
                                          AtomicInteger frameHolder,
                                          AtomicReference<String> animationHolder,
                                          boolean playable,
                                          boolean ansi) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || "r".equalsIgnoreCase(trimmed) || "reload".equalsIgnoreCase(trimmed)) {
                updateWatcherSafely(watcher, session.watchedFiles(), out);
                SpritePreviewSession.ReloadOutcome outcome = session.reload();
                hadError.set(outcome instanceof SpritePreviewSession.ReloadOutcome.Failed);
                printSpriteOutcome(out, outcome, true, frameHolder.get(), animationHolder.get(), ansi);
            } else if ("q".equalsIgnoreCase(trimmed) || "quit".equalsIgnoreCase(trimmed)
                    || "exit".equalsIgnoreCase(trimmed)) {
                return;
            } else if ("d".equalsIgnoreCase(trimmed) || "draw".equalsIgnoreCase(trimmed)) {
                drawCurrentFrame(session, frameHolder.get(), out);
            } else if (trimmed.toLowerCase(Locale.ROOT).startsWith("f ")
                    || trimmed.toLowerCase(Locale.ROOT).startsWith("frame ")) {
                String arg = trimmed.substring(trimmed.indexOf(' ') + 1).trim();
                try {
                    frameHolder.set(parseNonNegativeInt("frame", arg));
                    drawCurrentFrame(session, frameHolder.get(), out);
                } catch (IllegalArgumentException invalid) {
                    synchronized (out) {
                        out.println("ERROR " + safeMessage(invalid));
                    }
                }
            } else if (trimmed.toLowerCase(Locale.ROOT).startsWith("s ")
                    || trimmed.toLowerCase(Locale.ROOT).startsWith("scale ")) {
                String arg = trimmed.substring(trimmed.indexOf(' ') + 1).trim();
                try {
                    int newScale = SpritePreviewSession.requireScale(parseIntFlag("scale", arg));
                    SpritePreviewSession.Snapshot updated = session.setScale(newScale);
                    synchronized (out) {
                        if (updated == null) {
                            out.println("SCALE " + newScale + " (waiting for valid sprite)");
                        } else {
                            out.println("SCALE " + newScale + " contact="
                                    + updated.contactSheet().getWidth() + "x" + updated.contactSheet().getHeight()
                                    + (updated.previewPngPath() != null ? " preview=" + updated.previewPngPath() : ""));
                        }
                    }
                } catch (IllegalArgumentException | IOException invalid) {
                    synchronized (out) {
                        out.println("ERROR " + safeMessage(invalid));
                    }
                }
            } else if (playable && (trimmed.toLowerCase(Locale.ROOT).startsWith("a ")
                    || trimmed.toLowerCase(Locale.ROOT).startsWith("anim ")
                    || trimmed.toLowerCase(Locale.ROOT).startsWith("animation "))) {
                String name = trimmed.substring(trimmed.indexOf(' ') + 1).trim().toUpperCase(Locale.ROOT);
                animationHolder.set(name);
                printAnimationDetails(session, name, out);
            } else if ("h".equalsIgnoreCase(trimmed) || "help".equalsIgnoreCase(trimmed) || "?".equals(trimmed)) {
                synchronized (out) {
                    out.println("Commands: [Enter/r] reload, [f <n>] frame, [d] draw ANSI, [s <1..8>] scale"
                            + (playable ? ", [a <name>] animation" : "")
                            + ", [q] quit");
                }
            } else {
                synchronized (out) {
                    out.println("Unknown command '" + trimmed + "'. Type 'help' or 'q'.");
                }
            }
        }
    }

    private static void printAudioOutcome(PrintStream out,
                                          AudioPreviewSession.ReloadOutcome outcome,
                                          boolean isReload,
                                          boolean liveAudio) {
        synchronized (out) {
            if (outcome instanceof AudioPreviewSession.ReloadOutcome.Updated updated) {
                AudioPreviewSession.Snapshot s = updated.snapshot();
                String tag = isReload ? (updated.contentChanged() ? "RELOADED" : "UNCHANGED") : "LOADED";
                String loopText = s.effectiveLoop()
                        ? "on[" + s.loopStartFrame() + ".." + s.loopEndFrame() + "]"
                        : "off";
                out.printf(Locale.ROOT,
                        "%s gen=%d %s=%s:%s asset=%s rate=%dHz ch=%d frames=%d duration=%.2fs loop=%s gain=%.2f pcm=%s%n",
                        tag, s.generation(), s.kind().name().toLowerCase(Locale.ROOT),
                        s.ownerId(), s.entryId(), s.assetPath(),
                        s.sourceSampleRate(), s.channels(), s.sourceFrameCount(), s.durationSeconds(),
                        loopText, s.gain(), shortHash(s.pcmSha256()));
                if (s.hasDac()) {
                    out.println("NOTE SFX '" + s.entryId()
                            + "' declares dac: settings; preview plays the clean decoded PCM (verify retro DAC in-game).");
                }
                if (!liveAudio) {
                    out.println("NOTE Speaker output disabled; decoded PCM verified headlessly.");
                }
            } else if (outcome instanceof AudioPreviewSession.ReloadOutcome.Failed failed) {
                out.println("ERROR " + failed.message());
                if (failed.retained().isPresent()) {
                    AudioPreviewSession.Snapshot kept = failed.retained().get();
                    out.println("RETAINED gen=" + kept.generation() + " " + kept.kind().name().toLowerCase(Locale.ROOT)
                            + "=" + kept.entryId() + " (" + kept.assetPath()
                            + "). Fix the edit and save or press r to retry.");
                } else {
                    out.println("Waiting for a valid edit. Fix the file and save or press r to retry.");
                }
            }
        }
    }

    private static void printAudioEntries(AudioPreviewSession session, PrintStream out) {
        synchronized (out) {
            if (session.current().isEmpty()) {
                out.println("No valid manifest loaded yet.");
                return;
            }
            AudioPreviewSession.Snapshot s = session.current().get();
            out.println("Tracks: " + (s.availableTracks().isEmpty() ? "(none)" : String.join(", ", s.availableTracks())));
            out.println("SFX: " + (s.availableSfx().isEmpty() ? "(none)" : String.join(", ", s.availableSfx())));
            if (!s.smpsTracks().isEmpty()) {
                out.println("SMPS packages (in-game check only): " + String.join(", ", s.smpsTracks()));
            }
        }
    }

    private static void printSpriteOutcome(PrintStream out,
                                           SpritePreviewSession.ReloadOutcome outcome,
                                           boolean isReload,
                                           int selectedFrame,
                                           String selectedAnimation,
                                           boolean ansi) {
        synchronized (out) {
            if (outcome instanceof SpritePreviewSession.ReloadOutcome.Updated updated) {
                SpritePreviewSession.Snapshot s = updated.snapshot();
                String tag = isReload ? (updated.contentChanged() ? "RELOADED" : "UNCHANGED") : "LOADED";
                StringBuilder summary = new StringBuilder();
                summary.append(tag).append(" gen=").append(s.generation())
                        .append(" format=").append(s.playable() ? "GGFP" : "GGFS")
                        .append(" patterns=").append(s.patternCount())
                        .append(" frames=").append(s.frameCount());
                if (s.playable()) {
                    summary.append(" bankCost=").append(s.bankSize())
                            .append(" animations=").append(s.animations().size());
                }
                summary.append(" paletteLine=").append(s.paletteLine())
                        .append(" contact=").append(s.contactSheet().getWidth())
                        .append('x').append(s.contactSheet().getHeight())
                        .append(" pixels=").append(shortHash(s.pixelsSha256()));
                if (s.previewPngPath() != null) {
                    summary.append(" preview=").append(s.previewPngPath());
                }
                out.println(summary);
                if (s.usesSecondaryPaletteLines()) {
                    out.println("NOTE One or more pieces select a non-zero paletteIndex; preview uses the sheet palette (verify live host palette in-game).");
                }
                if (s.playable() && selectedAnimation != null) {
                    printAnimationSummary(s, selectedAnimation, out);
                }
                if (selectedFrame >= s.frameCount()) {
                    out.println("ERROR Frame " + selectedFrame + " is out of range (0.." + (s.frameCount() - 1) + ")");
                } else if (ansi) {
                    SpritePreviewSession.RenderedFrame frame = s.frames().get(selectedFrame);
                    out.println("Frame " + frame.index() + " (" + frame.width() + "x" + frame.height()
                            + ", delay=" + frame.delay() + ", origin=" + frame.originX() + "," + frame.originY() + "):");
                    out.print(SpritePreviewSession.renderFrameAnsi(frame));
                }
            } else if (outcome instanceof SpritePreviewSession.ReloadOutcome.Failed failed) {
                out.println("ERROR " + failed.message());
                if (failed.retained().isPresent()) {
                    SpritePreviewSession.Snapshot kept = failed.retained().get();
                    out.println("RETAINED gen=" + kept.generation() + " frames=" + kept.frameCount()
                            + " pixels=" + shortHash(kept.pixelsSha256())
                            + (kept.previewPngPath() != null ? " preview=" + kept.previewPngPath() : "")
                            + ". Fix the edit and save or press r to retry.");
                } else {
                    out.println("Waiting for a valid edit. Fix the file and save or press r to retry.");
                }
            }
        }
    }

    private static void drawCurrentFrame(SpritePreviewSession session, int frameIndex, PrintStream out) {
        synchronized (out) {
            if (session.current().isEmpty()) {
                out.println("No valid sprite is loaded yet. Fix the error and save or press r.");
                return;
            }
            SpritePreviewSession.Snapshot snapshot = session.current().get();
            if (snapshot.frames().isEmpty()) {
                out.println("Sheet has 0 frames.");
                return;
            }
            if (frameIndex < 0 || frameIndex >= snapshot.frames().size()) {
                out.println("ERROR Frame " + frameIndex + " is out of range (0.." + (snapshot.frames().size() - 1) + ")");
                return;
            }
            SpritePreviewSession.RenderedFrame frame = snapshot.frames().get(frameIndex);
            out.println("Frame " + frame.index() + " (" + frame.width() + "x" + frame.height()
                    + ", delay=" + frame.delay() + ", origin=" + frame.originX() + "," + frame.originY() + "):");
            out.print(SpritePreviewSession.renderFrameAnsi(frame));
        }
    }

    private static void printAnimationDetails(SpritePreviewSession session, String name, PrintStream out) {
        synchronized (out) {
            if (session.current().isEmpty()) {
                out.println("No valid playable sheet is loaded yet.");
                return;
            }
            printAnimationSummary(session.current().get(), name, out);
        }
    }

    private static void printAnimationSummary(SpritePreviewSession.Snapshot snapshot, String name, PrintStream out) {
        SpritePreviewSession.AnimationSummary anim = snapshot.animations().get(name);
        if (anim == null) {
            out.println("ERROR Unknown animation '" + name + "'. Available: "
                    + String.join(", ", snapshot.animations().keySet()));
            return;
        }
        out.println("ANIM " + anim.name() + " frames=" + anim.frames()
                + (anim.speedDriven() ? " timing=speedDriven" : " durations=" + anim.durations())
                + " end=" + anim.endAction()
                + ("SWITCH".equals(anim.endAction()) ? " next=" + anim.nextAnimation() : ""));
    }

    private static String resolveOwnerSafely(Path root, ModInputLimits limits, PrintStream out) {
        if (!Files.isDirectory(root, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return AudioPreviewSession.DEFAULT_OWNER_ID;
        }
        try {
            return AudioPreviewSession.resolveOwnerId(root, limits);
        } catch (IOException | IllegalArgumentException error) {
            synchronized (out) {
                out.println("WARNING Could not resolve owner from META-INF/openggf-mod.yaml ("
                        + safeMessage(error) + "); using '" + AudioPreviewSession.DEFAULT_OWNER_ID + "'");
            }
            return AudioPreviewSession.DEFAULT_OWNER_ID;
        }
    }

    private static void updateWatcherSafely(PreviewFileWatcher watcher, List<Path> files, PrintStream out) {
        if (watcher == null) {
            return;
        }
        try {
            watcher.updateWatchedFiles(files);
        } catch (IOException warning) {
            synchronized (out) {
                out.println("WARNING Could not refresh file watcher: " + safeMessage(warning));
            }
        }
    }

    private static ParsedFlags parseFlags(String[] args,
                                          int start,
                                          Set<String> valueFlags,
                                          Set<String> booleanFlags,
                                          String command) {
        Map<String, String> values = new LinkedHashMap<>();
        Map<String, Boolean> booleans = new LinkedHashMap<>();
        int index = start;
        while (index < args.length) {
            String token = args[index];
            if (booleanFlags.contains(token)) {
                if (booleans.putIfAbsent(token, Boolean.TRUE) != null) {
                    throw new IllegalArgumentException("Duplicate flag for " + command + ": " + token);
                }
                index++;
            } else if (valueFlags.contains(token)) {
                if (index + 1 >= args.length) {
                    throw new IllegalArgumentException("Flag requires a value: " + token);
                }
                String value = args[index + 1];
                if (value == null || value.isBlank()) {
                    throw new IllegalArgumentException("Flag requires a non-blank value: " + token);
                }
                if (values.putIfAbsent(token, value) != null) {
                    throw new IllegalArgumentException("Duplicate flag for " + command + ": " + token);
                }
                index += 2;
            } else {
                throw new IllegalArgumentException("Unknown or invalid argument for " + command + ": " + token);
            }
        }
        return new ParsedFlags(Map.copyOf(values), Set.copyOf(booleans.keySet()));
    }

    private static int parseIntFlag(String name, String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(name + " must be an integer: " + raw, invalid);
        }
    }

    private static int parseNonNegativeInt(String name, String raw) {
        int value = parseIntFlag(name, raw);
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be nonnegative: " + raw);
        }
        return value;
    }

    private static String shortHash(String sha256) {
        return sha256.length() > 12 ? sha256.substring(0, 12) : sha256;
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private static int usage(PrintStream out) {
        out.println("Usage: ggfmod preview audio (--project <dir> | --manifest <yaml> --root <dir>)"
                + " [--owner <id>] [--track <id> | --sfx <id>] [--watch | --no-watch] [--once] [--no-audio]");
        out.println("       ggfmod preview sprite [--playable] (--project <dir> | --image <png> --sheet <yaml>)"
                + " [--out <preview.png>] [--scale <1..8>] [--frame <index>] [--animation <name>]"
                + " [--ansi] [--watch | --no-watch] [--once]");
        return 1;
    }

    private record ParsedFlags(Map<String, String> values, Set<String> flags) {
        boolean hasFlag(String name) { return flags.contains(name); }
        boolean hasValue(String name) { return values.containsKey(name); }
        String value(String name) { return values.get(name); }
    }
}
