package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.objects.common.CommonObjectArt;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
class TestCdBorrowedFinish {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @ParameterizedTest
    @CsvSource({"tails,s2,320", "tails,s3k,400", "knuckles,s3k,320", "sonic,s3k,400"})
    void stardustSpeedwayUsesTheDiscLettersForTheFinishingPlayer(String start, String donor, int width) throws Exception {
        var source = donor.equals("s2")
                ? RomTestUtils.ensureSonic2RomAvailable() : RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(source != null, donor + " ROM required");
        boolean heroes = start.equals("sonic");
        var settings = new GameplayCaptureSession.Settings(width, start, heroes ? "tails,knuckles" : "",
                donor, source.toPath(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.HEROES_MODE, heroes);
            config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
            config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
            var stage = CdStagePayload.R71A;
            session.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage), settings);
            for (int i = 0; i < 240; i++) {
                if (heroes && i == 160) SessionManager.getCurrentGameplayMode().getHeroesMode().requestSwitch(-1);
                session.step(null);
            }
            var player = session.player();
            assertEquals(heroes ? "knuckles" : start, player.characterKey().persisted());
            var post = GameServices.level().getCurrentLevel().getObjects().stream()
                    .filter(o -> o.objectId() == 0x17).findFirst().orElseThrow();
            player.setCentreX((short) (post.x() - 0x40));
            player.setCentreY((short) post.y());
            var camera = GameServices.camera();
            camera.updatePosition(true);
            GameServices.level().getObjectManager().reset(camera.getX());
            var right = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");
            for (int i = 0; i < 331; i++) session.step(right);

            // Check the white strokes of T in TAILS or N in KNUCKLES against the disc's GOT or SONIC.
            var image = session.render();
            var art = GameServices.module().getGameService(CdObjectArtProvider.class);
            boolean tails = start.equals("tails");
            var letter = CharacterNameComposer.extract(art.getSheet(CommonObjectArt.RESULTS_BAD).getPatterns(),
                    tails ? 0x16 : 0x08, 2, 2, 0, 0, 16, 16).pixels();
            int left = width / 2 - (tails ? 68 : 80);
            int strokes = 0;
            for (int i = 0; i < letter.length; i++) {
                if (letter[i] != 6) continue;
                strokes++;
                assertEquals(0xFFFFFF, image.argb(left + i % 16, 56 + i / 16) & 0xFFFFFF);
            }
            assertTrue(strokes > 0, "the reference letter has white strokes");
        }
    }
}
