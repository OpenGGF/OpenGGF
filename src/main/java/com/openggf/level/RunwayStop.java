package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.internal.NativeArenaCameraFraming;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.level.objects.MutatorPlacementClassifier.SignPiece;
import com.openggf.level.objects.ObjectAnimationState;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Hosted supply window. A normal exit keeps running its world. A scripted
 * exit holds the world and steps only a private runner on a bank of this act.
 * The controller owns stock, grants and the decision to leave.
 */
public final class RunwayStop {
    static final int WIDTH = 320;
    private static final int SIGN_X = WIDTH - 32;
    private static final int BOX_RADIUS = 16;
    private record Box(int x, MonitorContent content, ObjectAnimationState animation, RunwaySupport solid) {
        int y() { return solid.getY(); }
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
    private int takenX = -1;
    private MonitorContent hit;

    RunwayStop(LevelManager level, LevelRunway.Strip strip) {
        this.level = level;
        var camera = level.camera;
        player = Objects.requireNonNull(camera.getFocusedSprite());
        runner = null;
        previousViewportLimit = camera.capture().viewportMaxX();
        cameraTop = camera.getY();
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
        runner = new RunwayStopRunner(level, player, bankX, bankRow);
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
    public int monitorY(int x) { return floorY() + ledge.top(x) - floor - BOX_RADIUS; }

    // Do not scroll a high boss floor under the top edge of the picture.
    // Approach the framing while the first platform is still to the right.
    private void frameStop() {
        var camera = level.camera;
        // Keep the native follow window until the first platform reaches
        // mid-screen. Ease the monitors below RINGS as they travel left.
        int deckX = worldLeft() + RunwayLedge.LEFT - camera.getX();
        int headroom = deckX > camera.getWidth() / 2 ? 72 : 96;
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
        camera.setViewportMaxX((short) Math.min(Short.MAX_VALUE, target));
        if (camera.getX() < target) return;
        boolean centred = level.zoneFeatureProvider instanceof NativeArenaCameraFraming framing
                && framing.centerNativeArenaCamera();
        camera.setMinX((short) (centred ? worldLeft() : target));
        camera.setMaxX((short) worldLeft());
    }

    public void setMonitors(Map<Integer, MonitorContent> choices) {
        if (choices.size() > 4) throw new IllegalArgumentException("At most four supply boxes");
        if (ledge == null) ledge = new RunwayLedge(level, runner, contactOrigin(), floor);
        var next = new ArrayList<Box>(choices.size());
        for (var choice : choices.entrySet()) {
            int x = choice.getKey();
            var content = Objects.requireNonNull(choice.getValue());
            if (!RunwayLedge.fits(x)
                    || next.stream().anyMatch(box -> Math.abs(box.x() - x) < 2 * BOX_RADIUS)) {
                throw new IllegalArgumentException("Supply boxes must fit distinct positions in the window");
            }
            var existing = boxes.stream().filter(box -> box.x() == x && box.content() == content).findFirst();
            next.add(existing.orElseGet(() -> createBox(x, content)));
        }
        // An attack overlapping adjacent boxes resolves left first,
        // independently of the host map's iteration order.
        next.sort(Comparator.comparingInt(Box::x));
        if (!next.isEmpty() && rendering()) requireMonitorArt(next);
        for (var box : boxes) if (!next.contains(box)) retire(box.solid());
        boxes = List.copyOf(next);
    }

    private Box createBox(int x, MonitorContent content) {
        int script = ObjectManagerInternalAccess.monitorAnimation(level.objectManager, content);
        if (script < 0) throw new IllegalArgumentException("No native monitor for " + content);
        var render = level.getObjectRenderManager();
        var animation = new ObjectAnimationState(render == null ? null : render.getMonitorAnimations(), script, 0);
        animation.update();
        int y = ledge.top(x) - BOX_RADIUS;
        return new Box(x, content, animation, RunwaySupport.monitor(x, y,
                ObjectManagerInternalAccess.placementClassifier(level.objectManager)));
    }

    private boolean rendering() {
        return level.graphicsManager != null && level.graphicsManager.isGlInitialized();
    }

    // Logic-only boots need no atlas. On a rendering boot, reject missing art
    // before publishing stock and again before contact after a graphics reset.
    private PatternSpriteRenderer requireMonitorArt(List<Box> stock) {
        var render = level.getObjectRenderManager();
        var monitor = render == null ? null : render.getMonitorRenderer();
        if (monitor == null || !monitor.isReady()) {
            throw new IllegalStateException("Native supply monitor renderer is not ready");
        }
        var sheet = render.getMonitorSheet();
        var scripts = render.getMonitorAnimations();
        for (var box : stock) {
            var animation = box.animation();
            int id = animation.getAnimId();
            var script = scripts == null ? null : scripts.getScript(id);
            if (script == null || script.frames().isEmpty() || animation.frameCount(id) == 0) {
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
        return monitor;
    }

    /** Once per hosted input step, including when the linked world is held. */
    public void tick(int heldMask) {
        hit = null;
        if (player.getDead()) {
            level.runway.closeStop();
            return;
        }
        if (!boxes.isEmpty() && rendering()) requireMonitorArt(boxes);
        if (linked()) {
            runner.tick(heldMask);
            if (rendering()) runner.followShield(player.getShieldObject());
        } else {
            frameStop();
        }
        if (ledge != null) {
            ledge.step(level, runner, contactOrigin(), left());
            for (var box : boxes) box.solid().follow(ledge.top(box.x()) - BOX_RADIUS);
            checkAttack();
            for (var box : boxes) {
                if (box.x() != takenX) touch(box.solid());
                box.animation().update();
            }
        }
    }

    private void touch(RunwaySupport support) {
        support.place(contactOrigin());
        if (linked()) runner.touch(support);
        else level.objectManager.processImmediateInlineSolidCheckpoint(support, player, List.of());
    }

    private void retire(ObjectInstance support) {
        if (linked()) runner.retire(support);
        else ObjectManagerInternalAccess.retireSolid(level.objectManager, support, player);
    }

    private void checkAttack() {
        // Touch_Sizes (s2.asm:85271-85278, sonic3k.asm:20749-20756) uses
        // 16x16 half extents for type 6. The player reach is 8 by radius-3.
        boolean attacking = linked() ? runner.attacksMonitor(level)
                : ObjectManagerInternalAccess.breaksUprightMonitor(level.objectManager, player);
        // A shared-stock refill must not reappear inside the runner.
        if (grounded() && !attacking && (Math.abs(runnerX() - takenX) > 26
                || (linked() ? runner.y() : player.getCentreY()) > ledge.top(takenX))) takenX = -1;
        if (!attacking || takenX >= 0) return;
        int centreY = linked() ? runner.y() : player.getCentreY();
        int reach = Math.max(1, (linked() ? runner.yRadius() : player.getYRadius()) - 3);
        for (var box : boxes) {
            if (Math.abs(runnerX() - box.x()) > BOX_RADIUS + 8
                    || Math.abs(centreY - box.y()) > BOX_RADIUS + reach) continue;
            // React_Monitor (_incObj/Sonic ReactToItem.asm:211-241),
            // Touch_Monitor (s2.asm:85439-85476, sonic3k.asm:20836-20910).
            // Keep one grant through the rebound or the whole ground roll.
            retire(box.solid());
            if (linked()) runner.rebound();
            else player.setYSpeed((short) -player.getYSpeed());
            takenX = box.x();
            hit = box.content();
            return;
        }
    }

    void draw(boolean includePlayer, boolean includeBoxes) {
        if (!(includePlayer && linked()) && (!includeBoxes || ledge == null)) return;
        if (!rendering()) return;
        try {
            drawPass(includePlayer, includeBoxes);
        } catch (RuntimeException | Error failure) {
            if (linked()) runner.releaseArt();
            throw failure;
        }
    }

    private void drawPass(boolean includePlayer, boolean includeBoxes) {
        var monitor = includeBoxes && !boxes.isEmpty() ? requireMonitorArt(boxes) : null;
        var graphics = level.graphicsManager;
        boolean shader = graphics.isUseSpritePriorityShader();
        int occlusion = graphics.getCurrentSpriteTileOcclusionPaletteMask();
        graphics.flushPatternBatch();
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
            if (monitor != null) {
                graphics.setCurrentSpriteHighPriority(false);
                for (var box : boxes) {
                    if (box.x() != takenX) {
                        monitor.drawFrameIndex(box.animation().getMappingFrame(), left + box.x(), yOffset + box.y());
                    }
                }
            }
            if (includePlayer && linked()) runner.draw(level, left, level.camera.getYWithShake());
        } finally {
            try { graphics.flushPatternBatch(); }
            finally {
                graphics.setCurrentSpriteTileOcclusionPaletteMask(occlusion);
                if (!shader) graphics.setUseSpritePriorityShader(false);
            }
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
            for (var box : boxes) retire(box.solid());
        }
        if (linked()) runner.close();
    }
}
