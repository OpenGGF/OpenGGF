package com.openggf.game.sonic3k.objects;

import com.openggf.game.DamageCause;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ShieldType;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelLostRingSpawnInternalAccess;
import com.openggf.level.objects.*;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;

/** Obj_59FC4: invisible LRZ3 lava solid, slope publisher and fractional current. */
public final class LrzBossLavaSurfaceObjectInstance extends AbstractObjectInstance
        implements SlopedSolidProvider, SolidObjectListener, ZeroArgRewindRecreatable, RomObjectCodePointerProvider,
        com.openggf.game.internal.HostedEncounterEntry.Support {
    // Derived view of HScroll_table+$110. The owning runtime captures the underlying table.
    private final transient byte[] slope = new byte[176];
    private boolean tilted;

    public LrzBossLavaSurfaceObjectInstance() {
        super(new ObjectSpawn(0xB80, 0x640, 0, 0, 0, false, 0), "LRZBossLavaSurface");
    }

    private LrzZoneRuntimeState state() {
        return S3kRuntimeStates.currentLrz(services().zoneRuntimeRegistry()).orElseThrow();
    }

    @Override public void update(int vIntRunCount, PlayableEntity player) {
        tilted = state().backgroundRoutine() == 0xC;
        state().bossAct().advanceLava(tilted);
        updateDynamicSpawn((tilted ? 0xAA0 : 0xB80) - LevelFrameRuntimeAccess.runwayTravel(services().levelManager()), 0x640);
    }

    /** The cooled pool is the only floor in its room, so it stays until a hosted exit has left the room behind. */
    @Override public boolean supportsRunway() {
        return !LevelFrameRuntimeAccess.runwayOwnsPicture(services().levelManager());
    }
    @Override public void rebaseWorldX(int delta) { updateDynamicSpawn(getX() + delta, 0x640); }

    @Override public byte[] getSlopeData() {
        if (!tilted) return null;
        for (int i = 0; i < slope.length; i++) slope[i] = (byte) state().bossAct().lavaHeight(i + 16);
        return slope;
    }
    @Override public boolean isSlopeFlipped() { return false; }
    @Override public int getSlopeBaseline() { return 0; }
    @Override public Integer getDirectTopLandingOverlapLimit() { return 17; }
    @Override public boolean rejectsZeroDistanceTopSolidLanding() { return true; }
    @Override public boolean usesGroundHalfHeightForTopSolidContact() { return !tilted; }
    @Override public boolean usesPlatformObjectLandingSnap() { return false; }
    @Override public boolean usesStickyContactBuffer() { return false; }
    @Override public boolean isTopSolidOnly() { return true; }
    @Override public boolean usesCollisionHalfWidthForTopLanding() { return true; }
    @Override public boolean allowsObjectControlledSolidContacts() { return true; }

    @Override
    public boolean preservesObjectManagedRideWhileNotSolidFor(PlayableEntity player) {
        // The flat SolidObjectTop call reaches MvSonicOnPtfm, which returns
        // on signed object_control without carrying or clearing the rider
        // (sonic3k.asm:119980-119986,41712-41727).
        return !tilted && player instanceof AbstractPlayableSprite sprite
                && sprite.isObjectControlled() && !sprite.isObjectControlAllowsCpu();
    }
    @Override public SolidObjectParams getSolidParams() {
        return tilted ? SolidObjectParams.of(0xA0, 0, 0) : SolidObjectParams.of(0x180, 0x40, 0x30);
    }

    @Override public void onSolidContact(PlayableEntity player, SolidContact contact, int frameCounter) {
        if (!contact.standing()) return;
        var boss = state().bossAct();
        // loc_5A0AC/loc_5A0DE: only native P1 receives the fire-shield exemption.
        boolean protectedP1 = player == services().playerQuery().mainPlayerOrNull()
                && player.getShieldType() == ShieldType.FIRE;
        if (!services().gameState().isEndOfLevelFlag() && !boss.capsuleOpened() && !protectedP1
                && !player.getDead() && !player.getInvulnerable()) {
            if (player.isCpuControlled()) player.applyHurt(getX(), DamageCause.NORMAL);
            else {
                boolean rings = player.getRingCount() > 0;
                boolean spilling = rings && !player.hasShield();
                // sub_24280 restores the lava object, leaving a1 at the slot
                // HurtCharacter allocated. loc_5A0D6 adds the current there
                // (sonic3k.asm:49258-49263,21109-21121,120011-120015).
                if (spilling && player instanceof AbstractPlayableSprite sprite) {
                    LevelLostRingSpawnInternalAccess.admitDisplacedSpill(
                            services().levelManager(), sprite, frameCounter, boss.lavaFlow());
                }
                player.applyHurtOrDeath(getX(), DamageCause.NORMAL, rings);
                if (spilling) return;
            }
        }
        // A shield or skipped burn leaves the current targeting the rider.
        if (player instanceof AbstractPlayableSprite sprite) NativePositionOps.addXPos16_16(sprite, boss.lavaFlow());
    }

    @Override
    public int romObjectCodePointerHighWord() {
        // Obj_59FC4 installs loc_59FDC before any solid contact (sonic3k.asm:119897-119904).
        return 0x0005;
    }

    @Override public boolean usesCustomOutOfRangeCheck() { return true; }
    @Override public boolean isCustomOutOfRange(int cameraX) { return false; }
    @Override public int getOnScreenHalfWidth() { return 0x180; }
    @Override public int getOnScreenHalfHeight() { return 0xC0; }
    @Override public void appendRenderCommands(List<GLCommand> commands) { /* Background tiles draw the lava. */ }
}
