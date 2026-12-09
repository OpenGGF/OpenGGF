package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.render.PatternSpriteRenderer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/** Shared FBZ ship pilot head, with the native P1-only EggRobo variant. */
public final class FbzRobotnikHeadChild extends AbstractFbzEndBossChild {
    public static final int NATIVE_Y_OFFSET = -0x1C;
    private FbzEndBossShipChild ship;
    private boolean eggRobo;
    private boolean initialized;
    private boolean facingRight;
    private int frame;

    FbzRobotnikHeadChild(FbzEndBossInstance boss, FbzEndBossShipChild ship, PlayerCharacter character) {
        super(boss, "head", "FBZEndBossHead", usesEggRobo(character) ? 1 : 0);
        this.ship = ship;
        this.eggRobo = usesEggRobo(character);
    }
    public FbzRobotnikHeadChild(com.openggf.level.objects.ObjectSpawn spawn) {
        super(spawn, "head", "FBZEndBossHead");
    }

    public static boolean usesEggRobo(PlayerCharacter character) {
        return character == PlayerCharacter.KNUCKLES;
    }

    @Override public void update(int vIntRunCount, PlayableEntity player) {
        if (ship == null || ship.isDestroyed()) {
            com.openggf.level.objects.ObjectLifetimeOps.expireDynamic(this); return;
        }
        x = ship.getX();
        y = ship.getY() + NATIVE_Y_OFFSET;
        if (!initialized) {
            // Obj_FBZRobotnikHeadInit (sonic3k.asm:136192-136201) branches to
            // sub_67B14 (136123-136132) for Knuckles, which queues the EggRobo
            // head over ArtTile_RobotnikShip; any other player returns. Either
            // way, Obj_FBZRobotnikHeadMain first runs on the next pass.
            initialized = true;
            if (eggRobo) queueEggRoboHeadArt();
            return;
        }
        if (player != null) facingRight = x < player.getCentreX();
        // Obj_FBZRobotnikHeadMain: FixBugs=0 reads head $38, not parent $38.
        // The head never receives the rotation bit; the fixed branch enables frame 1.
        frame = boss.isDefeated() ? 3 : boss.isHurtFlashActive() ? 2
                : 0;
    }

    private void queueEggRoboHeadArt() {
        try {
            if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                    Sonic3kConstants.ART_KOSM_EGG_ROBO_HEAD_ADDR,
                    Sonic3kConstants.ART_TILE_ROBOTNIK_SHIP * 32)) {
                throw new IllegalStateException("FBZ EggRobo head module FIFO is full");
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Unable to submit FBZ EggRobo head art", failure);
        }
    }

    @Override public void appendRenderCommands(List<GLCommand> commands) {
        String key = eggRobo ? Sonic3kObjectArtKeys.FBZ_EGGROBO_HEAD : Sonic3kObjectArtKeys.FBZ_ROBOTNIK_HEAD;
        PatternSpriteRenderer renderer = services().renderManager().getRenderer(key);
        if (renderer != null && renderer.isReady()) renderer.drawFrameIndex(frame, x, y, facingRight, false);
    }

    @Override public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new FbzRobotnikHeadChild(ctx.spawn());
    }
    @Override public int getPriorityBucket() { return ship == null ? 5 : ship.getPriorityBucket(); }
    @Override public boolean isHighPriority() { return ship != null && ship.isHighPriority(); }
}
