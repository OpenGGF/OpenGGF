package openggf.bossrush;

import com.openggf.mods.scene.host.ModStorageFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestBossRushRecords {
    @TempDir Path saveRoot;
    private final List<BossRushEncounter> route = BossRushEncounter.sonic2();
    private final BossRushEncounter first = route.getFirst();
    private final BossRushSettings defaults = BossRushSettings.defaults();

    @Test
    void freshStoreKeepsIndependentBestsAndOnlyAcceptsImprovements() {
        assertTrue(records().save(defaults, result(true, 200, 30)));
        var reloaded = records().load(defaults, route);
        assertEquals(200, reloaded.total(), "fresh storage reads the saved total");
        assertEquals(30, reloaded.split(first));

        assertTrue(records().save(defaults, result(true, 210, 25)));
        reloaded = records().load(defaults, route);
        assertEquals(200, reloaded.total(), "a worse total cannot replace the record");
        assertEquals(25, reloaded.split(first), "a faster split can improve independently");

        assertTrue(records().save(defaults, result(true, 190, 27)));
        var different = new BossRushSettings(4, defaults.lives(), defaults.lifeLoss(), defaults.character());
        assertEquals(BossRushRecords.NO_BEST, records().load(different, route).total());
        assertTrue(records().save(different, result(true, 185, 20)));
        assertEquals(185, records().load(different, route).total());
        assertEquals(20, records().load(different, route).split(first));
        assertEquals(190, records().load(defaults, route).total());
        assertEquals(25, records().load(defaults, route).split(first));
    }

    @Test
    void gameOverStoresClearedSplitsWithoutPublishingATotal() {
        assertTrue(records().save(defaults, result(false, 120, 15)));
        var reloaded = records().load(defaults, route);
        assertEquals(BossRushRecords.NO_BEST, reloaded.total());
        assertEquals(15, reloaded.split(first));
    }

    private BossRushRecords records() {
        return new BossRushRecords(ModStorageFactory.forOwner(saveRoot, "boss-rush"));
    }

    private BossRushRun.Result result(boolean cleared, int total, int split) {
        return new BossRushRun.Result(cleared, List.of(new BossRushRun.Split(first, split)), total,
                cleared ? 0 : 1, 0, 0, null, Map.of(first, split));
    }
}
