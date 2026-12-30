package com.openggf.game.sonic3k.specialstage;

import com.openggf.GameLoop;
import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputHandler;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.compression.KosinskiReader;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.SpecialStageAccessType;
import com.openggf.game.sonic3k.Sonic3kCartridgePolicy;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.Sonic3kSSEntryRingObjectInstance;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.channels.Channels;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Ordinary giant-ring requests using real cartridge windows. Never supply the other cartridge as a fallback. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kCartridgeStageBanks {
    @AfterEach
    void reset() {
        TestEnvironment.resetAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sonic", "knuckles"})
    void standaloneChaosVisitsTheSevenKnucklesLayoutsWithChaosRewards(String character) throws Exception {
        checkChaosStages(character, true);
    }

    @Test
    void lockedOnChaosStillVisitsTheSevenSonic3Layouts() throws Exception {
        checkChaosStages("sonic", false);
    }

    @Test
    void mushroomHillGiantRingReturnsFromTheFirstStandaloneChaosStage() throws Exception {
        try (var source = new Rom(); var boot = new HeadlessGameBoot(320, 224)) {
            assertTrue(source.open(RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath()));
            var bytes = RomByteReader.fromRom(source).window(0, 0x200000);
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, true);
            var loop = boot.boot(bytes, "S&K", Sonic3kZoneIds.ZONE_MHZ, 0);
            var input = new InputHandler(InputBindingFactory.supplier(config));
            loop.setInputHandler(input);
            assertTrue(Sonic3kCartridgePolicy.isStandaloneSk());
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            for (int i = 0; i < 90; i++) loop.step();
            var player = GameServices.sprites().getMainPlayable();
            // The first two placed rings have the forced sanctuary bit. Approach the first
            // ordinary one locally, then let collision, flash and GameLoop handle the entry.
            var level = GameServices.level();
            var ring = level.getCurrentLevel().getObjects().stream()
                    .filter(s -> s.objectId() == Sonic3kObjectIds.SS_ENTRY_RING && s.subtype() == 3)
                    .findFirst().orElseThrow();
            for (int i = 0; i < 64; i++) stepAt(loop, player, ring.x() - 40, ring.y() - 8);
            assertTrue(level.getObjectManager().activeObjectsOfType(Sonic3kSSEntryRingObjectInstance.class)
                    .stream().anyMatch(o -> o.getSpawn().equals(ring)));
            assertFalse(player.isObjectControlled());
            stepAt(loop, player, ring.x() + 8, ring.y() - 4);
            assertTrue(player.isObjectControlled());
            for (int i = 0; i < 360 && loop.getCurrentGameMode() == GameMode.LEVEL; i++) loop.step();
            assertEquals(GameMode.SPECIAL_STAGE, loop.getCurrentGameMode());
            var provider = assertInstanceOf(Sonic3kSpecialStageProvider.class, loop.getActiveSpecialStageProvider());
            for (int i = 0; i < 180 && !provider.isEntryPresentationReady(); i++) loop.step();
            assertTrue(provider.isEntryPresentationReady());
            assertTrue(GameServices.gameState().isSpecialRingCollected(ring.subtype()));
            assertEquals(1, GameServices.gameState().getCurrentSpecialStageIndex());
            assertEquals(EmeraldRewardKind.CHAOS_EMERALD, loop.getSpecialStageRewardKind());
            assertEquals(0, provider.getCurrentStage());
            assertFalse(provider.getManager().isSuperEmeraldMode());
            checkStage(provider.getManager(), Arrays.copyOf(unpackSkLayouts(bytes), 0x408));

            // Two left turns put Sonic on the line of blue spheres. Let the bumper
            // send him back into the spheres he turned red, then wait for the tally.
            int up = config.getInt(SonicConfiguration.UP);
            int left = config.getInt(SonicConfiguration.LEFT);
            input.handleKeyEvent(up, GLFW_PRESS);
            input.handleKeyEvent(left, GLFW_PRESS);
            var runner = provider.getManager().getPlayer();
            int south = Sonic3kSpecialStageConstants.ANGLE_SOUTH;
            for (int i = 0; i < 240 && runner.getAngle() != south; i++) loop.step();
            assertEquals(south, runner.getAngle());
            input.handleKeyEvent(up, GLFW_RELEASE);
            input.handleKeyEvent(left, GLFW_RELEASE);
            awaitMode(loop, GameMode.SPECIAL_STAGE_RESULTS);
            assertTrue(runner.isFailed());
            awaitMode(loop, GameMode.LEVEL);
            // Save_Level_Data2 (sonic3k.asm:61775-61780) saves the ring centre.
            // loc_2D2C2 (sonic3k.asm:61835-61840) restores it to the player.
            var returned = GameServices.sprites().getMainPlayable();
            assertEquals(ring.x(), returned.getCentreX());
            assertEquals(ring.y(), returned.getCentreY());
            for (int i = 0; i < 120; i++) loop.step();
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertTrue(Sonic3kCartridgePolicy.isStandaloneSk());
            assertEquals(Sonic3kZoneIds.ZONE_MHZ, GameServices.level().getCurrentZone());
            assertEquals(0, GameServices.level().getCurrentAct());
            assertFalse(GameServices.sprites().getMainPlayable().isObjectControlled());
            assertFalse(GameServices.gameState().hasEmerald(0));
            assertEquals(1, GameServices.gameState().getCurrentSpecialStageIndex());
            assertTrue(GameServices.gameState().isSpecialRingCollected(ring.subtype()));
        }
    }

    private static void awaitMode(GameLoop loop, GameMode mode) {
        for (int i = 0; i < 2400 && loop.getCurrentGameMode() != mode; i++) loop.step();
        assertEquals(mode, loop.getCurrentGameMode());
    }

    private static void stepAt(GameLoop loop, AbstractPlayableSprite player, int x, int y) {
        NativePositionOps.writeXPosPreserveSubpixel(player, x);
        NativePositionOps.writeYPosPreserveSubpixel(player, y);
        player.setXSpeed((short) 0);
        player.setGSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setAir(true);
        GameServices.camera().updatePosition(true);
        loop.step();
    }

    private static void checkChaosStages(String character, boolean skAlone) throws Exception {
        try (var source = new Rom()) {
            assertTrue(source.open(RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath()));
            var dump = RomByteReader.fromRom(source);
            var bytes = skAlone ? dump.window(0, 0x200000) : dump;
            try (var cartridge = Rom.fromReader(bytes, skAlone ? "S&K" : "S3&K")) {
                TestEnvironment.configureRomFixture(cartridge);
                assertEquals(skAlone, Sonic3kCartridgePolicy.isStandaloneSk(GameServices.rom().getRom()));
                var config = GameServices.configuration();
                config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
                config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
                var state = GameServices.gameState();
                state.configureSpecialStageProgress(7, 7);
                var provider = new Sonic3kSpecialStageProvider();
                assertEquals(SpecialStageAccessType.GIANT_RING, provider.getAccessType());
                byte[] layouts = skAlone ? unpackSkLayouts(bytes) : null;
                for (int stage = 0; stage < 7; stage++) {
                    int index = provider.consumeStageIndexForEntry(state);
                    assertEquals(stage, index);
                    provider.initializeStage(index);
                    var manager = provider.getManager();
                    assertEquals(character.equals("sonic") ? PlayerCharacter.SONIC_ALONE : PlayerCharacter.KNUCKLES,
                            manager.getPlayerCharacter());
                    assertEquals(stage, provider.getCurrentStage());
                    assertFalse(manager.isSuperEmeraldMode());
                    // SSLayoutOffs_RAM (sonic3k.asm:10832-10840) and SStageLayoutPtrs (s3.asm:116669-116677).
                    int offset = skAlone ? bytes.readU32BE(0x8590 + stage * 4) & 0xFFFF
                            : 0x200000 + bytes.readU32BE(0x25E2D8 + stage * 4);
                    byte[] expected = skAlone ? Arrays.copyOfRange(layouts, offset, offset + 0x408)
                            : bytes.slice(offset, 0x408);
                    checkStage(manager, expected);
                    // SS_Pal_Map_Ptrs (sonic3k.asm:11143-11171), loc_86A2 (sonic3k.asm:10938-10942).
                    int palette = bytes.readU32BE(0x88B6 + stage * 16 + 4) + (skAlone ? 0x130 : 0);
                    assertArrayEquals(bytes.slice(palette, 38), manager.captureRewindSnapshot().palette().stagePaletteData());
                    assertFalse(provider.isEntryPresentationReady());
                    for (int frame = 0; frame < 22; frame++) manager.update();
                    assertTrue(provider.isEntryPresentationReady());
                }
                assertEquals(0, provider.consumeStageIndexForEntry(state));
                provider.reset();
            }
        }
    }

    private static byte[] unpackSkLayouts(RomByteReader bytes) throws IOException {
        // SSCompressedLayoutPtrs (sonic3k.asm:202700-202702). Set 2 belongs to Blue Spheres.
        int begin = bytes.readU32BE(0x1E4078);
        int end = bytes.readU32BE(0x1E407C);
        try (var input = Channels.newChannel(new ByteArrayInputStream(bytes.slice(begin, end - begin)))) {
            return KosinskiReader.decompress(input);
        }
    }

    private static void checkStage(Sonic3kSpecialStageManager manager, byte[] expected) {
        var layout = RomByteReader.fromBytes(expected);
        for (int i = 0; i < 0x400; i++) {
            assertEquals(layout.readU8(i), manager.getGrid().getCell(i & 31, i >>> 5));
        }
        assertEquals(layout.readU8(0x400), manager.getPlayer().getAngle());
        assertEquals(layout.readU16BE(0x402), manager.getPlayer().getXPos());
        assertEquals(layout.readU16BE(0x404), manager.getPlayer().getYPos());
        assertEquals(layout.readU16BE(0x406), manager.getRingsLeft());
        assertTrue(manager.getSpheresLeft() > 0);
    }
}
