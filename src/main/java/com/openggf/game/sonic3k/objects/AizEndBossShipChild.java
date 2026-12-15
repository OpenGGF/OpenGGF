package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.boss.AbstractBossChild;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;
import java.util.Objects;

/**
 * Robotnik ship and owner of the AIZ end boss head allocation.
 *
 * <p>ROM composition:
 * <ul>
 *   <li>{@code Child1_MakeRoboShip}: ship offset (0, -$14), mapping frame 8</li>
 *   <li>{@code Child1_MakeRoboHead2}: head offset (0, -$1C) from the ship, mapping frame 0</li>
 * </ul>
 *
 * <p>Defeat sequence (ROM: Obj_RobotnikShip routines 2-6):
 * <ol>
 *   <li>Boss defeated → ship keeps rendering at boss position while explosions play</li>
 *   <li>Phase 1 signal → ship changes to escape frame (5), head to defeated (3),
 *       flies upward at -$200 Y velocity for $7F frames</li>
 *   <li>After $7F frames → ship deletes itself</li>
 * </ol>
 */
public class AizEndBossShipChild extends AbstractBossChild implements RewindRecreatable {
    private static final int SHIP_Y_OFFSET = -0x14;

    // ROM: Map_RobotnikShip frames
    private static final int SHIP_FRAME_COMBAT = 0x08;   // subtype 8 — AIZ boss attachment
    private static final int SHIP_FRAME_ESCAPE = 0x05;   // ROM: loc_46110 move.b #5,mapping_frame

    // ROM: loc_46110 — escape velocity and duration
    private static final int ESCAPE_INITIAL_Y_VEL = -0x200; // ROM: move.w #-$200,y_vel(a0)
    private static final int GRAVITY = 0x38;                 // ROM: MoveSprite addi.w #$38,y_vel(a0)
    private static final int ESCAPE_DURATION = 0x7F;         // ROM: move.w #$7F,$2E(a0)

    private static final int STATE_NORMAL = 0;
    private static final int STATE_DEFEAT_WAIT = 1;       // ROM: routine 4 (loc_460F8)
    private static final int STATE_DEFEAT_FLYING = 2;     // ROM: routine 6 (loc_4612A)
    private final AizEndBossInstance boss;
    private boolean initialized;
    private int shipFrame;
    private int defeatState = STATE_NORMAL;
    private int flyTimer;

    // Position and velocity for independent movement during escape
    private int flyX;
    private int flyY;
    private int flySub;
    private int flyYVel;

    public AizEndBossShipChild(AizEndBossInstance boss) {
        super(boss, "AIZEndBossShip", 5, 0);
        this.boss = boss;
        setPosition(boss.getX(), boss.getY() + SHIP_Y_OFFSET);
        this.shipFrame = SHIP_FRAME_COMBAT;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        AizEndBossInstance restoredBoss = AizEndBossRewindLinks.nearestBoss(ctx);
        if (restoredBoss == null) {
            return null;
        }
        AizEndBossShipChild restored = new AizEndBossShipChild(restoredBoss);
        restoredBoss.rewindAttachShipChild(restored);
        return restored;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!shouldUpdate(vIntRunCount)) {
            return;
        }

        if (!initialized) {
            // loc_67D68 allocates Child1_MakeRoboHead2 once, after this ship's slot
            // (sonic3k.asm:136356-136361, 136737-136740, 177015-177044).
            initialized = true;
            spawnChild(() -> new AizEndBossHeadChild(this));
            return;
        }

        switch (defeatState) {
            case STATE_NORMAL -> updateNormal();
            case STATE_DEFEAT_WAIT -> updateDefeatWait();
            case STATE_DEFEAT_FLYING -> updateDefeatFlying();
        }
    }

    private void updateNormal() {
        setPosition(boss.getX(), boss.getY() + SHIP_Y_OFFSET);

        // ROM: Obj_RobotnikShipMain checks btst #7,status(a1) for defeat
        if (boss.getState().defeated) {
            defeatState = STATE_DEFEAT_WAIT;
            // loc_67DC2 (sonic3k.asm:136386-136393) installs CreateBossExp12
            // in a free slot after the ship on its own defeated dispatch.
            spawnChild(() -> new DefeatExplosionController(this));
        }
    }

    /**
     * ROM: routine 4 (loc_460F8) — wait for parent's phase 1 signal ($38 bit 4).
     * Keeps rendering at the boss position. Transitions to flying when the boss
     * signals phase 1 via FLAG_DEFEAT_STARTED.
     */
    private void updateDefeatWait() {
        setPosition(boss.getX(), boss.getY() + SHIP_Y_OFFSET);

        // ROM loc_67DD8: btst #4,$38(a1). The boss sets that bit in AIZEndBoss_StartDefeat,
        // when Wait_FadeToLevelMusic's $3F countdown underflows, so the ship holds the boss
        // position until then.
        if (boss.isDefeatStarted()) {
            // ROM: loc_46110 — begin escape
            defeatState = STATE_DEFEAT_FLYING;
            shipFrame = SHIP_FRAME_ESCAPE;
            flyX = getX();
            flyY = getY();
            flySub = 0;
            flyYVel = ESCAPE_INITIAL_Y_VEL;
            flyTimer = ESCAPE_DURATION;
        }
    }

    /**
     * ROM: routine 6 (loc_4612A) — fly upward and count down.
     * Uses MoveSprite to apply y_vel each frame.
     */
    private void updateDefeatFlying() {
        // ROM: MoveSprite — apply 8:8 fixed-point velocity then add gravity
        int yPos24 = (flyY << 8) | (flySub & 0xFF);
        yPos24 += flyYVel;
        flyY = yPos24 >> 8;
        flySub = yPos24 & 0xFF;
        flyYVel += GRAVITY;  // ROM: addi.w #$38,y_vel(a0)

        setPosition(flyX, flyY);

        flyTimer--;
        if (flyTimer < 0) {
            setDestroyed(true);
        }
    }

    AizEndBossInstance bossForHead() {
        return boss;
    }

    boolean isHidden() {
        return defeatState == STATE_NORMAL && boss.isHidden();
    }

    @Override
    protected boolean tracksViaChildComponents() {
        return false;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }
        // During normal combat, hide when the boss is submerged behind the waterfall.
        // During defeat, always render (ROM: the ship renders independently of boss visibility).
        if (isHidden()) {
            return;
        }

        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }

        PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (renderer == null || !renderer.isReady()) {
            return;
        }

        boolean hFlip = boss.isFacingRight();
        renderer.drawFrameIndex(shipFrame, getX(), getY(), hFlip, false);
    }

    @Override
    public boolean isHighPriority() {
        // ROM: ObjDat_RobotnikShip has make_art_tile(ArtTile_RobotnikShip,0,0) priority=0
        // normally, but during the AIZ boss the ship renders above the waterfall.
        // During defeat the ship must stay in front of high-priority tiles.
        if (defeatState != STATE_NORMAL) {
            return true;
        }
        return boss.isHighPriority();
    }

    static final class DefeatExplosionController extends AbstractObjectInstance
            implements RewindRecreatable {
        @RewindCapturedReference(reason = "the explosion controller follows the ship's parent3")
        private AizEndBossShipChild ship;
        private int remaining = 0x80;
        private int waitCounter;
        private boolean pendingDelete;

        DefeatExplosionController(AizEndBossShipChild ship) {
            this(new ObjectSpawn(ship.getX(), ship.getY(), 0, 0x12, 0, false, 0));
            this.ship = ship;
        }

        private DefeatExplosionController(ObjectSpawn spawn) {
            super(spawn, "AIZEndBossShipExplosionController");
        }

        @Override
        public DefeatExplosionController recreateForRewind(RewindRecreateContext context) {
            return new DefeatExplosionController(context.spawn());
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (pendingDelete) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            AizEndBossShipChild owner = Objects.requireNonNull(ship, "AIZ explosions missing parent3");
            // Obj_WaitForParent (sonic3k.asm:176817-176825) tests the ship's
            // stop flag and code before refreshing coordinates. loc_67E18
            // (sonic3k.asm:136419-136423) signals stop at the end of flight.
            if (owner.isDestroyed()) {
                beginDelete();
                return;
            }
            updateDynamicSpawn(owner.getX(), owner.getY());
            if (--waitCounter >= 0) return;

            // CreateBossExp12 selects the finite Obj_BossExpControl2 callback
            // (sonic3k.asm:176807,176888-176895). Its own child slot
            // must be admitted before sub_83E90 consumes a random word.
            if (--remaining == 0) {
                beginDelete();
                return;
            }
            waitCounter = 2;
            var explosion = spawnChild(() -> S3kBossExplosionChild.createWithNativeInitSfx(getX(), getY()));
            if (explosion.getSlotIndex() < 0) return;

            int random = services().rng().nextRaw();
            int x = getX() + (random & 0x3F) - 0x20;
            int y = getY() + ((random >>> 16) & 0x3F) - 0x20;
            explosion.writeNativePositionWords(x, y);
        }

        private void beginDelete() {
            pendingDelete = true;
            ship = null; // loc_83EC2 selects Go_Delete_Sprite, which no longer reads parent3.
        }

        @Override public boolean isPersistent() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }

}
