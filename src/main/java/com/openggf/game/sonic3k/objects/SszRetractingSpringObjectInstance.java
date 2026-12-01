package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SlopedSolidProvider;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ROM {@code Obj_SSZRetractingSpring} ({@code $74}, sonic3k.asm:92352-92496): the horizontal
 * spring that only exists while a player is approaching it. Five act-1 placements, all subtype 0 —
 * the subtype is never read; the placement's X-flip bit decides which side it faces.
 *
 * <p>Init: {@code bset #2,render_flags}, {@code height_pixels $10}, {@code width_pixels $18},
 * {@code priority $180}, {@code make_art_tile(ArtTile_SSZMisc+$CE,0,0)} over
 * {@code Map_SSZRetractingSpring}.
 *
 * <p>The proximity test is gated on {@code btst #0,(Level_frame_counter+1).w} — bit 0 of the
 * counter's <em>low</em> byte, so it runs on every other frame and the extend and retract ramps
 * take twice as long as their frame counts suggest. The box {@code sub_46514} tests is {@code $60}
 * wide on the spring's facing side and runs from {@code y - $50} to {@code y + $10}; a player
 * under object control never counts. With anyone inside, {@code mapping_frame} climbs 0-1-2-3 and
 * plays {@code sfx_SpringLatch} on the very first step; with nobody inside it falls back towards
 * zero, clearing the players' launch state on the way.
 *
 * <p>{@code loc_464C6}: a spring below mapping frame 2 parks its {@code x_pos} at {@code $7FFF}
 * for the solid call and restores it afterwards, so a half-extended spring is simply not there.
 * The solid itself is {@code sub_1DD0E} — {@code SolidObjSloped2} — with {@code d1 = $23},
 * {@code d2 = $10} over {@code byte_468DC}, one signed byte per two pixels, whose profile is flat
 * at {@code $11} for the first seventeen samples and then falls away to {@code -$C}.
 *
 * <p>{@code sub_46536} is a four-step launch: the contact frame pushes the player eight pixels
 * clear and shows frame 4; the next shows frame 3, writes {@code ground_vel} and {@code x_vel} of
 * {@code ±$C00} away from the spring's facing, flips the player to match and plays
 * {@code sfx_Spring}; the third shows frame 5 and arms an eight-frame timer; the fourth returns to
 * frame 3 and clears the state. A player who approaches from the wrong side is ignored outright.
 */
public final class SszRetractingSpringObjectInstance extends AbstractObjectInstance
        implements SlopedSolidProvider, SpawnRewindRecreatable, ObjectVisualFacing.PlacementSource {

    @Override
    public ObjectVisualFacing.Basis nativeFacing() {
        // sub_46536 uses d2=(status&1)^1: clear launches left, set launches right.
        // Retraction, extension and recoil mapping frames do not reverse facing.
        return isRenderFlipped() ? ObjectVisualFacing.Basis.RIGHT : ObjectVisualFacing.Basis.LEFT;
    }

    @Override
    public int initialPlacementFlags(com.openggf.level.objects.ObjectVisualFacing.Basis facing, int sourceFlags) {
        if (nativeFacing() == ObjectVisualFacing.Basis.NON_DIRECTIONAL) return sourceFlags;
        return facing == com.openggf.level.objects.ObjectVisualFacing.Basis.RIGHT ? sourceFlags | 1 : sourceFlags & ~1;
    }
    private static final Logger LOGGER =
            Logger.getLogger(SszRetractingSpringObjectInstance.class.getName());

    /** {@code move.w #$180,priority(a0)}. */
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x180);
    /** {@code make_art_tile(ArtTile_SSZMisc+$CE,0,0)}. */
    private static final int PALETTE_LINE = 0;
    /** {@code moveq #$23,d1} / {@code moveq #$10,d2}. */
    private static final int SOLID_HALF_WIDTH = 0x23;
    private static final int SOLID_HALF_HEIGHT = 0x10;
    /** {@code byte_468DC}: 36 signed bytes, one per two pixels. */
    public static final int HEIGHT_TABLE_ADDR = Sonic3kConstants.SSZ_RETRACTING_SPRING_HEIGHT_TABLE_ADDR;
    public static final int HEIGHT_TABLE_BYTES = 36;
    /** {@code addi.w #$10,d2} / {@code subi.w #$60,d1}. */
    private static final int WINDOW_BELOW = 0x10;
    private static final int WINDOW_HEIGHT = 0x60;
    /** {@code subi.w #$60,d3} and its {@code addi.w #2*$60,d3}. */
    private static final int WINDOW_WIDTH = 0x60;
    /** {@code cmpi.b #3,d1}: frame 3 is fully extended. */
    private static final int EXTENDED_FRAME = 3;
    /** {@code cmpi.b #2,mapping_frame(a0)}: below this the spring is intangible. */
    private static final int SOLID_FROM_FRAME = 2;
    /** {@code move.w #$7FFF,x_pos(a0)}. */
    private static final int PARKED_X = 0x7FFF;
    /** {@code move.w #$C00,d1}. */
    public static final int LAUNCH_VEL = 0xC00;
    /** {@code moveq #8,d1} in {@code sub_46536}. */
    private static final int CLEARANCE_PUSH = 8;
    /** {@code move.b #8,1(a2)}. */
    private static final int RECOIL_FRAMES = 8;

    private final int x;
    private final int y;
    private int mappingFrame;
    /** The ROM's $2E/$30 launch state, tracked by player identity for the full team. */
    private final Map<PlayableEntity, LaunchState> launches = new IdentityHashMap<>();

    private static final class LaunchState {
        private int step = 1;
        private int timer;
    }
    private byte[] heightTable;

    public SszRetractingSpringObjectInstance(ObjectSpawn spawn) {
        super(spawn, "SSZRetractingSpring");
        this.x = spawn.x();
        this.y = spawn.y();
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (tryServices() == null) {
            return;
        }
        ObjectPlayerQuery query = new ObjectPlayerQuery(() -> player, services().playerQuery()::sidekicks);
        List<PlayableEntity> participants = query.playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS);
        launches.keySet().removeIf(owner -> participants.stream().noneMatch(participant -> participant == owner));
        if ((levelFrameCounter(vIntRunCount) & 1) != 0) {
            advanceExtension(participants);
        }
        // loc_464C6: the solid runs every frame, but only once the spring has reached frame 2.
        var batch = mappingFrame >= SOLID_FROM_FRAME ? checkpointAll() : null;
        // loc_464DA (sonic3k.asm:92415-92431) services the contact and launch state in player order.
        for (PlayableEntity participant : participants) {
            servicePlayer(participant, batch);
        }
    }

    /** {@code loc_46452}-{@code loc_464C2}. */
    private void advanceExtension(List<PlayableEntity> participants) {
        if (participants.stream().noneMatch(this::inWindow)) {
            if (mappingFrame == 0) {
                return;
            }
            // clr.l $2E(a0): reset launch state as the spring retracts.
            launches.clear();
            int next = mappingFrame - 1;
            // cmpi.b #3,d1 / blo.s: frames 4 and 5 fall back to 2 rather than to 3.
            mappingFrame = Integer.compareUnsigned(next & 0xFF, EXTENDED_FRAME) >= 0 ? 2 : next;
            return;
        }
        if (mappingFrame >= EXTENDED_FRAME) {
            return;
        }
        if (mappingFrame == 0) {
            services().playSfx(Sonic3kSfx.SPRING_LATCH.id);
        }
        mappingFrame++;
    }

    /** {@code sub_46514}: the proximity box, which sits on the spring's facing side. */
    private boolean inWindow(PlayableEntity entity) {
        if (!(entity instanceof AbstractPlayableSprite sprite) || sprite.isObjectControlled()) {
            return false;
        }
        int bottom = (y + WINDOW_BELOW) & 0xFFFF;
        int top = (bottom - WINDOW_HEIGHT) & 0xFFFF;
        int playerY = sprite.getCentreY() & 0xFFFF;
        if (Integer.compareUnsigned(top, playerY) > 0
                || Integer.compareUnsigned(bottom, playerY) < 0) {
            return false;
        }
        int left = isRenderFlipped() ? x : (x - WINDOW_WIDTH) & 0xFFFF;
        int right = isRenderFlipped() ? (x + WINDOW_WIDTH) & 0xFFFF : x;
        int playerX = sprite.getCentreX() & 0xFFFF;
        return Integer.compareUnsigned(left, playerX) <= 0
                && Integer.compareUnsigned(right, playerX) >= 0;
    }

    /** One {@code sub_46536} call. */
    private void servicePlayer(PlayableEntity entity, SolidCheckpointBatch batch) {
        if (!(entity instanceof AbstractPlayableSprite sprite)) {
            return;
        }
        LaunchState state = launches.get(entity);
        if (state == null) {
            if (batch == null) {
                return;
            }
            var contact = batch.perPlayer().get(entity);
            // sub_46536 tests bit 0 after swap d6: sub_1DD0E returns side
            // contact in bit 16, including airborne side hits. Standing is bit
            // 20 and must not launch a player merely landing on the slope.
            if (contact == null || contact.kind() != ContactKind.SIDE) {
                return;
            }
            // The player has to be on the side the spring is not facing, or nothing happens.
            boolean playerToTheRight = ((sprite.getCentreX() & 0xFFFF) - x) >= 0;
            if (playerToTheRight != isRenderFlipped()) {
                return;
            }
            NativePositionOps.addXPosPreserveSubpixel(sprite,
                    playerToTheRight ? -CLEARANCE_PUSH : CLEARANCE_PUSH);
            mappingFrame = 4;
            launches.put(entity, new LaunchState());
            return;
        }
        if (state.step == 1) {
            // d2 = (status(a0) & 1) ^ 1: the launch is away from the face the spring presents.
            boolean launchLeft = !isRenderFlipped();
            int velocity = launchLeft ? -LAUNCH_VEL : LAUNCH_VEL;
            sprite.setGSpeed((short) velocity);
            sprite.setXSpeed((short) velocity);
            sprite.setDirection(launchLeft ? Direction.LEFT : Direction.RIGHT);
            mappingFrame = 3;
            state.step = 2;
            services().playSfx(Sonic3kSfx.SPRING.id);
            return;
        }
        if (state.step == 2) {
            mappingFrame = 5;
            state.timer = RECOIL_FRAMES;
            state.step = 3;
            return;
        }
        if (--state.timer != 0) {
            return;
        }
        mappingFrame = 3;
        launches.remove(entity);
    }

    private int levelFrameCounter(int fallbackCounter) {
        return services().levelManager() != null
                ? services().levelManager().getFrameCounter()
                : fallbackCounter;
    }

    /**
     * {@code loc_464C6} keeps the real X in {@code $12(a0)}, writes {@code $7FFF} only for the
     * duration of the solid call and restores it immediately afterwards, so the object never
     * appears at {@code $7FFF} to anything else — including the placement window that would
     * otherwise despawn it. This class expresses the same thing by not calling the solid at all
     * below mapping frame 2.
     */
    @Override
    public int getX() {
        return x;
    }

    /** {@code move.w #$7FFF,x_pos(a0)}: what the solid routine alone sees while retracted. */
    public int solidXForTest() {
        return mappingFrame >= SOLID_FROM_FRAME ? x : PARKED_X;
    }

    @Override public int getY() { return y; }

    @Override
    public SolidObjectParams getSolidParams() {
        return SolidObjectParams.of(SOLID_HALF_WIDTH, SOLID_HALF_HEIGHT, SOLID_HALF_HEIGHT);
    }

    // sub_1DD0E -> loc_1DECE -> loc_1DFFE classifies full sloped
    // collision, including the side hit that arms the launch. Treating this
    // as SolidObjectTopSloped2 lets the player walk through the spring face.
    @Override public boolean isTopSolidOnly() { return false; }

    @Override
    public boolean addsSlopeCatchRangeToVerticalOverlap() {
        // loc_1DECE (sonic3k.asm:41360-41390) adds y_radius to d2 ($10),
        // then adds that sum to the sampled overlap before side classification.
        return true;
    }

    @Override public boolean isSlopeFlipped() { return isRenderFlipped(); }
    @Override public int getPriorityBucket() { return PRIORITY_BUCKET; }
    @Override public int getOnScreenHalfWidth() { return 0x18; }
    @Override public int getOnScreenHalfHeight() { return 0x10; }

    @Override
    public byte[] getSlopeData() {
        if (heightTable == null) {
            try {
                var rom = services().rom();
                heightTable = rom == null ? new byte[0]
                        : rom.readBytes(HEIGHT_TABLE_ADDR, HEIGHT_TABLE_BYTES);
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "byte_468DC unavailable", e);
                heightTable = new byte[0];
            }
        }
        return heightTable;
    }

    public int mappingFrameForTest() { return mappingFrame; }
    public int stepForTest(PlayableEntity player) {
        LaunchState state = launches.get(player);
        return state == null ? 0 : state.step;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.SSZ_RETRACTING_SPRING);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(mappingFrame, x, y, isRenderFlipped(), false, PALETTE_LINE);
        }
    }

    /** {@code btst #0,status(a0)}: the placement's X-flip bit. */
    private boolean isRenderFlipped() {
        return (getSpawn().renderFlags() & 1) != 0;
    }

}
