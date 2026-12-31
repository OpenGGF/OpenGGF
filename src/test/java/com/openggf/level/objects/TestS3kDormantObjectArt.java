package com.openggf.level.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.Sonic3kPlcLoader;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kDormantObjectArt {
    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @Test
    void launchBaseKeepsElevatorArtAndDoesNotReplayTheCameo() throws IOException {
        var layer = prepareMargins(Sonic3kZoneIds.ZONE_LBZ, 1);

        // After the fling the original pillar is just inside the extra 40 pixels.
        var camera = GameServices.camera();
        camera.setX((short) 0x3E42);
        camera.setY((short) 0x05DA);
        var pose = layer.poses().stream()
                .filter(p -> p.spawn().x() == 0x3E28 && p.spawn().y() == 0x608)
                .findFirst().orElseThrow();
        int slot = DormantObjectLayer.SLOT_BASE + layer.poses().indexOf(pose);
        int bucket = pose.frames()[0].instance().getPriorityBucket();
        assertTrue(layer.withDormantEmissions(bucket, null, List.of()).stream()
                .noneMatch(e -> e.slot() == slot), "Knuckles must not stand in the left margin after falling");

        // Positive control. The same cue outside the probe must still publish the boss tiles.
        var level = assertInstanceOf(Sonic3kLevel.class, GameServices.level().getCurrentLevel());
        var before = pixels(level);
        var cue = Sonic3kPlcLoader.parsePlc(GameServices.rom().getRom(), 0x71);
        Sonic3kPlcLoader.applyToLevel(cue, level);
        assertFalse(Arrays.equals(before, pixels(level)));
    }

    @Test
    void sandopolisKeepsLevelArtUntilTheBossLoads() {
        prepareMargins(Sonic3kZoneIds.ZONE_SOZ, 1);
    }

    @Test
    void lavaReefKeepsLevelArtAcrossRawMinibossCues() {
        prepareMargins(Sonic3kZoneIds.ZONE_LRZ, 0);
    }

    private static DormantObjectLayer prepareMargins(int zone, int act) {
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act)
                .withFreshLevelStartLifecycle().build();
        var config = SonicConfigurationService.createStandalone();
        config.resetToDefaults();
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        config.resolveDisplayAspect();
        var camera = fixture.camera();
        camera.refreshViewportDimensions(config);
        var objects = GameServices.level().getObjectManager();
        var level = GameServices.level().getCurrentLevel();
        var before = pixels(level);
        var layer = objects.dormantLayer;
        // A boss can claim the room before the last slice of margin art is ready.
        var state = GameServices.gameState();
        state.setHostedBossArena(true);
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        for (int slice = 0; !layer.bakeComplete() && slice < 256; slice++) {
            objects.prepareDormantPresentation(rewind);
        }
        assertTrue(state.hostedBossArenaActive(), "preparing the margins lost the live Boss Rush trigger");
        assertTrue(layer.bakeComplete(), layer::bakeSummary);
        assertArrayEquals(before, pixels(level), "detached poses must leave the live pattern buffer intact");

        return layer;
    }

    private static byte[] pixels(Level level) {
        byte[] result = new byte[level.getPatternCount() * Pattern.PATTERN_SIZE_IN_MEM];
        for (int i = 0; i < level.getPatternCount(); i++) {
            level.getPattern(i).copyInto(result, i * Pattern.PATTERN_SIZE_IN_MEM);
        }
        return result;
    }
}
