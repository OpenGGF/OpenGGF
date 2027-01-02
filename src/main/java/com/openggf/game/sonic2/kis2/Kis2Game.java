package com.openggf.game.sonic2.kis2;

import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic2.Sonic2;
import com.openggf.game.sonic2.Sonic2LevelDisplayLoad;
import com.openggf.game.sonic2.Sonic2ObjectPlacement;
import com.openggf.level.Palette;
import com.openggf.sprites.art.SpriteArtSet;

import java.io.IOException;
import java.util.Locale;
import java.util.Objects;

/**
 * Sonic 2 game data with the lock-on overrides: KiS2 object layouts through
 * the lock-on address space, Knuckles' player art from the S&amp;K half, and
 * the Knuckles palette on line 0 (`docs/kis2/BRANCH_DIFFS.md`). With the
 * lock-on dump (tier two) the chip window joins the address space, so the CNZ
 * pointers resolve and line 0 is the chip's own {@code Pal_BGND}.
 */
final class Kis2Game extends Sonic2 {

    private final RomByteReader sk;
    private final PlayerSpriteArtProvider skKnucklesArt;
    private final RomByteReader kis2Image;
    private final Kis2ChipArt chipArt;
    private Kis2PlayerArt playerArt;

    Kis2Game(Rom rom, RomByteReader sk, PlayerSpriteArtProvider skKnucklesArt) {
        this(rom, sk, skKnucklesArt, null, null);
    }

    /**
     * @param kis2Image the full lock-on image, or {@code null} for tier one
     * @param chipArt   the chip assets over that image, or {@code null} for tier one
     */
    Kis2Game(Rom rom, RomByteReader sk, PlayerSpriteArtProvider skKnucklesArt,
             RomByteReader kis2Image, Kis2ChipArt chipArt) {
        super(rom);
        this.sk = Objects.requireNonNull(sk, "sk");
        this.skKnucklesArt = Objects.requireNonNull(skKnucklesArt, "skKnucklesArt");
        this.kis2Image = kis2Image;
        this.chipArt = chipArt;
    }

    @Override
    protected com.openggf.game.sonic2.Sonic2NativeLevelProgram nativeLevelProgram() {
        if (kis2Image == null) return null;
        // Level_TtlCard, Level_FromCheckpoint and RunObject in the lock-on
        // disassembly (kis2disasm/s2.asm:5248-5254, 5327-5333, 31317-31324).
        return com.openggf.game.sonic2.Sonic2NativeLevelProgram.read(kis2Image,
                0x303C16, 0x303D0E, 0x3128C6, 0x303D26, 0x304982, Kis2Constants.S2_WINDOW_START,
                new Sonic2LevelDisplayLoad(kis2Image, 0x3039C2, 0x303B00, 0x312342, 0x3123D0,
                        0x27D22C, 0x27D58A));
    }

    @Override
    public String getIdentifier() {
        return "Sonic2";
    }

    @Override
    protected LevelDecoder reloadDecoder() {
        return new LockOnDecoder(sk, kis2Image);
    }

    private record LockOnDecoder(RomByteReader sk, RomByteReader image) implements LevelDecoder {
        @Override
        public Sonic2ObjectPlacement placement(RomByteReader source) {
            LockOnAddressSpace addressSpace = image == null
                    ? LockOnAddressSpace.tierOne(sk, source)
                    : LockOnAddressSpace.tierTwo(sk, source, image);
            return new Kis2ObjectPlacement(sk, source, addressSpace);
        }
    }

    @Override
    protected Sonic2ObjectPlacement createObjectPlacement(RomByteReader romReader) {
        return reloadDecoder().placement(romReader);
    }

    /**
     * Line 0: the chip's {@code Pal_BGND} when the dump is present, else the
     * S&amp;K {@code Pal_KnuxEndPose} line that byte-matches it.
     */
    @Override
    protected Palette characterPaletteOverride() {
        return knucklesPalette();
    }

    @Override
    public SpriteArtSet loadPlayerSpriteArt(String characterCode) throws IOException {
        if (isKnuckles(characterCode)) {
            return playerArt().loadKnuckles();
        }
        return super.loadPlayerSpriteArt(characterCode);
    }

    @Override
    public SpriteArtSet loadSpindashDustArt(String characterCode) throws IOException {
        // Obj08_Init (docs/kis2disasm/s2.asm:45813-45823) binds MainCharacter
        // to ArtTile_ArtNem_SonicDust even when the main playable is Knuckles.
        return super.loadSpindashDustArt(isKnuckles(characterCode) ? "sonic" : characterCode);
    }

    @Override
    public Palette loadCharacterPalette(String characterCode) {
        if (isKnuckles(characterCode)) {
            return knucklesPalette();
        }
        return super.loadCharacterPalette(characterCode);
    }

    private Palette knucklesPalette() {
        if (chipArt != null) {
            return chipArt.backgroundPaletteLine0();
        }
        return playerArt().loadKnucklesPalette();
    }

    Kis2PlayerArt playerArt() {
        if (playerArt == null) {
            playerArt = new Kis2PlayerArt(sk, skKnucklesArt);
        }
        return playerArt;
    }

    private static boolean isKnuckles(String characterCode) {
        return characterCode != null && "knuckles".equals(characterCode.trim().toLowerCase(Locale.ROOT));
    }
}
