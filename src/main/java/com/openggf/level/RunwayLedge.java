package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.level.objects.MutatorPlacementClassifier.SupplyPlatform;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.StationaryPlatform;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.mods.run.RunHandle;

import java.util.List;

/** Two independent mounts. The room owns their lifetime. The act's native
 * instances own their routine, rider contact, mapping and palette. */
final class RunwayLedge {
    static final int LEFT = RunHandle.StopView.LEFT_PLATFORM;
    private static final int RIGHT = RunHandle.StopView.RIGHT_PLATFORM;
    private final SupplyPlatform profile;
    private final PatternDesc[] terrain;
    private final int top;
    final ObjectInstance left, right;

    RunwayLedge(LevelManager level, RunwayStopRunner runner, int origin, int floor) {
        var classifier = ObjectManagerInternalAccess.placementClassifier(level.objectManager);
        profile = classifier.supplyPlatform(level.getCurrentZone(), level.getCurrentAct());
        top = floor - (profile == null ? 72 : profile.rise());
        terrain = profile == null ? bank(level, level.runway.foregroundStrip(), floor) : null;
        var contacts = runner == null ? level.objectManager : runner.contacts();
        left = place(level.objectManager, contacts, origin, LEFT);
        right = place(level.objectManager, contacts, origin, RIGHT);
    }

    private ObjectInstance place(ObjectManager source, ObjectManager contacts, int origin, int x) {
        if (profile == null) return RunwaySupport.platform(x - 32, x + 32, top);
        var platform = ObjectManagerInternalAccess.placePlatform(source, contacts, profile.at(origin + x, top));
        if (profile.held()) platform.prepareHeldPose();
        return platform;
    }

    static boolean fits(int x) {
        int distance = Math.min(Math.abs(x - LEFT), Math.abs(x - RIGHT));
        return distance == 0 || distance == 16;
    }

    int top(int x) {
        if (profile == null) return top;
        var mount = (StationaryPlatform) (x < (LEFT + RIGHT) / 2 ? left : right);
        return mount.getY() - profile.topOffset() + mount.deckDisplacement();
    }

    void step(LevelManager level, RunwayStopRunner runner, int origin, int viewLeft) {
        step(level, runner, origin, viewLeft, LEFT, left);
        step(level, runner, origin, viewLeft, RIGHT, right);
    }

    private void step(LevelManager level, RunwayStopRunner runner, int origin, int viewLeft,
                      int x, ObjectInstance body) {
        if (body instanceof StationaryPlatform platform && body instanceof SolidObjectProvider solid) {
            if (platform.getX() != origin + x) platform.placeStationaryX(origin + x);
            int half = solid.getSolidParams().halfWidth();
            int screenX = viewLeft + x;
            boolean visible = screenX + half >= 0 && screenX - half < CameraPresentationAccess.width(level.camera);
            if (runner != null) runner.stepPlatform(platform, visible, profile.held());
            else ObjectManagerInternalAccess.stepPlatform(level.objectManager, platform,
                    level.camera.getFocusedSprite(), visible, profile.held());
        } else {
            ((RunwaySupport) body).place(origin);
            if (runner != null) runner.touch(body);
            else level.objectManager.processImmediateInlineSolidCheckpoint(body, level.camera.getFocusedSprite(), List.of());
        }
    }

    void draw(LevelManager level, int origin, int yOffset) {
        if (profile == null) {
            drawBank(level, origin + LEFT, top + yOffset);
            drawBank(level, origin + RIGHT, top + yOffset);
            return;
        }
        // A held room moves independently of the script's camera. Reproject
        // the two mappings from the private contact coordinates as one group.
        int shift = origin + LEFT - left.getX();
        if (shift == 0 && yOffset == 0) {
            drawObjects();
        } else {
            var graphics = level.graphicsManager;
            var frame = SpritePresentationRenderer.prepare(graphics, left.getX() - LEFT, top - 32, this::drawObjects);
            SpritePresentationRenderer.draw(graphics, frame, origin, top - 32 + yOffset, layer -> true);
        }
    }

    private void drawObjects() {
        ((StationaryPlatform) left).drawStationary();
        ((StationaryPlatform) right).drawStationary();
    }

    private void drawBank(LevelManager level, int centre, int y) {
        for (int cell = 0; cell < 4; cell++) {
            int source = cell * 4 % terrain.length;
            for (int i = 0; i < 4; i++) {
                level.graphicsManager.renderPattern(terrain[source + i],
                        centre - 32 + cell * Chunk.CHUNK_WIDTH + (i & 1) * 8, y + (i >> 1) * 8);
            }
        }
    }

    // Acts whose ledges are layout art use the top course of the exit bank.
    // Retain whole cells, including their palette, quadrant order and flips.
    private static PatternDesc[] bank(LevelManager level, LevelRunway.Strip strip, int floor) {
        var recipe = strip.recipe();
        // A five-argument strip inherits its surface from the grounded rider.
        int row = recipe.floorY() == 0 ? floor : recipe.floorY();
        int n = Math.min(4, recipe.sourceWidth() / Chunk.CHUNK_WIDTH);
        var result = new PatternDesc[n * 4];
        for (int cell = 0; cell < n; cell++) {
            var desc = strip.chunkAt(recipe.left() + cell * Chunk.CHUNK_WIDTH, row);
            var chunk = level.level.getChunk(desc.getChunkIndex());
            int xFlip = desc.getHFlip() ? 1 : 0;
            int yFlip = desc.getVFlip() ? 1 : 0;
            for (int i = 0; i < 4; i++) {
                var tile = chunk.getPatternDesc((i & 1) ^ xFlip, (i >> 1) ^ yFlip);
                result[cell * 4 + i] = new PatternDesc(tile.get() ^ xFlip << 11 ^ yFlip << 12);
            }
        }
        return result;
    }
}
