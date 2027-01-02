package com.openggf.game.sonic3k.objects;

import com.openggf.data.RomByteReader;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.LevelMotionAccess;
import com.openggf.level.MotionCut;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.sprites.playable.ObjectControlState;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Optional Angel Island staging of CutsceneKnux_SKIntro (sonic3k.asm:130611-130698).
 * The blast carries Knuckles across the palm to the playable start. The player,
 * birds, EggRobo and terrain share the same view for the entire shot.
 * The flock and effects belong to this one slot. They have no touch response,
 * consume no gameplay RNG and disappear together on a skip or rewind.
 */
public final class AizKnucklesIntroInstance extends AbstractObjectInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    private enum Beat { REST, DROP, FUSE, BLAST, LAND, RECOVER, DEPART }

    // AIZ1 world coordinates. The flat shelf crosses the trunk at $1B48.
    private static final int GROVE_TOP = 0x355;
    private static final int GROVE_FLOOR = 0x3EF;
    private static final int STANDING_RADIUS = 0x13; // Knuckles' standing Y radius
    private static final int REST_X = 0x1B63;
    private static final int BOMB_X = REST_X + 52;
    private static final int ROBO_X = 104;
    private static final int COCONUT_DROP = 60;
    private static final int COCONUT_FALL = 30;
    private static final int COCONUT_HIT = COCONUT_DROP + COCONUT_FALL;
    private static final int REST_TICKS = 3 * 60;
    private static final int FUSE_TICKS = 2 * 60;
    private static final int FLIGHT_TICKS = 57;
    private static final int LAND_DRIFT = 11;
    private static final int ROBO_SPEED = 4;
    private static final int DEPART_TICKS = 30;
    private static final int THREAT_TICKS = 3 * 2 * 8;
    private static final int REST_SCRIPT = 0x668C3;
    private static final int STARTLE_SCRIPT = 0x668C7;
    private static final int RECOVER_SCRIPT = 0x668D0;
    private static final int FUSE_SCRIPT = 0x66905;
    private static final int SPARK_SCRIPT = 0x6690B;
    private static final int EXPLOSION_OFFSETS = 0x639A2;
    private static final int BOMB_PALETTE = 0x66A32;
    private static final int LINE_BYTES = 16 * 2;
    private static final int LINE_COUNT = 4;

    private final PlayerControlOwners owners = new PlayerControlOwners();
    private final int[] perches = new int[FLOCK.length * 2];
    private final S3kRawAnimation.State pose = new S3kRawAnimation.State();
    private final S3kRawAnimation.State fuse = new S3kRawAnimation.State();
    private transient S3kRawAnimation animations;
    private transient RomByteReader reader;
    private Beat beat = Beat.REST;
    private int ticks;
    private int beatTicks;
    private int firstImpact = -1;
    private int blastAt = -1;
    private int vInt;
    private boolean skip;
    private int restY;
    private short playCameraY;
    // Vertical travel in 8.8, relative to the pose anchor.
    private int actorOffsetY;
    private int actorVelocity;
    private int bombY;
    private int bombFloor;
    private int bombVelocity;
    private int fistTicks;
    private int roboY;
    private int roboVelocity;
    private int roboAcceleration;
    private byte[] levelPalette;
    // A contiguous palette keeps the actor on the compact rewind path.
    private byte[] flashTarget;
    private boolean rotationWasDisabled;

    public AizKnucklesIntroInstance(ObjectSpawn spawn) {
        super(spawn, "AIZKnucklesIntro");
    }

    /** One pixel left per flight tick, then the last drift to the standing centre. */
    public static int[] startPosition() {
        return new int[]{REST_X - FLIGHT_TICKS - LAND_DRIFT, GROVE_FLOOR - STANDING_RADIUS};
    }

    public static void start(ObjectManager objects, AbstractPlayableSprite player) {
        var anchor = new ObjectSpawn(player.getCentreX(), player.getCentreY(),
                Sonic3kObjectIds.CUTSCENE_KNUCKLES, 0x30, 0, false, 0);
        var intro = objects.createDynamicObject(() -> new AizKnucklesIntroInstance(anchor));
        if (intro == null) {
            // No free slot. The normal opening card was deferred for this scene.
            startAct(objects.getObjectServices());
            return;
        }
        intro.begin(player);
    }

    private void begin(AbstractPlayableSprite player) {
        loadScripts();
        var camera = services().camera();
        playCameraY = camera.getY();
        camera.setScrollLocked(true);
        camera.setY((short) GROVE_TOP);
        restY = groveGroundAt(REST_X) - 12;
        for (int i = 0; i < FLOCK.length; i++) {
            Bird bird = FLOCK[i];
            int x = REST_X + bird.x;
            perches[2 * i] = groveGroundAt(x) - 8;
            perches[2 * i + 1] = groveGroundAt(x + bird.hop / 3) - 8;
        }
        owners.add(player);
        CutsceneControl.lockInput(player);
        ObjectControlState.nativeBit7FullControl().applyTo(player);
        // Preload the player DPLC while hidden. The actor retires after the
        // player dispatch, so leaving mapping zero here costs a frame on release.
        var idle = player.getAnimationSet().getScript(player.resolveAnimationId(CanonicalAnimation.WAIT));
        if (idle != null && !idle.frames().isEmpty()) player.setMappingFrame(idle.frames().getFirst());
        player.setObjectMappingFrameControl(true);
        player.setHidden(true);
        player.clearLogicalInputState();
        player.clearForcedInputMask();
        camera.setLevelStarted(false);
        services().levelGamestate().pauseTimer();
    }

    private int groveGroundAt(int x) {
        return GROVE_FLOOR + ObjectTerrainUtils.checkFloorDist(
                services().levelManager(), x, GROVE_FLOOR).distance();
    }

    public void requestSkip() { skip = true; }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (owners.isEmpty()) return;
        if (skip || (beat == Beat.DEPART && beatTicks >= DEPART_TICKS)) {
            finish();
            return;
        }
        vInt = vIntRunCount;
        ticks++;
        beatTicks++;
        switch (beat) {
            case REST -> {
                animations.animateNoSst(pose, REST_SCRIPT, () -> {});
                if (beatTicks == COCONUT_HIT) services().playSfx(Sonic3kSfx.SMALL_BUMPERS.id);
                if (beatTicks == REST_TICKS) dropBomb();
            }
            case DROP, FUSE -> {
                if (firstImpact < 0) animations.animateNoSst(pose, REST_SCRIPT, () -> {});
                else animations.animateMultiDelay(pose, () -> {});
                animations.animateNoSst(fuse, FUSE_SCRIPT, () -> {});
                if (beat == Beat.DROP) bounceBomb();
                else if (beatTicks == FUSE_TICKS) detonate();
            }
            case BLAST -> {
                // loc_6358E (sonic3k.asm:130722-130736) accelerates before MoveSprite2.
                actorVelocity += 8;
                actorOffsetY += actorVelocity;
                if (beatTicks == FLIGHT_TICKS) {
                    // Change poses and hand the bomb palette to EggRobo under full white.
                    actorVelocity = 0;
                    pose.mappingFrame = 3;
                    enter(Beat.LAND);
                    revealEggRobo();
                }
            }
            case LAND -> {
                // loc_635C8 (sonic3k.asm:130738-130747) uses light gravity on the way down.
                actorOffsetY += actorVelocity;
                actorVelocity += 0x20;
                if ((actorOffsetY >> 8) > 0) {
                    actorOffsetY = 0;
                    services().playSfx(Sonic3kSfx.THUMP.id);
                    S3kRawAnimation.set(pose, RECOVER_SCRIPT);
                    enter(Beat.RECOVER);
                }
            }
            case RECOVER -> {
                animations.animateMultiDelay(pose, this::depart);
                // Use three of byte_668D0's six fist pumps for the shorter AIZ exit.
                if (pose.mappingFrame >= 9 && ++fistTicks == THREAT_TICKS) depart();
            }
            case DEPART -> {
                // Keep the original rightward exit. Climb clear of the upper edge
                // as well, so a wider picture never extends control lock or clips the ship.
                roboVelocity = Math.max(-0x600, roboVelocity - 0x50);
                roboY += roboVelocity;
                // Settle from the crown to the normal camera height as EggRobo
                // leaves. A half turn eases both ends of the move.
                int descent = 0x100 - TrigLookupTable.cosHex(beatTicks * 0x80 / DEPART_TICKS);
                services().camera().setY((short) (GROVE_TOP + ((playCameraY - GROVE_TOP) * descent >> 9)));
            }
        }
        if (flashTarget != null) advanceFlash();
        if (beat == Beat.LAND || beat == Beat.RECOVER) hover();
    }

    private void enter(Beat next) {
        beat = next;
        beatTicks = 0;
    }

    @Override
    protected void afterRewindRestoreSettled() {
        // Recreated slots can be drawn before the next object pass. Rebind
        // immutable ROM data here without resetting the captured script cursors.
        if (reader == null && !owners.isEmpty()) loadScripts();
    }

    private void loadScripts() {
        try {
            reader = services().romReader();
            animations = S3kRawAnimation.load(reader, REST_SCRIPT, 0x66912 - REST_SCRIPT);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read Knuckles opening scripts", failure);
        }
    }

    private void dropBomb() {
        enter(Beat.DROP);
        levelPalette = S3kPaletteWriteSupport.paletteLineBytes(services().currentLevel().getPalette(1));
        writeLine(1, reader.slice(BOMB_PALETTE, LINE_BYTES));
        // Drop from one screen above the turf. The higher ground on the
        // right should not shorten the fall or advance the fuse and flash.
        int ground = groveGroundAt(BOMB_X);
        bombFloor = ground - 0x10;
        bombY = (ground - 224) << 8;
        fuse.mappingFrame = 1;
        services().playSfx(Sonic3kSfx.MISSILE_THROW.id);
    }

    private void bounceBomb() {
        // loc_637EC (sonic3k.asm:130912-130934): quarter rebound, then a two-second fuse.
        bombY += bombVelocity;
        bombVelocity += SubpixelMotion.S3K_GRAVITY;
        if (bombVelocity < 0 || (bombY >> 8) <= bombFloor) return;
        bombY = (bombFloor << 8) | (bombY & 0xFF);
        bombVelocity = -(bombVelocity >> 2);
        services().playSfx(Sonic3kSfx.FLOOR_THUMP.id);
        if (firstImpact < 0) {
            firstImpact = ticks;
            pose.mappingFrame = 4;
            S3kRawAnimation.set(pose, STARTLE_SCRIPT);
        }
        if (bombVelocity >= -0x100) {
            enter(Beat.FUSE);
            services().fadeOutMusic();
        }
    }

    private void detonate() {
        enter(Beat.BLAST);
        blastAt = ticks;
        actorVelocity = -0x100;
        var registry = services().paletteOwnershipRegistryOrNull();
        if (registry != null) {
            rotationWasDisabled = registry.isPaletteRotationDisabled();
            registry.setPaletteRotationDisabled(true);
        }
        flashTarget = new byte[LINE_COUNT * LINE_BYTES];
        for (int line = 0; line < LINE_COUNT; line++) {
            byte[] colors = S3kPaletteWriteSupport.paletteLineBytes(services().currentLevel().getPalette(line));
            System.arraycopy(colors, 0, flashTarget, line * LINE_BYTES, LINE_BYTES);
        }
        services().playSfx(Sonic3kSfx.MISSILE_EXPLODE.id);
        S3kRuntimeStates.currentAiz(services().zoneRuntimeRegistry()).ifPresent(aiz -> aiz.requestScreenShake(16));
    }

    private void revealEggRobo() {
        // loc_638C4 (sonic3k.asm:130977-130985): EggRobo takes over the bomb's palette line.
        int entry = Sonic3kConstants.PAL_POINTERS_ADDR + 0x1E * Sonic3kConstants.PAL_POINTER_ENTRY_SIZE;
        byte[] robo = reader.slice(reader.readU32BE(entry) & 0xFFFFFF, LINE_BYTES);
        System.arraycopy(robo, 0, flashTarget, LINE_BYTES, LINE_BYTES);
        roboY = (services().camera().getY() - 0x38) << 8;
        services().levelManager().publishPreparedLevelMusic(Sonic3kMusic.BOSS.id);
    }

    // loc_85E64 (sonic3k.asm:180755-180780) brightens all three channels together.
    // Swap the target under cover of white. Keep the zone's own target palette intact.
    private void advanceFlash() {
        int age = ticks - blastAt;
        // Queue the held colours on every frame. The waterfall keeps cycling
        // underneath, including on frames between two steps of the flash.
        if (age < FLIGHT_TICKS) {
            flashStep((age + 7) / 8, true);
        } else {
            int step = (age - FLIGHT_TICKS) / 4;
            if (step < 7) flashStep(step, false);
            else endFlash();
        }
    }

    private void flashStep(int step, boolean rising) {
        for (int line = 0; line < LINE_COUNT; line++) {
            byte[] data = new byte[LINE_BYTES];
            for (int i = 0; i < LINE_BYTES; i += 2) {
                int pos = line * LINE_BYTES + i;
                int word = (flashTarget[pos] & 255) << 8 | (flashTarget[pos + 1] & 255);
                int result = 0;
                for (int shift = 1; shift <= 9; shift += 4) {
                    int channel = (word >> shift) & 7;
                    result |= (rising ? Math.min(7, channel + step) : Math.max(channel, 7 - step)) << shift;
                }
                data[i] = (byte) (result >> 8);
                data[i + 1] = (byte) result;
            }
            writeLine(line, data);
        }
    }

    private void endFlash() {
        for (int line = 0; line < LINE_COUNT; line++) {
            writeLine(line, Arrays.copyOfRange(flashTarget, line * LINE_BYTES, (line + 1) * LINE_BYTES));
        }
        flashTarget = null;
        var registry = services().paletteOwnershipRegistryOrNull();
        if (registry != null) registry.setPaletteRotationDisabled(rotationWasDisabled);
    }

    private void hover() {
        // loc_63A16 (sonic3k.asm:131088-131110): descend, then Swing_Setup1 / Swing_UpAndDown.
        if (roboAcceleration == 0) {
            roboY += 0x100;
            int height = (roboY >> 8) - services().camera().getY();
            if (height > 0x40) {
                roboVelocity = 0xC0;
                roboAcceleration = -0x10;
            }
            return;
        }
        roboVelocity += roboAcceleration;
        if (Math.abs(roboVelocity) >= 0xC0) {
            roboAcceleration = -roboAcceleration;
            roboVelocity += roboAcceleration;
        }
        roboY += roboVelocity;
    }

    private void depart() {
        enter(Beat.DEPART);
        roboVelocity = 0;
        services().fadeOutMusic();
        services().playSfx(Sonic3kSfx.BOSS_ZOOM.id);
    }

    private void writeLine(int index, byte[] line) {
        S3kPaletteWriteSupport.applyLine(services().paletteOwnershipRegistryOrNull(),
                services().currentLevel(), services().graphicsManager(),
                S3kPaletteOwners.AIZ_INTRO_CUTSCENE_KNUCKLES, S3kPaletteOwners.PRIORITY_CUTSCENE_OVERRIDE,
                index, line);
    }

    private void finish() {
        if (flashTarget != null) endFlash();
        if (levelPalette != null) writeLine(1, levelPalette);
        if (beat == Beat.BLAST) {
            S3kRuntimeStates.currentAiz(services().zoneRuntimeRegistry()).ifPresent(aiz -> aiz.requestScreenShake(0));
        }
        releasePlayersForVisualDirection();
        startAct(services());
        ObjectLifetimeOps.expireDynamic(this);
    }

    @Override
    public void releasePlayersForVisualDirection() {
        if (owners.isEmpty()) return;
        var camera = services().camera();
        if (camera.getY() != playCameraY) {
            // Start can skip the pan at any point. Present the gameplay view immediately.
            camera.setY(playCameraY);
            LevelMotionAccess.cut(services().levelManager(), MotionCut.CAMERA);
        }
        camera.setScrollLocked(false);
        for (var player : owners.players()) {
            player.setHidden(false);
            player.setControlLocked(false);
            ObjectControlState.none().applyTo(player);
            player.setObjectMappingFrameControl(false);
            player.clearLogicalInputState();
            player.clearForcedInputMask();
        }
        owners.clear();
    }

    private static void startAct(ObjectServices services) {
        services.camera().setLevelStarted(true);
        services.levelGamestate().setTimerFrames(0);
        services.levelGamestate().resumeTimer();
        services.levelManager().playCurrentLevelMusic();
        // Same in-level title and LoadEnemyArt handoff as loc_61F22 (sonic3k.asm:128800-128807).
        var title = services.titleCardProvider();
        if (title != null) {
            if (title instanceof Sonic3kTitleCardManager card) card.initializeAtPlayableStart(0, 0);
            else title.initializeInLevel(0, 0);
            title.requestInLevelExitAdditionalDispatches(1);
        }
    }

    @Override public boolean isPersistent() { return true; }
    @Override public ObjectVisualFacing.Basis nativeFacing() { return ObjectVisualFacing.Basis.RIGHT; }
    @Override public boolean isHighPriority() { return false; }
    @Override public int getPriorityBucket() { return RenderPriority.fromS3kWord(0x180); }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed() || reader == null) return;
        String art = switch (beat) {
            case REST, DROP, FUSE -> Sonic3kObjectArtKeys.KNUX_INTRO_LAYING;
            case BLAST -> Sonic3kObjectArtKeys.AIZ_KNUCKLES_BLAST;
            case LAND, RECOVER, DEPART -> Sonic3kObjectArtKeys.SK_INTRO_KNUCKLES_GRAB;
        };
        var actor = getRenderer(art);
        if (actor == null) return;
        if (beat == Beat.LAND || beat == Beat.RECOVER || beat == Beat.DEPART) {
            int drift = beat == Beat.LAND ? Math.max(0, LAND_DRIFT - beatTicks) : 0;
            actor.drawFrameIndex(pose.mappingFrame, spawn.x() + drift, spawn.y() + (actorOffsetY >> 8));
            drawEggRobo();
            return;
        }
        if (beat == Beat.BLAST) {
            actor.drawFrameIndex(0, REST_X - beatTicks, restY + (actorOffsetY >> 8));
            drawExplosion(BOMB_X, bombY >> 8);
            return;
        }
        drawFlock();
        if (beat == Beat.REST) {
            drawRest(actor);
        } else {
            actor.drawFrameIndex(pose.mappingFrame, REST_X, restY);
            drawBomb(BOMB_X, bombY >> 8);
        }
    }

    private void drawRest(PatternSpriteRenderer actor) {
        // A false alarm. The coconut goes left. Knuckles checks the right,
        // goes back to sleep and misses the bomb falling there. Use the poses
        // from byte_668C7 (sonic3k.asm:135440-135445) over the running idle loop.
        int sinceHit = beatTicks - COCONUT_HIT;
        int frame = pose.mappingFrame;
        int lift = 0;
        if (sinceHit >= 0 && sinceHit < 64) {
            if (sinceHit < 8) {
                frame = 4;
                lift = sinceHit * (8 - sinceHit) >> 2;
            } else {
                // Eight ticks to sit up, forty looking, eight to lie down.
                frame = sinceHit < 16 || sinceHit >= 56 ? 2 : 3;
            }
        }
        actor.drawFrameIndex(frame, REST_X, restY - lift);

        int age = beatTicks - COCONUT_DROP;
        if (age < 0) return;
        var nut = getRenderer(Sonic3kObjectArtKeys.MONKEY_DUDE);
        if (nut == null) return;
        int fall = Math.min(age, COCONUT_FALL);
        int rebound = age - fall;
        int x = REST_X - 22 + fall / 2 - 4 * rebound;
        // At contact the bottom of the nut meets the top of his head.
        // The rebound clears the ledge even with the left margin visible.
        int y = GROVE_TOP + 29 + (fall * (fall - 1) * SubpixelMotion.S3K_GRAVITY >> 9)
                - 4 * rebound + (rebound * (rebound - 1) * 0x20 >> 9);
        // ObjDat_MonkeyDudeCoconut (sonic3k.asm:183371-183375) uses line 0 and frame 6.
        nut.drawFrameIndex(6, x, y, false, false, 0);
    }

    // Hop origins are relative to the resting pose. Keep the two sides of
    // the flock clear of the palm trunk and the bomb's landing spot.
    private record Bird(int x, int type, int hop, int phase) {}
    private static final Bird[] FLOCK = {
            new Bird(-116, 3, 36, 0), new Bird(-85, 0, 48, 4),
            new Bird(-55, 0, 24, 24), new Bird(28, 3, 36, 6),
            new Bird(-206, 0, 36, 9), new Bird(72, 3, 24, 51)
    };

    private void drawFlock() {
        var animals = getRenderer(ObjectArtKeys.ANIMAL);
        if (animals == null) return;
        for (int i = 0; i < FLOCK.length; i++) {
            Bird bird = FLOCK[i];
            // The bird at his feet hears the drop. The ones beyond the
            // trunk wait for the thump. Take off away from the landing spot.
            int fromBomb = REST_X + bird.x - BOMB_X;
            int alarm = bird.x > 0 ? REST_TICKS : firstImpact;
            int flight = alarm < 0 ? 0 : Math.max(0, ticks - alarm - Math.abs(fromBomb) / 6);
            if (flight > 108) continue;
            int half = bird.hop + 12;
            int phase = (ticks - flight + bird.phase) % (2 * half);
            int hop = Math.min(phase % half, bird.hop);
            int distance = phase < half ? hop : bird.hop - hop;
            int x = REST_X + bird.x + distance / 3;
            int left = perches[2 * i], right = perches[2 * i + 1];
            int floor = left + (right - left) * distance / bird.hop;
            int y = floor - (hop * (bird.hop - hop) * 0x18 >> 9);
            boolean flying = flight > 0;
            int frame = bird.type + (flying ? (ticks + i * 3) / 5 % 2 : hop < bird.hop / 2 ? 0 : 1);
            animals.drawFrameIndex(frame, x + (fromBomb < 0 ? -2 : 2) * flight,
                    y - flight * (9 + i % 3) / 5, flying ? fromBomb < 0 : phase >= half, false);
        }
    }

    private void drawBomb(int x, int y) {
        var bomb = getRenderer(Sonic3kObjectArtKeys.SK_INTRO_BOMB);
        if (bomb == null) return;
        bomb.drawFrameIndex(0, x, y);
        // Let the falling silhouette read as a coconut until the first bounce.
        if (firstImpact < 0) return;
        // ChildObjDat_6665C (sonic3k.asm:135147-135150), loc_638EC (sonic3k.asm:130994-131005).
        bomb.drawFrameIndex(fuse.mappingFrame, x, y - 0x14);
        int delay = reader.readU8(SPARK_SCRIPT) + 1;
        for (int age = vInt & 7; age < 4 * delay; age += 8) {
            int frame = reader.readU8(SPARK_SCRIPT + 2 + age / delay);
            int dx = ((vInt - age) & 8) == 0 ? age / 4 : -age / 4;
            bomb.drawFrameIndex(frame, x + dx, y - 0x14 - age);
        }
    }

    private void drawExplosion(int bombX, int bombY) {
        // loc_6395C (sonic3k.asm:131026-131066) staggers the ten bursts by one tick each.
        if (beatTicks < 5) {
            var bomb = getRenderer(Sonic3kObjectArtKeys.SK_INTRO_BOMB);
            if (bomb != null) bomb.drawFrameIndex(0, bombX, bombY);
        }
        var explosions = getRenderer(ObjectArtKeys.BOSS_EXPLOSION);
        if (explosions == null) return;
        for (int burst = 0; burst < 10 && burst <= beatTicks; burst++) {
            int age = beatTicks - burst;
            int offset = EXPLOSION_OFFSETS + burst * 2;
            // Six frame/delay pairs before the callback in AniRaw_BossExplosion.
            for (int frame = 0; frame < 6; frame++) {
                int p = Sonic3kConstants.ANI_RAW_BOSS_EXPLOSION_ADDR + 2 + frame * 2;
                age -= reader.readU8(p + 1) + 1;
                if (age >= 0) continue;
                int x = bombX + (byte) reader.readU8(offset);
                int y = bombY + (byte) reader.readU8(offset + 1);
                explosions.drawFrameIndexForcedPriority(reader.readU8(p), x, y, false, false, -1, true);
                break;
            }
        }
    }

    private void drawEggRobo() {
        var robo = getRenderer(Sonic3kObjectArtKeys.SSZ_EGG_ROBO);
        if (robo == null) return;
        int x = spawn.x() + ROBO_X + (beat == Beat.DEPART ? ROBO_SPEED * beatTicks : 0);
        int y = roboY >> 8;
        int legs = roboVelocity < 0 ? 6 : roboVelocity < 0x20 ? 5 : 4;
        robo.drawFrameIndexForcedPriority(legs, x - 0xC, y + 0x1C, false, false, -1, true);
        robo.drawFrameIndexForcedPriority((vInt & 1) == 0 ? 1 : 3, x, y, false, false, -1, true);
        robo.drawFrameIndexForcedPriority(2, x - 0x1C, y - 4, false, false, -1, true);
    }
}
