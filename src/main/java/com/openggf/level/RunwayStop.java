package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.GameServices;
import com.openggf.game.crash.PitStopReport;
import com.openggf.game.internal.NativeArenaCameraFraming;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.PitStopRecorder;
import com.openggf.level.objects.MutatorPlacementClassifier.SignPiece;
import com.openggf.level.objects.AbstractMonitorObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SuperStateInternalAccess;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Hosted supply window. A normal exit keeps running its world. A scripted
 * exit holds the world and steps only a private runner on a bank of this act.
 * The controller owns stock and the exit. Native contents own the grant.
 */
public final class RunwayStop {
    static final int WIDTH = 320;
    private static final int SIGN_X = WIDTH - 32;
    private static final int BOX_RADIUS = 16;
    private record Box(int x, MonitorContent content, AbstractMonitorObjectInstance shell) {
        boolean broken() {
            return !shell.isDestroyed() && ((TouchResponseProvider) shell).getCollisionFlags() == 0;
        }
    }

    private final LevelManager level;
    private final AbstractPlayableSprite player;
    private final RunwayStopRunner runner;
    private final int travelLeft;
    private final int floor;
    private final short previousViewportLimit;
    private List<Box> boxes = List.of();
    private RunwayLedge ledge;
    private int cameraTop;
    private short previousMinY, previousMinYTarget;
    private boolean loweredMinY;
    private boolean leaving;
    private boolean sampled;
    private int lastCameraX;
    private int followStep = RELEASE_STEP;
    private static final int RELEASE_STEP = 2;
    private final ObjectManager supplies;
    private MonitorContent hit;

    RunwayStop(LevelManager level, LevelRunway.Strip strip) {
        this.level = level;
        var camera = level.camera;
        player = Objects.requireNonNull(camera.getFocusedSprite());
        runner = null;
        supplies = ObjectManagerInternalAccess.platformContacts(level.objectManager, camera,
                level.objectManager.getObjectServices().collisionSystem(), level.touchResponseTable, player, this::mount);
        previousViewportLimit = camera.capture().viewportMaxX();
        cameraTop = camera.getY();
        lastCameraX = camera.getX() + level.runway.distance();
        // One picture ahead. Keep the origin in travelled pixels, so the
        // same rebase that moves the player moves every box by exactly as much.
        int ahead = camera.getX() + CameraPresentationAccess.width(camera) + BOX_RADIUS;
        travelLeft = level.runway.distance() + NativeViewportFraming.nativeLeft(ahead, camera.getWidth());
        var bank = level.runway.bank;
        floor = bank == null ? level.runway.standingFloor()
                : bank.surface(worldLeft() + WIDTH / 2 - strip.recipe().left(), player.getStandXRadius());
    }

    RunwayStop(LevelManager level, int bankX, int bankRow) {
        this.level = level;
        player = Objects.requireNonNull(level.camera.getFocusedSprite());
        runner = new RunwayStopRunner(level, player, bankX, bankRow, this::mount);
        supplies = runner.contacts();
        previousViewportLimit = 0;
        travelLeft = CameraPresentationAccess.leftWithShake(level.camera) + runner.origin();
        floor = runner.floor();
    }

    boolean linked() { return runner != null; }
    LevelRunway.Strip terrain() { return runner.terrain(); }
    int terrainX() { return runner.scroll() % terrain().period(); }
    int terrainTop() { return runner.top(); }

    private int worldLeft() { return travelLeft - (linked() ? runner.scroll() : level.runway.distance()); }
    private int contactOrigin() { return linked() ? runner.origin() : worldLeft(); }
    private int mount(int x) { return ledge.top(x - contactOrigin()) - BOX_RADIUS; }
    void shift(int dx) { ObjectManagerInternalAccess.shiftRoom(supplies, dx); }
    public boolean rewardPending() { return ObjectManagerInternalAccess.waitingForMonitor(supplies); }
    public int monitorY(int x) {
        for (var box : boxes) {
            if (box.x() == x) return floorY() + box.shell().getY() - floor;
        }
        return floorY() + ledge.top(x) - floor - BOX_RADIUS;
    }

    // Do not scroll a high boss floor under the top edge of the picture.
    // Approach the framing while the first platform is still to the right.
    private void frameStop() {
        var camera = level.camera;
        // Keep the native follow window until the first platform reaches
        // mid-screen. Ease the monitors below RINGS as they travel left.
        int deckX = worldLeft() + RunwayLedge.LEFT - camera.getX();
        // The normal vertical follow still runs after the room input.
        // Reserve one fast camera step below the last RINGS scanline.
        int headroom = deckX > camera.getWidth() / 2 ? 72 : 56 + 2 * BOX_RADIUS + camera.getFastScrollCap();
        int limit = Math.min(floor - 144, ledge == null ? floor : ledge.top(0) - headroom);
        if (camera.getY() <= limit) return;
        cameraTop = Math.max(limit, Math.min(cameraTop, camera.getY()) - 4);
        if (camera.getMinY() > limit) {
            if (!loweredMinY) {
                previousMinY = camera.getMinY();
                previousMinYTarget = camera.getMinYTarget();
                loweredMinY = true;
            }
            camera.setMinY((short) limit);
        }
        camera.setY((short) cameraTop);
    }

    /** Picture coordinates include any margins outside the simulation window. */
    public int left() { return worldLeft() - CameraPresentationAccess.leftWithShake(level.camera); }
    public int floorY() { return floor - (linked() ? terrainTop() : level.camera.getYWithShake()); }
    public int runnerX() { return linked() ? runner.x() : player.getCentreX() - worldLeft(); }
    public boolean grounded() { return linked() ? runner.grounded() : !player.getAir(); }
    public MonitorContent hit() { return hit; }
    public int runnerScreenY() {
        return linked() ? runner.y() - terrainTop() : player.getCentreY() - level.camera.getYWithShake();
    }
    public boolean onPlatform() {
        return ledge != null && (riding(ledge.left) || riding(ledge.right));
    }

    private boolean riding(ObjectInstance platform) {
        return linked() ? runner.riding(platform) : level.objectManager.isRidingObject(player, platform);
    }

    void applyBounds() {
        if (linked()) return;
        var camera = level.camera;
        int target = NativeViewportFraming.visibleLeft(worldLeft(), camera.getWidth());
        // The viewport cap is distinct from the movement wall.
        // Player_LevelBound (sonic3k.asm:23207-23221) checks max X + $128.
        // BGHZ_Escape (_incObj/3D, 48 Boss - GHZ Main and Wrecking Ball.asm:291-318)
        // and loc_2F460 (s2.asm:63712-63722) open the wall two pixels per
        // step. Close any remaining gap in both the runner and camera
        // windows, without snapping to the camera's fast cap.
        leaving |= runnerX() >= SIGN_X;
        int follow = camera.getX() + followStep;
        camera.setViewportMaxX((short) Math.min(Short.MAX_VALUE, leaving ? follow : Math.min(target, follow)));
        if (leaving || camera.getX() < target) return;
        boolean centred = level.zoneFeatureProvider instanceof NativeArenaCameraFraming framing
                && framing.centerNativeArenaCamera();
        camera.setMinX((short) (centred ? worldLeft() : target));
        camera.setMaxX((short) worldLeft());
    }

    public void setMonitors(Map<Integer, MonitorContent> choices) {
        if (choices.size() > 4) throw new IllegalArgumentException("At most four supply boxes");
        if (ledge == null) ledge = new RunwayLedge(level, runner, contactOrigin(), floor);
        var next = new ArrayList<Box>(choices.size());
        // Native slots scan in ascending order. Keep the left box first
        // even when the host map has no stable iteration order.
        for (var choice : new TreeMap<>(choices).entrySet()) {
            int x = choice.getKey();
            var content = Objects.requireNonNull(choice.getValue());
            if (!RunwayLedge.fits(x)
                    || next.stream().anyMatch(box -> Math.abs(box.x() - x) < 2 * BOX_RADIUS)) {
                throw new IllegalArgumentException("Supply boxes must fit distinct positions in the window");
            }
            var existing = boxes.stream().filter(box -> box.x() == x && box.content() == content).findFirst();
            next.add(existing.orElseGet(() -> createBox(x, content)));
        }
        if (!next.isEmpty() && rendering()) requireMonitorArt(next);
        for (var box : boxes) {
            // A real broken casing, its rising icon and its puff outlive the
            // stock decision. Only withdraw the unused alternatives.
            if (!next.contains(box) && !box.broken()) {
                retireMonitor(box);
                box.shell().setDestroyed(true);
            }
        }
        boxes = List.copyOf(next);
    }

    private void retireMonitor(Box box) {
        ObjectManagerInternalAccess.retireSolid(supplies, box.shell(), supplies.getObjectServices().camera().getFocusedSprite());
    }

    private Box createBox(int x, MonitorContent content) {
        int worldX = contactOrigin() + x;
        return new Box(x, content, ObjectManagerInternalAccess.placeMonitor(supplies, worldX, mount(worldX), content));
    }

    private boolean rendering() {
        return level.graphicsManager != null && level.graphicsManager.isGlInitialized();
    }

    // Logic-only boots need no atlas. On a rendering boot, reject missing art
    // before publishing stock and again before contact after a graphics reset.
    private void requireMonitorArt(List<Box> stock) {
        var render = level.getObjectRenderManager();
        var monitor = render == null ? null : render.getMonitorRenderer();
        if (monitor == null || !monitor.isReady()) {
            throw new IllegalStateException("Native supply monitor renderer is not ready");
        }
        var sheet = render.getMonitorSheet();
        var scripts = render.getMonitorAnimations();
        for (var box : stock) {
            int id = box.shell().getSpawn().subtype();
            var script = scripts == null ? null : scripts.getScript(id);
            if (script == null || script.frames().isEmpty()) {
                throw new IllegalStateException("Missing monitor animation " + id + " for " + box.content());
            }
            // The first frame is typically just the casing. Check the icon too.
            for (int frame : script.frames()) {
                var mapping = sheet != null && frame >= 0 && frame < sheet.getFrameCount()
                        ? sheet.getFrame(frame) : null;
                if (mapping == null || mapping.pieces() == null || mapping.pieces().isEmpty()) {
                    throw new IllegalStateException("Missing monitor mapping " + frame + " for " + box.content());
                }
            }
        }
    }

    /** Once per hosted input step, including when the linked world is held. */
    public void tick(int heldMask, boolean toggleSuper) {
        hit = null;
        if (player.getDead()) {
            level.runway.closeStop();
            return;
        }
        if (!boxes.isEmpty() && rendering()) requireMonitorArt(boxes);
        if (linked()) {
            runner.tick(heldMask, player.getSpriteRenderer());
            advanceHeldPlayerPalettes(toggleSuper);
        } else {
            // Bound acceleration only once per step, in unwrapped pixels.
            // releaseBounds also runs during rebases in the same step.
            int x = level.camera.getX() + level.runway.distance();
            int speed = Math.max(0, (player.getXSpeed() + 255) >> 8);
            followStep = Math.min(Math.max(0, x - lastCameraX) + RELEASE_STEP, speed + 2 * RELEASE_STEP);
            lastCameraX = x;
            frameStop();
        }
        if (ledge != null) {
            ledge.step(level, runner, contactOrigin(), left());
            tickSupplies();
            if (linked()) {
                runner.sampleContacts();
                if (rendering()) runner.followShield(player.getShieldObject());
            }
        }
    }

    private void advanceHeldPlayerPalettes(boolean toggleSuper) {
        // The held act has no palette phase. Resolve just the players' writes once
        // per runner input, including the opening and closing inputs, even without a draw.
        var registry = GameServices.paletteOwnershipRegistryOrNull();
        if (registry != null) registry.beginFrame();
        if (toggleSuper) SuperStateInternalAccess.toggleDebugForm(player);
        advanceHeldPalette(player);
        for (var partner : level.spriteManager.getRegisteredSidekicks()) {
            if (partner != player) advanceHeldPalette(partner);
        }
        level.spritePresentationRenderer().resolvePendingPaletteOwnershipWrites();
    }

    private void advanceHeldPalette(AbstractPlayableSprite body) {
        var form = body.getSuperStateController();
        if (form == null) return;
        // As on a running frame, publish the previous step before writing the next one.
        var renderer = body.getSpriteRenderer();
        if (renderer != null) {
            var context = renderer.getRenderContext();
            PaletteUploadPresentation.publishPendingLine(level.graphicsManager,
                    context == null ? 0 : context.getEffectivePaletteLine(0));
        }
        SuperStateInternalAccess.advanceHeldPalette(form);
    }

    private void tickSupplies() {
        var camera = supplies.getObjectServices().camera();
        if (linked()) {
            camera.setX((short) runner.scroll());
            camera.setY((short) runner.top());
        }
        var actor = camera.getFocusedSprite();
        int step = supplies.getFrameCounter() + 1;
        // React_Monitor (_incObj/Sonic ReactToItem.asm:211-241) and
        // Touch_Monitor (s2.asm:85439-85476, sonic3k.asm:20836-20910).
        // Player contact precedes the shells and the children they allocate.
        supplies.snapshotTouchResponseState(ObjectManagerInternalAccess.usesRetainedTouchResponseList(supplies));
        supplies.runTouchResponsesForPlayer(actor, step, true);
        supplies.update(camera.getX(), actor, List.of(), step, false, true, true);
        supplies.refreshPostCameraRenderState();
        for (var box : boxes) {
            if (box.broken()) {
                hit = box.content();
                // The casing remains a live sprite. Only the break is a
                // one-step notification, even if a host keeps the offer.
                boxes = boxes.stream().filter(active -> active != box).toList();
                break;
            }
        }
    }

    private void retire(ObjectInstance support) {
        if (linked()) runner.retire(support);
        else ObjectManagerInternalAccess.retireSolid(level.objectManager, support, player);
    }

    void draw(boolean includePlayer, boolean includeBoxes) {
        if (!(includePlayer && linked()) && (!includeBoxes || ledge == null)) return;
        if (!rendering()) return;
        try {
            drawPass(includePlayer, includeBoxes, includeBoxes && linked());
        } catch (RuntimeException | Error failure) {
            if (linked()) runner.releaseArt();
            throw failure;
        }
    }

    /** Obj27_Init (s2.asm:46722-46734) puts the puff in front of the
     * player. An unlinked stop uses the act's own player sprite pass. */
    void drawBreakEffects() {
        if (!linked() && rendering()) drawPass(false, false, true);
    }

    private void drawPass(boolean includePlayer, boolean includeBoxes, boolean includeEffects) {
        if (includeBoxes && !boxes.isEmpty()) requireMonitorArt(boxes);
        var graphics = level.graphicsManager;
        boolean shader = graphics.isUseSpritePriorityShader();
        int occlusion = graphics.getCurrentSpriteTileOcclusionPaletteMask();
        graphics.flushPatternBatch();
        PitStopRecorder sample = null;
        // Wait until both mounts are in the picture. Never sample the separate puff pass.
        if (!sampled && includeBoxes && ledge != null && left() + RunwayLedge.LEFT >= 0
                && left() + RunwayLedge.RIGHT < CameraPresentationAccess.width(level.camera)) {
            sampled = true;
            sample = PitStopRecorder.begin(graphics, level.gameModule.getGameId().code()
                    + " zoneIndex=" + level.getCurrentZone() + " act=" + (level.getCurrentAct() + 1)
                    + " left=" + left() + " floor=" + floorY(), PitStopReport::write);
        }
        try {
            if (!shader) graphics.setUseSpritePriorityShader(true);
            graphics.setCurrentSpriteHighPriority(false);
            graphics.beginPatternBatch();
            int left = worldLeft();
            int yOffset = linked() ? level.camera.getYWithShake() - terrainTop() : 0;
            // Painter order follows Obj18_Init (s2.asm:23176-23195),
            // Obj26_Init (s2.asm:25541-25549) and Obj01_Init (s2.asm:36179-36184), sprite
            // priorities 4, 3 and 2. Keep the tile mask local to each group.
            if (includeBoxes && ledge != null) {
                int signX = left() + SIGN_X;
                if (signX + 24 > 0 && signX - 24 < CameraPresentationAccess.width(level.camera)) {
                    var sign = ObjectManagerInternalAccess.placementClassifier(level.objectManager).supplySign();
                    if (!sign.isEmpty()) drawSignPieces(sign, left + SIGN_X, floor + yOffset);
                }
                ledge.draw(level, left, yOffset);
            }
            if (includeBoxes) drawSupplies(3);
            if (includePlayer && linked()) runner.draw(level, left, level.camera.getYWithShake());
            if (includeEffects) drawSupplies(1);
        } finally {
            try { graphics.flushPatternBatch(); }
            finally {
                if (sample != null) sample.end();
                graphics.setCurrentSpriteTileOcclusionPaletteMask(occlusion);
                if (!shader) graphics.setUseSpritePriorityShader(false);
            }
        }
    }

    private void drawSupplies(int priority) {
        var graphics = level.graphicsManager;
        graphics.setCurrentSpriteHighPriority(false);
        if (linked()) {
            // Culling operates in the captured viewport, before translation
            // onto the held scene. Keep the complete rise inside that view.
            var frame = SpritePresentationRenderer.prepare(graphics, runner.scroll(), runner.top(),
                    () -> supplies.drawUnifiedBucketWithPriority(priority, graphics));
            SpritePresentationRenderer.draw(graphics, frame, CameraPresentationAccess.leftWithShake(level.camera),
                    level.camera.getYWithShake(), layer -> true);
        } else {
            supplies.drawUnifiedBucketWithPriority(priority, graphics);
        }
    }

    void restoreCameraBounds() {
        if (linked()) return;
        var camera = level.camera;
        camera.setViewportMaxX(previousViewportLimit);
        if (loweredMinY) {
            camera.setMinYCurrent(previousMinY);
            camera.setMinYTarget(previousMinYTarget);
        }
    }

    private void drawSignPieces(List<SignPiece> sign, int x, int ground) {
        // Resolve through this world's live sheets, including any art overlays.
        // An unavailable decorative part must not leave a floating face or pole.
        var art = level.getObjectRenderManager();
        if (art == null) return;
        for (var piece : sign) {
            var renderer = art.getRenderer(piece.artKey());
            var sheet = art.getSheet(piece.artKey());
            var mapping = sheet != null && piece.frame() >= 0 && piece.frame() < sheet.getFrameCount()
                    ? sheet.getFrame(piece.frame()) : null;
            if (renderer == null || !renderer.isReady() || mapping == null
                    || mapping.pieces() == null || mapping.pieces().isEmpty()) return;
        }
        for (var piece : sign) {
            art.getRenderer(piece.artKey()).drawFrameIndex(piece.frame(), x, ground - piece.aboveFloor());
        }
    }

    void dispose() {
        if (ledge != null) {
            retire(ledge.left);
            retire(ledge.right);
            for (var box : boxes) retireMonitor(box);
        }
        if (linked()) runner.close();
    }
}
