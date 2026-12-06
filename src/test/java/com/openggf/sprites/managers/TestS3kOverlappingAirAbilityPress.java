package com.openggf.sprites.managers;

import com.openggf.game.rules.GameRules;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.Isolated;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

/**
 * S3K air abilities read the per-button pressed word, so a fresh A/B/C edge
 * counts while the jump button is still held. Tails_Test_For_Flight tests
 * Ctrl_2_pressed_logical only (docs/skdisasm/sonic3k.asm:28663-28668), and
 * solo Tails copies the raw Ctrl_1 word there (26225-26228).
 */
@ExtendWith(SingletonResetExtension.class)
@FullReset
@Isolated
class TestS3kOverlappingAirAbilityPress {
    private Tails player;
    private PlayableSpriteMovement movement;

    @BeforeEach
    void setup() throws Exception {
        TestEnvironment.configureGameModuleFixture(new Sonic3kGameModule());
        player = new Tails("tails", (short) 0, (short) 0);
        movement = new PlayableSpriteMovement(player);
        Field field = AbstractPlayableSprite.class.getDeclaredField("gameRules");
        field.setAccessible(true);
        field.set(player, GameRules.SONIC_3K);
    }

    @Test
    void freshButtonStartsTailsFlightWhileJumpButtonStaysHeld() throws Exception {
        player.setAir(true);
        player.setJumping(true);
        player.setRolling(true);
        player.setYSpeed((short) -0x300);
        input(true, false); // B held since the jump, no fresh edge.
        invoke("doJumpHeight");
        assertEquals(0, player.getDoubleJumpFlag());
        input(true, true); // C pressed while B remains held.
        invoke("doJumpHeight");
        assertEquals(1, player.getDoubleJumpFlag(),
                "Tails_Test_For_Flight accepts the C edge without a release");
        assertFalse(player.getRolling());
    }

    private void input(boolean held, boolean edge) throws Exception {
        player.setJumpInputPressed(held, edge);
        Method store = PlayableSpriteMovement.class.getDeclaredMethod("storeInputState",
                boolean.class, boolean.class, boolean.class, boolean.class, boolean.class);
        store.setAccessible(true);
        store.invoke(movement, false, false, false, false, held);
    }

    private void invoke(String name) throws Exception {
        Method method = PlayableSpriteMovement.class.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(movement);
    }
}
