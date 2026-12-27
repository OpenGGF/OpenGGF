package sonicbros;

import com.openggf.mods.scene.SceneContext;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import sonicbros.ui.Game;
import sonicbros.ui.Slot;
import static org.junit.jupiter.api.Assertions.*;

class BattleCommandTest {
    private static <T> T empty(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> switch (method.getName()) {
                    case "art", "storage" -> empty(method.getReturnType());
                    case "read" -> Optional.empty();
                    case "list" -> List.of();
                    case "rom" -> null;
                    default -> throw new AssertionError(method);
                }));
    }

    private final Game game = new Game(empty(SceneContext.class));

    private boolean configure(String args) {
        return BrosScene.configureBattle(game, ("battle:0:" + args).split(":"));
    }

    @Test void rejectMalformedNumbersWithoutChangingRules() {
        for (String bad : List.of("sonic/c,tails", "sonic,tails:time4:stock", "sonic,tails:seed99999999999999999999")) {
            assertFalse(configure(bad));
            assertEquals(3, game.rules.minutes);
        }
    }

    @Test void rejectedRosterLeavesCurrentPlayersAlone() {
        game.slots[3].kind = Slot.Kind.CPU;
        assertFalse(configure("sonic,absent"));
        assertEquals(Slot.Kind.CPU, game.slots[3].kind);
        assertEquals(Slot.NONE, game.slots[0].fighter);
    }

    @Test void debugFlagsOnlyApplyToOneCommand() {
        assertTrue(configure("sonic,tails:super:log"));
        assertTrue(game.debugSuper && game.debugLog);
        assertTrue(configure("sonic,tails"));
        assertFalse(game.debugSuper || game.debugLog);
    }
}
