package com.openggf.game.sonic2.continuescreen;

import static com.openggf.game.sonic2.Sonic2RomAddresses.address;

import com.openggf.data.RomByteReader;
import com.openggf.game.ContinueScreenProvider;
import com.openggf.game.GameServices;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.sonic2.Sonic2CharacterPresentation;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.game.common.CommonSpriteDataLoader;
import com.openggf.game.continuescreen.ContinueScreenArtwork;
import com.openggf.game.sonic2.S2SpriteDataLoader;
import com.openggf.game.sonic2.Sonic2PlayerArt;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectAnimationState;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.util.PatternDecompressor;
import java.io.IOException;

/** ContinueScreen and ObjDA/ObjDB, shipped Sonic 2 REV01. */
public final class Sonic2ContinueScreenProvider implements ContinueScreenProvider {
    // ContinueScreen LEAs $78B6/$78CA/$78D8; ObjDA_Init mapping pointer $7A82.
    static final int ART_TAILS = 0x7BDBE, ART_MINI_SONIC = 0x7C0AA, ART_MINI_TAILS = 0x7C2F2;
    static final int MAP = 0x7CB6, PALETTE = 0x31C2, LETTERS = 0x7A5E;
    private com.openggf.game.presentation.ScreenFrameRenderer replacement, tailsReplacement, iconReplacement;
    private ContinueScreenArtwork art;
    private ContinueScreenArtwork.Character sonic, tails;
    private PatternSpriteRenderer icons;
    private ObjectAnimationState nagging;
    private Pattern[] digits;
    private int iconPalette;
    private int timer, vint, sonicX, tailsX, sonicInertia, tailsInertia, count, iconFrame;
    private boolean accepted, finished, usedIconDeleted;
    private final Boolean tailsOnly;
    /** Native player presentation overrides; the stock two-character choreography is the default. */
    public interface PlayerPresentation {
        com.openggf.sprites.art.SpriteArtSet loadArt() throws IOException;
        com.openggf.sprites.playable.AbstractPlayableSprite createSprite();
        com.openggf.level.Palette palette();
        int waitingAnimation();
        int departingAnimation();
    }
    private final PlayerPresentation playerPresentation;
    /** Patch-supplied {@code ArtNem_MiniSonic} replacement (the continue icon), or null for stock. */
    private final java.util.function.Supplier<Pattern[]> mainCharacterIcon;

    public Sonic2ContinueScreenProvider() { this((Boolean) null, null); }
    public Sonic2ContinueScreenProvider(boolean tailsOnly) { this(tailsOnly, null); }
    /**
     * A continue screen whose mini icon comes from {@code mainCharacterIcon}
     * when it yields tiles: the lock-on program binds {@code ArtNem_MiniSonic}
     * to its own icon art, loaded at the same {@code $24} tile slot.
     */
    public Sonic2ContinueScreenProvider(java.util.function.Supplier<Pattern[]> mainCharacterIcon) {
        this(null, mainCharacterIcon);
    }
    private Sonic2ContinueScreenProvider(Boolean tailsOnly, java.util.function.Supplier<Pattern[]> mainCharacterIcon) {
        this(tailsOnly, mainCharacterIcon, null);
    }
    public Sonic2ContinueScreenProvider(java.util.function.Supplier<Pattern[]> icon, PlayerPresentation player) {
        this(false, icon, java.util.Objects.requireNonNull(player));
    }
    private Sonic2ContinueScreenProvider(Boolean tailsOnly, java.util.function.Supplier<Pattern[]> mainCharacterIcon, PlayerPresentation player) {
        this.playerPresentation = player;
        this.tailsOnly = tailsOnly;
        this.mainCharacterIcon = mainCharacterIcon;
    }
    @Override public void initialize(int continues) { initialize(continues, 0); }

    @Override public void initialize(int continues, int vintRunCount) {
        var sprites = GameServices.spritesOrNull();
        var main = sprites != null ? sprites.getMainPlayable() : null;
        boolean retainedSuperFlag = main != null && main.isSuperSonic();
        boolean miniTails = tailsOnly != null ? tailsOnly
                : Sonic2CharacterPresentation.tailsLeads(sprites, GameServices.configuration());
        reset();
        // One Vint_Menu between RunObjects and Pal_FadeFromBlack decrements the initial 659.
        timer = 658;
        count = continues & 0xFF;
        vint = vintRunCount + 1; // Initial Vint_Menu before the palette fade.
        sonicX = 0x9C;
        tailsX = 0xB8;
        iconFrame = 4 ^ ((vintRunCount & 15) == 0 ? 1 : 0); // Initial ExecuteObjects V-int gate.
        try {
            var rom = GameServices.rom().getRom();
            var reader = RomByteReader.fromRom(rom);
            art = new ContinueScreenArtwork(rom, S2SpriteDataLoader.loadStockMappingFrames(reader, MAP),
                    address(rom, Sonic2Constants.SONIC_TAILS_PALETTE_ADDR), 2);
            // PalPtr_SS1 targets line 3 only. Preserve the preceding mode's other target lines.
            var levelManager = GameServices.levelOrNull();
            var level = levelManager == null ? null : levelManager.getCurrentLevel();
            if (level != null) {
                for (int line = 0; line < 3; line++) art.setPalette(line, level.getPalette(line));
            }
            var stagePalette = new com.openggf.level.Palette();
            stagePalette.fromSegaFormat(rom.readBytes(address(rom, PALETTE), 32));
            art.setPalette(3, stagePalette);
            if (playerPresentation != null) art.setPalette(0, playerPresentation.palette());
            art.loadNemesis(rom, Sonic2Constants.ART_NEM_TITLE_CARD_ADDR, 0x80);
            Pattern[] additional = PatternDecompressor.nemesis(rom, Sonic2Constants.ART_NEM_TITLE_CARD2_ADDR);
            int destination = 0x90;
            for (int address = address(reader, LETTERS); reader.readU8(address) < 0x80; address += 2) {
                int length = reader.readU8(address + 1);
                art.copyPatterns(additional, reader.readU8(address), length, destination);
                destination += length;
            }
            art.loadNemesis(rom, ART_TAILS, 0);
            Pattern[] patchIcon = mainCharacterIcon == null || miniTails ? null : mainCharacterIcon.get();
            var switched = SpriteManagerInternalAccess.controlledLeaderOverride(sprites);
            var borrowed = tailsOnly == null && patchIcon == null && !miniTails
                    ? CrossGameFeatureInternalAccess.borrowedFinishArt(switched) : null;
            iconPalette = 0;
            if (borrowed != null) {
                // Line 2 is free in the stock scene. Keep both ObjDB actors on their native palette.
                var icon = borrowed.continues();
                art.copyPatterns(icon.tiles(), 0, icon.tiles().length, 0x24);
                iconPalette = 2;
                art.setPalette(iconPalette, icon.palette());
            } else if (patchIcon != null && patchIcon.length > 0) {
                art.copyPatterns(patchIcon, 0, patchIcon.length, 0x24);
            } else {
                art.loadNemesis(rom, miniTails ? ART_MINI_TAILS : ART_MINI_SONIC, 0x24);
            }
            digits = PatternDecompressor.fromBytes(rom.readBytes(address(rom, Sonic2Constants.ART_UNC_HUD_NUMBERS_ADDR), 640));
            art.setCountdown(10, digits);
            art.cache();
            icons = art.withTileOffset(0x24, 0x200);
            nagging = new ObjectAnimationState(CommonSpriteDataLoader.loadAnimationSet(reader, address(reader, 0x7CB0), 1), 0, 2);
            var playerArt = new Sonic2PlayerArt(reader);
            var sonicArt = playerPresentation == null ? playerArt.loadSonic() : playerPresentation.loadArt();
            com.openggf.sprites.playable.AbstractPlayableSprite sonicSprite = playerPresentation == null
                    ? new Sonic("sonic", (short) 0, (short) 0) : playerPresentation.createSprite();
            if (retainedSuperFlag && playerPresentation == null) {
                // fixBugs=0: ContinueScreen leaves Super_Sonic_flag set. Sonic_Animate indexes
                // past SuperSonicAniData's 32 entries for Lying/LieDown; preserve those ROM reads.
                // The fixed branch clears the flag, selecting the normal scripts instead.
                var animations = playerArt.loadSuperSonicAnimationSet();
                int base = address(rom, Sonic2Constants.SUPER_SONIC_ANIM_DATA_ADDR);
                for (int id = 0x20; id <= 0x21; id++) {
                    animations.addScript(id, CommonSpriteDataLoader.parseAnimationScript(reader,
                            base + reader.readS16BE(base + id * 2)));
                }
                sonicArt = new com.openggf.sprites.art.SpriteArtSet(sonicArt.artTiles(),
                        sonicArt.mappingFrames(), sonicArt.dplcFrames(), sonicArt.paletteIndex(),
                        sonicArt.basePatternIndex(), sonicArt.frameDelay(), sonicArt.bankSize(),
                        sonicArt.animationProfile(), animations);
                sonicSprite.setSuperSonic(true);
            }
            sonic = new ContinueScreenArtwork.Character(sonicArt, sonicSprite, 0x400,
                    playerPresentation == null ? 0x20 : playerPresentation.waitingAnimation());
            if (playerPresentation == null) tails = new ContinueScreenArtwork.Character(playerArt.loadTails(),
                    new Tails("tails", (short) 0, (short) 0), 0x600, 0);
            var frames = com.openggf.game.presentation.ScreenFrameRenderer.active(com.openggf.game.CharacterPresentation.Host.S2,
                    com.openggf.game.presentation.StageCharacterPresentation.sonicDefinition());
            if (frames != null && playerPresentation == null ) {
                replacement = new com.openggf.game.presentation.ScreenFrameRenderer(frames, GameServices.graphics(),
                        com.openggf.graphics.PatternAtlasRange.CONTINUE_SCREEN.base() + 0xA00, 2);
                sonic.setReplacement(replacement);
            }
            var tailsFrames = com.openggf.game.presentation.ScreenFrameRenderer.active(com.openggf.game.CharacterPresentation.Host.S2,
                    com.openggf.game.presentation.StageCharacterPresentation.tailsDefinition());
            if (tailsFrames != null && tails != null) {
                tailsReplacement = com.openggf.game.presentation.ScreenFrameRenderer.privatePalette(tailsFrames, GameServices.graphics(),
                        com.openggf.graphics.PatternAtlasRange.CONTINUE_SCREEN.base() + 0x3000);
                tails.setReplacement(tailsReplacement);
            }
            iconReplacement = miniTails ? tailsReplacement : replacement;
            // RunObjects once before fade. ObjDB always creates both characters, even in Tails-only mode.
            sonic.update(vint, 0);
            nagging.update();
            GameServices.audio().playMusic(Sonic2Music.CONTINUE.id);
        } catch (IOException e) { throw new IllegalStateException("Cannot load S2 continue screen from ROM", e); }
    }

    @Override public void update(boolean startPressed, boolean start2Pressed) {
        if (finished || art == null) return;
        vint++;
        if (timer > 0) timer--;
        if (!accepted) {
            art.setCountdown(timer / 60, digits);
            if (startPressed) {
                accepted = true;
                sonic.setAnimation(playerPresentation == null ? 0x21 : playerPresentation.departingAnimation());
                // Both ObjDB character slots submit the same sound request, as in RunObjects.
                GameServices.audio().playSfx(Sonic2Sfx.SPINDASH_CHARGE.id);
                if (tails != null) GameServices.audio().playSfx(Sonic2Sfx.SPINDASH_CHARGE.id);
            }
        }
        if (accepted) {
            if (sonicInertia == 0x800) sonicX += 16;
            else sonicInertia += 0x20;
            if (tailsInertia == 0x720) tailsX += 16;
            else tailsInertia += 0x18;
            sonic.update(vint, sonicInertia);
            if (tails != null) tails.update(vint, tailsInertia);
            if ((tails != null ? tailsX : sonicX) >= 384) finished = true;
        } else {
            sonic.update(vint, 0);
            nagging.update();
            if (timer == 0) finished = true;
        }
        if ((vint & 15) == 0) iconFrame ^= 1;
        if (accepted && sonicX != 0x9C && (vint & 1) == 0) usedIconDeleted = true;
    }

    @Override public void draw() {
        if (art == null) return;
        int offset = (Math.max(320, GameServices.graphics().getProjectionWidth()) - 320) / 2;
        art.cache();
        sonic.draw(sonicX + offset, 0x19C - 256);
        if (tails != null && accepted) tails.draw(tailsX + offset, 0x1A0 - 256);
        else if (tails != null && (tailsReplacement == null || !tailsReplacement.draw("continue/nag",
                nagging.getMappingFrame(), tailsX + offset, 0x1A0 - 256, false)))
            art.draw(nagging.getMappingFrame(), tailsX + offset, 0x1A0 - 256);
        art.draw(0, 160 + offset, 64);
        int n = Math.min(15, Math.max(0, count - 1));
        for (int i = 0; i < n; i++) {
            if (i == n - 1 && count < 16 && accepted && (usedIconDeleted || (vint & 1) == 0)) continue;
            int iconX = 160 + (i % 2 == 0 ? -1 : 1) * (10 + i / 2 * 20) - ((n & 1) == 0 ? 10 : 0);
            if (iconReplacement != null && iconReplacement.draw("continue/icon", iconFrame, iconX + offset, 80, false)) continue;
            icons.drawFrameIndexWithPaletteBase(iconFrame, iconX + offset, 80, false, false, iconPalette);
        }
    }
    @Override public void advanceFadeFrame() { vint++; }
    @Override public int currentVintRunCount() { return vint; }
    @Override public boolean isAccepted() { return accepted; }
    @Override public boolean isFinished() { return finished; }
    @Override public void reset() {
        replacement = null; tailsReplacement = null; iconReplacement = null;
        art = null; sonic = tails = null; icons = null; nagging = null; digits = null;
        accepted = finished = usedIconDeleted = false;
        timer = vint = sonicX = tailsX = sonicInertia = tailsInertia = count = 0;
    }
}
