package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.PowerUpObject;
import com.openggf.game.internal.CarriedShieldAnimation;
import com.openggf.game.internal.EncodedCollisionLayout;
import com.openggf.game.internal.HostedEncounterEntry;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ObjectVisualGraphicsAccess;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.StationaryPlatform;
import com.openggf.sprites.managers.RightBoundary;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayablePuppet;
import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import static com.openggf.level.RunwayStop.WIDTH;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;

/** A linked script keeps its actors, map, camera and object slots throughout the stop. */
final class RunwayStopRunner implements AutoCloseable {
    private static final int APPROACH = 2 * WIDTH;
    private static final int LOCK_X = WIDTH / 2 - 32;
    private static final int RELEASE_X = WIDTH - 32;
    private final int entryX, origin, returnScroll, scrollCap;
    private int scroll;
    private boolean centred;
    private final LevelRunway.Strip terrain;
    private final int floor;
    private final int top;
    private final PlayablePuppet puppet;
    private final GraphicsManager graphics;
    private final PlayerSpriteRenderer heldTail;
    private PlayerSpriteRenderer heldBody;
    private ObjectVisualGraphicsAccess.ArtBank art;
    private PlayerSpriteRenderer body, tail, barrier;
    private PowerUpObject shield;
    private CarriedShieldAnimation.Playback power;
    private CarriedShieldAnimation.Pose shieldFrame;
    private java.util.function.IntUnaryOperator plain;
    private int acquired;
    private PlayablePuppet.Observation pose;
    private int frame;

    RunwayStopRunner(LevelManager level, AbstractPlayableSprite player, int bankX, int bankRow,
                     java.util.function.IntUnaryOperator mount) {
        int size = level.level.getBlockPixelSize();
        int width = CameraPresentationAccess.width(level.camera);
        int inset = NativeViewportFraming.inset(width);
        // The script may hold the actor anywhere in its native window.
        // Move the stop past the camera and meet that exact screen X again.
        entryX = Math.clamp(player.getCentreX() - CameraPresentationAccess.leftWithShake(level.camera),
                16, width - 16);
        origin = APPROACH + inset;
        returnScroll = origin + WIDTH;
        scrollCap = level.camera.getFastScrollCap();
        var module = level.activeGameModule();
        int layer = module.getLevelEventProvider() instanceof HostedEncounterEntry entry
                ? entry.scrollingPlatformLayer().orElse(0) : 0;
        if (bankX % size != 0 || bankX / size >= level.level.getLayerWidthBlocks(layer)
                || bankRow % Chunk.CHUNK_HEIGHT != 0 || bankRow >= level.cachedFgHeightPx) {
            throw new IllegalArgumentException("Linked stop needs an aligned bank and floor row in this act");
        }
        // A held script can scroll beyond the layout or use the foreground
        // as a boss. One stored block repeats through both ends of the track.
        int end = Math.ceilDiv(returnScroll + width + size, size) * size;
        var recipe = new LevelRunway.Recipe(bankX, size, 0, end, end, bankRow);
        terrain = LevelRunway.stitch(level.level, recipe, size, layer);
        var bank = layer == 0 ? RunwayBank.of(level, terrain, 0x0C) : null;
        if (layer == 0 && bank == null) throw new IllegalArgumentException("Incomplete linked stop floor");
        int startFloor = bank == null ? bankRow : bank.surface(entryX, player.getXRadius());
        floor = bank == null ? bankRow : bank.surface(origin + WIDTH / 2, player.getStandXRadius());
        int liveTop = level.camera.getYWithShake();
        int feet = player.getCentreY() + player.getYRadius() + 1 - liveTop;
        int footRow = Math.clamp(player.getAir() ? Math.max(feet, startFloor - liveTop) : feet,
                144, level.camera.getHeight() - 16);
        top = startFloor - footRow;
        // An airborne arrival can keep its height without dragging in
        // the old moving platform, boss lock or a script's object control.
        int clearance = player.getAir() ? Math.clamp(footRow - feet, 0, footRow - 32) : 0;
        var movement = player.getGameRules().playerMovement();
        var edges = movement.levelBoundary();
        int reach = RightBoundary.compute(0, WIDTH, edges.rightEdgeInset(), edges.rightEdgeExtension(),
                movement.levelBoundaryRightStrict());
        var collision = new StopTerrain(level.level, terrain, returnScroll + entryX - reach, layer != 0);
        heldBody = player.getSpriteRenderer();
        if (heldBody == null) throw new IllegalStateException("Linked runner requires loaded player art");
        heldTail = player.getTailsTailsController() == null ? null : player.getTailsTailsController().getRenderer();
        graphics = level.graphicsManager;
        puppet = PlayablePuppet.createNativeWorldProbe(collision, module, level.getCurrentZone(),
                level.getCurrentAct(), module, player.characterKey().persisted(), PlayerResidentBanks.presentationArt(heldBody),
                entryX, startFloor - player.getStandYRadius() - 1, 0, true, false);
        try {
            puppet.enableSolidContacts(level.objectManager, level.touchResponseTable, player, mount);
            // Initial placement probes terrain without inventing a grounded
            // flag. Resolve attachment before the first controller edge.
            tick(0, heldBody);
            puppet.enterFrom(player, startFloor, clearance);
            pose = puppet.sample();
        } catch (RuntimeException | Error failure) {
            // Preserve the original failure if disposing the probe also fails.
            try {
                puppet.close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
                throw failure;
            }
            throw failure;
        }
    }

    // Private presentation slots keep the held DPLC banks and their published
    // frames intact. A graphics reset can invalidate the lease between draws.
    private void ensureArt() {
        if (ObjectVisualGraphicsAccess.validArt(art, graphics, this)) return;
        releaseArt();
        int bodySize = PlayerResidentBanks.presentationArt(heldBody).bankSize();
        int tailSize = heldTail == null ? 0 : PlayerResidentBanks.presentationArt(heldTail).bankSize();
        int powerSize = shieldFrame == null ? 0 : shieldFrame.art().bankSize();
        art = ObjectVisualGraphicsAccess.acquireArt(graphics, this, bodySize + tailSize + powerSize);
        int base = ObjectVisualGraphicsAccess.artBase(art, graphics, this);
        body = detached(heldBody, base);
        if (heldTail != null) tail = detached(heldTail, base + bodySize);
        if (shieldFrame != null) {
            barrier = new PlayerSpriteRenderer(LevelPlayableArtInitializer.shiftToBank(
                    shieldFrame.art(), base + bodySize + tailSize), graphics);
        }
    }

    private PlayerSpriteRenderer detached(PlayerSpriteRenderer held, int base) {
        var source = PlayerResidentBanks.presentationArt(held);
        var renderer = new PlayerSpriteRenderer(LevelPlayableArtInitializer.shiftToBank(source, base), graphics);
        renderer.setRenderContext(held.getRenderContext());
        return renderer;
    }

    int origin() { return origin; }
    int scroll() { return scroll; }
    int floor() { return floor; }
    int top() { return top; }
    int x() { return (int) pose.x() - origin; }
    boolean riding(ObjectInstance solid) { return puppet.riding(solid); }
    ObjectManager contacts() { return puppet.solidObjects(); }
    void stepPlatform(StationaryPlatform platform, boolean visible, boolean held) {
        puppet.stepPlatform(platform, visible, held, scroll);
        pose = puppet.sample();
    }
    void touch(ObjectInstance solid) {
        puppet.touchSolid(solid);
        pose = puppet.sample();
    }
    void retire(ObjectInstance solid) {
        puppet.retireSolid(solid);
        pose = puppet.sample();
    }
    int y() { return (int) pose.y(); }
    void sampleContacts() { pose = puppet.sample(); }
    boolean grounded() { return pose.onGround(); }
    LevelRunway.Strip terrain() { return terrain; }

    void tick(int mask, PlayerSpriteRenderer currentBody) {
        // Some forms replace the mapping sheet as well as the animation scripts.
        // Keep this pose and its private art bank on the same form until the next tick.
        if (heldBody != currentBody) {
            releaseArt();
            heldBody = currentBody;
        }
        puppet.tick((mask & INPUT_LEFT) != 0, (mask & INPUT_RIGHT) != 0,
                (mask & INPUT_DOWN) != 0, (mask & INPUT_JUMP) != 0, frame++);
        pose = puppet.sample();
        // Drive both camera ramps from distance, so waiting or reversing
        // never advances the scene. Keep the whole native room in view
        // while choosing supplies, including the first and last box.
        int target = APPROACH;
        if (!centred) {
            int distance = origin + LOCK_X - entryX;
            int progress = Math.clamp((int) pose.x() - entryX, 0, distance);
            target = progress * APPROACH / distance;
            if (progress == distance) {
                centred = true;
                puppet.setLeftWall(origin);
            }
        } else if (x() > RELEASE_X) {
            int length = WIDTH + entryX - RELEASE_X;
            target += Math.min(length, x() - RELEASE_X) * (returnScroll - APPROACH) / length;
        }
        scroll += Math.clamp(target - scroll, -scrollCap, scrollCap);
    }

    // The live shield and DPLC bank must still be on the final hit's
    // exact tick after hundreds of inputs or draws in the room.
    void followShield(PowerUpObject next) {
        if (next != shield) {
            shield = next;
            power = next instanceof CarriedShieldAnimation elemental ? elemental.detachedPlayback() : null;
            plain = power == null ? ObjectManagerInternalAccess.plainShieldSequence(next) : null;
            acquired = frame;
            if (shieldFrame != null || power != null) releaseArt();
        }
        shieldFrame = power == null ? null : power.step(pose.flipX());
    }

    void draw(LevelManager level, int left, int screenTop) {
        ensureArt();
        int x = left + x(), y = screenTop + (int) pose.y() - top;
        if (shieldFrame != null && shieldFrame.behind()) drawPower(x, y);
        body.drawFrame(pose.mappingFrame(), x, y, pose.flipX(), pose.flipY());
        var appendage = pose.tail();
        if (tail != null && appendage != null) {
            tail.drawFrame(appendage.mappingFrame(), x, y, appendage.flipX(), appendage.flipY());
        }
        if (shieldFrame != null && !shieldFrame.behind()) drawPower(x, y);
        // Obj38_Main (s2.asm:42394-42401) draws the plain shield in front.
        if (plain != null) level.getObjectRenderManager().getShieldRenderer()
                .drawFrameIndex(plain.applyAsInt(frame - acquired), x, y, false, false);
    }

    private void drawPower(int x, int y) {
        barrier.drawFrame(shieldFrame.mappingFrame(), x, y, shieldFrame.hFlip(), shieldFrame.vFlip());
    }

    // Also discard partially constructed renderers after a failed draw.
    // Their pattern IDs may belong to a different owner on the next draw.
    void releaseArt() {
        ObjectVisualGraphicsAccess.releaseArt(art, this);
        art = null;
        body = tail = barrier = null;
    }

    @Override public void close() {
        try { puppet.close(); }
        finally { releaseArt(); }
    }

    private static final class StopTerrain extends DelegatingLevel implements EncodedCollisionLayout {
        private final LevelRunway.Strip strip;
        private final int maxX;
        private final Chunk deck;
        private final ChunkDesc support = new ChunkDesc(CollisionMode.TOP_SOLID.getValue() << 12);

        StopTerrain(Level source, LevelRunway.Strip strip, int maxX, boolean moving) {
            super(source);
            this.strip = strip;
            this.maxX = maxX;
            deck = moving ? platform(source) : null;
        }

        @Override public int getMinX() { return 0; }
        @Override public int getMaxX() { return maxX; }
        @Override public boolean hasEncodedCollisionLayout() { return true; }
        @Override public Chunk getChunk(int index) { return deck == null ? super.getChunk(index) : deck; }

        @Override public ChunkDesc collisionChunkDescAt(byte layer, int x, int y) {
            if (layer != 0) return null;
            if (deck == null) return strip.chunkAt(x, y);
            return Math.floorDiv(y, Chunk.CHUNK_HEIGHT) == strip.recipe().floorY() / Chunk.CHUNK_HEIGHT
                    ? support : null;
        }

        // DEZ3_ScreenEvent (sonic3k.asm:120351-120355) draws the walkway on
        // Plane B. GIANT samples the block at $100 containing the initial
        // $130 centre of Obj_5A7C8 (sonic3k.asm:120682-120688). Its $F0
        // centre minus the $10 radius in loc_5A860 (sonic3k.asm:120737-120742)
        // gives the $E0 deck row in DEZ3_BGDrawArray (sonic3k.asm:120421-120422).
        // Represent that surface only in the probe, with a full ROM profile.
        private static Chunk platform(Level source) {
            for (int i = 0; i < source.getChunkCount(); i++) {
                var chunk = source.getChunk(i);
                if (chunk == null || chunk.getSolidTileIndex() == 0) continue;
                var shape = source.getSolidTile(chunk.getSolidTileIndex());
                if (shape == null || shape.getAngle() != 0 && (shape.getAngle() & 1) == 0) continue;
                boolean flat = true;
                for (int x = 0; x < Chunk.CHUNK_WIDTH; x++) {
                    flat &= shape.getHeightAt((byte) x) == Chunk.CHUNK_HEIGHT;
                }
                if (flat) return chunk;
            }
            throw new IllegalArgumentException("Missing native platform collision profile");
        }
    }
}
