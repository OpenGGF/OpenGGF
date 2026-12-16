package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.camera.Camera;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.RespawnState;
import com.openggf.game.save.SaveReason;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import java.io.IOException;
import java.util.List;

/**
 * Generic {@code Obj_CutsceneKnuckles} subtype $20 for the MHZ2 press sequence.
 *
 * <p>ROM reference: {@code CutsceneKnux_MHZ2}. This object locks the camera at
 * X=$3D0, takes player control, runs the press animation timing, and lifts the
 * players through the leaf-blower handoff.
 */
public final class CutsceneKnucklesMhz2Instance extends AbstractObjectInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // This native cutscene actor keeps the unmirrored Knuckles direction; motion and reaction poses do not turn its logical facing.
        return ObjectVisualFacing.Basis.RIGHT;
    }


    private final PlayerControlOwners directedControlPlayers =
            new PlayerControlOwners();

    private static final int ROUTINE_INIT = 0x00;
    private static final int ROUTINE_CAMERA_LOCK = 0x02;
    private static final int ROUTINE_WAIT_GROUNDED = 0x04;
    private static final int ROUTINE_PRESS = 0x06;
    private static final int ROUTINE_LAUNCH_PLAYERS = 0x08;

    private static final int CAMERA_LOCK_X = 0x03D0;
    private static final int CAMERA_TRIGGER_MIN_Y = 0x0648;
    private static final int CAMERA_TRIGGER_MAX_Y = 0x0848;
    private static final int CAMERA_TRIGGER_MIN_X = 0x02D0;
    private static final int CAMERA_TRIGGER_MAX_X = 0x04D0;
    private static final int WAIT_GROUNDED_TIMER = 60 - 1;
    private static final int PRESS_START_ACCEL = 0x10;
    private static final int PLAYER_LAUNCH_Y_VEL = -0x1000;
    private static final int LIGHT_GRAVITY = 0x20;
    private static final com.openggf.game.sonic3k.constants.Sonic3kAnimationIds PRESS_START_ANIMATION =
            com.openggf.game.sonic3k.constants.Sonic3kAnimationIds.WAIT;
    private static final com.openggf.game.sonic3k.constants.Sonic3kAnimationIds PRESSED_ANIMATION =
            com.openggf.game.sonic3k.constants.Sonic3kAnimationIds.HANG2;
    private static final com.openggf.game.sonic3k.constants.Sonic3kAnimationIds LIFT_ANIMATION =
            com.openggf.game.sonic3k.constants.Sonic3kAnimationIds.FLOAT2;
    private static final int POST_CUTSCENE_CHECKPOINT_INDEX = 7;
    private static final int POST_CUTSCENE_RESTART_X = 0x052A;
    private static final int POST_CUTSCENE_RESTART_Y = 0x05AC;
    private static final int INITIAL_MAPPING_FRAME = 3;
    private static final int KNUCKLES_ROUTE_SWITCH_CHILD_X_OFFSET = -8;
    private static final int SWITCH_CHILD_PRIORITY = 6;
    private static final int SWITCH_CHILD_KNUCKLES_ROUTE_PALETTE = 0;
    private static final int LEAF_CAMERA_Y_OFFSET = 0x00E8;
    private static final int LEAF_DELETE_CAMERA_Y_OFFSET = -8;
    private static final int RAW_CALLBACK_END = 0xF4;
    private static final int[] PRESS_ANIMATION_SCRIPT = {
            3, 0x07,
            3, 0x1F,
            0, 0x07,
            1, 0x1F,
            2, 0x07,
            1, 0x7F,
            2, 0x07,
            1, 0x1F,
            2, 0x07,
            1, 0x0F,
            2, 0x07,
            1, 0x0B,
            2, 0x07,
            1, 0x07,
            2, 0x07,
            1, 0x07,
            2, 0x07,
            RAW_CALLBACK_END
    };

    private int routine = ROUTINE_INIT;
    private int timer;
    private int leafSpawnPeriod;
    private int leafSpawnTimer;
    private int leafStrength;
    private int animFrame;
    private int animFrameTimer;
    private int mappingFrame = INITIAL_MAPPING_FRAME;
    private boolean initialized;
    private boolean liftChildrenSpawned;
    private boolean pressPresentationStarted;
    private boolean wasOnScreen;
    private byte[] savedPaletteLine2;
    private boolean switchChildSpawned;
    private boolean deleteOnNextDispatch;

    public CutsceneKnucklesMhz2Instance(ObjectSpawn spawn) {
        super(spawn, "CutsceneKnuxMHZ2");
    }

    @Override
    public int getX() {
        return getSpawn().x();
    }

    @Override
    public int getY() {
        return getSpawn().y();
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public boolean isHighPriority() {
        // ObjSlot_CutsceneKnux_MHZ2 art make_art_tile(ArtTile_CutsceneKnux,1,1) sets bit 15
        // (sonic3k.asm:134860).
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (deleteOnNextDispatch) {
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }
        if (!initialized && isKnucklesPlayer()) {
            spawnSwitchChildOnce();
            // loc_6311A calls Go_Delete_Sprite. Child init can still
            // read this slot until its next dispatch (sonic3k.asm:130344-130347,179227-179230).
            deleteOnNextDispatch = true;
            return;
        }
        if (!initialized && lastStarPostHitAtOrPastCutscene()) {
            setDestroyed(true);
            return;
        }
        if (!initialized && !cameraIsInsideRomTriggerRange()) {
            // CutsceneKnux_MHZ2 -> Check_CameraInRange -> loc_85C74 calls
            // Delete_Sprite_If_Not_In_Range, not unconditional deletion. The
            // placement window admits this actor before word_630D0's rectangle;
            // retain its original SST slot while waiting for camera admission.
            // Use the shared viewport-aware coarse range: native remains $280,
            // while widescreen extends only the visible part of the load window.
            coarseXCullViewport(getX());
            return;
        }

        switch (routine) {
            case ROUTINE_INIT -> routineInit();
            case ROUTINE_CAMERA_LOCK -> routineCameraLock(playerEntity);
            case ROUTINE_WAIT_GROUNDED -> routineWaitGrounded(playerEntity);
            case ROUTINE_PRESS -> routinePress(vIntRunCount);
            case ROUTINE_LAUNCH_PLAYERS -> routineLaunchPlayers();
            default -> routine = ROUTINE_CAMERA_LOCK;
        }
        // ROM BuildSprites sets render_flags bit 7 after object execution. Keep
        // that previous-pass visibility even in headless/rewind runs. ObjSlot
        // uses width $18; the default BuildSprites Y extent is $20.
        Camera camera = services().camera();
        wasOnScreen = camera == null || (getX() + 0x18 >= camera.getX()
                && getX() - 0x18 < camera.getX() + camera.getWidth()
                && getY() + 0x20 >= camera.getY()
                && getY() - 0x20 < camera.getY() + camera.getHeight());
    }

    private void routineInit() {
        initialized = true;
        // loc_63134 calls sub_65DD6 before creating the switch child.
        spawnFreeChild(() -> SongFadeTransitionInstance.transitionTo(Sonic3kMusic.KNUCKLES.id));
        snapshotPaletteLine2();
        AizIntroArtLoader.applyKnucklesPalette(services());
        spawnSwitchChildOnce();
        setLeafBlowerCutsceneFlag(true);
        routine = ROUTINE_CAMERA_LOCK;
        Camera camera = services().camera();
        if (camera != null) {
            camera.setMinX((short) Math.min(camera.getX(),
                    NativeViewportFraming.visibleLeft(CAMERA_LOCK_X, camera.getWidth())));
        }
    }

    // loc_62422 copies Target_palette_line_2 back to Normal_palette_line_2.
    // This object has no separate target-CRAM buffer: retain the level line before
    // Pal_CutsceneKnux replaces it, and capture that copy for mid-cutscene rewind.
    private void snapshotPaletteLine2() {
        Level level = services().currentLevel();
        if (level == null || level.getPaletteCount() <= 1) {
            return;
        }
        Palette palette = level.getPalette(1);
        savedPaletteLine2 = new byte[Palette.PALETTE_SIZE * 3];
        for (int i = 0; i < Palette.PALETTE_SIZE; i++) {
            Palette.Color color = palette.getColor(i);
            savedPaletteLine2[i * 3] = color.r;
            savedPaletteLine2[i * 3 + 1] = color.g;
            savedPaletteLine2[i * 3 + 2] = color.b;
        }
    }

    private void restorePaletteLine2Snapshot() {
        Level level = services().currentLevel();
        if (level == null || level.getPaletteCount() <= 1
                || savedPaletteLine2 == null || savedPaletteLine2.length != Palette.PALETTE_SIZE * 3) {
            return;
        }
        Palette restored = new Palette();
        for (int i = 0; i < Palette.PALETTE_SIZE; i++) {
            restored.setColor(i, new Palette.Color(
                    savedPaletteLine2[i * 3],
                    savedPaletteLine2[i * 3 + 1],
                    savedPaletteLine2[i * 3 + 2]));
        }
        S3kPaletteWriteSupport.applyPaletteLine(
                services().paletteOwnershipRegistryOrNull(),
                level,
                services().graphicsManager(),
                S3kPaletteOwners.MHZ2_CUTSCENE_RESTORE,
                S3kPaletteOwners.PRIORITY_CUTSCENE_OVERRIDE,
                1,
                restored,
                true);
    }

    private void spawnSwitchChildOnce() {
        if (switchChildSpawned) {
            return;
        }
        switchChildSpawned = true;
        // Both loc_6311A and loc_63134 use CreateChild1_Normal, which
        // searches forward and dispatches the switch in this object pass
        // (sonic3k.asm:130344-130365,177015-177023).
        spawnChild(() -> new Mhz2KnucklesRouteSwitchChild(this));
    }

    private void routineCameraLock(PlayableEntity playerEntity) {
        Camera camera = services().camera();
        if (camera == null) {
            enterWaitGrounded();
            lockPlayer(playerEntity);
            return;
        }
        int cameraX = nativeCameraX(camera);
        if (cameraX < CAMERA_LOCK_X) {
            camera.setMinX(camera.getX());
            return;
        }
        camera.setMinX((short) NativeViewportFraming.visibleLeft(CAMERA_LOCK_X, camera.getWidth()));
        enterWaitGrounded();
        lockPlayer(playerEntity);
    }

    private void enterWaitGrounded() {
        routine = ROUTINE_WAIT_GROUNDED;
        timer = WAIT_GROUNDED_TIMER;
        lockPlayers();
    }

    private void routineWaitGrounded(PlayableEntity playerEntity) {
        lockPlayer(playerEntity);
        if (timer-- < 0 || playersAreGrounded(playerEntity)) {
            routine = ROUTINE_PRESS;
            leafSpawnPeriod = PRESS_START_ACCEL;
            leafSpawnTimer = 0;
            leafStrength = 1;
            animFrame = 0;
            animFrameTimer = 0;
            mappingFrame = INITIAL_MAPPING_FRAME;
            lockPlayers();
            enterNativePlayerPressControl();
        }
    }

    private void routinePress(int frameCounter) {
        updateNativePlayerPressPresentation(frameCounter);
        if (animFrame >= 8) {
            services().playSfx(Sonic3kSfx.LEAF_BLOWER.id);
            updateLeafSpawnTimer();
        }

        int animateResult = animateRawNoSstMultiDelay();
        if (animateResult == 0) {
            return;
        }
        if (animateResult < 0) {
            routine = ROUTINE_LAUNCH_PLAYERS;
            // Animate_RawNoSSTMultiDelay invokes loc_63280 as its $F4
            // callback before returning, so AllocateObject and loc_6338E take
            // effect on this same object dispatch.
            routineLaunchPlayers();
            return;
        }
        if (animFrame == 0x0C) {
            setPressedNativePlayerAnimation();
        }
        if (mappingFrame == 2) {
            leafStrength = (leafStrength + 1) & 0xFF;
            leafSpawnPeriod = Math.max(0, leafSpawnPeriod - 4);
            services().playSfx(Sonic3kSfx.SWITCH.id);
        }
    }

    /**
     * Mirrors {@code sub_65E62/sub_65E72}. Before raw frame $0C the ROM
     * continually requests animation 5. From frame $0C onward it writes
     * object_control=$83 and directly alternates the character-specific raw
     * mappings from {@code RawAni_65EB0}; {@code loc_63238} may then publish
     * animation $14 for the single dispatch on which frame $0C is reached.
     */
    private void updateNativePlayerPressPresentation(int frameCounter) {
        List<AbstractPlayableSprite> participants = players();
        if (!pressPresentationStarted) {
            pressPresentationStarted = true;
            // The first Animate_Sonic/Animate_Tails pass after sub_6320E sees
            // anim != prev_anim and clears Status_Push.
            for (AbstractPlayableSprite player : participants) {
                player.setPushing(false);
            }
        }
        if (animFrame < 0x0C) {
            for (AbstractPlayableSprite player : participants) {
                player.setAnimationId(PRESS_START_ANIMATION);
            }
            return;
        }

        boolean alternate = (frameCounter & 0x02) != 0;
        for (AbstractPlayableSprite player : participants) {
            directedControlPlayers.add(player);
            ObjectControlState.nativeBit7FullControl().applyTo(player);
            // sub_65E72 bsets render_flags bit 1 alongside the raw $B4/$A7
            // mapping selection, turning these into the floor-grab poses.
            player.setRenderFlips(player.getRenderHFlip(), true);
            player.setObjectMappingFrameControl(true);
            player.setAnimationId(0);
            // loc_65E9E adds character_id, not the Player_1/Player_2 slot,
            // to RawAni_65EB0 ($B4,$A7,$B5,$A8). Slot-based selection happened
            // to suit Sonic + Tails, but gave solo Tails Sonic's floor-grab pose.
            int baseMapping = com.openggf.game.CharacterKey.TAILS.equals(player.characterKey())
                    ? 0xA7 : 0xB4;
            player.setMappingFrame(baseMapping + (alternate ? 1 : 0));
        }
    }

    private void updateLeafSpawnTimer() {
        leafSpawnTimer--;
        if (leafSpawnTimer >= 0) {
            return;
        }
        leafSpawnTimer = leafSpawnPeriod;
        spawnFreeChild(() -> new Mhz2KnucklesLeafParticle(buildLeafParticleSpec()));
    }

    private LeafParticleSpec buildLeafParticleSpec() {
        Camera camera = services().camera();
        // loc_63324 uses Camera_X_pos_copy plus one folded random word in
        // the native 320px span. Center that same span in widescreen instead of
        // shifting every leaf to the left margin; do not add particles/RNG calls.
        int cameraX = camera != null ? nativeCameraX(camera) : 0;
        int cameraY = camera != null ? camera.getY() & 0xFFFF : 0;
        int randomX = services().rng() != null ? services().rng().nextWord() & 0x01FF : 0;
        if (randomX >= 0x0140) {
            randomX = (randomX & 0x003F) << 2;
        }
        return new LeafParticleSpec(
                cameraX + randomX,
                cameraY + LEAF_CAMERA_Y_OFFSET,
                -((leafStrength & 0xFF) << 1)
        );
    }

    private int animateRawNoSstMultiDelay() {
        animFrameTimer--;
        if (animFrameTimer >= 0) {
            return 0;
        }

        animFrame += 2;
        int command = PRESS_ANIMATION_SCRIPT[animFrame] & 0xFF;
        if (command == RAW_CALLBACK_END) {
            animFrame = 0;
            animFrameTimer = 0;
            return -1;
        }
        mappingFrame = command;
        animFrameTimer = PRESS_ANIMATION_SCRIPT[animFrame + 1] & 0xFF;
        return 1;
    }

    private void routineLaunchPlayers() {
        // loc_63280 (sonic3k.asm:130477-130488) reserves the carriers.
        // loc_6338E (:130565-130582) publishes the pose on their first dispatch.
        if (!liftChildrenSpawned) {
            liftChildrenSpawned = true;
            List<AbstractPlayableSprite> participants = players();
            for (int i = 0; i < participants.size(); i++) {
                AbstractPlayableSprite player = participants.get(i);
                if (i == 0 || playerTwoRenderFlagsOnScreenForLift(player)) {
                    Mhz2KnucklesLiftChild child = spawnFreeChild(
                            () -> new Mhz2KnucklesLiftChild(player));
                    if (child != null && !child.isDestroyed()) directedControlPlayers.remove(player);
                }
            }
        }
        // loc_632AE -> loc_62422 retires the press actor once its previous
        // render_flags bit 7 clears. The independent carriers keep lifting P1/P2;
        // only those carriers continue the blower sound (loc_633D6).
        if (!wasOnScreen) {
            restorePaletteLine2Snapshot();
            // The ROM reloads PLC_Monitors over shared VRAM here. Our monitor
            // renderer owns a separate ROM-backed sheet, unaffected by press DPLC.
            spawnFreeChild(() -> SongFadeTransitionInstance.createNativeLevelMusicFade(Sonic3kMusic.MHZ2.id));
            // loc_62422 tail-calls Go_Delete_Sprite. The parent still owns its
            // SST with status bit 7 set until its next dispatch
            // (sonic3k.asm:129218-129235, 179227-179230).
            deleteOnNextDispatch = true;
            return;
        }
        updateLeafSpawnTimer();
    }

    @Override
    public void releasePlayersForVisualDirection() {
        for (AbstractPlayableSprite player : directedControlPlayers.players())
            Mhz2KnucklesLiftChild.releasePlayerControl(player);
        directedControlPlayers.clear();
    }

    private void lockPlayers() {
        for (AbstractPlayableSprite player : players()) {
            lockPlayer(player);
        }
    }

    private void lockPlayer(PlayableEntity entity) {
        if (entity instanceof AbstractPlayableSprite player) {
            directedControlPlayers.add(player);
            player.setControlLocked(true);
            if (player.getCpuController() != null) {
                // loc_63182 writes Ctrl_2_locked=$FF and clears
                // Ctrl_2_logical. The signed byte skips Tails_CPU_Control;
                // the ordinary per-sprite movement lock alone would still let
                // the engine CPU replay delayed leader input.
                player.getCpuController().setController2SignedLocked(true);
                player.getCpuController().clearController2LogicalLatch();
            }
            player.clearLogicalInputState();
            player.clearForcedInputMask();
        }
    }

    private void setNativePlayerAnimation(com.openggf.game.sonic3k.constants.Sonic3kAnimationIds animationId) {
        for (AbstractPlayableSprite player : players()) {
            player.setAnimationId(animationId);
        }
    }

    private void setPressedNativePlayerAnimation() {
        List<AbstractPlayableSprite> participants = players();
        if (participants.isEmpty()) {
            return;
        }
        participants.get(0).setAnimationId(PRESSED_ANIMATION);
        if (participants.size() > 1 && playerTwoRenderFlagsOnScreenForLift(participants.get(1))) {
            participants.get(1).setAnimationId(PRESSED_ANIMATION);
        }
    }

    private void enterNativePlayerPressControl() {
        for (AbstractPlayableSprite player : players()) {
            directedControlPlayers.add(player);
            ObjectControlState.nativeBit7FullControl().applyTo(player);
            player.setAnimationId(PRESS_START_ANIMATION);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
            player.setGSpeed((short) 0);
        }
    }

    private boolean playersAreGrounded(PlayableEntity playerEntity) {
        boolean p1Grounded = !(playerEntity instanceof AbstractPlayableSprite p1) || !p1.getAir();
        PlayableEntity nativeP2 = services().playerQuery().nativeP2OrNull();
        AbstractPlayableSprite p2 = nativeP2 instanceof AbstractPlayableSprite sprite ? sprite : null;
        boolean p2Grounded = p2 == null || !playerTwoRenderFlagsOnScreenForLift(p2) || !p2.getAir();
        return p1Grounded && p2Grounded;
    }

    private List<AbstractPlayableSprite> players() {
        ObjectPlayerQuery query = services().playerQuery();
        return query.playersFor(ObjectPlayerParticipationPolicy.NATIVE_P1_P2).stream()
                .filter(AbstractPlayableSprite.class::isInstance)
                .map(AbstractPlayableSprite.class::cast)
                .toList();
    }

    private static boolean playerTwoRenderFlagsOnScreenForLift(AbstractPlayableSprite player) {
        return !player.hasRenderFlagOnScreenState() || player.isRenderFlagOnScreen();
    }

    private boolean isKnucklesPlayer() {
        return S3kRuntimeStates.resolvePlayerCharacter(
                services().zoneRuntimeRegistry(),
                services().configuration()) == PlayerCharacter.KNUCKLES;
    }

    private void setLeafBlowerCutsceneFlag(boolean active) {
        if (services().zoneRuntimeState() instanceof MhzZoneRuntimeState state) {
            state.setLeafBlowerCutsceneFlag(active);
        }
    }

    private boolean lastStarPostHitAtOrPastCutscene() {
        RespawnState checkpointState = services().checkpointState();
        return checkpointState != null
                && checkpointState.getLastCheckpointIndex() >= POST_CUTSCENE_CHECKPOINT_INDEX;
    }

    private boolean cameraIsInsideRomTriggerRange() {
        Camera camera = services().camera();
        if (camera == null) {
            return true;
        }
        int cameraX = nativeCameraX(camera);
        int cameraY = camera.getY() & 0xFFFF;
        return cameraY >= CAMERA_TRIGGER_MIN_Y
                && cameraY <= CAMERA_TRIGGER_MAX_Y
                && cameraX >= CAMERA_TRIGGER_MIN_X
                && cameraX <= CAMERA_TRIGGER_MAX_X;
    }

    private static int nativeCameraX(Camera camera) {
        // word_630D0 and loc_63170 use the original 320px camera origin.
        // A wider view follows Sonic with a farther-left origin; testing that
        // display coordinate can leave him at the wall before the lock triggers.
        // Recover the native origin for admission and project only the displayed
        // minimum back to widescreen. The ROM thresholds and lift timing remain.
        return NativeViewportFraming.nativeLeft(camera.getX(), camera.getWidth()) & 0xFFFF;
    }

    int getRoutineForTest() {
        return routine;
    }

    // ObjSlot_CutsceneKnux_MHZ2 priority $180, written by SetUp_ObjAttributesSlotted
    // (sonic3k.asm:134864, 178977).
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x180);

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (deleteOnNextDispatch) return;
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MHZ2_CUTSCENE_KNUCKLES_PRESS);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        renderer.drawFrameIndex(mappingFrame, getX(), getY(), false, false);
    }

    private record LeafParticleSpec(int x, int y, int yVelocity) {
    }

    private static final class Mhz2KnucklesLeafParticle extends AbstractObjectInstance
            implements SpawnRewindRecreatable {
        private int x;
        private int y;
        private int yVelocity;

        private Mhz2KnucklesLeafParticle(LeafParticleSpec spec) {
            super(new ObjectSpawn(spec.x(), spec.y(), Sonic3kObjectIds.CUTSCENE_KNUCKLES, 0x20, 0,
                    false, spec.yVelocity()),
                    "MHZ2KnucklesLeaf");
            this.x = spec.x();
            this.y = spec.y();
            this.yVelocity = spec.yVelocity();
        }

        private Mhz2KnucklesLeafParticle(ObjectSpawn spawn) {
            super(spawn, "MHZ2KnucklesLeaf");
            this.x = spawn.x();
            this.y = spawn.y();
            this.yVelocity = (short) spawn.rawYWord();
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
        public int getOnScreenHalfWidth() {
            return 4;
        }

        @Override
        public int getOnScreenHalfHeight() {
            return 4;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            y += yVelocity;
            Camera camera = services().camera();
            int deleteY = (camera != null ? camera.getY() : 0) + LEAF_DELETE_CAMERA_Y_OFFSET;
            if (y <= deleteY) {
                setDestroyed(true);
            }
        }

        // loc_63324 ObjDat3_6646E priority word 0 (sonic3k.asm:134928): display list 0 is the
        // ROM value.
        private static final int PRIORITY_BUCKET = RenderPriority.bucket(0);

        @Override
        public int getPriorityBucket() {
            return PRIORITY_BUCKET;
        }

        @Override
        public boolean isHighPriority() {
            // ObjDat3_6646E art make_art_tile(ArtTile_MHZMisc+$21,3,1) sets bit 15 (sonic3k.asm:134927).
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MHZ2_CUTSCENE_KNUCKLES_LEAVES);
            if (renderer == null || !renderer.isReady()) {
                return;
            }
            renderer.drawFrameIndex(0, x, y, false, false);
        }
    }

    // loc_6338E stores only the player slot, so a restore rebuilds the carrier from its own
    // captured spawn (the player's position at allocation) and its captured player reference.
    // Knuckles may already have retired while this carrier is in flight; no live parent is
    // needed. The probe instance a restore constructs has a placeholder spawn, so the spawn
    // must come from the restore context, never from getSpawn().
    private static final class Mhz2KnucklesLiftChild extends AbstractObjectInstance
            implements SpawnRewindRecreatable {
        private AbstractPlayableSprite player;
        private boolean initialized;
        private int carrierYFixed;
        private int carrierYVelocity;

        private Mhz2KnucklesLiftChild(AbstractPlayableSprite player) {
            super(new ObjectSpawn(player.getCentreX() & 0xFFFF, player.getCentreY() & 0xFFFF,
                    Sonic3kObjectIds.CUTSCENE_KNUCKLES, 0x20, 0, false, 0),
                    "MHZ2KnucklesLift");
            this.player = player;
        }

        private Mhz2KnucklesLiftChild(ObjectSpawn spawn) {
            super(spawn, "MHZ2KnucklesLift");
        }

        @Override
        public void releasePlayersForVisualDirection() {
            if (player != null) releasePlayerControl(player);
            player = null;
        }

        @Override
        public int getX() {
            return player != null ? player.getCentreX() & 0xFFFF : getSpawn().x();
        }

        @Override
        public int getY() {
            return player != null ? player.getCentreY() & 0xFFFF : getSpawn().y();
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            if (player == null) {
                setDestroyed(true);
                return;
            }
            if (!initialized) {
                initializeLaunch(services().camera());
                return;
            }
            services().playSfx(Sonic3kSfx.LEAF_BLOWER.id);
            carrierYFixed += carrierYVelocity << 8;
            carrierYVelocity = (short) (carrierYVelocity + LIGHT_GRAVITY);
            NativePositionOps.writeYPosPreserveSubpixel(player, carrierYFixed >> 16);
            // loc_633D6 copies the carrier position, not its velocity, to P1/P2.
            // The player's own y_vel remains the zero established by press control.
            if ((short) carrierYVelocity >= 0) {
                releasePlayerAfterLift(player);
                player = null;
                setDestroyed(true); // native Delete_Current_Sprite on the release pass
                return;
            }
            Camera camera = services().camera();
            if (camera != null) {
                camera.requestFastVerticalScroll();
            }
        }

        private static void releasePlayerControl(AbstractPlayableSprite player) {
            ObjectControlState.none().applyTo(player);
            player.setObjectMappingFrameControl(false);
            // loc_633D6 clears art_tile bit 15 when the carrier releases P1/P2.
            player.setHighPriority(false);
            player.setControlLocked(false);
            if (player.getCpuController() != null) {
                // loc_633D6 clears Ctrl_2_locked and Ctrl_2_logical when the
                // lift arc finishes.
                player.getCpuController().setController2SignedLocked(false);
                player.getCpuController().clearController2LogicalLatch();
            }
            player.clearLogicalInputState();
            player.clearForcedInputMask();
        }

        private void releasePlayerAfterLift(AbstractPlayableSprite player) {
            releasePlayerControl(player);
            player.setAnimationId(0);
            player.setGSpeed((short) 0x10);
            if (services().zoneRuntimeState() instanceof MhzZoneRuntimeState state) {
                state.setLeafBlowerCutsceneFlag(false);
            }
            savePostCutsceneRestartPoint();
        }

        private void savePostCutsceneRestartPoint() {
            RespawnState checkpointState = services().checkpointState();
            if (checkpointState == null) {
                return;
            }
            Camera camera = services().camera();
            int cameraX = camera != null ? camera.getX() & 0xFFFF : 0;
            int cameraY = camera != null ? camera.getY() & 0xFFFF : 0;
            checkpointState.restoreFromSaved(POST_CUTSCENE_RESTART_X, POST_CUTSCENE_RESTART_Y,
                    cameraX, cameraY, POST_CUTSCENE_CHECKPOINT_INDEX);
            services().requestSessionSave(SaveReason.PROGRESSION_SAVE);
        }


        private void initializeLaunch(Camera camera) {
            if (initialized || player == null) {
                return;
            }
            initialized = true;
            carrierYFixed = (player.getCentreY() & 0xFFFF) << 16;
            carrierYVelocity = PLAYER_LAUNCH_Y_VEL;
            player.setControlLocked(true);
            ObjectControlState.nativeBit7FullControl().applyTo(player);
            player.setObjectMappingFrameControl(false);
            player.setAnimationId(LIFT_ANIMATION);
            // loc_6339C clears render_flags bit 1 and sets bit 7 of the high
            // art_tile byte: the lifted player passes in front of solid terrain.
            player.setRenderFlips(player.getRenderHFlip(), false);
            player.setHighPriority(true);
            if (camera != null) {
                camera.requestFastVerticalScroll();
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // ROM loc_6338E/loc_633D6 is an invisible carrier that writes the player position.
        }
    }

    private static final class Mhz2KnucklesRouteSwitchChild extends AbstractObjectInstance
            implements RewindRecreatable {
        private CutsceneKnucklesMhz2Instance parent;
        private boolean initialized;
        // Non-final so the generic rewind field capturer can reapply the captured
        // value after the recreate hook rebuilds this child (the ctor recomputes it from
        // the parent, but the capturer restores the exact captured value).
        private boolean knucklesRoute;

        private Mhz2KnucklesRouteSwitchChild(CutsceneKnucklesMhz2Instance parent) {
            this(new ObjectSpawn(parent.getX() + KNUCKLES_ROUTE_SWITCH_CHILD_X_OFFSET, parent.getY(),
                    Sonic3kObjectIds.CUTSCENE_KNUCKLES, 0x20, 0, false, 0));
            this.knucklesRoute = parent.isKnucklesPlayer();
            if (knucklesRoute) {
                // loc_632CA switches to Sprite_OnScreen_Test: own position and
                // frame0 survive loc_6311A's parent erasure. Copy respawn_addr
                // once rather than retaining authority through that deleted SST.
                setRespawnStateIndex(parent.getRespawnStateIndex());
            } else {
                // loc_63308/Child_Draw_Sprite retain an exact live parent relation.
                this.parent = parent;
            }
        }

        private Mhz2KnucklesRouteSwitchChild(ObjectSpawn spawn) {
            // Pure phase-one shell. Exact parent/scalars hydrate only after all
            // owners exist; no nearest-parent lookup, gameplay init or allocation.
            super(spawn, "MHZ2KnucklesRouteSwitch");
        }

        @Override
        public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
            return new Mhz2KnucklesRouteSwitchChild(ctx.spawn());
        }

        @Override
        public int getX() {
            return parent != null ? parent.getX() + KNUCKLES_ROUTE_SWITCH_CHILD_X_OFFSET : getSpawn().x();
        }

        @Override
        public int getY() {
            return parent != null ? parent.getY() : getSpawn().y();
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public boolean isHighPriority() {
            return true;
        }

        @Override
        public int getPriorityBucket() {
            return RenderPriority.clamp(SWITCH_CHILD_PRIORITY);
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            if (!initialized) {
                // loc_632CA / loc_632F8 (sonic3k.asm:130502-130516) submit on
                // this child's init pass, then return to the object walk.
                try {
                    if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                            Sonic3kConstants.ART_KOSM_MHZ_KNUX_SWITCH_ADDR,
                            Sonic3kConstants.ART_TILE_MHZ_KNUX_SWITCH * 32)) {
                        throw new IllegalStateException("MHZ leaf-blower switch art was rejected");
                    }
                } catch (IOException ex) {
                    throw new IllegalStateException("Unable to submit MHZ leaf-blower switch art", ex);
                }
                initialized = true;
                return;
            }
            if (!knucklesRoute && (parent == null || parent.isDestroyed())) {
                setDestroyed(true);
                return;
            }
            if (knucklesRoute && !isInRangeAt(getX())) {
                setDestroyed(true);
                return;
            }
            // loc_6331E tail-calls Child_Draw_Sprite, which marks this slot
            // when its parent's status bit 7 is set (sonic3k.asm:130526-130527,
            // 178137-178142). No later routine reads the parent link.
            if (!knucklesRoute && parent.deleteOnNextDispatch) {
                parent = null;
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed() || (!knucklesRoute && parent == null)) return;
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MHZ2_CUTSCENE_KNUCKLES_SWITCH);
            if (renderer == null || !renderer.isReady()) {
                return;
            }
            // Knuckles never enters loc_63308: ObjDat3_66456's frame0 is
            // independent of the erased parent. The ordinary branch reads it live.
            int childFrame = !knucklesRoute && parent.mappingFrame == 2 ? 1 : 0;
            if (knucklesRoute) {
                renderer.drawFrameIndex(childFrame, getX(), getY(), false, false,
                        SWITCH_CHILD_KNUCKLES_ROUTE_PALETTE);
                return;
            }
            renderer.drawFrameIndex(childFrame, getX(), getY(), false, false);
        }


    }
}
