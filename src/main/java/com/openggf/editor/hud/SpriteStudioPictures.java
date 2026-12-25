package com.openggf.editor.hud;

import com.openggf.editor.ground.GroundProfile;
import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.platform.memory.MemoryUtil;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import static com.openggf.platform.gl.GL.*;

/**
 * The studio's textures: its icons, one filmstrip per sprite, and the canvas being drawn. Pixels
 * are composed and uploaded only when a picture changes, so an idle canvas costs one quad.
 */
public final class SpriteStudioPictures implements AutoCloseable {
    public enum Icon {
        PENCIL, ERASER, FILL, LINE, RECTANGLE, RECTANGLE_FILLED, ELLIPSE, ELLIPSE_FILLED, SELECT, MOVE, PICK, REPLACE,
        HITBOX, MIRROR_H, MIRROR_V, ONION, GRID, UNDO, REDO, HELP, MENU, PLAY, PAUSE, ADD, DUPLICATE, DELETE, LOOP,
        PING_PONG, ONCE, GALLERY, RENAME, FLIP_H, FLIP_V, ROTATE, SIZE, COLORS, ANIMATE, BEHAVIOUR, PLACE, PICTURE,
        COPY, PASTE, CUT, FIT, BACK, MINUS, PLUS, SWAP, RAMP, FORWARD, EYE, LOOK,
        SLOPE, SURFACE, BALL, EVERYWHERE, JUMP, ONE_PLACE, SOUND
    }

    /** A sprite's frames side by side in one texture. */
    public record Strip(int texture, int width, int height, int frames) { }

    public static final int ICON = 12;
    private static final int COLUMNS = 8, ATLAS = 128, LIVE = CreationDefinition.MAX_SIZE;
    /** Mid tones behind clear pixels, so both dark outlines and white highlights stand out. */
    public static final int CHECK_A = 0x5A6790, CHECK_B = 0x505C82;
    private static final String SPRITE = "sprite:";
    private static final int ONION_BEFORE = 0x4C9AFF, ONION_AFTER = 0xFF9A5B;

    private record Cached(CreationDefinition creation, int[] words, Strip strip) { }

    private final Map<String, Cached> strips = new HashMap<>();
    private int icons, canvas, live;
    private long shownRevision = -1;
    private SpriteStudioSession shownSession;
    private boolean shownOwn;
    private int[] shownWords = new int[0];
    private final byte[] indices = new byte[LIVE * LIVE];
    private ByteBuffer pixels;

    /** The canvas picture on its checkerboard, with onion skins; the top left {@code width x height} of a square. */
    public int canvas() { return canvas; }
    /** The same picture with clear pixels left clear, for thumbnails and the preview. */
    public int live() { return live; }

    /** The icon sheet; an icon starts at {@link #iconU}, {@link #iconV} and spans {@link #iconSpan}. */
    public int icons() {
        if (icons == 0) icons = EditorHudCanvas.upload(ATLAS, ATLAS, iconAtlas());
        return icons;
    }

    public static float iconU(Icon icon) { return icon.ordinal() % COLUMNS * ICON / (float) ATLAS; }
    public static float iconV(Icon icon) { return icon.ordinal() / COLUMNS * ICON / (float) ATLAS; }
    public static float iconSpan() { return ICON / (float) ATLAS; }

    /** A filmstrip kept under {@code key} and redrawn when the sprite or its colours change. */
    public Strip strip(String key, CreationDefinition creation, int[] words) {
        Cached cached = strips.get(key);
        if (cached != null && cached.creation() == creation && Arrays.equals(cached.words(), words)) return cached.strip();
        if (cached != null) PngTextureLoader.deleteTexture(cached.strip().texture());
        int width = creation.width(), height = creation.height(), count = creation.frames().size();
        byte[] rgba = new byte[width * count * height * 4];
        for (int f = 0; f < count; f++) {
            var frame = creation.frames().get(f);
            for (int i = 0; i < width * height; i++) {
                int value = frame.pixel(i);
                if (value != 0) put(rgba, (i / width * width * count + f * width + i % width) * 4, CreationPalette.rgb(words[value]));
            }
        }
        var strip = new Strip(EditorHudCanvas.upload(width * count, height, rgba), width, height, count);
        strips.put(key, new Cached(creation, words.clone(), strip));
        return strip;
    }

    /** The filmstrip of one of the session's own sprites, in the colours on screen now. */
    public Strip sprite(SpriteStudioSession session, CreationDefinition creation) {
        return strip(SPRITE + creation.id(), creation, session.colors(creation.palette()));
    }

    /** Drops filmstrips of sprites the session no longer has. Starters and the preview's figures stay. */
    public void retainSprites(SpriteStudioSession session) { retainSprites(session.shown().creations()); }

    public void retainSprites(List<CreationDefinition> creations) {
        var alive = new HashSet<String>();
        for (var creation : creations) alive.add(SPRITE + creation.id());
        drop(key -> key.startsWith(SPRITE) && !alive.contains(key));
    }

    /** Drops every filmstrip whose key starts with this. */
    public void forget(String start) { drop(key -> key.startsWith(start)); }

    private void drop(Predicate<String> gone) {
        strips.entrySet().removeIf(entry -> {
            if (!gone.test(entry.getKey())) return false;
            PngTextureLoader.deleteTexture(entry.getValue().strip().texture());
            return true;
        });
    }

    private int groundPicture, groundShape, groundAcross, groundDown;
    private GroundSession shownGround;
    private long shownGroundRevision;
    private boolean shownSolid;
    private byte[] groundIndices;
    private ByteBuffer groundPixels;

    /** The window of a {@link GroundSession} on its checkerboard, in the top left of a larger texture. */
    public int ground() { return groundPicture; }
    /** What is solid there, see-through: blue, or gold where the player can jump up through it. */
    public int solid() { return groundShape; }
    public static float groundU(GroundSession ground) { return ground.width() / (float) ground.mostWidth(); }
    public static float groundV(GroundSession ground) { return ground.height() / (float) ground.mostHeight(); }

    public void refresh(GroundSession ground) {
        boolean solid = ground.mode() == GroundSession.Mode.SHAPE;
        if (ground == shownGround && ground.revision() == shownGroundRevision && solid == shownSolid) return;
        shownGround = ground;
        shownGroundRevision = ground.revision();
        shownSolid = solid;
        int width = ground.width(), height = ground.height();
        int across = ground.mostWidth(), down = ground.mostHeight();
        if (across != groundAcross || down != groundDown) {
            closeGround();
            groundAcross = across;
            groundDown = down;
            groundPixels = MemoryUtil.memAlloc(across * down * 4);
            groundIndices = new byte[across * down];
        }
        ground.copyPixels(groundIndices);
        int[] colors = new int[64];
        for (int i = 0; i < colors.length; i++) colors[i] = ground.rgb(i);
        groundPixels.clear();
        for (int i = 0; i < width * height; i++)
            put(groundPixels, groundIndices[i] != 0 ? colors[groundIndices[i]] : ((i % width >> 2) + (i / width >> 2) & 1) == 0 ? CHECK_A : CHECK_B, 255);
        groundPicture = write(groundPicture, across, down, width, height, groundPixels);
        if (!solid) return;
        groundPixels.clear();
        int columns = width / GroundSession.CELL;
        var profiles = new GroundProfile[columns];
        boolean[] passable = new boolean[columns];
        for (int y = 0; y < height; y++) {
            int row = y / GroundSession.CELL;
            if (y % GroundSession.CELL == 0) for (int column = 0; column < columns; column++) {
                profiles[column] = ground.profile(column, row);
                passable[column] = ground.passable(column, row);
            }
            for (int x = 0; x < width; x++) {
                int column = x / GroundSession.CELL;
                boolean filled = profiles[column].solid(x % GroundSession.CELL, y % GroundSession.CELL);
                put(groundPixels, !filled ? 0 : passable[column] ? EditorHudTheme.GOLD : EditorHudTheme.ACCENT, filled ? 120 : 0);
            }
        }
        groundShape = write(groundShape, across, down, width, height, groundPixels);
    }

    /** Brings the canvas textures up to date with the session. */
    public void refresh(SpriteStudioSession session) { refresh(session, session.creation()); }

    /** The same, or with the open frame of another picture meanwhile. */
    public void refresh(SpriteStudioSession session, CreationDefinition creation) {
        int[] words = session.colors(creation.palette());
        boolean own = creation == session.creation();
        if (own == shownOwn && session == shownSession && session.revision() == shownRevision && Arrays.equals(words, shownWords)) return;
        shownOwn = own;
        shownSession = session;
        shownRevision = session.revision();
        shownWords = words;
        if (pixels == null) pixels = MemoryUtil.memAlloc(LIVE * LIVE * 4);
        int width = creation.width(), height = creation.height(), frame = session.frame(), count = creation.frames().size();
        if (own) session.copyPixels(indices);
        else for (int i = 0; i < width * height; i++) indices[i] = (byte) creation.frames().get(frame).pixel(i);
        var before = session.onionBefore() && count > 1 ? creation.frames().get(Math.floorMod(frame - 1, count)) : null;
        var after = session.onionAfter() && count > 1 ? creation.frames().get((frame + 1) % count) : null;
        pixels.clear();
        for (int i = 0; i < width * height; i++) {
            int rgb;
            if (indices[i] != 0) rgb = CreationPalette.rgb(words[indices[i]]);
            else {
                rgb = ((i % width >> 2) + (i / width >> 2) & 1) == 0 ? CHECK_A : CHECK_B;
                if (before != null && before.pixel(i) != 0) rgb = mix(rgb, mix(CreationPalette.rgb(words[before.pixel(i)]), ONION_BEFORE, 90), 105);
                if (after != null && after.pixel(i) != 0) rgb = mix(rgb, mix(CreationPalette.rgb(words[after.pixel(i)]), ONION_AFTER, 90), 85);
            }
            put(pixels, rgb, 255);
        }
        canvas = write(canvas, LIVE, LIVE, width, height, pixels);
        pixels.clear();
        for (int i = 0; i < width * height; i++)
            put(pixels, indices[i] == 0 ? 0 : CreationPalette.rgb(words[indices[i]]), indices[i] == 0 ? 0 : 255);
        live = write(live, LIVE, LIVE, width, height, pixels);
    }

    private static int write(int texture, int across, int down, int width, int height, ByteBuffer pixels) {
        if (texture == 0) texture = EditorHudCanvas.upload(across, down, new byte[across * down * 4]);
        pixels.flip();
        glBindTexture(GL_TEXTURE_2D, texture);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        glBindTexture(GL_TEXTURE_2D, 0);
        return texture;
    }

    private static int mix(int a, int b, int amount) {
        int red = (a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * amount / 255;
        int green = (a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * amount / 255;
        int blue = (a & 255) + ((b & 255) - (a & 255)) * amount / 255;
        return red << 16 | green << 8 | blue;
    }

    private static void put(ByteBuffer target, int rgb, int alpha) {
        target.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) alpha);
    }

    private static void put(byte[] rgba, int at, int rgb) {
        rgba[at] = (byte) (rgb >> 16);
        rgba[at + 1] = (byte) (rgb >> 8);
        rgba[at + 2] = (byte) rgb;
        rgba[at + 3] = (byte) 255;
    }

    /** Reads {@code icons.txt}: a name, then twelve rows of colour letters, for each {@link Icon}. */
    private static byte[] iconAtlas() {
        byte[] rgba = new byte[ATLAS * ATLAS * 4];
        String path = "/sprite-studio/icons.txt";
        try (InputStream in = SpriteStudioPictures.class.getResourceAsStream(path)) {
            if (in == null) throw new FileNotFoundException(path);
            List<String> lines = new ArrayList<>();
            try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String line = reader.readLine(); line != null; line = reader.readLine())
                    if (!line.startsWith("#") && !line.isBlank()) lines.add(line.strip());
            }
            for (int at = 0; at < lines.size(); at += ICON + 1) {
                Icon icon = Icon.valueOf(lines.get(at).toUpperCase(Locale.ROOT));
                int left = icon.ordinal() % COLUMNS * ICON, top = icon.ordinal() / COLUMNS * ICON;
                for (int y = 0; y < ICON; y++) for (int x = 0; x < ICON; x++) {
                    char tone = lines.get(at + 1 + y).charAt(x);
                    if (tone != '.') put(rgba, ((top + y) * ATLAS + left + x) * 4, tone(tone));
                }
            }
        } catch (IOException missing) {
            throw new UncheckedIOException("Missing studio icons", missing);
        }
        return rgba;
    }

    private static int tone(char tone) {
        return switch (tone) {
            case 'w' -> EditorHudTheme.TEXT;
            case 's' -> 0xC4CDEB;
            case 'd' -> EditorHudTheme.TEXT_DIM;
            case 'g' -> EditorHudTheme.GOLD;
            case 'b' -> EditorHudTheme.ACCENT;
            case 'r' -> EditorHudTheme.WARN;
            case 'n' -> EditorHudTheme.GOOD;
            case 'k' -> EditorHudTheme.LINE;
            case 'p' -> 0xFF9ECF;
            default -> throw new IllegalArgumentException("Unknown icon colour: " + tone);
        };
    }

    @Override public void close() {
        drop(key -> true);
        for (int texture : new int[] {icons, canvas, live}) if (texture != 0) PngTextureLoader.deleteTexture(texture);
        icons = canvas = live = 0;
        shownGround = null;
        shownSession = null;
        if (pixels != null) MemoryUtil.memFree(pixels);
        pixels = null;
        closeGround();
    }

    private void closeGround() {
        for (int texture : new int[] {groundPicture, groundShape}) if (texture != 0) PngTextureLoader.deleteTexture(texture);
        groundPicture = groundShape = groundAcross = groundDown = 0;
        if (groundPixels != null) MemoryUtil.memFree(groundPixels);
        groundPixels = null;
    }
}
