package com.openggf.game.sonic1;

import com.openggf.data.Rom;
import com.openggf.game.*;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.level.Pattern;
import java.io.IOException;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;

/** S1-owned adapters from optional character art to native surface tile layouts. */
public final class Sonic1CharacterPresentation {
    private Sonic1CharacterPresentation() { }

    public static CharacterPresentation active() throws IOException {
        var world = SessionManager.getCurrentWorldSession();
        if (world == null) return null;
        String code = ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        var definition = world.getPlayableCharacterRegistry().find(CharacterKey.parsePersisted(code)).orElse(null);
        return definition == null || definition.presentationSupplier() == null
                ? null : definition.presentationSupplier().load(code, GameId.S1);
    }

    static CharacterPresentation.Art art(CharacterPresentation presentation) {
        return presentation == null ? null : presentation.art().get(CharacterPresentation.Host.S1);
    }

    public static CharacterNameComposer.Composition name(Rom rom, CharacterPresentation presentation,
            CharacterPresentation.Style style) throws IOException {
        if (presentation == null) return null;
        String name = style == CharacterPresentation.Style.HUD && presentation.hudName() != null
                ? presentation.hudName() : presentation.displayName();
        if (name == null) return null;
        return CharacterNameComposer.compose(name,
                style == CharacterPresentation.Style.HUD ? Sonic1CharacterFont.hud(rom) : Sonic1CharacterFont.title(rom),
                presentation.supplementaryGlyphs().getOrDefault(
                        new CharacterPresentation.Font(CharacterPresentation.Host.S1, style), Map.of()), 0);
    }

    static Pattern[] hud(Rom rom, Pattern[] nativeTiles, CharacterPresentation presentation) throws IOException {
        if (presentation == null) return nativeTiles;
        Pattern[] tiles = nativeTiles.clone();
        var art = art(presentation);
        if (art != null && art.hudLifeIcon() != null) {
            System.arraycopy(CharacterNameComposer.tiles(art.hudLifeIcon()), 0, tiles, 0, 4);
        }
        var name = name(rom, presentation, CharacterPresentation.Style.HUD);
        if (name != null && name.complete() && name.image().width() <= 32 && name.image().height() <= 8) {
            // Only the upper row is the name. Keep the native lower-row X and life-number cell.
            var image = name.image();
            byte[] pixels = image.pixels();
            for (int x = 0; x < 32; x++) {
                int tile = 4 + x / 8 * 2;
                if (x % 8 == 0) { tiles[tile] = new Pattern(); }
                for (int y = 0; y < image.height(); y++) {
                    if (x < image.width()) tiles[tile].setPixel(x % 8, y, pixels[y * image.width() + x]);
                }
            }
        }
        return tiles;
    }

    /** Map_Monitor_internal's .sonic face uses four tiles at $1C; the shell is shared. */
    static ObjectSpriteSheet monitor(ObjectSpriteSheet nativeSheet, CharacterPresentation presentation) {
        var art = art(presentation);
        var face = art == null ? null : art.oneUpFace();
        if (face == null || face.width() != 16 || face.height() != 16) return nativeSheet;
        Pattern[] patterns = nativeSheet.getPatterns().clone();
        System.arraycopy(CharacterNameComposer.tiles(face), 0, patterns, 0x1C, 4);
        var frames = new ArrayList<SpriteMappingFrame>();
        for (int i = 0; i < nativeSheet.getFrameCount(); i++) frames.add(nativeSheet.getFrame(i));
        return com.openggf.game.presentation.CharacterIconPalette.monitor(
                new ObjectSpriteSheet(patterns, frames, nativeSheet.getPaletteIndex(), nativeSheet.getFrameDelay()),
                presentation, CharacterPresentation.Host.S1, 0x1C);
    }

    // The 13 native frames stay in place. Heroes may change leader after the act sheet loads.
    private static final int TAILS_HAS = 13;
    private static final int KNUCKLES_HAS = 14;

    public static int actHeader(ObjectSpriteSheet sheet, SpriteManager sprites) {
        if (sheet != null && sheet.getFrameCount() > KNUCKLES_HAS && sprites != null) {
            var player = sprites.getMainPlayable();
            if (player == null) return 0;
            var leader = player.characterKey();
            if (CharacterKey.TAILS.equals(leader)) return TAILS_HAS;
            if (CharacterKey.KNUCKLES.equals(leader)) return KNUCKLES_HAS;
        }
        return 0;
    }

    /** Both cards already contain the full title alphabet. Map the letters directly onto those tiles. */
    private static SpriteMappingFrame header(SpriteMappingFrame nativeFrame, String word) {
        var original = nativeFrame.pieces();
        var last = original.get(4);
        int right = last.xOffset() + last.widthTiles() * 8;
        int width = word.chars().map(Sonic1CharacterFont::titleColumns).sum() * 8;
        // Keep the line centred. Map_SSR has only 104 pixels before GOT at 320 wide.
        int shift = (width - (right - original.getFirst().xOffset())) / 2;
        int x = right - width + shift;
        var pieces = new ArrayList<SpriteMappingPiece>();
        for (char letter : word.toCharArray()) {
            int columns = Sonic1CharacterFont.titleColumns(letter);
            pieces.add(new SpriteMappingPiece(x, last.yOffset(), columns, 2,
                    Sonic1Constants.RESULTS_TILE_ADJUST + Sonic1CharacterFont.titleTile(letter),
                    false, false, last.paletteIndex(), last.priority()));
            x += columns * 8;
        }
        for (var p : original.subList(5, original.size())) {
            pieces.add(shift == 0 ? p : new SpriteMappingPiece(p.xOffset() + shift, p.yOffset(),
                    p.widthTiles(), p.heightTiles(), p.tileIndex(), p.hFlip(), p.vFlip(), p.paletteIndex(), p.priority()));
        }
        return new SpriteMappingFrame(List.copyOf(pieces));
    }

    /** Respect creator names first. Borrowed players reuse the host's existing title tiles. */
    public static ObjectSpriteSheet results(Rom rom, Pattern[] patterns,
            List<SpriteMappingFrame> frames,
            CharacterPresentation presentation, int nameFrame) throws IOException {
        if (presentation == null && CrossGameFeatureProvider.isActive()) {
            var variants = new ArrayList<>(frames);
            if (nameFrame == 0) {
                variants.add(header(frames.get(0), "TAILS"));
                variants.add(header(frames.get(0), "KNUCKLES"));
            } else {
                var switched = SpriteManagerInternalAccess.controlledLeaderOverride(GameServices.spritesOrNull());
                String code = switched == null
                        ? ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration())
                        : switched.characterKey().persisted();
                if ("tails".equals(code) || "knuckles".equals(code)) {
                    variants.set(nameFrame, header(frames.get(nameFrame), code.toUpperCase(java.util.Locale.ROOT)));
                }
            }
            return new ObjectSpriteSheet(patterns, variants, 0, 1);
        }
        var name = name(rom, presentation, CharacterPresentation.Style.RESULTS);
        if (name == null || !name.complete() || name.image().height() > 16 || name.image().width() > 144)
            return new ObjectSpriteSheet(patterns, frames, 0, 1);
        var image = name.image();
        var appended = CharacterNameComposer.tiles(new CharacterPresentation.Image(image.width(), 16,
                padHeight(image, 16)));
        Pattern[] combined = Arrays.copyOf(patterns, patterns.length + appended.length);
        System.arraycopy(appended, 0, combined, patterns.length, appended.length);
        var nativePieces = frames.get(nameFrame).pieces();
        var last = nativePieces.get(4);
        int right = last.xOffset() + last.widthTiles() * 8;
        int columns = (image.width() + 7) / 8;
        var pieces = new ArrayList<SpriteMappingPiece>();
        for (int x = 0; x < columns; x += 4) {
            pieces.add(new SpriteMappingPiece(
                    right - image.width() + x * 8, last.yOffset(), Math.min(4, columns - x), 2,
                    patterns.length + x * 2, false, false, last.paletteIndex(), last.priority()));
        }
        pieces.addAll(nativePieces.subList(5, nativePieces.size()));
        var replaced = new ArrayList<>(frames);
        replaced.set(nameFrame, new SpriteMappingFrame(pieces));
        return new ObjectSpriteSheet(combined, replaced, 0, 1);
    }

    private static byte[] padHeight(CharacterPresentation.Image image, int height) {
        return Arrays.copyOf(image.pixels(), image.width() * height);
    }
}
