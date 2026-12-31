package com.openggf.tests;

import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.bosses.CNZBossElectricBall;
import com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for Obj51's unusual mapping table.
 */
public class TestCNZBossArtAndAnimation {

    @Test
    public void bossRenderUsesRomMappingFrameIdsWithNullFrameZeroPreserved() {
        LevelManager levelManager = mock(LevelManager.class);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        when(levelManager.getObjectRenderManager()).thenReturn(renderManager);
        when(renderManager.getRenderer(Sonic2ObjectArtKeys.CNZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);

        TestObjectServices services = new TestObjectServices().withLevelManager(levelManager);
        Sonic2CNZBossInstance boss = new Sonic2CNZBossInstance(
                new ObjectSpawn(0, 0, Sonic2ObjectIds.CNZ_BOSS, 0, 0, false, 0));
        boss.setServices(services);

        boss.appendRenderCommands(new ArrayList<>());

        var order = inOrder(renderer);
        order.verify(renderer).drawFrameIndex(5, 0x2A46, 0x654, false, false);
        order.verify(renderer).drawFrameIndex(1, 0x2A46, 0x654, false, false);
        order.verify(renderer).drawFrameIndex(6, 0x2A46, 0x654, false, false);
        order.verify(renderer).drawFrameIndex(2, 0x2A46, 0x654, false, false);
    }

    @Test
    public void electricBallUsesObj51ProjectileMappingFrames() {
        LevelManager levelManager = mock(LevelManager.class);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        when(levelManager.getObjectRenderManager()).thenReturn(renderManager);
        when(renderManager.getRenderer(Sonic2ObjectArtKeys.CNZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);

        TestObjectServices services = new TestObjectServices().withLevelManager(levelManager);
        Sonic2CNZBossInstance boss = new Sonic2CNZBossInstance(
                new ObjectSpawn(0, 0, Sonic2ObjectIds.CNZ_BOSS, 0, 0, false, 0));
        boss.setServices(services);
        CNZBossElectricBall ball = new CNZBossElectricBall(
                new ObjectSpawn(0x2A46, 0x654, Sonic2ObjectIds.CNZ_BOSS, 4, 0, false, 0), boss);
        ball.setServices(services);

        assertEquals(0x2A46, ball.getX(),
                "Obj51's allocation snapshot owns the attached ball's native x_pos");
        assertEquals(0x654, ball.getY(),
                "Obj51 init owns the attached ball's native y_pos");
        ball.appendRenderCommands(new ArrayList<>());

        inOrder(renderer).verify(renderer).drawFrameIndex(0x12, 0x2A46, 0x654, false, false);
    }

    /** The claws are open around the wide zap and closed over the small spark, through every attack. */
    @ParameterizedTest
    @ValueSource(ints = {0x680, 0x6B0})
    public void clawsFollowTheAttack(int playerY) {
        LevelManager levelManager = mock(LevelManager.class);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        when(levelManager.getObjectRenderManager()).thenReturn(renderManager);
        when(renderManager.getRenderer(Sonic2ObjectArtKeys.CNZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        Sonic2CNZBossInstance boss = new Sonic2CNZBossInstance(
                new ObjectSpawn(0, 0, Sonic2ObjectIds.CNZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withLevelManager(levelManager));
        AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);

        // Attack once with the claws open and once with them closed.
        for (int electricity : new int[] {0x0F, 0x0C}) {
            Set<Integer> drawn = Set.of();
            int step = 0;
            // He won't attack again for $40 updates after the ball.
            while (step <= 0x40 || !drawn.contains(electricity)) {
                assertTrue(step++ < 200, "the boss changes between its two zaps");
                drawn = step(boss, player, renderer);
            }
            when(player.getCentreX()).thenAnswer(call -> (short) boss.getX());
            when(player.getCentreY()).thenReturn((short) playerY);
            drawn = step(boss, player, renderer);
            assertTrue(boss.getState().routine != 0, "the boss attacks");
            when(player.getCentreX()).thenReturn((short) 0);
            if (playerY == 0x680) {
                assertClaws(drawn, true, "dropping");
                while (boss.getState().routine != 0) {
                    drawn = step(boss, player, renderer);
                    assertClaws(drawn, drawn.stream().anyMatch(frame -> frame >= 0x0F && frame <= 0x11), "in the drop");
                }
            } else {
                assertClaws(drawn, false, "holding the ball");
                for (int left = 0x4F; left > 0; left--) {
                    assertClaws(step(boss, player, renderer), false, "holding the ball");
                }
                for (int open = 0; open < 0x14; open++) {
                    assertClaws(step(boss, player, renderer), true, "letting the ball go");
                }
                assertClaws(step(boss, player, renderer), false, "back on patrol");
            }
        }
    }

    /** Each claw is drawn once: it leaves the ship and falls with the frame it had when he lost. */
    @Test
    public void beatenBossDropsHisOwnClaws() throws Exception {
        LevelManager levelManager = mock(LevelManager.class);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        when(levelManager.getObjectRenderManager()).thenReturn(renderManager);
        when(renderManager.getRenderer(Sonic2ObjectArtKeys.CNZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        Sonic2CNZBossInstance boss = new Sonic2CNZBossInstance(
                new ObjectSpawn(0, 0, Sonic2ObjectIds.CNZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withLevelManager(levelManager));
        AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
        step(boss, player, renderer);
        boss.getState().defeated = true;
        boss.getState().routine = 6;
        var countdownField = Sonic2CNZBossInstance.class.getDeclaredField("bossCountdown");
        countdownField.setAccessible(true);
        countdownField.setInt(boss, 0xB3);
        int left = -1;
        int right = -1;
        // The countdown runs from $B3: one claw goes at $78, the other at 60.
        for (int countdown = 0xB2; countdown > 20; countdown--) {
            Set<Integer> drawn = step(boss, player, renderer);
            assertClaws(drawn, false, "falling");
            assertTrue(!drawn.contains(3) && !drawn.contains(5), "no second copy: drew frames " + drawn);
            left = drawnY(renderer, 2);
            right = drawnY(renderer, 4);
            if (countdown > 0x78) assertEquals(left, right, "both still on the ship");
            if (countdown == 61) assertTrue(left > right, "the first claw falls alone");
        }
        assertTrue(left >= 0x6F0 && right > boss.getY(), "both claws have dropped: " + left + ", " + right);
    }

    private static int drawnY(PatternSpriteRenderer renderer, int frame) {
        ArgumentCaptor<Integer> y = ArgumentCaptor.forClass(Integer.class);
        verify(renderer).drawFrameIndex(eq(frame), anyInt(), y.capture(), anyBoolean(), anyBoolean());
        return y.getValue();
    }

    private static Set<Integer> step(Sonic2CNZBossInstance boss, AbstractPlayableSprite player,
                                     PatternSpriteRenderer renderer) {
        boss.update(1, player);
        clearInvocations(renderer);
        boss.appendRenderCommands(new ArrayList<>());
        ArgumentCaptor<Integer> frames = ArgumentCaptor.forClass(Integer.class);
        verify(renderer, atLeastOnce()).drawFrameIndex(frames.capture(), anyInt(), anyInt(), anyBoolean(), anyBoolean());
        return Set.copyOf(frames.getAllValues());
    }

    private static void assertClaws(Set<Integer> drawn, boolean open, String when) {
        assertTrue(drawn.containsAll(open ? Set.of(5, 3) : Set.of(4, 2)), when + ": drew frames " + drawn);
    }
}
