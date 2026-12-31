package com.openggf.editor.project;

import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.i18n.UiMessages;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredGizmos;
import com.openggf.level.objects.authored.AuthoredObjectProperties;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Plain, friendly readiness check for an authored level project. Shared by the welcome lane's
 * Level Check sheet and the share lane's export/share flow. Every finding carries a jump target
 * when a specific spot on the level needs attention.
 */
public final class EditorLevelCheck {
    public enum Severity { BLOCKER, WARNING }

    public enum Code {
        START_OUT_OF_BOUNDS,
        START_IN_SOLID,
        NO_GROUND_UNDER_START,
        NO_GOAL,
        RING_SHORTAGE,
        ENEMY_SHORTAGE,
        GOAL_OUT_OF_BOUNDS,
        GOAL_IN_SOLID,
        GOAL_UNREACHABLE,
        MISSING_OBJECT_ART,
        /** An object that only works in the stage of the game it was made for. */
        OBJECT_NEEDS_ITS_STAGE,
        OBJECT_NEEDS_ITS_PLACE,
        UNAVAILABLE_OBJECT_KEY,
        STOCK_COLORS_CHANGED,
        SPRITE_COLORS_SHARED,
        INCOMPLETE_WARP_PAIR,
        SHARE_BLOCKER,
        SHARE_WARNING
    }

    /** Small extension point so the share lane can contribute its packaging/media checks to one unified list. */
    @FunctionalInterface
    public interface Contributor {
        void contribute(EditorProjectDocument document, Path assetRoot, GameModule module, List<Finding> findings);
    }

    public record Finding(
            Code code,
            Severity severity,
            String title,
            String guidance,
            Integer jumpX,
            Integer jumpY,
            boolean affectsSharing
    ) {
        public Finding(Code code, Severity severity, String title, String guidance, Integer jumpX, Integer jumpY) {
            this(code, severity, title, guidance, jumpX, jumpY,
                    severity == Severity.BLOCKER || code == Code.SHARE_BLOCKER || code == Code.SHARE_WARNING);
        }

        public Finding {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(severity, "severity");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(guidance, "guidance");
        }

        public boolean hasLocation() { return jumpX != null && jumpY != null; }
    }

    public record Report(List<Finding> findings) {
        public Report { findings = List.copyOf(findings); }

        public boolean readyToShare() {
            return findings.stream().noneMatch(f -> f.severity() == Severity.BLOCKER);
        }

        public boolean allClear() { return findings.isEmpty(); }

        public long blockerCount() {
            return findings.stream().filter(f -> f.severity() == Severity.BLOCKER).count();
        }

        public long warningCount() {
            return findings.stream().filter(f -> f.severity() == Severity.WARNING).count();
        }

        /** Filters to findings that block or warn when sharing/packaging a level. */
        public Report forSharing() {
            return new Report(findings.stream().filter(Finding::affectsSharing).toList());
        }
    }

    public static final String GOAL_SIGN = "openggf:authored-goal";

    private static final Set<String> BUILTIN_KEYS = Set.of(
            GOAL_SIGN,
            "openggf:camera-zone",
            "openggf:music-zone",
            "openggf:warp",
            "openggf:stageplay-trigger",
            "openggf:creation"
    );

    private EditorLevelCheck() { }

    /** Checks the document using its embedded metadata, terrain, objects and creations. */
    public static Report check(EditorProjectDocument document) {
        return check(document, null);
    }

    /** Checks the document, optionally using the active {@link GameModule} to inspect object keys and art. */
    public static Report check(EditorProjectDocument document, GameModule module) {
        return check(document, module, List.of());
    }

    /**
     * Runs the unified level check (playability + any additional {@link Contributor}s such as the
     * share lane's packaging and media checks) and returns one ordered list of findings.
     */
    public static Report check(EditorProjectDocument document, GameModule module, List<Contributor> contributors) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(contributors, "contributors");
        EditorProjectMetadata meta = document.metadata();
        Level level = document.level();
        List<Finding> findings = new ArrayList<>();

        int mapWidthPx = level.getMap().getWidth() * level.getBlockPixelSize();
        int mapHeightPx = level.getMap().getHeight() * level.getBlockPixelSize();
        int startX = meta.startX();
        int startY = meta.startY();

        // 1. Start position inside bounds and clear of solid terrain.
        boolean startValid = true;
        boolean startInBounds = document.nativeSource() != null
                ? startX >= 0 && startX < mapWidthPx && startY >= 0 && startY < mapHeightPx
                : com.openggf.editor.persistence.FullLevelExporter.startInView(meta.minX(), meta.maxX(), meta.minY(), meta.maxY(), startX, startY)
                        && startX < mapWidthPx && startY < mapHeightPx;
        if (!startInBounds) {
            startValid = false;
            findings.add(new Finding(
                    Code.START_OUT_OF_BOUNDS,
                    Severity.BLOCKER,
                    UiMessages.text("editor.welcome.check.start_out_of_bounds_title"),
                    UiMessages.text("editor.welcome.check.start_out_of_bounds_guide"),
                    Math.clamp(startX, 0, Math.max(0, mapWidthPx - 1)),
                    Math.clamp(startY, 0, Math.max(0, mapHeightPx - 1))));
        } else if (bodyOverlapsTerrain(level, startX, startY)) {
            startValid = false;
            findings.add(new Finding(
                    Code.START_IN_SOLID,
                    Severity.BLOCKER,
                    UiMessages.text("editor.welcome.check.start_in_solid_title"),
                    UiMessages.text("editor.welcome.check.start_in_solid_guide"),
                    startX, startY));
        }

        // 2. Solid ground somewhere beneath the start position.
        if (startInBounds && !hasGroundBelow(level, startX, startY, mapHeightPx)) {
            findings.add(new Finding(
                    Code.NO_GROUND_UNDER_START,
                    Severity.BLOCKER,
                    UiMessages.text("editor.welcome.check.no_ground_title"),
                    UiMessages.text("editor.welcome.check.no_ground_guide"),
                    startX, Math.min(startY + 48, Math.max(0, mapHeightPx - 16))));
        }

        // 3. Goal presence, placement, and coarse reachability (skip NO_GOAL for native SCD stages).
        List<ObjectSpawn> goals = findGoals(document);
        if (goals.isEmpty() && document.nativeSource() == null) {
            int suggestedX = Math.clamp(meta.maxX() + 160, 0, Math.max(0, mapWidthPx - 48));
            int suggestedY = Math.clamp(startY, 0, Math.max(0, mapHeightPx - 48));
            findings.add(new Finding(
                    Code.NO_GOAL,
                    Severity.BLOCKER,
                    UiMessages.text("editor.welcome.check.no_goal_title"),
                    UiMessages.text("editor.welcome.check.no_goal_guide"),
                    suggestedX, suggestedY));
        } else if (!goals.isEmpty()) {
            boolean anyReachable = false;
            int furthestX = startX;
            int furthestY = startY;
            for (ObjectSpawn goal : goals) {
                if (goal.x() < 0 || goal.x() >= mapWidthPx || goal.y() < 0 || goal.y() >= mapHeightPx) {
                    findings.add(new Finding(
                            Code.GOAL_OUT_OF_BOUNDS,
                            Severity.BLOCKER,
                            UiMessages.text("editor.welcome.check.goal_out_of_bounds_title"),
                            UiMessages.text("editor.welcome.check.goal_out_of_bounds_guide"),
                            Math.clamp(goal.x(), 0, Math.max(0, mapWidthPx - 1)),
                            Math.clamp(goal.y(), 0, Math.max(0, mapHeightPx - 1))));
                    continue;
                }
                if (EditorProjectSpawnValidator.insideTerrain(level, goal.x(), goal.y())) {
                    findings.add(new Finding(
                            Code.GOAL_IN_SOLID,
                            Severity.WARNING,
                            UiMessages.text("editor.welcome.check.goal_in_solid_title"),
                            UiMessages.text("editor.welcome.check.goal_in_solid_guide"),
                            goal.x(), goal.y()));
                }
                if (startValid) {
                    ReachResult reach = checkReachable(level, startX, startY, goal.x(), goal.y());
                    if (reach.reached) {
                        anyReachable = true;
                    } else if (reach.furthestX >= furthestX) {
                        furthestX = reach.furthestX;
                        furthestY = reach.furthestY;
                    }
                }
            }
            if (startValid && !anyReachable && goals.stream().anyMatch(
                    g -> g.x() >= 0 && g.x() < mapWidthPx && g.y() >= 0 && g.y() < mapHeightPx)) {
                findings.add(new Finding(
                        Code.GOAL_UNREACHABLE,
                        Severity.WARNING,
                        UiMessages.text("editor.welcome.check.goal_unreachable_title"),
                        UiMessages.text("editor.welcome.check.goal_unreachable_guide"),
                        furthestX, furthestY));
            }
        }

        // 4. Warp pair integrity.
        checkWarps(level, findings);

        // 5. Missing or unavailable object art / keys.
        checkObjects(document, module, findings);
        checkColors(document, module, findings);

        // 6. Optional contributors (e.g., share packaging & custom media checks).
        Path assetRoot = document.assetDirectory();
        new GoalSupplyCheck().contribute(document, assetRoot, module, findings);
        for (Contributor contributor : contributors) {
            if (contributor != null) {
                contributor.contribute(document, assetRoot, module, findings);
            }
        }

        return new Report(findings);
    }

    public static boolean isGoal(GameId game, ObjectSpawn spawn) {
        if (GOAL_SIGN.equals(spawn.objectKey())) return true;
        return spawn.objectKey() == null && (spawn.objectId() == 0x0D || spawn.objectId() == 0x3E)
                && (game == GameId.S1 || game == GameId.S2);
    }

    public static List<ObjectSpawn> findGoals(EditorProjectDocument document) {
        List<ObjectSpawn> result = new ArrayList<>();
        for (ObjectSpawn spawn : document.level().getObjects()) {
            if (isGoal(document.metadata().gameId(), spawn) || GoalSupplyCheck.finishes(spawn, document.creations())) result.add(spawn);
        }
        return result;
    }

    private static boolean bodyOverlapsTerrain(Level level, int x, int y) {
        for (int dx : new int[]{-8, 0, 8}) {
            for (int dy : new int[]{-16, 0, 16}) {
                if (EditorProjectSpawnValidator.insideTerrain(level, x + dx, y + dy)) return true;
            }
        }
        return false;
    }

    private static boolean hasGroundBelow(Level level, int startX, int startY, int mapHeightPx) {
        for (int y = Math.max(0, startY + 8); y < mapHeightPx; y += 8) {
            for (int dx : new int[]{-6, 0, 6}) {
                if (EditorProjectSpawnValidator.insideTerrain(level, startX + dx, y)) return true;
            }
        }
        return false;
    }

    private static void checkWarps(Level level, List<Finding> findings) {
        Map<String, List<ObjectSpawn>> warpsByLink = new HashMap<>();
        for (ObjectSpawn spawn : level.getObjects()) {
            if (spawn.authoredProperties() instanceof AuthoredObjectProperties.Warp warp) {
                warpsByLink.computeIfAbsent(warp.link(), ignored -> new ArrayList<>()).add(spawn);
            }
        }
        for (var entry : warpsByLink.entrySet()) {
            if (entry.getValue().size() != 2) {
                ObjectSpawn first = entry.getValue().getFirst();
                findings.add(new Finding(
                        Code.INCOMPLETE_WARP_PAIR,
                        Severity.BLOCKER,
                        UiMessages.text("editor.welcome.check.incomplete_warp_title", Map.of("link", entry.getKey())),
                        UiMessages.text("editor.welcome.check.incomplete_warp_guide"),
                        first.x(), first.y()));
            }
        }
    }

    /** The name that the library shows: Sonic 3 & Knuckles gives many numbers to other things in its second half. */
    private static String label(ObjectRegistry registry, EditorProjectDocument document, int objectId) {
        var table = document.metadata().objectZoneSet();
        String name = table != null && registry instanceof com.openggf.level.metadata.ObjectTableNameProvider tables
                ? tables.objectTableName(objectId, table) : registry.getPrimaryName(objectId);
        return name != null && !name.isBlank() ? com.openggf.editor.EditorStockObjectPalette.displayName(name)
                : String.format(Locale.ROOT, "0x%02X", objectId);
    }

    private static void checkObjects(EditorProjectDocument document, GameModule module, List<Finding> findings) {
        Level level = document.level();
        ObjectRegistry registry = module == null ? null : module.createObjectRegistry();
        var sheets = LevelObjectArt.sheets(level);
        var sourceIds = LevelObjectArt.sourceIds(level);
        boolean hasArtCatalogue = !sheets.isEmpty() || !sourceIds.isEmpty();
        boolean shared = module != null && document.nativeSource() == null;
        var stage = shared ? SourceStages.of(document) : null;
        var family = document.metadata().objectZoneSet();
        var works = new HashMap<Integer, Boolean>();
        var anywhere = new HashMap<Integer, Boolean>();

        // Sonic 1 keeps a row of rings as a thing of its own; every level can have rings.
        var ringRows = document.level().ringObjectPlacementMapping();
        for (ObjectSpawn spawn : level.getObjects()) {
            if (ringRows.containsKey(spawn)) continue;
            String key = spawn.objectKey();
            if (key != null) {
                if (registry != null && !registry.hasObjectKey(key) && !BUILTIN_KEYS.contains(key)) {
                    findings.add(new Finding(
                            Code.UNAVAILABLE_OBJECT_KEY,
                            Severity.BLOCKER,
                            UiMessages.text("editor.welcome.check.unavailable_key_title", Map.of("key", key)),
                            UiMessages.text("editor.welcome.check.unavailable_key_guide"),
                            spawn.x(), spawn.y()));
                } else if (registry == null && !BUILTIN_KEYS.contains(key) && !AuthoredGizmos.handlesKey(key)) {
                    findings.add(new Finding(
                            Code.UNAVAILABLE_OBJECT_KEY,
                            Severity.WARNING,
                            UiMessages.text("editor.welcome.check.unavailable_key_title", Map.of("key", key)),
                            UiMessages.text("editor.welcome.check.unavailable_key_guide"),
                            spawn.x(), spawn.y()));
                }
                continue;
            }
            if (shared && !works.computeIfAbsent(spawn.objectId(), id -> SourceStages.works(module, family, stage, id))) {
                findings.add(new Finding(
                        Code.OBJECT_NEEDS_ITS_STAGE,
                        Severity.BLOCKER,
                        UiMessages.text("editor.welcome.check.needs_stage_title", Map.of("label", label(registry, document, spawn.objectId()))),
                        UiMessages.text("editor.welcome.check.needs_stage_guide"),
                        spawn.x(), spawn.y()));
                continue;
            }
            if (shared && !anywhere.computeIfAbsent(spawn.objectId(), id -> SourceStages.worksAnywhere(module, family, stage, id))
                    && !SourceStages.atItsPlace(module, stage, spawn)) {
                findings.add(new Finding(
                        Code.OBJECT_NEEDS_ITS_PLACE,
                        Severity.WARNING,
                        UiMessages.text("editor.welcome.check.needs_place_title", Map.of("label", label(registry, document, spawn.objectId()))),
                        UiMessages.text("editor.welcome.check.needs_place_guide"),
                        spawn.x(), spawn.y()));
                continue;
            }
            // A level to share brings the art of what works in it; one that stays in its game has the art of its stage only.
            if (shared || isGoal(document.metadata().gameId(), spawn)) continue;
            if (registry != null && hasArtCatalogue) {
                var artKey = registry.editorPreviewArtKey(spawn.objectId());
                boolean hasSheet = artKey.isPresent() && sheets.containsKey(artKey.get());
                boolean inSource = sourceIds.contains(spawn.objectId());
                if (!hasSheet && !inSource) {
                    String label = label(registry, document, spawn.objectId());
                    findings.add(new Finding(
                            Code.MISSING_OBJECT_ART,
                            Severity.WARNING,
                            UiMessages.text("editor.welcome.check.missing_art_title", Map.of("label", label)),
                            UiMessages.text("editor.welcome.check.missing_art_guide"),
                            spawn.x(), spawn.y()));
                }
            }
        }
    }

    /** The most names a finding lists; more would not be read. */
    private static final int MOST_NAMES = 3;

    /** Ground, sprites and the game's own things share colours, so a colour changed for one also changes the others. */
    private static void checkColors(EditorProjectDocument document, GameModule module, List<Finding> findings) {
        Level level = document.level();
        if (module == null || document.nativeSource() != null) return;
        for (var sprite : com.openggf.editor.persistence.FullLevelExporter.inScoreColors(document.level(), document.metadata().gameId()))
            if (document.placedCreations(sprite.id()) > 0) findings.add(new Finding(
                    Code.SPRITE_COLORS_SHARED,
                    Severity.WARNING,
                    UiMessages.text("editor.welcome.check.score_colors_title", Map.of("name", sprite.name())),
                    UiMessages.text("editor.welcome.check.score_colors_guide"),
                    document.creationPlacements(sprite.id()).getFirst().x(), document.creationPlacements(sprite.id()).getFirst().y()));
        var registry = module.createObjectRegistry();
        var palette = new com.openggf.editor.EditorStockObjectPalette(registry);
        var sheets = LevelObjectArt.sheets(level);
        var names = new java.util.LinkedHashSet<String>();
        int x = 0, y = 0;
        var rings = level.getRingSpriteSheet();
        if (rings != null && !level.getRings().isEmpty() && changesColors(level, rings, -1)) {
            names.add(UiMessages.text("editor.welcome.check.rings"));
            x = level.getRings().getFirst().x();
            y = level.getRings().getFirst().y();
        }
        var changes = new HashMap<List<Object>, Boolean>();
        for (ObjectSpawn spawn : level.getObjects()) {
            if (spawn.objectKey() != null || palette.preview(spawn).parts().stream().noneMatch(part -> sheets.containsKey(part.artKey())
                    && changes.computeIfAbsent(List.of(part.artKey(), part.paletteLine()),
                            art -> changesColors(level, sheets.get(part.artKey()), part.paletteLine())))) continue;
            if (names.isEmpty()) {
                x = spawn.x();
                y = spawn.y();
            }
            names.add(label(registry, document, spawn.objectId()));
        }
        if (names.isEmpty()) return;
        String list = String.join(", ", names.stream().limit(MOST_NAMES).toList());
        findings.add(new Finding(
                Code.STOCK_COLORS_CHANGED,
                Severity.WARNING,
                names.size() <= MOST_NAMES ? UiMessages.text("editor.welcome.check.stock_colors_title", Map.of("things", list))
                        : UiMessages.text("editor.welcome.check.stock_colors_more_title", Map.of("things", list, "count", names.size() - MOST_NAMES)),
                UiMessages.text("editor.welcome.check.stock_colors_guide"),
                x, y));
    }

    private static boolean changesColors(Level level, com.openggf.level.render.SpriteSheet<?> sheet, int line) {
        for (int colors : LevelObjectArt.changedColors(level, sheet, line)) if (colors != 0) return true;
        return false;
    }

    private record ReachResult(boolean reached, int furthestX, int furthestY) { }

    /**
     * Coarse 16x16 chunk-grid reachability BFS from start to goal, modelling walking, climbing slopes,
     * falling, jumping up to 6 chunks (96 px) high and across gaps up to 11 chunks (176 px) wide,
     * plus linked warp endpoints. Bounded in memory and time for any valid level size.
     */
    private static ReachResult checkReachable(Level level, int startX, int startY, int goalX, int goalY) {
        int blockPx = level.getBlockPixelSize();
        int chunksPerBlock = level.getChunksPerBlockSide();
        int gridW = level.getMap().getWidth() * chunksPerBlock;
        int gridH = level.getMap().getHeight() * chunksPerBlock;
        if (gridW <= 0 || gridH <= 0 || (long) gridW * gridH > 1_000_000L) {
            return new ReachResult(true, goalX, goalY);
        }

        boolean[] solid = new boolean[gridW * gridH];
        boolean[] topSolid = new boolean[gridW * gridH];
        for (int cy = 0; cy < gridH; cy++) {
            int by = cy / chunksPerBlock;
            int localY = cy % chunksPerBlock;
            for (int cx = 0; cx < gridW; cx++) {
                int bx = cx / chunksPerBlock;
                int localX = cx % chunksPerBlock;
                int blockIndex = level.resolveCollisionBlockIndex(
                        Byte.toUnsignedInt(level.getMap().getValue(0, bx, by)), bx, by);
                if (blockIndex >= level.getBlockCount()) continue;
                ChunkDesc desc = level.getBlock(blockIndex).getChunkDesc(localX, localY);
                if (!desc.hasPrimarySolidity()) continue;
                int chunkIdx = desc.getChunkIndex();
                if (chunkIdx >= level.getChunkCount()) continue;
                int solidIdx = level.getChunk(chunkIdx).getSolidTileIndex();
                if (solidIdx <= 0 || solidIdx >= level.getSolidTileCount()) continue;
                SolidTile tile = level.getSolidTile(solidIdx);
                int maxH = 0;
                for (byte h : tile.heights) maxH = Math.max(maxH, Math.abs((int) h));
                if (maxH <= 0) continue;
                int idx = cy * gridW + cx;
                topSolid[idx] = true;
                // Only treat full-height / thick blocks as horizontally blocking walls; gentle low slopes stay passable.
                if (desc.getPrimaryCollisionMode() == com.openggf.level.CollisionMode.ALL_SOLID && maxH >= 14) {
                    solid[idx] = true;
                }
            }
        }

        // Build warp adjacency at chunk resolution.
        Map<String, List<ObjectSpawn>> warpsByLink = new HashMap<>();
        for (ObjectSpawn spawn : level.getObjects()) {
            if (spawn.authoredProperties() instanceof AuthoredObjectProperties.Warp warp) {
                warpsByLink.computeIfAbsent(warp.link(), ignored -> new ArrayList<>()).add(spawn);
            }
        }
        Map<Integer, List<Integer>> warpEdges = new HashMap<>();
        for (var list : warpsByLink.values()) {
            if (list.size() != 2) continue;
            ObjectSpawn a = list.get(0), b = list.get(1);
            int aCell = cellIndex(a.x() / 16, a.y() / 16, gridW, gridH);
            int bCell = cellIndex(b.x() / 16, b.y() / 16, gridW, gridH);
            if (aCell >= 0 && bCell >= 0) {
                warpEdges.computeIfAbsent(aCell, ignored -> new ArrayList<>()).add(bCell);
                if (((AuthoredObjectProperties.Warp) a.authoredProperties()).twoWay()
                        || ((AuthoredObjectProperties.Warp) b.authoredProperties()).twoWay()) {
                    warpEdges.computeIfAbsent(bCell, ignored -> new ArrayList<>()).add(aCell);
                }
            }
        }

        int sx = Math.clamp(startX / 16, 0, gridW - 1);
        int sy = Math.clamp(startY / 16, 0, gridH - 1);
        int gx = Math.clamp(goalX / 16, 0, gridW - 1);
        int gy = Math.clamp(goalY / 16, 0, gridH - 1);

        boolean[] visited = new boolean[gridW * gridH];
        // Track max remaining jump height (in chunks) when entering a cell so jumps cannot fly infinitely.
        byte[] bestJump = new byte[gridW * gridH];
        java.util.Arrays.fill(bestJump, (byte) -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();

        int startCell = sy * gridW + sx;
        visited[startCell] = true;
        bestJump[startCell] = 6;
        queue.add(startCell);

        int furthestX = sx;
        int furthestY = sy;

        while (!queue.isEmpty()) {
            int cell = queue.poll();
            int x = cell % gridW;
            int y = cell / gridW;
            if (Math.abs(x - gx) <= 2 && Math.abs(y - gy) <= 2) {
                return new ReachResult(true, goalX, goalY);
            }
            if (x > furthestX) {
                furthestX = x;
                furthestY = y;
            }
            boolean grounded = y + 1 < gridH && (topSolid[(y + 1) * gridW + x] || solid[(y + 1) * gridW + x]);
            int jumpLeft = grounded ? 6 : bestJump[cell];

            // Fall down (gravity).
            if (y + 1 < gridH && !solid[(y + 1) * gridW + x]) {
                enqueue(queue, visited, bestJump, (y + 1) * gridW + x, Math.max(0, jumpLeft - 1));
            }
            // Jump up while jump budget remains.
            if (jumpLeft > 0 && y - 1 >= 0 && !solid[(y - 1) * gridW + x]) {
                enqueue(queue, visited, bestJump, (y - 1) * gridW + x, jumpLeft - 1);
            }
            // Move left / right (walking on ground or steering mid-air).
            int horizCost = grounded ? 0 : 1;
            int nextBudget = grounded ? 6 : Math.max(0, jumpLeft - horizCost);
            if (grounded || jumpLeft > 0) {
                for (int dx : new int[]{-1, 1}) {
                    int nx = x + dx;
                    if (nx < 0 || nx >= gridW) continue;
                    int next = y * gridW + nx;
                    if (!solid[next]) {
                        enqueue(queue, visited, bestJump, next, nextBudget);
                    } else if (y - 1 >= 0 && !solid[(y - 1) * gridW + nx]) {
                        // Step up 1 chunk (gentle hill/stair).
                        enqueue(queue, visited, bestJump, (y - 1) * gridW + nx, Math.max(0, nextBudget - 1));
                    }
                }
            }
            // Traverse any linked warp at this cell.
            List<Integer> targets = warpEdges.get(cell);
            if (targets != null) {
                for (int target : targets) {
                    enqueue(queue, visited, bestJump, target, 6);
                }
            }
        }
        return new ReachResult(false, furthestX * 16 + 8, furthestY * 16 + 8);
    }

    private static int cellIndex(int cx, int cy, int gridW, int gridH) {
        if (cx < 0 || cx >= gridW || cy < 0 || cy >= gridH) return -1;
        return cy * gridW + cx;
    }

    private static void enqueue(ArrayDeque<Integer> queue, boolean[] visited, byte[] bestJump, int next, int budget) {
        byte b = (byte) Math.clamp(budget, 0, 12);
        if (!visited[next] || b > bestJump[next]) {
            visited[next] = true;
            bestJump[next] = b;
            queue.add(next);
        }
    }
}
