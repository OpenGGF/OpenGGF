package com.openggf.game.sonic2;

import com.openggf.data.Rom;
import com.openggf.game.CharacterKey;
import com.openggf.game.CharacterPresentation;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.util.PatternDecompressor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Extra pictures for a Heroes handover. The launch character's native sheets stay intact. */
public record Sonic2TeamFinishArt(CharacterPresentation.SignFrame board, ObjectSpriteSheet name,
                                  ObjectSpriteSheet continuePoses) {
    public static Sonic2TeamFinishArt forLeader(ObjectRenderManager manager, AbstractPlayableSprite switched) {
        if (switched == null || !switched.characterKey().isBuiltin()) return null;
        var owner = ObjectArtOverlayProvider.owner(manager.getArtProvider());
        return owner instanceof Sonic2ObjectArtProvider host ? host.teamFinishArt(switched) : null;
    }

    static Sonic2TeamFinishArt load(Rom rom, AbstractPlayableSprite leader) throws IOException {
        var borrowed = CrossGameFeatureInternalAccess.borrowedFinishArt(leader);
        var tiles = borrowed != null ? borrowed.continues().tiles()
                : PatternDecompressor.nemesis(rom, CharacterKey.TAILS.equals(leader.characterKey())
                        ? Sonic2Constants.ART_NEM_MINI_TAILS_ADDR : Sonic2Constants.ART_NEM_MINI_SONIC_ADDR);
        var poses = new ObjectSpriteSheet(tiles, List.of(continuePose(0), continuePose(6)), 0, 1);
        if (borrowed == null) return new Sonic2TeamFinishArt(null, null, poses);

        // Stock S2 has no KNUCKLES frame. Compose the host title letters alongside EOL_Sonic's GOT.
        var image = CharacterNameComposer.compose("KNUCKLES", Sonic2CharacterFont.title(rom), Map.of(), 0).image();
        // Match EOL_Sonic (s2.asm:28844-28853) with one 2x2 piece per letter. Submitting
        // all 32 tiles separately crowds the signpost out of the 80-sprite table.
        var letters = new ArrayList<SpriteMappingPiece>();
        for (int x = 0; x < image.width(); x += 16) {
            letters.add(new SpriteMappingPiece(8 - image.width() + x, 0, 2, 2,
                    letters.size() * 4, false, false, 0, true));
        }
        var name = new ObjectSpriteSheet(CharacterNameComposer.tiles(image),
                List.of(new SpriteMappingFrame(List.copyOf(letters))), 0, 1);
        return new Sonic2TeamFinishArt(borrowed.sign(), name, poses);
    }

    // EOL_SonFrame1 / EOL_SonFrame2 (s2.asm:28933-28940) each show one 2x3 piece.
    private static SpriteMappingFrame continuePose(int tile) {
        return new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 2, 3, tile, false, false, 0, true)));
    }

    public int paletteLine(AbstractPlayableSprite leader) {
        if (board == null || leader.getSpriteRenderer() == null) return 0;
        var context = leader.getSpriteRenderer().getRenderContext();
        return context == null ? 0 : context.getPaletteLineBase();
    }
}
