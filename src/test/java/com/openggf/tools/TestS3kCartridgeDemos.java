package com.openggf.tools;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputHandler;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Idle titles, the cartridge's own control streams, and the next title visit. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kCartridgeDemos {
    private static final int SPECIAL = -1;

    enum Visit {
        SONIC_KNUCKLES("NTSC", 1080, 7, 4, 8, SPECIAL),
        SONIC_KNUCKLES_PAL("PAL", 900, 7, 4, 8, SPECIAL),
        LOCKED_ON("NTSC", 900, 0, 1, 2, 4, 8, SPECIAL);

        final String region;
        final int waits;
        final int[] rotation;

        Visit(String region, int waits, int... rotation) {
            this.region = region;
            this.waits = waits;
            this.rotation = rotation;
        }
    }

    @AfterEach
    void reset() {
        TestEnvironment.resetAll();
    }

    @Test
    void standaloneSonic3NeverReadsTheKnucklesDemoTables() throws Exception {
        try (var source = new Rom(); var boot = new HeadlessGameBoot(320, 224)) {
            assertTrue(source.open(RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath()));
            boot.setBootToTitle(true);
            var s3 = RomByteReader.fromRom(source).window(0x200000, 0x200000);
            var loop = boot.boot(s3, "Sonic 3", 0, 0);
            assertNull(GameServices.module().getGameService(TitleAttractDemo.class));
            for (int i = 0; i < 1800; i++) loop.step();
            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
        }
    }

    @ParameterizedTest
    @EnumSource(Visit.class)
    void idleTitlePlaysItsOwnDemosAndWraps(Visit visit) throws Exception {
        try (var source = new Rom(); var boot = new HeadlessGameBoot(320, 224)) {
            assertTrue(source.open(RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath()));
            var both = RomByteReader.fromRom(source);
            boolean lockedOn = visit == Visit.LOCKED_ON;
            var cartridge = lockedOn ? both : both.window(0, 0x200000);
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.REGION, visit.region);
            config.setSessionOverride(SonicConfiguration.LOAD_TIME_SIMULATION, "NONE");
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            boot.setBootToTitle(true);
            var loop = boot.boot(cartridge, visit.name(), 0, 0);
            var bindings = InputBindingFactory.supplier(config);
            var input = new InputHandler(bindings);
            loop.setInputHandler(input);
            for (int index = 0; index <= visit.rotation.length; index++) {
                var title = assertInstanceOf(TitleAttractDemo.TitleClock.class, loop.getTitleScreenProvider());
                int zone = visit.rotation[index % visit.rotation.length];
                assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
                int lastWait = -1;
                for (int i = 0; i < 2000 && loop.getCurrentGameMode() == GameMode.TITLE_SCREEN; i++) {
                    lastWait = title.attractTitleTicks();
                    loop.step();
                }
                assertEquals(visit.waits - 1, lastWait, "last title wait before demo " + index);
                if (zone == SPECIAL) {
                    assertEquals(GameMode.SPECIAL_STAGE, loop.getCurrentGameMode());
                    var stage = assertInstanceOf(Sonic3kSpecialStageProvider.class, loop.getActiveSpecialStageProvider());
                    assertEquals(1, stage.getCurrentStage());
                    for (int i = 0; i < 480 && !stage.pacingState().interactive(); i++) loop.step();
                    assertTrue(stage.pacingState().interactive());
                    assertEquals(lockedOn, stage.pacingState().player2Supported());
                } else {
                    assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
                    assertEquals(zone, GameServices.level().getRomZoneId());
                    assertEquals(0, GameServices.level().getCurrentAct());
                    var lead = GameServices.sprites().getMainPlayable();
                    assertEquals(zone == 7 ? CharacterKey.KNUCKLES : CharacterKey.SONIC, lead.characterKey());
                    assertEquals(lockedOn ? 1 : 0, GameServices.sprites().getSidekicks().size());
                    if (zone == 7) {
                        var post = GameServices.level().getCheckpointState();
                        assertEquals(1, post.getLastCheckpointIndex());
                        assertEquals(0x6F4, post.getSavedX());
                        assertEquals(0x9EC, post.getSavedY());
                        assertEquals(post.getSavedX(), lead.getCentreX());
                        assertEquals(post.getSavedY(), lead.getCentreY());
                        assertEquals(0x680, post.getSavedCameraX());
                        assertEquals(0x98C, post.getSavedCameraY());
                    } else {
                        assertFalse(GameServices.level().getCheckpointState().isActive(), "previous post cleared");
                    }
                    int x = lead.getCentreX();
                    boolean right = false;
                    for (int i = 0; i < 1450 && (!right || lead.getCentreX() == x); i++) {
                        loop.step();
                        right |= (lead.getLogicalInputState() & AbstractPlayableSprite.INPUT_RIGHT) != 0;
                    }
                    assertTrue(right, "the demo supplies controller input");
                    assertNotEquals(x, lead.getCentreX(), "the demo moves the player");
                }
                if (index == visit.rotation.length) break;
                // Let the full PAL rotation play. Exercise Start in both NTSC
                // rotations, including the dedicated Special Stage exit.
                boolean interrupt = index > 0 && visit != Visit.SONIC_KNUCKLES_PAL;
                if (interrupt) {
                    int start = bindings.get().p1Start();
                    input.handleKeyEvent(start, GLFW_PRESS);
                    loop.step();
                    input.handleKeyEvent(start, GLFW_RELEASE);
                }
                int limit = interrupt ? 65 : 2400;
                for (int i = 0; i < limit && loop.getCurrentGameMode() != GameMode.TITLE_SCREEN; i++) loop.step();
                assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode(), "after demo " + index);
            }
        }
    }
}
