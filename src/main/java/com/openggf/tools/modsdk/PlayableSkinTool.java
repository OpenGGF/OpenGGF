package com.openggf.tools.modsdk;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.BuiltInRomDetectors;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CrossGameDonorProvider;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.ModKeySyntax;
import com.openggf.game.PlayableArtOverrideKey;
import com.openggf.game.PlayableSkinDomain;
import com.openggf.game.PlayableSkinValidation;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.render.DynamicPatternBank;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpritePieceRenderer;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.sprites.art.SpriteArtSet;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * SDK helper for discovering stock playable pose indices and deriving local original-art
 * templates (blank exact-palette PNG + aligned {@link ArtConverter} v1 YAML sheet) from the
 * creator's own ROM without distributing ROM assets.
 *
 * <p>Invocation (wireable under {@code ggfmod skin}):
 * <ul>
 *   <li>{@code poses --game <s1|s2|s3k|scd> [--rom <romPath> --char <character>]}</li>
 *   <li>{@code template --rom <romPath> --game <s1|s2|s3k> --char <character> --frame <index[,index...]> --out-dir <dir> [--id <mod-id>] [--include-reference]}</li>
 *   <li>{@code pack --input <template-dir> --out <mod.jar>}</li>
 * </ul>
 */
public final class PlayableSkinTool {
    private static final int DEFAULT_EMPTY_WIDTH_TILES = 4;
    private static final int DEFAULT_EMPTY_HEIGHT_TILES = 5;
    private static final int DEFAULT_EMPTY_ORIGIN_X = -16;
    private static final int DEFAULT_EMPTY_ORIGIN_Y = -20;
    private static final int PREFERRED_CHROMA_KEY = 0xFF00FF;

    private PlayableSkinTool() { }

    /**
     * Runs the playable-skin helper CLI.
     *
     * @param args subcommand arguments (without the leading {@code skin} dispatch verb)
     * @param out  destination stream for creator output and diagnostics
     * @return {@code 0} on success, {@code 1} on invalid usage or rejected input
     */
    public static int run(String[] args, PrintStream out) throws IOException {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        if (args.length == 0) {
            return usage(out);
        }
        try {
            return switch (args[0]) {
                case "poses" -> runPoses(args, out);
                case "template" -> runTemplate(args, out);
                case "pack" -> runPack(args, out);
                default -> usage(out);
            };
        } catch (IllegalArgumentException invalid) {
            out.println("ERROR PLAYABLE_SKIN_INPUT_INVALID " + safeMessage(invalid));
            return 1;
        }
    }

    /** Generates a local blank original-art template (and optional local-only reference PNG). */
    public static TemplateResult generateTemplate(Path romPath, String gameCode, String character,
                                                  int frameIndex, Path outDir,
                                                  boolean includeReference) throws IOException {
        Objects.requireNonNull(romPath, "romPath");
        Objects.requireNonNull(outDir, "outDir");
        PlayableArtOverrideKey key = PlayableSkinValidation.validateKey(gameCode,
                PlayableArtOverrideKey.PREFIX + requireText(character, "character") + ":" + frameIndex);
        GameModule module = GameModuleRegistry.createStockModule(GameId.fromCode(gameCode));
        CrossGameDonorProvider donor = requireDonorProvider(module, gameCode);
        StockSource source = loadSource(romPath, gameCode, key.character(), donor);
        return writeTemplate(gameCode, key, source.art(), source.palette(), outDir, includeReference);
    }

    /** Writes a local template directly from a loaded stock {@link SpriteArtSet} and {@link Palette}. */
    public static TemplateResult writeTemplate(String gameCode, PlayableArtOverrideKey key, SpriteArtSet art,
                                               Palette palette, Path outDir, boolean includeReference) throws IOException {
        Objects.requireNonNull(gameCode, "gameCode");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(art, "art");
        Objects.requireNonNull(outDir, "outDir");
        if (key.frameIndex() < 0 || key.frameIndex() >= art.mappingFrames().size()) {
            throw new IllegalArgumentException(
                    "Frame index " + key.frameIndex() + " is out of range for " + gameCode + " " + key.character()
                            + " (valid: 0.." + (art.mappingFrames().size() - 1) + ")");
        }
        TemplateLayout layout = planLayout(art.mappingFrames().get(key.frameIndex()));
        int[] paletteRgb = buildQuantizedPalette(palette);
        Path dir = outDir.toAbsolutePath().normalize();
        Files.createDirectories(dir);

        String stem = "pose-" + key.frameIndex();
        Path imagePath = dir.resolve(stem + ".png");
        Path sheetPath = dir.resolve(stem + "-sheet.yaml");
        Path referencePath = includeReference ? dir.resolve(stem + "-reference.png") : null;
        requireNew(imagePath);
        requireNew(sheetPath);
        if (referencePath != null) requireNew(referencePath);

        PixelImage blankCanvas = PixelImage.blank(layout.widthPixels(), layout.heightPixels());
        int chromaArgb = 0xFF000000 | paletteRgb[0];
        for (int y = 0; y < layout.heightPixels(); y++) {
            for (int x = 0; x < layout.widthPixels(); x++) {
                blankCanvas.setRGB(x, y, chromaArgb);
            }
        }
        publishPng(blankCanvas, imagePath);
        publishText(renderSheetYaml(paletteRgb, layout), sheetPath);
        if (referencePath != null) {
            PixelImage reference = renderStockReference(art, key.frameIndex(), layout, paletteRgb);
            publishPng(reference, referencePath);
        }
        return new TemplateResult(key, imagePath, sheetPath, referencePath,
                layout.widthPixels(), layout.heightPixels(), layout.tileCount(), art.bankSize());
    }

    /** Lists valid stock characters and (when a ROM is provided) animation-to-pose indices. */
    public static void listPoses(String gameCode, Path romPath, String character, PrintStream out)
            throws IOException {
        Objects.requireNonNull(out, "out");
        if (gameCode == null || !StockGameCatalog.isStockCode(gameCode)) {
            throw new IllegalArgumentException(
                    "Expected --game to be one of: " + String.join(", ", StockGameCatalog.stockCodes()));
        }
        GameModule module = GameModuleRegistry.createStockModule(GameId.fromCode(gameCode));
        PlayableSkinDomain domain = PlayableSkinDomain.forModule(module);
        if (romPath == null) {
            out.println("game=" + gameCode + " stock playable characters:");
            for (String code : domain.characters()) {
                int count = domain.frameCount(code);
                out.println("  " + code + ": frames 0.." + (count - 1)
                        + " (key format: playable:" + code + ":<frame>)");
            }
            return;
        }
        String normalizedChar = requireText(character, "character").toLowerCase(Locale.ROOT);
        if (!domain.containsCharacter(normalizedChar)) {
            throw new IllegalArgumentException(
                    "Playable character '" + normalizedChar + "' is not supported by " + gameCode
                            + " (supported: " + String.join(", ", domain.characters()) + ")");
        }
        CrossGameDonorProvider donor = requireDonorProvider(module, gameCode);
        StockSource source = loadSource(romPath, gameCode, normalizedChar, donor);
        printArtPoses(gameCode, normalizedChar, source.art(), donor.getDonorCapabilities(), out);
    }

    record StockSource(SpriteArtSet art, Palette palette) { }

    static StockSource loadSource(Path romPath, String gameCode, String character, CrossGameDonorProvider donor)
            throws IOException {
        Path file = romPath.toAbsolutePath().normalize();
        try (Rom rom = new Rom()) {
            if (!Files.isRegularFile(file) || !rom.open(file.toString())) {
                throw new IOException("Unable to open ROM: " + file);
            }
            if (!BuiltInRomDetectors.forGame(GameId.fromCode(gameCode)).canHandle(rom)) {
                throw new IOException("The ROM does not match --game " + gameCode + ". Check --rom and --game.");
            }
            RomByteReader reader = RomByteReader.fromRom(rom);
            PlayerSpriteArtProvider provider = donor.createPlayerArtProvider(reader);
            SpriteArtSet art = provider == null ? null : provider.loadPlayerSpriteArt(character);
            if (art == null || art.isEmpty()) {
                throw new IOException("Stock playable art unavailable for " + gameCode + " " + character);
            }
            return new StockSource(art, donor.loadCharacterPalette(reader, character));
        }
    }

    static void printArtPoses(String gameCode, String character, SpriteArtSet art,
                              DonorCapabilities capabilities, PrintStream out) {
        out.println("game=" + gameCode + " char=" + character
                + " frames=" + art.mappingFrames().size()
                + " (valid: 0.." + (art.mappingFrames().size() - 1) + ")"
                + " bankSize=" + art.bankSize());
        SpriteAnimationSet animations = art.animationSet();
        if (animations == null || animations.getAllScripts().isEmpty()) {
            return;
        }
        Map<Integer, List<String>> canonicalNames = new TreeMap<>();
        if (capabilities != null) {
            for (CanonicalAnimation canonical : CanonicalAnimation.values()) {
                int animId = capabilities.resolveNativeId(canonical);
                if (animId >= 0) {
                    canonicalNames.computeIfAbsent(animId, ignored -> new ArrayList<>()).add(canonical.name());
                }
            }
        }
        animations.getAllScripts().entrySet().stream()
                .sorted(Comparator.comparingInt(Map.Entry::getKey))
                .forEach(entry -> {
                    int animId = entry.getKey();
                    SpriteAnimationScript script = entry.getValue();
                    if (script == null || script.frames().isEmpty()) {
                        return;
                    }
                    StringBuilder line = new StringBuilder();
                    line.append("  anim ").append(animId);
                    List<String> names = canonicalNames.get(animId);
                    if (names != null && !names.isEmpty()) {
                        line.append(" (").append(String.join("/", names)).append(')');
                    }
                    line.append(": frames");
                    for (int frame : script.frames()) {
                        line.append(' ').append(frame);
                    }
                    out.println(line);
                });
    }

    private static int runPoses(String[] args, PrintStream out) throws IOException {
        ParsedFlags parsed = parseFlags(args, 1, Set.of("--game", "--rom", "--char"), Set.of());
        String game = requireFlag(parsed.values(), "--game");
        Path rom = parsed.values().containsKey("--rom") ? Path.of(parsed.values().get("--rom")) : null;
        String character = parsed.values().get("--char");
        if (rom != null && character == null) {
            throw new IllegalArgumentException("--rom requires --char <character>");
        }
        if (rom == null && character != null) {
            throw new IllegalArgumentException("--char requires --rom <romPath>");
        }
        listPoses(game, rom, character, out);
        return 0;
    }

    private static int runTemplate(String[] args, PrintStream out) throws IOException {
        ParsedFlags parsed = parseFlags(args, 1,
                Set.of("--rom", "--game", "--char", "--frame", "--out-dir", "--id"),
                Set.of("--include-reference"));
        Path rom = Path.of(requireFlag(parsed.values(), "--rom"));
        String game = requireFlag(parsed.values(), "--game");
        String character = requireFlag(parsed.values(), "--char");
        List<PlayableArtOverrideKey> poses = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (String number : requireFlag(parsed.values(), "--frame").split(",", -1)) {
            var key = PlayableSkinValidation.validateKey(game, PlayableArtOverrideKey.PREFIX + character + ":" + number);
            if (!seen.add(key.frameIndex())) {
                throw new IllegalArgumentException("Duplicate pose in --frame: " + number);
            }
            poses.add(key);
        }
        Path outDir = Path.of(requireFlag(parsed.values(), "--out-dir"));
        boolean includeReference = parsed.switches().contains("--include-reference");
        String id = parsed.values().get("--id");
        Path pack = outDir.resolve("pack");
        if (id != null) {
            ModKeySyntax.requireManifestId(id);
            if (Files.exists(pack, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("The pack folder already exists. Choose a new --out-dir: " + pack);
            }
        }
        var donor = requireDonorProvider(GameModuleRegistry.createStockModule(GameId.fromCode(game)), game);
        StockSource source = loadSource(rom, game, character, donor);
        // Check the whole selection first so adding a batch cannot stop halfway at an existing drawing.
        for (var pose : poses) {
            String stem = "pose-" + pose.frameIndex();
            requireNew(outDir.resolve(stem + ".png"));
            requireNew(outDir.resolve(stem + "-sheet.yaml"));
            if (includeReference) requireNew(outDir.resolve(stem + "-reference.png"));
        }
        var overrides = new StringBuilder("artOverrides:\n");
        for (var pose : poses) {
            TemplateResult result = writeTemplate(game, pose, source.art(), source.palette(), outDir, includeReference);
            String asset = PlayableSkinPack.assetName(pose.frameIndex());
            String entry = pose.canonicalKey() + ": " + asset;
            overrides.append("  ").append(entry).append('\n');
            describeTemplate(out, result);
            if (id == null) {
                out.println("Manifest entry: " + entry);
                out.println("ggfmod convert art --image \"" + result.imagePath() + "\" --sheet \"" + result.sheetPath()
                        + "\" --out \"<mod-dir>/" + asset + "\"");
            }
        }
        if (id != null) {
            Files.createDirectory(pack);
            Files.createDirectory(pack.resolve("art"));
            ProjectScaffolder.writePatchManifest(pack, id, "Original playable pose.", game, "{}", overrides.toString());
            out.println("Created " + pack.resolve("META-INF/openggf-mod.yaml"));
            out.println("Paint your own art on each blank canvas, then run");
            out.println("ggfmod skin pack --input \"" + outDir + "\" --out " + id + ".jar");
        }
        return 0;
    }

    private static void requireNew(Path path) throws IOException {
        if (Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Template file already exists: " + path);
        }
    }

    private static void describeTemplate(PrintStream out, TemplateResult result) {
        out.println("Created blank creator canvas: " + result.imagePath());
        out.println("Created art sheet manifest:   " + result.sheetPath());
        if (result.referencePath() != null) {
            out.println("Created LOCAL-ONLY reference: " + result.referencePath()
                    + " (do NOT commit or package ROM reference pixels)");
        }
        out.println("Geometry: " + result.widthPixels() + "x" + result.heightPixels()
                + " px (" + result.tileCount() + " tiles; stock bankSize=" + result.stockBankSize() + ")");
    }

    private static int runPack(String[] args, PrintStream out) throws IOException {
        ParsedFlags parsed = parseFlags(args, 1, Set.of("--input", "--out"), Set.of());
        Path input = Path.of(requireFlag(parsed.values(), "--input"));
        Path jar = Path.of(requireFlag(parsed.values(), "--out"));
        int count = PlayableSkinPack.pack(input, jar);
        out.println("Packed " + count + (count == 1 ? " pose" : " poses") + " into " + jar);
        return 0;
    }

    private static TemplateLayout planLayout(SpriteMappingFrame stockFrame) {
        SpritePieceRenderer.FrameBounds bounds = SpritePieceRenderer.computeFrameBounds(
                stockFrame.pieces(), false, false);
        int originX;
        int originY;
        int widthTiles;
        int heightTiles;
        if (bounds.width() <= 0 || bounds.height() <= 0) {
            originX = DEFAULT_EMPTY_ORIGIN_X;
            originY = DEFAULT_EMPTY_ORIGIN_Y;
            widthTiles = DEFAULT_EMPTY_WIDTH_TILES;
            heightTiles = DEFAULT_EMPTY_HEIGHT_TILES;
        } else {
            originX = bounds.minX();
            originY = bounds.minY();
            widthTiles = Math.max(1, (bounds.width() + Pattern.PATTERN_WIDTH - 1) / Pattern.PATTERN_WIDTH);
            heightTiles = Math.max(1, (bounds.height() + Pattern.PATTERN_HEIGHT - 1) / Pattern.PATTERN_HEIGHT);
        }
        if ((long) widthTiles * heightTiles > PlayableSkinValidation.MAX_POSE_TILES) {
            throw new IllegalArgumentException(
                    "Stock pose bounding box (" + widthTiles + "x" + heightTiles
                            + " tiles) exceeds playable skin tile budget of "
                            + PlayableSkinValidation.MAX_POSE_TILES);
        }
        List<TemplatePiece> pieces = new ArrayList<>();
        for (int row = 0; row < heightTiles; row += PlayableSkinValidation.MAX_PIECE_TILES) {
            int pieceH = Math.min(PlayableSkinValidation.MAX_PIECE_TILES, heightTiles - row);
            for (int col = 0; col < widthTiles; col += PlayableSkinValidation.MAX_PIECE_TILES) {
                int pieceW = Math.min(PlayableSkinValidation.MAX_PIECE_TILES, widthTiles - col);
                pieces.add(new TemplatePiece(
                        col * Pattern.PATTERN_WIDTH,
                        row * Pattern.PATTERN_HEIGHT,
                        pieceW * Pattern.PATTERN_WIDTH,
                        pieceH * Pattern.PATTERN_HEIGHT,
                        originX + col * Pattern.PATTERN_WIDTH,
                        originY + row * Pattern.PATTERN_HEIGHT));
            }
        }
        return new TemplateLayout(originX, originY,
                widthTiles * Pattern.PATTERN_WIDTH,
                heightTiles * Pattern.PATTERN_HEIGHT,
                widthTiles * heightTiles,
                List.copyOf(pieces));
    }

    private static int[] buildQuantizedPalette(Palette stockPalette) {
        int[] rgb = new int[Palette.PALETTE_SIZE];
        Set<Integer> usedOpaque = new HashSet<>();
        for (int i = 1; i < Palette.PALETTE_SIZE; i++) {
            int colorRgb;
            if (stockPalette != null) {
                Palette.Color c = stockPalette.getColor(i);
                colorRgb = quantizeGenesisRgb(c.r & 0xFF, c.g & 0xFF, c.b & 0xFF);
            } else {
                int level = (i * 7) / 15;
                int channel = (level * 255 + 3) / 7;
                colorRgb = (channel << 16) | (channel << 8) | channel;
            }
            rgb[i] = colorRgb;
            usedOpaque.add(colorRgb);
        }
        rgb[0] = chooseChromaKey(usedOpaque);
        return rgb;
    }

    private static int chooseChromaKey(Set<Integer> usedOpaque) {
        if (!usedOpaque.contains(PREFERRED_CHROMA_KEY)) {
            return PREFERRED_CHROMA_KEY;
        }
        for (int r3 = 7; r3 >= 0; r3--) {
            for (int b3 = 7; b3 >= 0; b3--) {
                for (int g3 = 0; g3 <= 7; g3++) {
                    int candidate = (((r3 * 255 + 3) / 7) << 16)
                            | (((g3 * 255 + 3) / 7) << 8)
                            | ((b3 * 255 + 3) / 7);
                    if (!usedOpaque.contains(candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return PREFERRED_CHROMA_KEY;
    }

    private static int quantizeGenesisRgb(int r, int g, int b) {
        int r3 = (r * 7 + 127) / 255;
        int g3 = (g * 7 + 127) / 255;
        int b3 = (b * 7 + 127) / 255;
        int rq = (r3 * 255 + 3) / 7;
        int gq = (g3 * 255 + 3) / 7;
        int bq = (b3 * 255 + 3) / 7;
        return (rq << 16) | (gq << 8) | bq;
    }

    private static String renderSheetYaml(int[] paletteRgb, TemplateLayout layout) {
        StringBuilder yaml = new StringBuilder();
        yaml.append("formatVersion: 1\n");
        yaml.append("paletteLine: 0\n");
        yaml.append("palette:\n");
        for (int i = 0; i < paletteRgb.length; i++) {
            yaml.append("  - \"#%06X\"".formatted(paletteRgb[i]));
            if (i == 0) {
                yaml.append(" # transparent background (index 0)");
            }
            yaml.append('\n');
        }
        yaml.append("frames:\n");
        yaml.append("  - delay: 0\n");
        yaml.append("    pieces:\n");
        for (TemplatePiece piece : layout.pieces()) {
            yaml.append("      - sourceX: ").append(piece.sourceX()).append('\n');
            yaml.append("        sourceY: ").append(piece.sourceY()).append('\n');
            yaml.append("        widthPixels: ").append(piece.widthPixels()).append('\n');
            yaml.append("        heightPixels: ").append(piece.heightPixels()).append('\n');
            yaml.append("        xOffset: ").append(piece.xOffset()).append('\n');
            yaml.append("        yOffset: ").append(piece.yOffset()).append('\n');
            yaml.append("        hFlip: false\n");
            yaml.append("        vFlip: false\n");
            yaml.append("        paletteIndex: 0\n");
            yaml.append("        priority: false\n");
        }
        return yaml.toString();
    }

    private static PixelImage renderStockReference(SpriteArtSet art, int frameIndex,
                                                   TemplateLayout layout, int[] paletteRgb) {
        PixelImage image = PixelImage.blank(layout.widthPixels(), layout.heightPixels());
        int bg = 0xFF000000 | paletteRgb[0];
        for (int y = 0; y < layout.heightPixels(); y++) {
            for (int x = 0; x < layout.widthPixels(); x++) {
                image.setRGB(x, y, bg);
            }
        }
        DynamicPatternBank bank = new DynamicPatternBank(0, Math.max(1, art.bankSize()));
        SpriteDplcFrame dplc = frameIndex < art.dplcFrames().size() ? art.dplcFrames().get(frameIndex) : null;
        if (dplc != null && !dplc.requests().isEmpty()) {
            bank.applyRequests(dplc.requests(), art.artTiles());
        } else {
            for (SpriteDplcFrame candidate : art.dplcFrames()) {
                if (candidate != null && !candidate.requests().isEmpty()) {
                    bank.applyRequests(candidate.requests(), art.artTiles());
                    break;
                }
            }
        }
        Pattern[] resident = bank.getPatterns();
        List<SpriteMappingPiece> pieces = art.mappingFrames().get(frameIndex).pieces();
        // Painter's order: draw back-to-front so earlier VDP pieces stay on top.
        for (int i = pieces.size() - 1; i >= 0; i--) {
            SpriteMappingPiece piece = pieces.get(i);
            SpritePieceRenderer.renderPiece(piece, -layout.originX(), -layout.originY(), 0, 0,
                    false, false, (patternIndex, hFlip, vFlip, paletteIndex, drawX, drawY) -> {
                        if (patternIndex < 0 || patternIndex >= resident.length) {
                            return;
                        }
                        Pattern tile = resident[patternIndex];
                        for (int py = 0; py < Pattern.PATTERN_HEIGHT; py++) {
                            int ty = drawY + py;
                            if (ty < 0 || ty >= layout.heightPixels()) continue;
                            int sy = vFlip ? Pattern.PATTERN_HEIGHT - 1 - py : py;
                            for (int px = 0; px < Pattern.PATTERN_WIDTH; px++) {
                                int tx = drawX + px;
                                if (tx < 0 || tx >= layout.widthPixels()) continue;
                                int sx = hFlip ? Pattern.PATTERN_WIDTH - 1 - px : px;
                                int colorIndex = tile.getPixel(sx, sy) & 0x0F;
                                if (colorIndex != 0) {
                                    image.setRGB(tx, ty, 0xFF000000 | paletteRgb[colorIndex]);
                                }
                            }
                        }
                    });
        }
        return image;
    }

    private static void publishPng(PixelImage image, Path target) throws IOException {
        Path parent = Objects.requireNonNull(target.getParent(), "target parent");
        Path staging = Files.createTempFile(parent, ".ggfmod-skin-", ".png");
        boolean published = false;
        try {
            PngCodec.write(staging, image);
            NoClobberPublisher.publish(staging, target, () -> { });
            published = true;
        } finally {
            if (!published) {
                Files.deleteIfExists(staging);
            }
        }
    }

    private static void publishText(String content, Path target) throws IOException {
        Path parent = Objects.requireNonNull(target.getParent(), "target parent");
        Path staging = Files.createTempFile(parent, ".ggfmod-skin-", ".yaml");
        boolean published = false;
        try {
            Files.writeString(staging, content, StandardCharsets.UTF_8);
            NoClobberPublisher.publish(staging, target, () -> { });
            published = true;
        } finally {
            if (!published) {
                Files.deleteIfExists(staging);
            }
        }
    }

    static CrossGameDonorProvider requireDonorProvider(GameModule module, String gameCode) {
        CrossGameDonorProvider donor = module.getCrossGameDonorProvider();
        if (donor == null) {
            throw new IllegalArgumentException(
                    "ROM-based template derivation is unavailable for " + gameCode
                            + "; derive geometry from the host's media or author a custom 8-aligned sheet directly");
        }
        return donor;
    }

    private static ParsedFlags parseFlags(String[] args, int start,
                                          Set<String> valueFlags, Set<String> switchFlags) {
        Map<String, String> values = new LinkedHashMap<>();
        Set<String> switches = new HashSet<>();
        for (int i = start; i < args.length; i++) {
            String token = args[i];
            if (switchFlags.contains(token)) {
                if (!switches.add(token)) {
                    throw new IllegalArgumentException("Duplicate flag: " + token);
                }
            } else if (valueFlags.contains(token)) {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Missing value for flag: " + token);
                }
                if (values.putIfAbsent(token, args[++i]) != null) {
                    throw new IllegalArgumentException("Duplicate flag: " + token);
                }
            } else {
                throw new IllegalArgumentException("Unknown argument: " + token);
            }
        }
        return new ParsedFlags(Map.copyOf(values), Set.copyOf(switches));
    }

    private static String requireFlag(Map<String, String> flags, String name) {
        String value = flags.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required flag: " + name);
        }
        return value;
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must be nonblank");
        }
        return value.trim();
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private static int usage(PrintStream out) {
        out.println("Usage:");
        out.println("  poses --game <" + String.join("|", StockGameCatalog.stockCodes())
                + "> [--rom <romPath> --char <character>]");
        out.println("  template --rom <romPath> --game <" + String.join("|", StockGameCatalog.cartridgeCodes())
                + "> --char <character> --frame <index[,index...]> --out-dir <dir> [--id <mod-id>] [--include-reference]");
        out.println("  pack --input <template-dir> --out <mod.jar>");
        return 1;
    }

    private record ParsedFlags(Map<String, String> values, Set<String> switches) { }
    private record TemplatePiece(int sourceX, int sourceY, int widthPixels, int heightPixels,
                                 int xOffset, int yOffset) { }
    private record TemplateLayout(int originX, int originY, int widthPixels, int heightPixels,
                                  int tileCount, List<TemplatePiece> pieces) { }

    public record TemplateResult(PlayableArtOverrideKey key, Path imagePath, Path sheetPath,
                                 Path referencePath, int widthPixels, int heightPixels,
                                 int tileCount, int stockBankSize) { }
}
