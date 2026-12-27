package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.game.CharacterKey;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kBadnikContacts {
    private final ObjectSpawn spawn = new ObjectSpawn(128, 128, 0, 0, 0, false, 0);
    private final AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);

    @Test
    void flyingTailsAttacksAtExactAlignment() {
        when(player.characterKey()).thenReturn(CharacterKey.TAILS);
        when(player.getDoubleJumpFlag()).thenReturn(1);
        var jawz = new JawzBadnikInstance(spawn);
        var blastoid = new BlastoidBadnikInstance(spawn);
        assertAll(() -> assertTrue(attacks(jawz)),
                () -> assertTrue(attacks(blastoid)));
        when(player.getCentreY()).thenReturn((short) (blastoid.getY() + 1));
        when(player.getCentreX()).thenReturn((short) (blastoid.getX() + 1));
        assertTrue(blastoid.checkPlayerAttack(player), "Angle $20 is inside the attack sector");
        when(player.getCentreX()).thenReturn((short) (blastoid.getX() - 1));
        assertFalse(blastoid.checkPlayerAttack(player), "Angle $60 is outside the attack sector");
    }

    @Test
    void jawzRecognisesSuperWithoutATimedPowerUp() {
        when(player.isSuperSonic()).thenReturn(true);
        assertTrue(attacks(new JawzBadnikInstance(spawn)));
    }

    private boolean attacks(AbstractS3kBadnikInstance enemy) {
        when(player.getCentreX()).thenReturn((short) enemy.getX());
        when(player.getCentreY()).thenReturn((short) enemy.getY());
        return enemy.checkPlayerAttack(player);
    }

    @Test
    void earlyReopenKeepsRemainingCycleBudget() throws Exception {
        var shell = new SnaleBlasterBadnikInstance(spawn);
        var remaining = set(shell, "openCyclesRemaining", 1);
        set(shell, "mappingFrame", 2);
        set(shell, "waitTimer", 0);
        var resume = shell.getClass().getDeclaredMethod("updateEarlyReopen");
        resume.setAccessible(true);
        resume.invoke(shell);
        assertEquals(1, remaining.getInt(shell));
    }

    @Test
    void hiddenShooterSkipsItsShot() throws Exception {
        var shell = new SnaleBlasterBadnikInstance(spawn);
        var type = Class.forName(SnaleBlasterBadnikInstance.class.getName() + "$SnaleBlasterShooterChild");
        var ctor = type.getDeclaredConstructor(SnaleBlasterBadnikInstance.class, int.class, int.class, boolean.class);
        ctor.setAccessible(true);
        var shooter = (AbstractObjectInstance) ctor.newInstance(shell, 0, 0, false);
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        shooter.setServices(services);
        var visibility = AbstractObjectInstance.class.getDeclaredMethod("captureNativeDisplayVisibility", boolean.class);
        visibility.setAccessible(true);
        visibility.invoke(shooter, false);
        set(shooter, "animIndex", 1);
        var step = type.getDeclaredMethod("updateFiring");
        step.setAccessible(true);
        step.invoke(shooter);
        verify(services, never()).playSfx(Sonic3kSfx.PROJECTILE.id);

        visibility.invoke(shooter, true);
        set(shooter, "animIndex", 1);
        set(shooter, "animTimer", 0);
        step.invoke(shooter);
        verify(services).playSfx(Sonic3kSfx.PROJECTILE.id);
    }

    @Test
    void shieldDeflectionDisablesFurtherDamage() throws Exception {
        var type = Class.forName(SnaleBlasterBadnikInstance.class.getName() + "$SnaleBlasterProjectile");
        var ctor = type.getDeclaredConstructor();
        ctor.setAccessible(true);
        var shot = (TouchResponseProvider) ctor.newInstance();
        assertEquals(0x98, shot.getCollisionFlags());
        var object = (AbstractObjectInstance) shot;
        var live = object.captureRewindState();
        assertTrue(shot.onShieldDeflect(player));
        assertEquals(0, shot.getCollisionFlags());
        var spent = object.captureRewindState();
        object.restoreRewindState(live);
        assertEquals(0x98, shot.getCollisionFlags());
        object.restoreRewindState(spent);
        assertEquals(0, shot.getCollisionFlags());
    }

    private static java.lang.reflect.Field set(Object owner, String name, int value) throws Exception {
        for (Class<?> c = owner.getClass(); c != null; c = c.getSuperclass()) {
            try {
                var field = c.getDeclaredField(name);
                field.setAccessible(true);
                field.setInt(owner, value);
                return field;
            } catch (NoSuchFieldException ignored) {
                // The animation frame lives in the badnik base class.
            }
        }
        throw new NoSuchFieldException(name);
    }
}
