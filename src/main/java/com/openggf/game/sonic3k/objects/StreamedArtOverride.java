package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameModule;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;

import java.util.ArrayList;
import java.util.List;

/**
 * A mod's replacement sheet for an effect whose ROM tiles stream into a private bank: the four
 * shields, the lightning sparks and the surface splash.
 *
 * <p>Those effects take their ROM tiles, load cues and scripts from {@link Sonic3kObjectArtProvider}
 * itself, under any overlay, so the replacement needs its own lookup. Its sheet is resident with the
 * rest of the object art: every owner draws the same tiles, and a frame may hold more of them than
 * a ROM shield bank. The ROM scripts still pick the frame. One the sheet leaves out draws nothing.
 *
 * @param nativeArt the ROM set being replaced, or null when it did not load
 */
record StreamedArtOverride(PatternSpriteRenderer renderer, ObjectSpriteSheet sheet, SpriteArtSet nativeArt) {
    /** The most tiles {@link PatternSpriteRenderer} draws in one frame. */
    private static final int MAX_FRAME_TILES = 512;
    private static final SpriteMappingFrame NOTHING = new SpriteMappingFrame(List.of());
    private static final SpriteDplcFrame NO_TILES = new SpriteDplcFrame(List.of());

    /** The enabled replacement for {@code key}, or null to use the ROM's art. */
    static StreamedArtOverride find(ObjectServices services, String key) {
        GameModule module = services.gameModule();
        ObjectArtProvider provider = module == null ? null : module.getObjectArtProvider();
        if (!ObjectArtOverlayProvider.overrides(provider, key)) return null;
        // A donated insta-shield in another game keeps its donor's tiles and palette.
        Sonic3kObjectArtProvider s3k = Sonic3kObjectArtProvider.of(provider);
        return s3k == null ? null : new StreamedArtOverride(
                provider.getRenderer(key), provider.getSheet(key), s3k.getShieldArtSet(key));
    }

    /**
     * The sheet as a streamed set, for pictures that own a tile bank apart from the level's object
     * art. Each frame loads only its own tiles. Frames the ROM scripts can reach but the
     * sheet leaves out are blank.
     */
    SpriteArtSet streamed() {
        int nativeFrames = nativeArt == null ? 0 : nativeArt.mappingFrames().size();
        int count = Math.max(sheet.getFrameCount(), nativeFrames);
        List<SpriteMappingFrame> mappings = new ArrayList<>(count);
        List<SpriteDplcFrame> loads = new ArrayList<>(count);
        int bankSize = 0;
        for (int index = 0; index < count; index++) {
            var pieces = index < sheet.getFrameCount() ? sheet.getFrame(index).pieces() : NOTHING.pieces();
            int tiles = pieces.stream().mapToInt(piece -> piece.widthTiles() * piece.heightTiles()).sum();
            if (tiles == 0 || tiles > MAX_FRAME_TILES) {
                mappings.add(NOTHING);
                loads.add(NO_TILES);
                continue;
            }
            List<SpriteMappingPiece> packed = new ArrayList<>(pieces.size());
            List<TileLoadRequest> requests = new ArrayList<>(pieces.size());
            int slot = 0;
            for (var piece : pieces) {
                int size = piece.widthTiles() * piece.heightTiles();
                packed.add(new SpriteMappingPiece(piece.xOffset(), piece.yOffset(), piece.widthTiles(),
                        piece.heightTiles(), slot, piece.hFlip(), piece.vFlip(), piece.paletteIndex(),
                        piece.priority()));
                requests.add(new TileLoadRequest(piece.tileIndex(), size, slot));
                slot += size;
            }
            mappings.add(new SpriteMappingFrame(packed));
            loads.add(new SpriteDplcFrame(requests));
            bankSize = Math.max(bankSize, tiles);
        }
        return new SpriteArtSet(sheet.getPatterns(), mappings, loads, sheet.getPaletteIndex(),
                nativeArt == null ? 0 : nativeArt.basePatternIndex(), sheet.getFrameDelay(), bankSize,
                null, nativeArt == null ? null : nativeArt.animationSet());
    }
}
