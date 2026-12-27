package com.openggf.game;

import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.level.render.*;
import com.openggf.sprites.art.SpriteArtSet;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Detached, ROM-derived views shared by the studio and level load. Never writes through a source tile. */
public final class LookArt {
    private LookArt() { }

    private static final int[] INDICES = new int[64];
    static { for (int i = 0; i < 64; i++) INDICES[i] = i; }

    public record Source(SpriteMappingFrame mapping, Pattern[] tiles, int line) {
        public SpriteMappingRasterizer.RasterizedFrame raster() {
            return SpriteMappingRasterizer.rasterize(mapping, tiles, INDICES, Math.max(0, line), 0);
        }
    }

    public record Catalogue(List<Source> frames, Map<Integer, List<Integer>> animations, int tileLimit) { }

    /** Editor mode retains a world and its media, but tears down gameplay and the live player. */
    public static Catalogue catalogue(GameModule module, GameDataSource media, String key, ObjectSpriteSheet sheet)
            throws java.io.IOException {
        var frames = new ArrayList<Source>();
        com.openggf.sprites.animation.SpriteAnimationSet animations;
        int limit = 512;
        if (key.startsWith("playable:")) {
            String code = key.substring("playable:".length());
            int count = PlayableSkinDomain.forModule(module).frameCount(code);
            // Creating a game resets some modules’ live PLC and art services. Use an isolated reader.
            var reader = GameModuleRegistry.createStockModule(module.getGameId());
            if (count == 0 || !(reader.createGame(media) instanceof com.openggf.sprites.art.PlayerSpriteArtProvider provider))
                return null;
            var art = provider.loadPlayerSpriteArt(code);
            if (art == null || art.isEmpty()) return null;
            animations = art.animationSet();
            limit = Math.min(PlayableSkinValidation.MAX_POSE_TILES, art.bankSize());
            int end = Math.min(count, Math.min(art.mappingFrames().size(), art.dplcFrames().size()));
            for (int i = 0; i < end; i++) frames.add(source(art, i));
        } else {
            if (sheet == null) return null;
            animations = module.getObjectArtProvider().getAnimations(key);
            for (int i = 0; i < Math.min(256, sheet.getFrameCount()); i++) frames.add(source(sheet, i));
        }
        var scripts = new TreeMap<Integer, List<Integer>>();
        if (animations != null) animations.getAllScripts().forEach((id, script) -> scripts.put(id, script.frames()));
        return new Catalogue(List.copyOf(frames), Collections.unmodifiableMap(scripts), limit);
    }

    public static Source source(SpriteArtSet art, int frame) {
        Pattern[] bank = new Pattern[art.bankSize()];
        int next = 0;
        for (var request : art.dplcFrames().get(frame).requests()) {
            if (request.destinationOffset() >= 0) next = request.destinationOffset();
            for (int n = 0; n < request.count(); n++, next++) {
                int tile = request.startTile() + n;
                if (next < bank.length && tile >= 0 && tile < art.artTiles().length) bank[next] = art.artTiles()[tile];
            }
        }
        return new Source(art.mappingFrames().get(frame), bank, art.paletteIndex());
    }

    public static Source source(ObjectSpriteSheet sheet, int frame) {
        return new Source(sheet.getFrame(frame), sheet.getPatterns(), sheet.getPaletteIndex());
    }

    public static String hash(SpriteMappingRasterizer.RasterizedFrame raster) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update((byte) raster.originX());
            digest.update((byte) raster.originY());
            digest.update((byte) raster.width());
            digest.update((byte) raster.height());
            for (int pixel : raster.argb()) digest.update((byte) pixel);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static byte[] canvas(SpriteMappingRasterizer.RasterizedFrame raster, int x, int y, int width, int height) {
        byte[] pixels = new byte[width * height];
        int left = -raster.originX() - x, top = -raster.originY() - y;
        if (left < 0 || top < 0 || left + raster.width() > width || top + raster.height() > height)
            throw new IllegalArgumentException("Look does not contain the original pose");
        for (int row = 0; row < raster.height(); row++)
            for (int col = 0; col < raster.width(); col++)
                pixels[(top + row) * width + left + col] = (byte)(raster.argb()[row * raster.width() + col] & 15);
        return pixels;
    }

    /** Preserve piece order, palette offsets, ownership of overlapping pixels and native priority.
     * Extra ink beyond the original pieces gets a separate sparse tile. */
    public static SpriteMappingFrame compose(Source source, LookSet.Pose pose, List<Pattern> output, int limit) {
        var raster = source.raster();
        if (!hash(raster).equals(pose.hash())) return null;
        var pixels = canvas(raster, pose.x(), pose.y(), pose.width(), pose.height());
        boolean[] changed = new boolean[pixels.length];
        for (int edit : pose.changes()) {
            int index = edit >> 4;
            if (pixels[index] == (edit & 15)) throw new IllegalArgumentException("Redundant look pixel");
            pixels[index] = (byte)(edit & 15);
            changed[index] = true;
        }
        int start = output.size();
        var pieces = new ArrayList<SpriteMappingPiece>();
        for (var piece : source.mapping().pieces()) {
            int first = output.size();
            for (int col = 0; col < piece.widthTiles(); col++) for (int row = 0; row < piece.heightTiles(); row++) {
                int index = piece.tileIndex() + col * piece.heightTiles() + row;
                var tile = new Pattern();
                if (index >= 0 && index < source.tiles().length && source.tiles()[index] != null)
                    tile.copyFrom(source.tiles()[index]);
                for (int py = 0; py < 8; py++) for (int px = 0; px < 8; px++) {
                    int dx = col * 8 + px, dy = row * 8 + py;
                    int x = piece.xOffset() - pose.x() + (piece.hFlip() ? piece.widthTiles()*8-1-dx : dx);
                    int y = piece.yOffset() - pose.y() + (piece.vFlip() ? piece.heightTiles()*8-1-dy : dy);
                    int i = y * pose.width() + x;
                    if (changed[i]) {
                        tile.setPixel(px, py, pixels[i]);
                        pixels[i] = 0;
                    }
                }
                output.add(tile);
            }
            pieces.add(new SpriteMappingPiece(piece.xOffset(), piece.yOffset(), piece.widthTiles(), piece.heightTiles(),
                    first, piece.hFlip(), piece.vFlip(), piece.paletteIndex(), piece.priority()));
        }
        for (int y = 0; y < pose.height(); y += 8) for (int x = 0; x < pose.width(); x += 8) {
            Pattern tile = null;
            for (int py = 0; py < 8; py++) for (int px = 0; px < 8; px++) {
                int i = (y + py) * pose.width() + x + px;
                if (changed[i] && pixels[i] != 0) {
                    if (tile == null) tile = new Pattern();
                    tile.setPixel(px, py, pixels[i]);
                }
            }
            if (tile != null) {
                pieces.add(new SpriteMappingPiece(x + pose.x(), y + pose.y(), 1, 1, output.size(), false, false,
                        source.mapping().pieces().getFirst().paletteIndex()));
                output.add(tile);
            }
        }
        if (pieces.size() > 80 || output.size() - start > limit)
            throw new IllegalArgumentException("Pose exceeds the native tile budget");
        return new SpriteMappingFrame(List.copyOf(pieces));
    }

    private static SpriteMappingFrame compatible(Source source, LookSet.Pose pose, List<Pattern> tiles, int limit) {
        int original = tiles.size();
        try {
            return compose(source, pose, tiles, limit);
        } catch (IllegalArgumentException incompatible) {
            tiles.subList(original, tiles.size()).clear();
            java.util.logging.Logger.getLogger(LookArt.class.getName())
                    .warning("Ignoring incompatible look pose: " + incompatible.getMessage());
            return null;
        }
    }

    public static PlayableArtOverlay overlay(String character, SpriteArtSet stock, LookSet.Look look) {
        if (look == null) return PlayableArtOverlay.EMPTY;
        var poses = new TreeMap<PlayableArtOverrideKey, PlayableSkinValidation.NormalizedPose>();
        look.poses().forEach((frame, pose) -> {
            if (frame >= Math.min(stock.mappingFrames().size(), stock.dplcFrames().size())
                    || stock.mappingFrames().get(frame).pieces().isEmpty()) return;
            var tiles = new ArrayList<Pattern>();
            var mapping = compatible(source(stock, frame), pose, tiles, Math.min(64, stock.bankSize()));
            if (mapping != null) poses.put(new PlayableArtOverrideKey(character, frame),
                    new PlayableSkinValidation.NormalizedPose(tiles.toArray(Pattern[]::new), mapping));
        });
        return PlayableArtOverlay.of(poses);
    }

    /** Project poses sit below later explicit mod overrides. */
    public static PlayableArtOverlay stack(PlayableArtOverlay project, PlayableArtOverlay mod) {
        return mod == null ? project : project.merge(mod);
    }

    public static ObjectSpriteSheet sheet(ObjectSpriteSheet stock, LookSet.Look look, int bank) {
        if (look == null || stock == null) return stock;
        var tiles = new ArrayList<>(Arrays.asList(stock.getPatterns()));
        var frames = new ArrayList<SpriteMappingFrame>();
        for (int i = 0; i < stock.getFrameCount(); i++) {
            var frame = stock.getFrame(i);
            var pose = look.poses().get(i);
            if (pose != null && !frame.pieces().isEmpty()) {
                var changed = compatible(source(stock, i), pose, tiles, 512);
                if (changed != null) frame = changed;
            }
            if (bank != 0) frame = new SpriteMappingFrame(frame.pieces().stream().map(p ->
                    new SpriteMappingPiece(p.xOffset(), p.yOffset(), p.widthTiles(), p.heightTiles(), p.tileIndex(),
                            p.hFlip(), p.vFlip(), bank + (p.paletteIndex() & 3), p.priority())).toList());
            frames.add(frame);
        }
        return tiles.size() == stock.getPatterns().length && bank == 0 ? stock
                : new ObjectSpriteSheet(tiles.toArray(Pattern[]::new), frames, stock.getPaletteIndex(), stock.getFrameDelay());
    }
}
