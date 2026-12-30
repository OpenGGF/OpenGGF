package com.openggf.game.sonic2;

import com.openggf.game.LevelDebugPlacement;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.camera.Camera;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.ZoneFeatureRenderer;
import com.openggf.game.render.AdvancedRenderFrameState;
import com.openggf.game.render.AdvancedRenderMode;
import com.openggf.game.render.AdvancedRenderModeContext;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.sonic2.objects.CPZPylonObjectInstance;
import com.openggf.game.sonic2.objects.WaterSurfaceObjectInstance;
import com.openggf.game.sonic2.render.HtzEarthquakeBgOverlayEffect;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.PreparedLevelGraphics;
import com.openggf.level.render.BackgroundRendererInternalAccess;
import com.openggf.graphics.ShaderProgram;
import com.openggf.level.LevelArtInternalAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.WaterSystem;
import com.openggf.game.sonic2.bumpers.CNZBumperDataLoader;
import com.openggf.game.sonic2.bumpers.CNZBumperManager;
import com.openggf.game.sonic2.bumpers.CNZBumperSpawn;
import com.openggf.game.sonic2.slotmachine.CNZSlotMachineManager;
import com.openggf.game.sonic2.slotmachine.CNZSlotMachineRenderer;
import com.openggf.graphics.GLCommandable;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.openggf.game.GameServices;

/**
 * Zone feature provider for Sonic 2.
 * Handles zone-specific mechanics like CNZ bumpers.
 *
 * <p>Current features:
 * <ul>
 *   <li>Casino Night Zone: Bumper collision system</li>
 * </ul>
 *
 * <p>Future features (not yet implemented):
 * <ul>
 *   <li>Aquatic Ruin Zone: Water mechanics</li>
 *   <li>Chemical Plant Zone: Mega Mack (purple liquid)</li>
 *   <li>Oil Ocean Zone: Oil mechanics</li>
 * </ul>
 */
public class Sonic2ZoneFeatureProvider implements ZoneFeatureProvider {
    private static final Logger LOGGER = Logger.getLogger(Sonic2ZoneFeatureProvider.class.getName());
    private static final String CNZ_SLOTS_SHADER_PATH = "shaders/shader_cnz_slots.glsl";
    // WaterSurface1/Oil and WaterSurface2 (s2.constants.asm:1132-1139).
    private static final int FIRST_WATER_SURFACE_SLOT = 0x0E;
    private static final int SECOND_WATER_SURFACE_SLOT = 0x0F;

    private static final AdvancedRenderMode SKY_CHASE_FOREGROUND_SCROLL = new AdvancedRenderMode() {
        @Override
        public String id() {
            return "s2-scz-foreground-scroll";
        }

        @Override
        public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            // SwScrl_SCZ (s2.asm:17895-17906) writes the new live X on every
            // line. The uniform foreground path would use the earlier sprite copy.
            builder.enablePerLineForegroundScroll();
        }
    };

    private final Sonic2WindTunnelProfile windTunnelProfile;
    private final CNZSlotMachineRenderer.ArtPresentation slotArtPresentation;
    private final Supplier<CNZSlotMachineManager> slotMachineFactory;

    public Sonic2ZoneFeatureProvider() { this(Sonic2WindTunnelProfile.STOCK, null); }

    public Sonic2ZoneFeatureProvider(Sonic2WindTunnelProfile windTunnelProfile) {
        this(windTunnelProfile, null);
    }

    public Sonic2ZoneFeatureProvider(CNZSlotMachineRenderer.ArtPresentation slotArtPresentation) {
        this(Sonic2WindTunnelProfile.STOCK, slotArtPresentation);
    }

    public Sonic2ZoneFeatureProvider(Sonic2WindTunnelProfile windTunnelProfile,
            CNZSlotMachineRenderer.ArtPresentation slotArtPresentation) {
        this(windTunnelProfile, slotArtPresentation, CNZSlotMachineManager::new);
    }

    public Sonic2ZoneFeatureProvider(Sonic2WindTunnelProfile windTunnelProfile,
            CNZSlotMachineRenderer.ArtPresentation slotArtPresentation,
            Supplier<CNZSlotMachineManager> slotMachineFactory) {
        this.windTunnelProfile = java.util.Objects.requireNonNull(windTunnelProfile);
        this.slotArtPresentation = slotArtPresentation;
        this.slotMachineFactory = java.util.Objects.requireNonNull(slotMachineFactory);
    }

    private CNZBumperManager cnzBumperManager;
    private CNZSlotMachineManager cnzSlotMachineManager;
    private CNZSlotMachineRenderer cnzSlotMachineRenderer;
    private ShaderProgram cnzSlotsShaderProgram;
    private Rom pendingSlotArt;
    private ObjectInstance cpzPylon;
    private WaterSurfaceManager waterSurfaceManager;
    private int currentZone = -1;
    private int currentAct = -1;
    private boolean wfzWindTunnelActive;
    private boolean wfzWindTunnelHolding;

    // Deferred slot machine renders (queued during object phase, rendered after tilemap)
    // Each entry: {worldX, worldY, offsetX, offsetY} - offset values are from cage to display
    private static final int SLOT_RENDER_STRIDE = 4;
    private int[] pendingSlotRenders = new int[16];
    private int pendingSlotRenderCount;
    private final SpecialRenderEffect cnzSlotOverlayEffect = new SpecialRenderEffect() {
        @Override
        public SpecialRenderEffectStage stage() {
            return SpecialRenderEffectStage.AFTER_FOREGROUND;
        }

        @Override
        public void render(SpecialRenderEffectContext context) {
            renderCnzSlotOverlay(context.camera());
        }
    };
    // The near bushes scroll on the rear plane (SwScrl_ARZ, s2.asm:17676-17712).
    // Their high pixels cover low bricks as well as low sprites. Replay the same
    // parallax sample used by the sprite mask, before the high foreground pass.
    private final SpecialRenderEffect arzFoliage = new SpecialRenderEffect() {
        @Override
        public SpecialRenderEffectStage stage() {
            return SpecialRenderEffectStage.AFTER_FOREGROUND;
        }

        @Override
        public void render(SpecialRenderEffectContext context) {
            var graphics = context.graphicsManager();
            var background = graphics.getBackgroundRenderer();
            if (background != null && graphics.isGlInitialized()
                    && LevelArtInternalAccess.mayShowHighBackgroundTiles(context.levelManager())) {
                graphics.registerCommand(BackgroundRendererInternalAccess.highPriorityOverlay(background));
            }
        }
    };
    private final SpecialRenderEffect htzEarthquakeBgOverlayEffect = new HtzEarthquakeBgOverlayEffect();
    private final SpecialRenderEffect waterSurfaceEffect = new SpecialRenderEffect() {
        @Override
        public SpecialRenderEffectStage stage() {
            return SpecialRenderEffectStage.AFTER_SPRITES;
        }

        @Override
        public void render(SpecialRenderEffectContext context) {
            var objects = context.levelManager().getObjectManager();
            if (waterSurfaceManager != null && waterSurfaceManager.isInitialized() && objects != null
                    && objects.objectIdInSlot(FIRST_WATER_SURFACE_SLOT) == Sonic2ObjectIds.WATER_SURFACE) {
                // The pair shares one staged renderer to preserve the established surface picture.
                var owner = NativeSstSlotAccess.currentOwner(objects, FIRST_WATER_SURFACE_SLOT);
                if (owner instanceof WaterSurfaceObjectInstance surface) {
                    GraphicsSceneInternalAccess.drawWaterSurface(context.graphicsManager(),
                            () -> waterSurfaceManager.render(context.camera(), context.frameCounter(), surface));
                }
            }
        }
    };

    @Override
    public void initZoneFeatures(Rom rom, int zoneIndex, int actIndex, int cameraX) throws IOException {
        initializeZoneFeatures(rom, zoneIndex, actIndex, cameraX, true);
    }

    void initNativeCompetitionFeatures(com.openggf.game.session.GameplayModeContext context,
            com.openggf.game.competition.NativeCompetitionRoster roster,
            Rom rom, int zoneIndex, int actIndex, int cameraX) throws IOException {
        java.util.Objects.requireNonNull(context, "native context");
        java.util.Objects.requireNonNull(roster, "native roster");
        java.util.Objects.requireNonNull(rom, "native ROM");
        if (!com.openggf.game.sonic2.competition.Sonic2CompetitionLevelProfile.supportsZone(zoneIndex)
                || actIndex < 0 || actIndex > 1
                || com.openggf.game.competition.NativeCompetitionRoster.from(context.getWorldSession()) != roster
                || context.getWorldSession().getGameModule().getZoneFeatureProvider() != this
                || roster.player(0) == null || roster.player(1) == null || roster.player(0) == roster.player(1)
                || roster.player(0).isCpuControlled() || roster.player(1).isCpuControlled()) {
            throw new IllegalArgumentException("Native features require this active two-human competition world");
        }
        initializeZoneFeatures(rom, zoneIndex, actIndex, cameraX, false);
    }

    private void initializeZoneFeatures(Rom rom, int zoneIndex, int actIndex, int cameraX,
            boolean initializeOrdinaryBumpers) throws IOException {
        // Only reinitialize if zone/act changed
        if (zoneIndex == currentZone && actIndex == currentAct) {
            return;
        }

        reset();
        currentZone = zoneIndex;
        currentAct = actIndex;

        // Initialize CNZ features (ROM zone ID 0x0C)
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_CNZ) {
            if (initializeOrdinaryBumpers) initCNZBumpers(rom, actIndex, cameraX);
            initCNZSlotMachine(rom);
        }

        // Initialize CPZ pylon (ROM zone ID 0x0D)
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_CPZ) {
            initCPZPylon();
        }

        // Initialize water surface manager for zones with water (CPZ Act 2, ARZ)
        if (hasWater(zoneIndex)) {
            initWaterSurfaceManager(rom, zoneIndex, actIndex);
        }
    }

    private void initCNZBumpers(Rom rom, int actIndex, int cameraX) {
        try {
            CNZBumperDataLoader loader = new CNZBumperDataLoader();
            List<CNZBumperSpawn> bumpers = loader.load(rom, actIndex);

            if (bumpers.isEmpty()) {
                LOGGER.warning("No CNZ bumpers loaded for Act " + (actIndex + 1));
                cnzBumperManager = null;
                return;
            }

            cnzBumperManager = new CNZBumperManager(bumpers);
            cnzBumperManager.reset(cameraX);

            LOGGER.info("Initialized CNZ bumper system with " + bumpers.size() + " bumpers");
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to load CNZ bumper data", e);
            cnzBumperManager = null;
        }
    }

    /**
     * Initializes the CNZ slot machine manager and renderer.
     * The slot machine is a zone-level singleton that handles the slot machine state
     * when linked PointPokey cages (subtype 0x01) are triggered.
     */
    private void initCNZSlotMachine(Rom rom) {
        cnzSlotMachineManager = slotMachineFactory.get();

        // Initialize the visual renderer (owned by this provider, not GraphicsManager)
        if (cnzSlotMachineRenderer == null) {
            cnzSlotMachineRenderer = new CNZSlotMachineRenderer(slotArtPresentation);
        }
        // Detached level assembly runs without a GL context. PointPokey owns
        // display requests and the arena has no cage, so a prepared level only
        // needs these private resources if a display actually comes into view.
        pendingSlotArt = rom;
        if (!PreparedLevelGraphics.assembling()) initializeSlotDisplay();
        LOGGER.info("Initialized CNZ slot machine system");
    }

    private void initializeSlotDisplay() {
        if (pendingSlotArt == null) return;
        GraphicsManager graphicsManager = GameServices.graphics();
        if (!graphicsManager.isHeadlessMode() && graphicsManager.isGlInitialized()) {
            // Lazily initialize the shader
            if (cnzSlotsShaderProgram == null) {
                try {
                    cnzSlotsShaderProgram = new ShaderProgram(
                            ShaderProgram.FULLSCREEN_VERTEX_SHADER, CNZ_SLOTS_SHADER_PATH);
                    cnzSlotMachineRenderer.setShader(cnzSlotsShaderProgram);
                } catch (IOException failure) {
                    throw new UncheckedIOException("Failed to load CNZ slot shader", failure);
                }
            }
            cnzSlotMachineRenderer.init(pendingSlotArt);
            pendingSlotArt = null;
        }
    }

    /**
     * Gets the CNZ slot machine manager for use by PointPokey objects.
     *
     * @return The slot machine manager, or null if not in CNZ
     */
    public CNZSlotMachineManager getSlotMachineManager() {
        return cnzSlotMachineManager;
    }

    /**
     * Gets the CNZ slot machine renderer for visual display.
     *
     * @return The slot machine renderer, or null if not in CNZ or not initialized
     */
    public CNZSlotMachineRenderer getSlotMachineRenderer() {
        return cnzSlotMachineRenderer;
    }

    @Override
    public ZoneFeatureRenderer getFeatureRenderer() {
        if (cnzSlotMachineRenderer != null) {
            return cnzSlotMachineRenderer;
        }
        return ZoneFeatureRenderer.NONE;
    }

    /** Installs the parallax pylon in its level-owned SST slot. */
    private void initCPZPylon() {
        try {
            // Create a synthetic ObjectSpawn for the pylon
            // Position doesn't matter - pylon uses camera-relative positioning
            // ObjectSpawn(x, y, objectId, subtype, renderFlags, respawnTracked, rawYWord)
            ObjectSpawn spawn = new ObjectSpawn(0, 0, Sonic2ObjectIds.CPZ_PYLON, 0, 0, false, 0);
            cpzPylon = new CPZPylonObjectInstance(spawn, "CPZPylon");

            LevelManager levelManager = GameServices.level();
            if (levelManager != null && levelManager.getObjectManager() != null) {
                // Before Level_ClrHUD (s2.asm:4961-4969), Level writes Obj7C to $FFFFB340,
                // reserved slot $0D, before ObjectsManager fills the dynamic window.
                levelManager.getObjectManager().addDynamicObjectAtSlot(cpzPylon, 0x0D);
                LOGGER.info("Initialized CPZ pylon");
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to initialize CPZ pylon", e);
            cpzPylon = null;
        }
    }

    /**
     * Initialize water surface manager for zones with water (CPZ, ARZ).
     * Loads water surface patterns from ROM and creates the WaterSurfaceManager.
     *
     * @param rom The ROM to load patterns from
     * @param zoneIndex The current zone index
     * @param actIndex The current act index
     */
    private void initWaterSurfaceManager(Rom rom, int zoneIndex, int actIndex) {
        try {
            // Create a Sonic2ObjectArt instance to load water surface patterns
            RomByteReader reader = RomByteReader.fromRom(rom);
            Sonic2ObjectArt objectArt = new Sonic2ObjectArt(rom, reader);

            // Load water surface patterns
            Pattern[] cpzPatterns = objectArt.loadWaterSurfaceCPZPatterns();
            Pattern[] arzPatterns = objectArt.loadWaterSurfaceARZPatterns();

            LOGGER.info(String.format("Loaded water surface patterns: CPZ=%d, ARZ=%d",
                    cpzPatterns.length, arzPatterns.length));

            // Create water surface manager
            waterSurfaceManager = new WaterSurfaceManager(zoneIndex, actIndex, cpzPatterns, arzPatterns);

            LOGGER.info("Water surface manager initialized for zone " + zoneIndex + " act " + actIndex);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to initialize water surface manager", e);
            waterSurfaceManager = null;
        }
    }

    void installWaterSurfaceObjects(LevelManager level) {
        if (waterSurfaceManager == null
                || !GameServices.water().isLiveWaterFlagSet(level.getFeatureZoneId(), level.getFeatureActId())) {
            return;
        }
        // Level_ChkWater (s2.asm:4954-4959) sets the two object IDs and offsets
        // before Level_FromCheckpoint fills the dynamic slots for RunObjects.
        var objects = level.getObjectManager();
        var first = new ObjectSpawn(0x60, 0, Sonic2ObjectIds.WATER_SURFACE, 0, 0, false, 0);
        var second = new ObjectSpawn(0x120, 0, Sonic2ObjectIds.WATER_SURFACE, 0, 0, false, 0);
        objects.addDynamicObjectAtSlot(new WaterSurfaceObjectInstance(first), FIRST_WATER_SURFACE_SLOT);
        objects.addDynamicObjectAtSlot(new WaterSurfaceObjectInstance(second), SECOND_WATER_SURFACE_SLOT);
    }

    /**
     * Request a slot machine display render at the given world position.
     * Called by PointPokey objects during the object render phase.
     * Actual rendering is deferred to render() which runs after the tilemap.
     *
     * @param worldX  Cage center X position (world coordinates)
     * @param worldY  Cage center Y position (world coordinates)
     * @param offsetX X offset from cage center to slot display center
     * @param offsetY Y offset from cage center to slot display top-left
     */
    public void requestSlotRender(int worldX, int worldY, int offsetX, int offsetY) {
        int offset = pendingSlotRenderCount * SLOT_RENDER_STRIDE;
        if (offset + SLOT_RENDER_STRIDE > pendingSlotRenders.length) {
            pendingSlotRenders = java.util.Arrays.copyOf(pendingSlotRenders, pendingSlotRenders.length * 2);
        }
        pendingSlotRenders[offset] = worldX;
        pendingSlotRenders[offset + 1] = worldY;
        pendingSlotRenders[offset + 2] = offsetX;
        pendingSlotRenders[offset + 3] = offsetY;
        pendingSlotRenderCount++;
    }

    int[] pendingSlotRenderStorage() { return pendingSlotRenders; }
    int pendingSlotRenderCount() { return pendingSlotRenderCount; }
    void clearPendingSlotRenders() { pendingSlotRenderCount = 0; }

    @Override
    public void render(Camera camera, int frameCounter) {
        // Water surfaces now render through the staged special render effect registry.
    }

    @Override
    public void renderAfterForeground(Camera camera) {
        // Slot rendering is now dispatched through the staged special render effect
        // registry. This remains as a compatibility no-op for the provider hook.
    }

    @Override
    public void registerAdvancedRenderModes(AdvancedRenderModeController controller, int zoneIndex, int actIndex) {
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_SCZ) {
            controller.register(SKY_CHASE_FOREGROUND_SCROLL);
        }
    }

    @Override
    public void registerSpecialRenderEffects(SpecialRenderEffectRegistry registry, int zoneIndex, int actIndex) {
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_CNZ) {
            registry.register(cnzSlotOverlayEffect);
        }
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_HTZ) {
            registry.register(htzEarthquakeBgOverlayEffect);
        }
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_ARZ) {
            registry.register(arzFoliage);
        }
        if ((zoneIndex == Sonic2ZoneConstants.ROM_ZONE_CPZ && actIndex == 1)
                || zoneIndex == Sonic2ZoneConstants.ROM_ZONE_ARZ) {
            registry.register(waterSurfaceEffect);
        }
    }

    private void renderCnzSlotOverlay(Camera camera) {
        if (pendingSlotRenderCount == 0) {
            return;
        }
        try {
            initializeSlotDisplay();
            if (cnzSlotMachineRenderer == null || !cnzSlotMachineRenderer.isInitialized()) return;
            GraphicsManager graphicsManager = GameServices.graphics();
            if (!graphicsManager.isHeadlessMode() && cnzSlotMachineManager != null) {
                Integer paletteTextureId = graphicsManager.getCombinedPaletteTextureId();
                if (paletteTextureId != null) {
                    for (int i = 0; i < pendingSlotRenderCount; i++) {
                        int pos = i * SLOT_RENDER_STRIDE;
                        int screenX = pendingSlotRenders[pos] - camera.getX();
                        int screenY = pendingSlotRenders[pos + 1] - camera.getY();
                        int offsetX = pendingSlotRenders[pos + 2];
                        int offsetY = pendingSlotRenders[pos + 3];
                        GLCommandable cmd = cnzSlotMachineRenderer.createRenderCommand(
                                cnzSlotMachineManager,
                                screenX,
                                screenY,
                                paletteTextureId,
                                offsetX,
                                offsetY
                        );
                        if (cmd != null) {
                            graphicsManager.registerCommand(cmd);
                        }
                    }
                }
            }
        } finally {
            clearPendingSlotRenders();
        }
    }

    @Override
    public int ensurePatternsCached(GraphicsManager graphicsManager, int baseIndex) {
        if (waterSurfaceManager != null) {
            return waterSurfaceManager.ensurePatternsCached(graphicsManager, baseIndex);
        }
        return baseIndex;
    }

    @Override
    public void updatePrePhysics(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_WFZ) {
            updateWfzPrePhysicsLevelEvents();
            updateWfzWindTunnel(player);
        } else {
            wfzWindTunnelActive = false;
        }
    }

    @Override
    public void updateAfterObjectExecution(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        if (zoneIndex != Sonic2ZoneConstants.ROM_ZONE_CNZ || cnzSlotMachineManager == null) {
            return;
        }
        // Level_MainLoop (s2.asm:5095-5098) runs RunObjects before DeformBgLayer.
        // DeformBgLayer dispatches LevEvents_CNZ and its SlotMachine
        // call (s2.asm:15175, 21511-21512). ObjD6 therefore observes the
        // previous SlotMachine result during this frame's object pass, while
        // SlotMachine reads the V_int_run_count published by that same pass.
        // LevelManager invokes this callback for each playable, but the ROM
        // routine is zone-global. CNZSlotMachineManager suppresses the second
        // callback for the same V-int count.
        cnzSlotMachineManager.update();
    }

    private void updateWfzPrePhysicsLevelEvents() {
        LevelEventProvider provider = GameServices.module().getLevelEventProvider();
        if (provider instanceof Sonic2LevelEventManager events) {
            events.getWfzEvents().updatePrePhysicsControlLock();
        }
    }

    private void updateWfzWindTunnel(AbstractPlayableSprite player) {
        // WindTunnel (s2.asm:5474-5477) bypasses player control while placing.
        if (LevelDebugPlacement.isActiveFor(player)) return;
        if (player == null) {
            wfzWindTunnelActive = false;
            return;
        }

        int x = player.getCentreX() & 0xFFFF;
        int y = player.getCentreY() & 0xFFFF;
        if (!isInsideWfzWindTunnel(x, y)) {
            leaveWfzWindTunnel(player);
            return;
        }
        // ObjC1 sets WindTunnel_holding_flag while the player hangs from the
        // plating. WindTunnel returns immediately at that gate: it neither
        // reapplies Float2 nor runs the leave path's Walk/flag clear.
        if (wfzWindTunnelHolding) {
            return;
        }
        if (player.isHurt()
                || player.getDead()) {
            leaveWfzWindTunnel(player);
            return;
        }

        // ROM WindTunnel (s2.asm:5474-5524): this level-event routine runs
        // before Obj01_Control. It nudges the player left, forces airborne
        // wind velocity, then normal airborne input immediately adjusts x_vel.
        wfzWindTunnelActive = true;
        player.shiftX(-4);
        player.setXSpeed((short) -0x400);
        player.setYSpeed((short) 0);
        player.setAnimationId(Sonic2AnimationIds.FLOAT2);
        player.setAir(true);
        // KiS2 WindTunnel, gameRevision=3 (fixBugs=0): release roll-jump
        // control and glide on each wind pass; Up stops at the selected tunnel top.
        if (windTunnelProfile.clearsAirAbility()) {
            player.setRollingJump(false);
            player.setDoubleJumpFlag(0);
        }
        int minimumY = x < 0x20F0 ? windTunnelProfile.firstTunnelMinimumY() : 0x618;
        if (player.isUpPressed()
                && (!windTunnelProfile.clampsUpwardMovement() || y > minimumY)) {
            player.shiftY(-1);
        }
        if (player.isDownPressed()) {
            player.shiftY(1);
        }
    }

    private void leaveWfzWindTunnel(AbstractPlayableSprite player) {
        if (wfzWindTunnelActive) {
            player.setAnimationId(Sonic2AnimationIds.WALK);
        }
        wfzWindTunnelActive = false;
    }

    public void setWfzWindTunnelHolding(boolean holding) {
        wfzWindTunnelHolding = holding;
    }

    public boolean isWfzWindTunnelHolding() {
        return wfzWindTunnelHolding;
    }

    private boolean isInsideWfzWindTunnel(int x, int y) {
        return (x >= 0x1510 && x < 0x1AF0 && y >= windTunnelProfile.firstTunnelMinimumY() && y < 0x0580)
                || (x >= 0x20F0 && x < 0x2500 && y >= 0x0618 && y < 0x0680);
    }

    @Override
    public void update(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        // CNZ map bumpers run from updateAfterPlayablePhysics so their bounce
        // velocity is visible to later playable slots in the same frame.
        if (waterSurfaceManager != null && GameServices.water().isLiveWaterFlagSet(zoneIndex, currentAct)) {
            var level = GameServices.level();
            for (var surface : level.getObjectManager().activeObjectsOfType(WaterSurfaceObjectInstance.class)) {
                surface.positionForNextFrame(cameraX, level.getFrameCounter());
            }
        }
    }

    @Override
    public void updateAfterPlayablePhysics(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_CNZ) {
            if (cnzBumperManager != null) {
                cnzBumperManager.update(player, cameraX, zoneIndex);
            }
        }
    }

    @Override
    public void reset() {
        cnzBumperManager = null;
        cnzSlotMachineManager = null;
        pendingSlotArt = null;
        clearPendingSlotRenders();
        if (cnzSlotMachineRenderer != null) {
            cnzSlotMachineRenderer.cleanup();
            cnzSlotMachineRenderer = null;
        }
        if (cnzSlotsShaderProgram != null) {
            cnzSlotsShaderProgram.cleanup();
            cnzSlotsShaderProgram = null;
        }
        cpzPylon = null;
        waterSurfaceManager = null;
        wfzWindTunnelActive = false;
        wfzWindTunnelHolding = false;
        currentZone = -1;
        currentAct = -1;
    }

    @Override
    public boolean hasCollisionFeatures(int zoneIndex) {
        return zoneIndex == Sonic2ZoneConstants.ROM_ZONE_CNZ;
    }

    @Override
    public boolean hasWater(int zoneIndex) {
        // Water_flag is set for CPZ Act 2, ARZ, and HPZ only (s2.asm Level_InitWater).
        // HTZ lava is a background effect, not water.
        return zoneIndex == Sonic2ZoneConstants.ROM_ZONE_ARZ ||
               zoneIndex == Sonic2ZoneConstants.ROM_ZONE_CPZ;  // Mega Mack (purple liquid)
    }

    @Override
    public int getWaterLevel(int zoneIndex, int actIndex) {
        return GameServices.water().getWaterLevelY(zoneIndex, actIndex);
    }

    @Override
    public float getWaterlineOffset(int zoneIndex, int actIndex) {
        // S2's palette split follows the visual water level. The separately
        // rendered surface strip must not move the sprite palette boundary.
        return 0.0f;
    }

    @Override
    public boolean bgWrapsHorizontally() {
        return true;
    }

    @Override
    public boolean isForceBlackBackdrop() {
        return currentZone == Sonic2ZoneConstants.ROM_ZONE_MCZ;
    }

    // Intentionally no public accessors for bumper system.
}
