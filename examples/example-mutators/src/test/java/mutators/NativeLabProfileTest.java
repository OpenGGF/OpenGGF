package mutators;

import com.openggf.mods.mutators.MutatorCapability;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.openggf.mods.mutators.MutatorCapability.*;
import static org.junit.jupiter.api.Assertions.*;

class NativeLabProfileTest {
    @Test void eachGameReusesItsNativeCapabilitiesWhileDonorSupportChanges() {
        var earlyGames = EnumSet.complementOf(EnumSet.of(NO_BONUS_STAGES, BETA_FLIGHT));
        checkProfile("s1", earlyGames);
        checkProfile("s2", earlyGames);
        checkProfile("s3k", EnumSet.allOf(MutatorCapability.class));
        checkProfile("scd", EnumSet.of(DRY_SONIC_GRAVITY, PLAYER_STEALTH, BIG_HEAD, GAMEPLAY_SPEED,
                MONITOR_FILTER, NO_RINGS, STARTING_RINGS, STARTING_TIME, STARTING_SCORE, STARTING_LIVES,
                RING_HUNGER));
    }

    private static void checkProfile(String game, Set<MutatorCapability> expected) {
        var donor = new AtomicBoolean();
        var profile = new NativeLabProfile(game, donor::get);
        var nativeSet = profile.capabilities(0, 0);
        assertEquals(expected, nativeSet, game);
        assertThrows(UnsupportedOperationException.class, nativeSet::clear, game);
        assertSame(nativeSet, profile.capabilities(1, 1), game);
        donor.set(true);
        assertTrue(profile.capabilities(1, 1).isEmpty(), game);
        donor.set(false);
        assertSame(nativeSet, profile.capabilities(1, 1), game);
    }
}
