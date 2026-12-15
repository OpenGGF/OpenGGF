package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractSpikeObjectInstance;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.List;

/**
 * Object 0x08 - Spikes (Sonic 3 &amp; Knuckles).
 * <p>
 * Functionally identical to S2 object 0x36 with one addition: subtype behavior 3
 * (pushing mode). Uses shared SpikesSprings Nemesis art loaded to VDP tile $049C.
 * <p>
 * Subtype encoding:
 * <ul>
 *   <li>Upper nibble (bits 7-4): size index (0-3 = upright, 4-7 = sideways)</li>
 *   <li>Lower nibble (bits 3-0): behavior (0=static, 1=vertical, 2=horizontal, 3=push)</li>
 * </ul>
 */
public class Sonic3kSpikeObjectInstance extends AbstractSpikeObjectInstance
        implements RomObjectCodePointerProvider, RewindRecreatable, ObjectVisualFacing.PlacementSource {

    @Override
    public ObjectVisualFacing.Basis nativeFacing() {
        // Obj_Spikes frames 4..7 use the horizontal SpikesSprings tiles: the
        // unmirrored points face left, as in S2's ArtNem_HorizSpike. Movement
        // phase and reverse-gravity collision selection do not turn those tips.
        if (!isSideways()) return ObjectVisualFacing.Basis.NON_DIRECTIONAL;
        return (spawn.renderFlags() & 1) != 0
                ? ObjectVisualFacing.Basis.RIGHT : ObjectVisualFacing.Basis.LEFT;
    }

    @Override
    public int initialPlacementFlags(com.openggf.level.objects.ObjectVisualFacing.Basis facing, int sourceFlags) {
        if (nativeFacing() == ObjectVisualFacing.Basis.NON_DIRECTIONAL) return sourceFlags;
        return facing == com.openggf.level.objects.ObjectVisualFacing.Basis.RIGHT ? sourceFlags | 1 : sourceFlags & ~1;
    }
    // Push mode constants (ROM: sub_2438A)
    private static final int PUSH_RATE_PERIOD = 0x10;   // $3A reset value: every 17 frames
    private static final int PUSH_MAX_DISTANCE = 0x20;  // $3C init: 32 pixels total

    // Push mode state (ROM: $3A rate limiter, $3C distance remaining, $3E/$3F prev status)
    private static final int PUSH_CONTACT = 0;
    private static final int SAVED_PLAYER_PUSH = 1;
    private final FbzParticipantStateTable pushParticipants = new FbzParticipantStateTable(2);
    private int pushRateTimer;              // $3A: frames until next push allowed
    private int pushDistanceRemaining = PUSH_MAX_DISTANCE; // $3C: remaining 1px pushes
    private boolean mainRoutineReached;
    private boolean hurtFromBottom;
    private boolean suppressSolidThisFrame = true;

    public Sonic3kSpikeObjectInstance(ObjectSpawn spawn) {
        super(spawn, "Spikes");
        hurtFromBottom = (spawn.renderFlags() & 2) != 0;
    }

    @Override
    public int romObjectCodePointerHighWord() {
        // Every Obj_Spikes subtype routine used by interact(a0) is in bank $0002.
        return 0x0002;
    }

    @Override
    public Sonic3kSpikeObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new Sonic3kSpikeObjectInstance(ctx.spawn());
    }

    @Override
    public void onSolidContact(PlayableEntity playerEntity, SolidContact contact, int frameCounter) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        if (player == null) {
            return;
        }
        // Track push contact for push mode (before hurt check, since side contact
        // doesn't trigger shouldHurt for upright spikes but does drive push logic).
        // ROM: status(a0) pushing bits are set by SolidObjectFull, read next frame.
        if (isPushMode() && contact.pushing()) {
            pushParticipants.flag(pushParticipants.slot(player), PUSH_CONTACT, true);
        }
        super.onSolidContact(player, contact, frameCounter);
        if (isSideways() && !hurtFromBottom && contact.touchSide()) {
            // loc_240E2 clears this participant's object-side push bit after
            // sub_24280, even when invulnerability prevents damage. Leaving it
            // live lets a later SolidObject miss publish a spurious Walk word
            // over the hurt animation (sonic3k.asm:49104,49111).
            services().objectManager().solidContacts().releaseObjectPushLatch(player, this);
        }
    }

    @Override
    public void onSolidContactCleared(PlayableEntity player, int frameCounter) {
        // SolidObjectFull (sonic3k.asm:41045-41054) can skip offscreen P2
        // with the standing bit intact. loc_24090 (sonic3k.asm:49056-49080)
        // reads that live bit after the call, even without a new contact.
        if (!suppressSolidThisFrame && !isSideways() && !hurtFromBottom
                && services().objectManager().hasObjectStandingBit(player, this)) {
            super.onSolidContact(player, new SolidContact(true, false, false, true, false), frameCounter);
        }
    }

    @Override
    protected boolean shouldHurt(SolidContact contact) {
        // Obj_Spikes chooses loc_2413E after choosing loc_24090/loc_240E2.
        // Keep the native precedence: Y-flipped relative to initial gravity wins
        // even for sideways mappings. Movement remains subtype-controlled.
        if (hurtFromBottom) {
            return contact.touchBottom();
        }
        return isSideways() ? contact.touchSide() : contact.standing();
    }

    @Override
    protected void moveSpikes(PlayableEntity playerEntity) {
        if (!mainRoutineReached) {
            // Obj_Spikes initialization stores loc_2413E/loc_24090/etc. in (a0)
            // and returns before the movement + SolidObjectFull body can run
            // (sonic3k.asm:48965-49052).  The first main-routine frame starts
            // on the next object execution.
            // loc_23FE8 XORs the placement status Y-flip with Reverse_gravity_flag
            // to select loc_2413E. That routine tests SolidObjectFull's gravity-
            // relative underside result; it overrides the sideways routine too.
            // This is a one-time code-pointer choice, not a live gravity toggle.
            var state = services().gameState();
            hurtFromBottom = isUpsideDown() ^ (state != null && state.isReverseGravityActive());
            mainRoutineReached = true;
            suppressSolidThisFrame = true;
            currentX = baseX;
            currentY = baseY;
            return;
        }
        suppressSolidThisFrame = false;
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        int behavior = spawn.subtype() & 0xF;
        switch (behavior) {
            case 1 -> moveSpikesVertical();
            case 2 -> moveSpikesHorizontal();
            case 3 -> moveSpikesPush(playerEntity);
            default -> {
                currentX = baseX;
                currentY = baseY;
            }
        }
    }

    @Override
    public boolean zeroXSpeedStopsOnLeftSideContact() {
        // loc_24090 (sonic3k.asm:49056-49066) calls SolidObjectFull.
        // Its loc_1E042 branch (sonic3k.asm:41513-41528) skips the inertia
        // clear only for negative x_vel on the left face.
        return true;
    }

    @Override
    public boolean isSolidFor(PlayableEntity player) {
        return !suppressSolidThisFrame;
    }

    @Override
    public boolean allowsObjectControlledSolidContacts() {
        // Obj_Spikes calls SolidObjectFull directly. Its shared
        // SolidObject_cont gate rejects only a signed (bit-7) object_control;
        // positive controller states such as the LBZ cup's $03 still receive
        // ordinary side/top separation.
        return true;
    }

    @Override
    public boolean rejectsBit7ObjectControlNewSolidContact(PlayableEntity player) {
        return true;
    }

    @Override
    public int getOnScreenHalfWidth() {
        // S3K Render_Sprites reads width_pixels(a0) for the on-screen X test,
        // and Obj_Spikes initializes that byte from Spikes_Dimensions --
        // $10/$20/$30/$40 for the upright sizes, $10 for the sideways ones
        // (docs/skdisasm/sonic3k.asm:48966-48974 table, :48977-48979 store).
        // The AbstractObjectInstance default of 16 is only correct for the
        // narrowest entry, so a wide spike strip whose centre sits just left of
        // the camera reads as offscreen, skips SolidObjectFull entirely, and
        // lets a character walk through it.
        return getEntryValue(WIDTH_PIXELS);
    }

    @Override
    public int getOnScreenHalfHeight() {
        // S3K Render_Sprites reads height_pixels(a0) directly. Obj_Spikes
        // initializes that from byte_23F74, which matches the shared y-radius
        // table for the spike subtypes.
        return getEntryValue(Y_RADIUS);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        ObjectRenderManager renderManager = getRenderManager();
        if (renderManager == null) {
            return;
        }

        int frameIndex = Math.clamp((spawn.subtype() >> 4) & 0xF, 0, 7);
        boolean hFlip = (spawn.renderFlags() & 0x1) != 0;
        boolean vFlip = (spawn.renderFlags() & 0x2) != 0;

        PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.SPIKES);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(frameIndex, currentX, currentY, hFlip, vFlip);
        }
    }

    @Override
    protected void playSpikeMoveSfx() {
        if (!isOnScreen()) {
            return;
        }
        try {
            services().playSfx(Sonic3kSfx.SPIKE_MOVE.id);
        } catch (Exception e) {
            // Prevent audio failure from breaking game logic.
        }
    }

    private boolean isPushMode() {
        return (spawn.subtype() & 0xF) == 3;
    }

    /**
     * Behavior 3: player-driven pushing mode (ROM: loc_24356 / sub_2438A).
     * <p>
     * Unlike vertical/horizontal oscillation, push spikes only move when a player
     * actively pushes against them from the left. Movement is rate-limited to 1 pixel
     * every 17 frames, with a maximum total displacement of 32 pixels.
     */
    private void moveSpikesPush(PlayableEntity updatePlayer) {
        List<PlayableEntity> nativePlayers = nativePushParticipants(updatePlayer);
        for (PlayableEntity player : nativePlayers) {
            tryPushPlayer(player);
        }

        // Multi-sidekick extension: preserve the ROM's P1 -> P2 order first,
        // then give additional engine players the same delayed-latch behavior.
        // Extras must not consume the shared rate limiter ahead of native P1/P2.
        List<PlayableEntity> allPlayers = allPushParticipants(updatePlayer);
        for (PlayableEntity player : allPlayers) {
            if (!containsIdentity(nativePlayers, player)) {
                tryPushPlayer(player);
            }
        }

        // loc_2437C snapshots Player_1/Player_2 status before this frame's
        // SolidObjectFull calls. Keep that saved Push byte distinct from the
        // object contact bits populated later by onSolidContact.
        for (PlayableEntity player : allPlayers) {
            int slot = pushParticipants.slot(player);
            boolean pushing = player instanceof AbstractPlayableSprite sprite && sprite.getPushing();
            pushParticipants.flag(slot, SAVED_PLAYER_PUSH, pushing);
            pushParticipants.flag(slot, PUSH_CONTACT, false);
        }
    }

    private void tryPushPlayer(PlayableEntity playerEntity) {
        if (!(playerEntity instanceof AbstractPlayableSprite player)) {
            return;
        }
        int slot = pushParticipants.slot(player);
        if (!pushParticipants.flag(slot, PUSH_CONTACT)
                || !pushParticipants.flag(slot, SAVED_PLAYER_PUSH)) {
            return;
        }
        // ROM: cmp.w x_pos(a1),d2 / blo.s - spike must be at or to the right of the player
        int playerX = player.getCentreX();
        if (currentX < playerX) {
            return;
        }
        // ROM: subq.w #1,$3A(a0) / bpl.s - rate limiter (first push is immediate, then every 17 frames)
        pushRateTimer--;
        if (pushRateTimer >= 0) {
            return;
        }
        pushRateTimer = PUSH_RATE_PERIOD;
        // ROM: tst.w $3C(a0) / beq.s - check remaining push distance
        if (pushDistanceRemaining <= 0) {
            return;
        }
        // ROM: subq.w #1,$3C(a0) / addq.w #1,x_pos(a0) / addq.w #1,x_pos(a1)
        pushDistanceRemaining--;
        currentX++;
        NativePositionOps.addXPosPreserveSubpixel(player, 1);
    }

    private List<PlayableEntity> nativePushParticipants(PlayableEntity updatePlayer) {
        ObjectServices objectServices = tryServices();
        if (objectServices == null) {
            return updatePlayer == null ? List.of() : List.of(updatePlayer);
        }
        List<PlayableEntity> nativePlayers = objectServices.playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.NATIVE_P1_P2);
        // The injected query is authoritative whenever services exist. An
        // update argument absent from it is extension-only, never promoted
        // ahead of the ROM P1/P2 slots.
        return nativePlayers;
    }

    private List<PlayableEntity> allPushParticipants(PlayableEntity updatePlayer) {
        ObjectServices objectServices = tryServices();
        if (objectServices == null) {
            return updatePlayer == null ? List.of() : List.of(updatePlayer);
        }
        List<PlayableEntity> allPlayers = objectServices.playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS);
        if (updatePlayer == null || containsIdentity(allPlayers, updatePlayer)) {
            return allPlayers;
        }
        ArrayList<PlayableEntity> withUpdatePlayer = new ArrayList<>(allPlayers.size() + 1);
        withUpdatePlayer.addAll(allPlayers);
        withUpdatePlayer.add(updatePlayer);
        return List.copyOf(withUpdatePlayer);
    }

    private static boolean containsIdentity(List<PlayableEntity> players, PlayableEntity candidate) {
        for (PlayableEntity player : players) {
            if (player == candidate) {
                return true;
            }
        }
        return false;
    }
}
