package com.openggf.tools.modsdk;

import com.openggf.tools.modpack.ArtConverter;
import com.openggf.tools.modpack.NoClobberPublisher;
import com.openggf.io.ModInputLimits;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.objects.PlayableSheetMaterializer;
import com.openggf.level.objects.PlayableSheetReader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Builds GGFP v2 playable art from the existing exact-palette sheet input. */
public final class PlayableArtConverter {
    private final ModInputLimits limits;

    public PlayableArtConverter() {
        this(ModInputLimits.production());
    }

    PlayableArtConverter(ModInputLimits limits) {
        this.limits = Objects.requireNonNull(limits, "limits");
    }

    public Result convert(Path image, Path sheetManifest, Path output) throws IOException {
        Path normalizedOutput = Objects.requireNonNull(output, "output").toAbsolutePath().normalize();
        Path parent = normalizedOutput.getParent();
        if (parent == null) throw new IllegalArgumentException("playable output requires a parent");
        BuiltPlayable built = buildPlayable(image, sheetManifest);
        if (Files.exists(normalizedOutput)) {
            throw new IOException("Playable art output already exists: " + normalizedOutput);
        }
        Files.createDirectories(parent);
        Path staging = Files.createTempFile(parent, ".ggfmod-playable-", ".ggfp");
        boolean published = false;
        try {
            Files.write(staging, built.encodedGgfp());
            NoClobberPublisher.publish(staging, normalizedOutput, () -> {});
            published = true;
        } finally {
            if (!published) Files.deleteIfExists(staging);
        }
        return new Result(output, built.baseSheet().patterns().length, built.baseSheet().frames().size(),
                built.bankSize());
    }

    BuiltPlayable buildPlayable(Path image, Path sheetManifest) throws IOException {
        ArtConverter.BuiltSheet builtBase = new ArtConverter(limits).buildSheet(image, sheetManifest);
        byte[] ggfs = builtBase.encodedGgfs();
        BakedSheetReader.BakedSheet base = builtBase.sheet();
        int bankSize = 1;
        List<PlayableSheetReader.Frame> frames = new ArrayList<>();
        for (var frame : base.frames()) {
            int first = Integer.MAX_VALUE, end = 0;
            for (var piece : frame.mapping().pieces()) {
                first = Math.min(first, piece.tileIndex());
                end = Math.max(end, piece.tileIndex() + piece.widthTiles() * piece.heightTiles());
            }
            if (first == Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Playable frames require at least one mapping piece");
            }
            int count = end - first;
            bankSize = Math.max(bankSize, end);
            frames.add(new PlayableSheetReader.Frame(0, 0, 1, 1,
                    List.of(new PlayableSheetReader.DplcRun(first, count, first))));
        }
        Map<String, PlayableSheetReader.Animation> animations = new LinkedHashMap<>();
        var manifest = builtBase.manifest();
        var table = manifest.animations();
        if (table == null || !table.containsKey("WAIT")) {
            throw new IllegalArgumentException("Playable animation table requires WAIT");
        }
        for (var entry : table.entrySet()) {
            com.openggf.game.CanonicalAnimation.valueOf(entry.getKey());
            var spec = entry.getValue();
            if (spec == null || spec.frames() == null || spec.frames().isEmpty()
                    || (!spec.speedDriven() && (spec.durations() == null
                    || spec.durations().size() != spec.frames().size()))) {
                throw new IllegalArgumentException("Animation requires frames and matching durations or speedDriven");
            }
            List<PlayableSheetReader.AnimationStep> steps = new ArrayList<>();
            for (int i = 0; i < spec.frames().size(); i++) {
                steps.add(new PlayableSheetReader.AnimationStep(spec.frames().get(i),
                        spec.speedDriven() ? 1 : spec.durations().get(i), false));
            }
            var action = switch (spec.end() == null ? "loop" : spec.end()) {
                case "loop-back" -> com.openggf.sprites.animation.SpriteAnimationEndAction.LOOP_BACK;
                case "loop" -> com.openggf.sprites.animation.SpriteAnimationEndAction.LOOP;
                case "hold" -> com.openggf.sprites.animation.SpriteAnimationEndAction.HOLD;
                case "next" -> com.openggf.sprites.animation.SpriteAnimationEndAction.SWITCH;
                default -> throw new IllegalArgumentException("Unknown animation end action");
            };
            animations.put(entry.getKey(), new PlayableSheetReader.Animation(steps, spec.speedDriven(),
                    action, spec.next() == null ? "WAIT" : spec.next(),
                    spec.slopes() == null ? List.of() : spec.slopes(), spec.loopBackSteps()));
        }
        int paletteLine = base.palette().map(BakedSheetReader.Palette::line).orElseThrow(
                () -> new IllegalArgumentException("Playable art requires a 16-color palette"));
        byte[] encoded = PlayableSheetWriter.write(new PlayableSheetReader.PlayableSheet(
                ggfs, new PlayableSheetReader.Meta(0, bankSize, paletteLine),
                frames, animations, Map.of(), manifest.nativeFrames() == null ? Map.of() : manifest.nativeFrames()));
        PlayableSheetReader.PlayableSheet parsed = PlayableSheetReader.read(encoded, limits);
        PlayableSheetMaterializer.MaterializedArt materialized = PlayableSheetMaterializer.read(encoded);
        return new BuiltPlayable(parsed, base, materialized, encoded, bankSize);
    }

    record BuiltPlayable(PlayableSheetReader.PlayableSheet sheet, BakedSheetReader.BakedSheet baseSheet,
                         PlayableSheetMaterializer.MaterializedArt materialized, byte[] encodedGgfp, int bankSize) {}

    public record Result(Path output, int patternCount, int frameCount, int bankSize) { }
}
