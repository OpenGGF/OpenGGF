package com.openggf.editor.sprite;

import com.openggf.editor.share.SharePreferences;
import com.openggf.editor.share.SpriteFile;
import com.openggf.editor.share.SpritePictures;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.image.PngCodec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Takes the studio's sprites to and from files. It never writes over a file that is already there. */
public final class SpriteStudioFiles {
    /** What a sprite can leave the studio as. */
    public enum Kind {
        PICTURE(".png"), SHEET(".png"), SPRITE(SpriteFile.EXTENSION);

        final String extension;

        Kind(String extension) { this.extension = extension; }
    }

    private static final int SHEET_COLUMNS = 8, SHEET_GAP = 2;

    private SpriteStudioFiles() { }

    public static boolean readable(Path file) { return ends(file, ".png") || isSprite(file); }

    public static boolean isSprite(Path file) { return ends(file, SpriteFile.EXTENSION); }

    private static boolean ends(Path file, String extension) {
        return file.getFileName() != null && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(extension);
    }

    public static SpriteStudioImport picture(Path file) throws IOException {
        byte[] encoded = SpritePictures.readBoundedPng(file);
        SpritePictures.inspectHeader(encoded);
        String name = file.getFileName().toString().replaceFirst("(?i)\\.png$", "").replace('_', ' ').strip();
        if (name.codePointCount(0, name.length()) > CreationDefinition.MAX_NAME)
            name = name.substring(0, name.offsetByCodePoints(0, CreationDefinition.MAX_NAME)).strip();
        return new SpriteStudioImport(name.isEmpty() ? "PNG" : name, PngCodec.decode(encoded));
    }

    /** A place for a new file named after the sprite, beside the player's other shared files. */
    public static Path suggest(String name, Kind kind) {
        return suggest(PlatformRuntime.storage().runtimePath("exports/shared"), name, kind);
    }

    static Path suggest(Path folder, String name, Kind kind) {
        String plain = name.strip().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\p{M}]+", "-").replaceAll("^-+|-+$", "");
        // Windows reserves a few short names; none of them survives a suffix.
        if (plain.isEmpty() || plain.matches("con|prn|aux|nul|com\\d|lpt\\d")) plain = plain + "sprite";
        if (kind == Kind.SHEET) plain += "-sheet";
        Path file = folder.resolve(plain + kind.extension);
        for (int number = 2; Files.exists(file); number++) file = folder.resolve(plain + "-" + number + kind.extension);
        return file;
    }

    /** Writes the open sprite and returns the file. No file is ever replaced. */
    public static Path save(SpriteStudioSession session, Kind kind, Path to) throws IOException { return save(session, kind, to, false); }

    /** The same, over a file that is already there when the creator has said so. */
    public static Path save(SpriteStudioSession session, Kind kind, Path to, boolean replace) throws IOException {
        Path file = ends(to, kind.extension) ? to : to.resolveSibling(to.getFileName() + kind.extension);
        file = file.toAbsolutePath().normalize();
        session.settle();
        var sprite = session.creation();
        if (kind != Kind.SPRITE && sprite.usesGameArt())
            throw new IOException(com.openggf.i18n.UiMessages.text("editor.pose.share"));
        var colors = new CreationPalette(sprite.name(), session.colors());
        if (replace) { write(session, kind, file, sprite, colors); return file; }
        // Taking the name first leaves no moment in which another program's file could be written over.
        Files.createDirectories(file.getParent());
        Files.createFile(file);
        boolean written = false;
        try { write(session, kind, file, sprite, colors); written = true; }
        finally { if (!written) Files.deleteIfExists(file); }
        return file;
    }

    private static void write(SpriteStudioSession session, Kind kind, Path file, CreationDefinition sprite, CreationPalette colors) throws IOException {
        switch (kind) {
            case PICTURE -> SpritePictures.exportFramePng(file, session.picture(), sprite.width(), sprite.height(), colors);
            case SHEET -> SpritePictures.exportSheetPng(file, sprite.frames(), sprite.width(), sprite.height(), colors,
                    Math.min(SHEET_COLUMNS, sprite.frames().size()), SHEET_GAP);
            case SPRITE -> SpriteFile.write(file, new SpriteFile(author(), sprite.name(), shared(session)));
        }
    }

    /** The open sprite, then what it throws, makes or leaves. Game poses keep a level line by number. */
    private static CreationLibrary shared(SpriteStudioSession session) {
        var library = session.library();
        var sprites = library.withLinked(List.of(session.creation().id()));
        var palettes = new ArrayList<CreationPalette>();
        var rows = new HashMap<Integer, Integer>();
        // There is always room for the project's own sets. A level line that finds none left stays a level line.
        for (var sprite : sprites) if (sprite.usesCustomPalette()) rows.computeIfAbsent(sprite.palette(), palette -> {
            palettes.add(library.palettes().get(palette - CreationDefinition.CUSTOM_PALETTE));
            return CreationDefinition.CUSTOM_PALETTE + palettes.size() - 1;
        });
        for (var sprite : sprites) if (!sprite.usesGameArt() && !sprite.usesCustomPalette() && palettes.size() < CreationLibrary.MAX_PALETTES)
            rows.computeIfAbsent(sprite.palette(), line -> {
                palettes.add(new CreationPalette(sprite.name(), session.colors(line)));
                return CreationDefinition.CUSTOM_PALETTE + palettes.size() - 1;
            });
        return new CreationLibrary(palettes, sprites.stream().map(sprite -> sprite.usesGameArt() && !sprite.usesCustomPalette()
                ? sprite : sprite.withPalette(rows.getOrDefault(sprite.palette(), sprite.palette()))).toList());
    }

    private static String author() {
        return new SharePreferences(PlatformRuntime.storage().runtimePath("editor/share-preferences.json")).load().lastAuthor();
    }

    /** Adds the sprites of a shared file as one step and opens the first; says why when there is no room. */
    public static boolean add(SpriteStudioSession session, SpriteFile file) {
        for (var sprite : file.library().creations()) {
            for (var frame : sprite.frames()) if (!frame.ready()) return session.missingPose();
        }
        session.settle();
        try {
            var merged = SpriteFile.mergeInto(session.library(), file.library());
            session.add(merged.library(), merged.addedIds().getFirst());
            return true;
        } catch (IOException full) {
            session.refuseRoomFor(file.library());
            return false;
        }
    }
}
