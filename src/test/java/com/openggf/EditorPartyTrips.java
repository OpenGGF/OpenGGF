package com.openggf;

import com.openggf.editor.EditorPlacementIdAllocator;
import com.openggf.editor.project.CoopProjects;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectSpawnValidator;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.GameMode;
import com.openggf.game.WorkshopVisits;
import com.openggf.game.coop.CoopLobby;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.internal.StockActs;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.StorageLocations;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.WorkshopInGame.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

final class EditorPartyTrips {
    static void playStockProject(LiveEngineScript live, Path home) throws Exception {
        var storage = StorageLocations.rootedAt(home);
        Files.createDirectories(storage.projects());
        WorkshopVisits.join(live, GameId.S2);
        makeLevels(live, GameId.S2, storage);
        returnToHub(live);
        WorkshopVisits.join(live, GameId.S2);
        join(live, GameId.S2, 1, true, 2);
        level(live);
        var world = GameServices.level().getWorldSession();
        assertEquals(2, CoopRoster.from(world).activeCount());
        var selected = world.resolvedGameModule().getGameService(CoopSession.class);
        assertEquals(new CoopProjects().list(GameId.S2, storage).getLast().start(), selected.start());
        assertNull(world.resolvedGameModule().getGameService(WorkshopLaunch.class));
    }

    static void visit(LiveEngineScript live, GameId game, Path home, List<CharacterLibrary.Entry> saved) throws Exception {
        var storage = StorageLocations.rootedAt(home);
        Files.createDirectories(storage.projects());
        makeLevels(live, game, storage);
        returnToHub(live);
        var catalogue = new CoopProjects();
        var starts = catalogue.list(game, storage);
        assertEquals(game == GameId.SCD ? 1 : 2, starts.size());
        WorkshopVisits.join(live, game);
        for (int i = starts.size() - 1; i >= 0; i--) {
            var choice = starts.get(i);
            boolean copied = choice.label().equals("Night Shift");
            int count = !copied || game == GameId.SCD ? 4 : game == GameId.S1 ? 2 : 3;
            join(live, game, i, i == starts.size() - 1, count);
            level(live);
            var world = GameServices.level().getWorldSession();
            var roster = CoopRoster.from(world);
            var selection = world.resolvedGameModule().getGameService(CoopSession.class);
            assertEquals(choice.start(), selection.start());
            String agreement = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(selection);
            assertFalse(agreement.contains(choice.label()));
            assertFalse(agreement.contains(home.toString()));
            assertFalse(agreement.contains(saved.getFirst().design().name()));
            var looks = world.resolvedGameModule().getGameService(WorkshopLaunch.class);
            for (int p = 0; p < count; p++) assertEquals(saved.get(p).design(), looks.looks().get(p).orElseThrow());
            assertEquals(count, roster.members().size());
            live.frames(55);
            assertEquals(count, roster.members().stream().map(p -> p.getCentreX()).distinct().count());
            if (game == GameId.SCD || choice.label().equals("Ribbon Run")) {
                ride(live, game, roster);
            } else {
                pads(live, GLFW_GAMEPAD_BUTTON_START, 0);
                pads(live, GLFW_GAMEPAD_BUTTON_DPAD_UP, 0);
                pads(live, GLFW_GAMEPAD_BUTTON_A, 0);
                pads(live, GLFW_GAMEPAD_BUTTON_A, 0);
            }
            live.until("return after project", 1200,
                    () -> live.engine().getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN);
            live.frames(45);
            assertEquals(starts, catalogue.list(game, storage));
            var file = storage.projects().resolve((copied ? "STOCK_COPY" : "FLAT_GROUND") + ".ogfproject");
            assertEquals(choice.contentDigest(), EditorProjectStore.revision(file));
            var reopened = new EditorProjectStore().open(file);
            assertFalse(reopened.isModified());
            assertEquals(choice.label(), reopened.metadata().name());
            if (game == GameId.S2 && !copied) checkRefusals(storage, reopened, selection);
        }
    }

    private static void checkRefusals(StorageLocations home, com.openggf.editor.project.EditorProjectDocument doc,
                                      CoopSession session) throws Exception {
        // A separate editor save has space for two people but not for four.
        doc.setMetadata(doc.metadata().withName("Small ledge").withStart(48, doc.metadata().startY()));
        var file = home.projects().resolve("ledge.ogfproject");
        var store = new EditorProjectStore();
        store.save(file, doc);
        var catalogue = new CoopProjects();
        var start = catalogue.list(session.game(), home).stream()
                .filter(row -> row.label().equals("Small ledge")).findFirst().orElseThrow().start();
        var full = CoopSession.campaign(session.game(), start, session.seats(), session.camera());
        assertEquals(com.openggf.i18n.UiMessages.text("coop.project.room"), catalogue.resolve(full).reason());
        var pair = CoopSession.campaign(session.game(), start, session.seats().subList(0, 2), session.camera());
        assertNotNull(catalogue.resolve(pair).level());
        doc.setMetadata(doc.metadata().withName("Changed"));
        store.save(file, doc);
        assertEquals(com.openggf.i18n.UiMessages.text("coop.project.changed"), catalogue.resolve(pair).reason());
    }

    private static void makeLevels(LiveEngineScript live, GameId game, StorageLocations storage) throws Exception {
        var store = new EditorProjectStore();
        join(live, game, -1, false, 4);
        level(live);
        var module = GameServices.level().getGameModule();
        int zone = switch (game) {case S1 -> 1; case S2 -> 0; case S3K -> 3; default -> 0;};
        var source = game == GameId.SCD ? GameServices.level().getCurrentLevel()
                : module.getGameService(StockActs.class).read(GameServices.rom().getRom(), zone, 0);
        for (var template : List.of(EditorStarterTemplates.Template.STOCK_COPY, EditorStarterTemplates.Template.FLAT_GROUND)) {
            if (!EditorStarterTemplates.isSupported(game, template)) continue;
            var library = game == GameId.S2 && template != EditorStarterTemplates.Template.STOCK_COPY
                    ? module.getGameService(StockActs.class).read(GameServices.rom().getRom(), 3, 0) : source;
            var identity = library instanceof com.openggf.game.internal.NativeProjectLevel nativeLevel
                    ? nativeLevel.nativeProjectSource().mediaIdentity() : "local";
            var result = EditorStarterTemplates.start(module, library, library == source ? zone : 3, 0, identity, template,
                    template == EditorStarterTemplates.Template.STOCK_COPY ? "Night Shift" : "Ribbon Run");
            var doc = result.document();
            if (template == EditorStarterTemplates.Template.STOCK_COPY) {
                // Set a start in the editor with a full row of ground behind it.
                var old = doc.metadata();
                int x = Math.max(old.minX() + 96, old.startX() + 48);
                var terrain = doc.level();
                int y = old.startY() - 64;
                while (y < old.startY() + 160 && !EditorProjectSpawnValidator.insideTerrain(terrain, x, y)) y++;
                doc.setMetadata(old.withStart(x, y - 40));
            }
            var m = doc.metadata();
            assertNotEquals(EditorStarterTemplates.Outcome.FRESH, result.outcome(), "Must exercise the original layout");
            var ids = new EditorPlacementIdAllocator(doc.level());
            if (doc.nativeSource() != null) {
                var sign = doc.level().getObjects().stream().filter(o -> o.objectId() == 0x17).findFirst().orElseThrow();
                doc.level().moveObjectSpawn(sign, sign.withPosition(m.startX() + 100, m.startY()));
            } else {
                if (template == EditorStarterTemplates.Template.STOCK_COPY && EditorLevelCheck.findGoals(doc).isEmpty()) {
                    int y = m.startY();
                    doc.level().addObjectSpawn(new ObjectSpawn(m.startX() + 160, y, 0, 0, 0, false, y, ids.nextObjectId(),
                            "openggf", EditorLevelCheck.GOAL_SIGN));
                }
                for (int start = 210; start < 1500; start += 360)
                    for (int i = 0; i < 9; i++)
                        doc.level().addRingSpawn(new RingSpawn(start + i * 24,
                                m.startY() - 22 - 8 * (4 - Math.abs(i - 4)), ids.nextRingId()));
            }
            store.save(storage.projects().resolve(template + ".ogfproject"), doc);
        }
    }

    private static void ride(LiveEngineScript live, GameId game, CoopRoster roster) {
        var before = GameServices.level().getCurrentLevel();
        live.inEngine(() -> assertTrue(roster.members().getLast().applyCrushDeath()));
        live.frames(200);
        assertFalse(roster.returning(roster.members().getLast()));
        assertFalse(roster.members().getLast().getDead());
        live.inEngine(() -> roster.members().forEach(p -> assertTrue(p.applyPitDeath())));
        live.until("team restart", 700, () -> before != GameServices.level().getCurrentLevel()
                && live.engine().getCurrentGameMode() == GameMode.LEVEL);
        live.frames(50);
        assertEquals(4, roster.members().size());
        assertTrue(roster.members().stream().noneMatch(p -> p.getDead() || p.isHidden()));
        for (int i = 0; i < 600 && live.engine().getCurrentGameMode() == GameMode.LEVEL; i++) {
            int tick = i;
            live.gamepads(java.util.stream.IntStream.range(0,4).mapToObj(index -> {
                boolean[] buttons = new boolean[15];
                buttons[GLFW_GAMEPAD_BUTTON_DPAD_RIGHT] = tick >= index * 3;
                return new com.openggf.platform.HostGamepads.Sample(index, "Xbox", buttons, new float[6]);
            }).toList());
            String out = System.getProperty("openggf.projectFilm");
            if (out != null && game == GameId.S2 && i < 323) live.picture(Path.of(out, "%04d.png".formatted(i)));
            else live.frame();
        }
        pads(live, -1, -1);
    }

    private static void capture(LiveEngineScript live, String out, int start, int end) {
        for (int i = start; i < end; i++) live.picture(Path.of(out, "menu%04d.png".formatted(i)));
    }

    private static void confirmAll(LiveEngineScript live, int count) {
        if (count == 4) pads(live, GLFW_GAMEPAD_BUTTON_A, -1);
        else for (int seat = 0; seat < count; seat++) pads(live, GLFW_GAMEPAD_BUTTON_A, seat);
    }

    private static void join(LiveEngineScript live, GameId game, int index, boolean first, int count) {
        pads(live, -1, -1);
        confirmAll(live, count);
        if (index >= 0) for (int i = 0; i < CoopLobby.stockChoices(game.code()).size(); i++)
            pads(live, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, -1);
        confirmAll(live, count);
        if (index >= 0) {
            String out = System.getProperty("openggf.projectFilm");
            pads(live, GLFW_GAMEPAD_BUTTON_DPAD_LEFT, 0);
            if (first) {
                if (out != null) live.picture(Path.of(out, game.code() + "-stock.png"));
                pads(live, GLFW_GAMEPAD_BUTTON_DPAD_UP, 0);
            }
            boolean film = out != null && game == GameId.S2 && index == 0;
            if (film) capture(live, out, 0, 40);
            // The last choice is still selected on returning from the first project.
            if (game != GameId.SCD) pads(live, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, 0);
            if (out != null) live.picture(Path.of(out, game.code() + "-choice" + index + ".png"));
            if (film) capture(live, out, 40, 106);
            pads(live, GLFW_GAMEPAD_BUTTON_A, 0);
            if (film) capture(live, out, 106, 191);
            if (out != null) WorkshopVisits.captureJoin(live, Path.of(out, game.code() + "-ready" + index + ".png"));
        }
        pads(live, GLFW_GAMEPAD_BUTTON_START, 0);
    }
}
