package com.openggf.tests.trace.runs;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.AizVineAngleProvider;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Chain integration test for the committed
 * {@code s3k-knuckles-complete-superemeralds} run: 67 segments carrying
 * Knuckles from AIZ1 to DDZ, through fourteen special stages, ten bonus stages
 * (gumball, slots and pachinko) and the Hidden Palace emerald-conversion
 * returns the super-emerald route threads between acts. Drives ONE continuous
 * {@code GameLoop} through the segments via the shared
 * {@link AbstractRunChainTest} base.
 *
 * <p>The fixture audit checks timing file identity. This test also requires
 * the live engine to submit each job in order and retain the campaign state
 * across transitions. The fleet measures special-stage physics separately.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kKnucklesSuperEmeraldRunChain extends AbstractRunChainTest {

    private static final Path RUN_DIR = Path.of(
            "src", "test", "resources", "traces", "s3k", "runs",
            "s3k-knuckles-complete-superemeralds");

    /** Includes both deaths, the return vine, shield loss, Pachinko and the capsule fall. */
    @Test
    void aizThroughFirstHydrocityRow() throws Exception {
        assertChainReplayThroughSegmentRow(RUN_DIR, 9, 1);
    }

    @Test
    void firstGiantRingEntryAndReturnPreserveVineClock() throws Exception {
        Map<Integer, Integer> angleAfterInput = new HashMap<>();
        afterProductionStep = () -> {
            if (productionMovieRow != 2463 && productionMovieRow != 2464 && productionMovieRow != 8423) {
                return;
            }
            var level = GameServices.level();
            if (level.getAnimatedPatternManager() instanceof AizVineAngleProvider vineAngle) {
                angleAfterInput.put(productionMovieRow, vineAngle.aizVineAngleWord());
            }
        };
        assertChainReplayThroughSegmentRow(RUN_DIR, 2, 1);

        // LevelLoop reaches ChangeRingFrame after SSEntryFlash_GoSS changes the
        // mode (sonic3k.asm:7926-7953,128442-128463). The ROM leaves the
        // word intact in the special-stage input and through its return load
        // (SpecialStage and loc_60DE, sonic3k.asm:10642,7654).
        assertAll(
                () -> assertEquals(0xB100, angleAfterInput.get(2463), "entry after ChangeRingFrame"),
                () -> assertEquals(0xB100, angleAfterInput.get(2464), "first special-stage input"),
                () -> assertEquals(0xB280, angleAfterInput.get(8423), "first returned ChangeRingFrame"));
    }

    /**
     * The whole route, end to end. This is the frontier the run exists to
     * measure; raise nothing and skip nothing to keep it quiet.
     */
    @Test
    void aiz1ToDoomsdayAcrossEverySpecialAndBonusStage() throws Exception {
        assertCompleteCampaignReplay(RUN_DIR);
    }
}
