package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.PlayableEntity;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameRng;
import com.openggf.game.ShieldType;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.graphics.GLCommand;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.NativePositionOps;

import java.util.List;

/**
 * Object 0x54 - Bubbler.
 * <p>
 * Dual-mode object:
 * - subtype bit 7 clear: rising bubble child
 * - subtype bit 7 set: floor bubbler that periodically spawns child bubbles
 * <p>
 * ROM: Obj_Bubbler (sonic3k.asm:64486-64776)
 */
public class BubblerObjectInstance extends AbstractObjectInstance implements RewindRecreatable, ObjectVisualFacing.NonDirectional {
    private static final int ROUTINE_INIT = 0;
    private static final int ROUTINE_ANIMATE = 2;
    private static final int ROUTINE_CHK_WATER = 4;
    private static final int ROUTINE_DISPLAY = 6;
    private static final int ROUTINE_DELETE = 8;
    private static final int ROUTINE_MAKER = 10;

    private static final int AF_ROUTINE = 0xFC;
    private static final int AF_END = 0xFF;

    private static final int[][] ANIM_SCRIPTS = {
            {0x0E, 0, 1, 2, AF_ROUTINE},
            {0x0E, 1, 2, 3, 4, AF_ROUTINE},
            {0x0E, 2, 3, 4, 5, 6, AF_ROUTINE},
            {0x02, 5, 6, AF_ROUTINE},
            {0x04, AF_ROUTINE},
            {0x04, AF_ROUTINE},
            {0x04, 7, 8, AF_ROUTINE},
            {0x04, 7, 8, AF_ROUTINE},
            {0x0F, 0x13, 0x14, 0x15, AF_END}
    };

    private static final int[] WOBBLE_DATA = {
            0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2,
            2, 2, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3,
            3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 2,
            2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0,
            0, -1, -1, -1, -1, -1, -2, -2, -2, -2, -2, -3, -3, -3, -3, -3,
            -3, -3, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4,
            -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -4, -3,
            -3, -3, -3, -3, -3, -3, -2, -2, -2, -2, -2, -1, -1, -1, -1, -1
    };

    private static final int[] BUBBLE_TYPE_TABLE = {
            0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 0, 0, 1, 0
    };

    private static final int BUBBLE_RISE_VELOCITY = -0x88;
    private static final int COLLISION_X_RANGE = 0x10;
    private static final int COLLISION_Y_RANGE = 0x10;
    private static final int WIDTH_PIXELS = 0x10;
    private static final ObjectPlayerParticipationPolicy PLAYER_PARTICIPATION =
            ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED;

    private int routine = ROUTINE_INIT;
    private boolean maker;

    private int originalX;
    private int originalY;

    private int x;
    private int y;
    private int posY16;
    private int wobbleAngle;

    private int animId;
    private int prevAnimId = -1;
    private int animFrameIndex;
    private int animTimer;
    private int mappingFrame;

    private boolean inhalable;
    private boolean consumed;

    private int spawnTimer;
    private int spawnTimerReset;
    private int typeCounter;
    private int productionFlags;
    private int delayCounter;
    private int typeTableOffset;
    private boolean makerVisible;

    public BubblerObjectInstance(ObjectSpawn spawn) {
        super(spawn, "Bubbler");
        this.maker = (spawn.subtype() & 0x80) != 0;
        this.originalX = spawn.x();
        this.originalY = spawn.y();
        this.x = spawn.x();
        this.y = spawn.y();
        this.posY16 = spawn.y() << 16;
    }

    @Override
    public BubblerObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new BubblerObjectInstance(ctx.spawn());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        boolean initializedThisFrame = routine == ROUTINE_INIT;
        if (initializedThisFrame) {
            initialize();
        }

        // loc_2F952 sets render_flags=$84 before dispatch. The later tests
        // read the last completed sprite pass, even after the bubble has moved
        // (sonic3k.asm:64506-64514,64561-64581,64588-64595).
        boolean onScreen = initializedThisFrame || isWithinSolidContactBounds();
        AbstractPlayableSprite player = playerEntity instanceof AbstractPlayableSprite p ? p : null;
        switch (routine) {
            case ROUTINE_ANIMATE -> updateAnimate(player);
            case ROUTINE_CHK_WATER -> updateChkWater(player);
            case ROUTINE_DISPLAY -> animateSprite();
            case ROUTINE_DELETE -> ObjectLifetimeOps.deleteNoRespawn(this);
            case ROUTINE_MAKER -> updateMaker(onScreen);
            default -> { }
        }
        if (!maker && !onScreen && !isDestroyed()) {
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    private void initialize() {
        if (maker) {
            routine = ROUTINE_MAKER;
            int freq = spawn.subtype() & 0x7F;
            spawnTimerReset = freq;
            spawnTimer = freq;
            animId = 8;
            updateMakerVisibility();
            return;
        }

        routine = ROUTINE_ANIMATE;
        animId = spawn.subtype() & 0x7F;
        wobbleAngle = romRng().nextByte();
    }

    private void updateAnimate(AbstractPlayableSprite player) {
        animateSprite();
        if (mappingFrame == 6) {
            inhalable = true;
        }
        updateChkWater(player);
    }

    private void updateChkWater(AbstractPlayableSprite player) {
        if (waterLevelY() >= y) {
            startBurst();
            return;
        }

        int wobbleIndex = wobbleAngle & 0x7F;
        wobbleAngle = (wobbleAngle + 1) & 0xFF;
        x = originalX + WOBBLE_DATA[wobbleIndex];

        if (inhalable) {
            // sub_2FBA8 (sonic3k.asm:64719-64722) still checks P2 after a P1 pickup.
            boolean collected = player != null && tryCollect(player);
            for (PlayableEntity participant : services().playerQuery().playersFor(PLAYER_PARTICIPATION)) {
                if (participant != player
                        && participant instanceof AbstractPlayableSprite sprite
                        && tryCollect(sprite)) {
                    collected = true;
                }
            }
            if (collected) {
                consumed = true;
                inhalable = false;
                startBurst();
                return;
            }
        }

        posY16 += BUBBLE_RISE_VELOCITY << 8;
        y = posY16 >> 16;
    }

    /** loc_2FA50-loc_2FB7E (sonic3k.asm:64588-64686). */
    private void updateMaker(boolean onScreen) {
        updateMakerVisibility();
        if (productionFlags != 0) {
            if (--delayCounter < 0) {
                emitBubble();
            }
            animateSprite();
        } else if (makerVisible && onScreen) {
            if (--delayCounter < 0) {
                beginProduction();
                emitBubble();
            }
            animateSprite();
        }
        if (!isInRange()) {
            // loc_2FB7E clears the respawn bit before deleting the maker.
            setDestroyedByOffscreen();
        }
    }

    private void beginProduction() {
        productionFlags = 1;
        int random;
        do {
            random = romRng().nextWord();
        } while ((random & 7) >= 6);
        typeCounter = random & 7;
        typeTableOffset = random & 0x0C;
        if (--spawnTimer < 0) {
            spawnTimer = spawnTimerReset;
            productionFlags |= 0x80;
        }
    }

    private void emitBubble() {
        delayCounter = romRng().nextWord() & 0x1F;
        var objectManager = services().objectManager();
        if (objectManager != null) {
            // AllocateObject precedes the position and subtype draws.
            objectManager.createDynamicObjectWithReservedSlot(() -> {
                int spawnX = originalX + (romRng().nextWord() & 0x0F) - 8;
                return new BubblerObjectInstance(
                        new ObjectSpawn(spawnX, originalY, spawn.objectId(), nextBubbleSubtype(), 0, false, 0));
            });
        }
        if (--typeCounter < 0) {
            delayCounter += (romRng().nextWord() & 0x7F) + 0x80;
            productionFlags = 0;
        }
    }

    /** Only a bit-7 burst can turn one of its bubbles into the large one. */
    private int nextBubbleSubtype() {
        int subtype = BUBBLE_TYPE_TABLE[typeTableOffset + typeCounter];
        if ((productionFlags & 0x80) == 0) {
            return subtype;
        }
        if ((romRng().nextWord() & 3) == 0) {
            if ((productionFlags & 0x40) != 0) {
                return subtype;
            }
            productionFlags |= 0x40;
            subtype = 2;
        }
        if (typeCounter == 0 && (productionFlags & 0x40) == 0) {
            productionFlags |= 0x40;
            subtype = 2;
        }
        return subtype;
    }

    private void updateMakerVisibility() {
        makerVisible = waterLevelY() < originalY;
    }

    private boolean tryCollect(AbstractPlayableSprite player) {
        if (consumed || !player.isInWater() || player.isObjectControlled()) {
            return false;
        }
        if (player.hasShield() && player.getShieldType() == ShieldType.BUBBLE) {
            return false;
        }

        int playerX = player.getCentreX();
        int playerY = player.getCentreY();

        if (playerX <= x - COLLISION_X_RANGE || playerX > x + COLLISION_X_RANGE) {
            return false;
        }
        if (playerY <= y || playerY > y + COLLISION_Y_RANGE) {
            return false;
        }

        // Obj_Bubbler compares the Obj_Sonic routine, not the player slot or name
        // (sonic3k.asm:64759). Sonic clears Roll; other characters retain it.
        if (CharacterKey.SONIC.equals(player.characterKey())) {
            player.replenishAir();
        } else {
            boolean wasRolling = player.getRolling();
            int collectedFromY = player.getCentreY();
            player.replenishAirPreservingRollingStatus();
            if (wasRolling) {
                // loc_2FC5A writes literal radii $09/$0F and y_pos -= 1 even for
                // Knuckles, whose usual standing radius is $13. Keep Status_Roll.
                player.applyCustomRadii(9, 15);
                NativePositionOps.writeYPosPreserveSubpixel(player, collectedFromY - 1);
            }
        }
        services().playSfx(Sonic3kSfx.BUBBLE.id);
        return true;
    }

    private void startBurst() {
        if (routine == ROUTINE_DISPLAY || routine == ROUTINE_DELETE) {
            return;
        }
        routine = ROUTINE_DISPLAY;
        animId = Math.min(animId + 4, ANIM_SCRIPTS.length - 1);
        prevAnimId = -1;
        animateSprite();
    }

    private void animateSprite() {
        if (animId < 0 || animId >= ANIM_SCRIPTS.length) {
            return;
        }

        int[] script = ANIM_SCRIPTS[animId];
        int duration = script[0];

        if (animId != prevAnimId) {
            prevAnimId = animId;
            animFrameIndex = 0;
            animTimer = 0;
        }

        animTimer--;
        if (animTimer >= 0) {
            return;
        }

        animTimer = duration;
        int frameIndex = 1 + animFrameIndex;
        if (frameIndex >= script.length) {
            return;
        }

        int frame = script[frameIndex];
        if (frame == AF_ROUTINE) {
            routine += 2;
            return;
        }
        if (frame == AF_END) {
            animFrameIndex = 0;
            if (script.length > 1 && script[1] < 0xFC) {
                mappingFrame = script[1];
            }
            return;
        }

        mappingFrame = frame;
        animFrameIndex++;
    }

    private int waterLevelY() {
        WaterSystem waterSystem = services().waterSystem();
        if (waterSystem == null) {
            return Integer.MAX_VALUE;
        }
        int zoneId = services().featureZoneId();
        int actId = services().featureActId();
        if (!waterSystem.hasWater(zoneId, actId)) {
            return Integer.MAX_VALUE;
        }
        return waterSystem.getWaterLevelY(zoneId, actId);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }
        if (maker && !makerVisible) {
            return;
        }

        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.BUBBLER);
        if (renderer == null) {
            return;
        }
        if (mappingFrame < 0 || mappingFrame >= 22) {
            return;
        }

        renderer.drawFrameIndex(mappingFrame, x, y, false, false);
    }

    @Override
    public int getX() {
        return x;
    }

    @Override
    public int getY() {
        return y;
    }

    @Override
    public int getPriorityBucket() {
        return 1;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return WIDTH_PIXELS;
    }

    /**
     * {@code Obj_Bubbler} writes {@code width_pixels=$10} but leaves
     * {@code height_pixels} at the cleared SST value (sonic3k.asm:64506-64514).
     * Its rising-child and maker paths both use the resulting zero-height
     * Render_Sprites bound as the off-screen delete gate.
     */
    @Override
    public int getOnScreenHalfHeight() {
        return 0;
    }

    int getWobbleAngleForTest() {
        return wobbleAngle;
    }

    private GameRng romRng() {
        return services().rng();
    }
}
