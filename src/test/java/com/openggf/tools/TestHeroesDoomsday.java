package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.S3kFormTier;
import com.openggf.game.sonic3k.S3kHeroesFlight;
import com.openggf.game.sonic3k.Sonic3kSuperStateController;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestHeroesDoomsday {
    @ParameterizedTest
    @CsvSource({"320, sonic, tails, 0, sonic, 1111111",
            "352, sonic, 'tails,knuckles', 1, tails, 3333333",
            "320, sonic, 'tails,knuckles', -1, knuckles, 3333333",
            "352, tails, sonic, 0, tails, 3333333",
            "320, sonic, fixture:hero, 1, sonic, 3333333",
            "352, tails, knuckles, 1, tails, 3333333"})
    void flightFollowsEligibleTeamAndKeepsOneRingClock(int width, String main, String partners,
            int direction, String leader, String emeralds) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, main, partners, "off", null, null, null,
                emeralds, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        boolean formless = partners.equals("fixture:hero");
        try (var session = new GameplayCaptureSession(settings)) {
            if (formless) session.decorateModule(TestS3kAizIntroModCharacterTerrain::withHero);
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 2, 0, settings);
            var mode = SessionManager.getCurrentGameplayMode();
            var heroes = mode.getHeroesMode();
            for (int i = 0; i < 90; i++) {
                if (i == 60 && direction != 0) heroes.requestSwitch(direction);
                session.step(null);
            }
            if (direction != 0) assertNotEquals(main, session.player().characterKey().persisted());
            var sprites = GameServices.sprites();
            if (partners.equals("knuckles")) {
                assertFalse(S3kHeroesFlight.admitted(sprites));
                S3kHeroesFlight.restoreCampaign(sprites);
                assertEquals(main, sprites.getMainPlayable().characterKey().persisted());
                return;
            }
            assertTrue(S3kHeroesFlight.admitted(sprites));
            var team = heroes.team();
            GameServices.level().loadZoneAndAct(Sonic3kZoneIds.ZONE_DDZ, 0);
            GameServices.level().skipPendingInitialTitleCardPresentation();
            for (int i = 0; i < 180; i++) session.step(null);
            assertEquals(formless ? team.subList(0, 1) : team, heroes.team());
            assertEquals(leader, session.player().characterKey().persisted());
            for (var member : heroes.team()) {
                assertTrue(member.isSuperSonic(), member.getCode());
                assertFalse(member.isHidden());
                var form = (Sonic3kSuperStateController) member.getSuperStateController();
                var expected = emeralds.equals("1111111") ? S3kFormTier.SUPER
                        : member.characterKey().persisted().equals("tails") ? S3kFormTier.SUPER_TAILS : S3kFormTier.HYPER;
                assertEquals(expected, form.getActiveFormTier());
            }
            var old = session.player();
            int rings = old.getRingCount();
            var before = mode.getRewindRegistry().capture();
            heroes.requestSwitch(1);
            for (int i = 0; i < 60; i++) session.step(null);
            assertEquals(rings - 1, session.player().getRingCount());
            if (formless) assertSame(old, session.player());
            else assertNotSame(old, session.player());
            mode.getRewindRegistry().restore(before);
            assertSame(old, sprites.getMainPlayable());
            assertEquals(rings, old.getRingCount());
        }
    }
}
