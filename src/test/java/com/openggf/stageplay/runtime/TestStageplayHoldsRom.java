package com.openggf.stageplay.runtime;

import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.RenderPriority;
import com.openggf.io.PixelImage;
import com.openggf.io.PngCodec;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayScene;
import com.openggf.stageplay.StageplayStaging;
import com.openggf.stageplay.StageplayStaging.Hold;
import com.openggf.stageplay.StageplayStaging.HoldLayer;
import com.openggf.stageplay.StageplayStore;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/** Holds place items on their holders in the shared native world, and survive seeking. */
@RequiresRom(SonicGame.SONIC_3K)
class TestStageplayHoldsRom {
    @TempDir Path directory;

    @BeforeEach void graphics() { EngineServices.current().graphics().initHeadless(); }

    private static StageplayLiveWorld world(SceneRomLibrary library) {
        return SessionManager.getCurrentGameplayMode() == null ? StageplayLiveWorld.openOffline(library)
                : StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode());
    }

    private static SceneRomLibrary library() throws Exception {
        return SceneRomLibrary.open(Map.of("s3k", RomTestUtils.ensureSonic3kRomAvailable().toPath()));
    }

    /**
     * Three Islands' death-egg-escape hand-keys the Master Emerald every two frames to sit 42 px
     * above Knuckles. One hold replaces those keys and lands on the same pixels; the mod's own
     * scene file is read, never changed.
     */
    @Test void oneHoldReplacesTheHandKeyedMasterEmerald() throws Exception {
        var original = StageplayStore.read(Path.of("examples/three-islands/src/main/resources/stageplay/death-egg-escape.stageplay"));
        var emerald = original.objectActors().stream().filter(a -> a.objectId() == 0xB0).findFirst().orElseThrow();
        // Keep the authored lift up to frame 144 and the keys each scene change needs (one hides it);
        // the two-frame follow keys go.
        var changes = original.sceneChanges().stream().map(SceneChange::frame).toList();
        var kept = new ArrayList<ObjectKey>();
        for (var key : emerald.keys()) if (key.frame() <= 144 || changes.contains(key.frame())) kept.add(key);
        assertTrue(emerald.keys().size() > 250 && kept.size() <= 6, "keys " + emerald.keys().size() + " -> " + kept.size());
        var actors = new ArrayList<ObjectActor>();
        for (var actor : original.objectActors()) actors.add(actor == emerald ? new ObjectActor(actor.id(), actor.name(),
                actor.gameId(), actor.zone(), actor.act(), actor.objectId(), actor.subtype(), actor.layoutIndex(), kept,
                actor.commands(), actor.sourceKind()) : actor);
        var held = original.withObjectActors(actors);
        var scene = new StageplayScene(held, new StageplayStaging(List.of(),
                List.of(new Hold("lift", 144, emerald.id(), "knuckles", 0, -42, HoldLayer.FRONT))));
        var handKeyed = new java.util.HashMap<Integer, ObjectKey>();
        emerald.keys().forEach(k -> handKeyed.put(k.frame(), k));
        int compared = 0;
        try (var library = library(); var world = world(library)) {
            for (int frame = 146; frame < 754; frame += 2) {
                var resolved = world.resolve(scene, StageplayTimeline.sample(held, frame));
                var knuckles = resolved.actors().stream().filter(a -> a.actorId().equals("knuckles")).findFirst().orElseThrow();
                var object = resolved.world().objects().stream().filter(o -> emerald.id().equals(o.actorId())).findFirst().orElseThrow();
                // A Live holder is carried from its native centre pixel; the sample reports subpixels.
                assertEquals(knuckles.x(), object.x(), 1, "frame " + frame);
                assertEquals(knuckles.y() - 42, object.y(), 1, "frame " + frame);
                var key = handKeyed.get(frame);
                if (key != null && key.visible()) {
                    assertEquals(key.x(), object.x(), 1, "hand key x, frame " + frame);
                    assertEquals(key.y(), object.y(), 1, "hand key y, frame " + frame);
                    compared++;
                }
            }
        }
        assertTrue(compared > 250, "compared " + compared);
    }

    @Test void heldPropsMirrorLayerDropAndSeekBackAcrossTheDrop() throws Exception {
        Files.createDirectories(directory.resolve("props"));
        int[] pixels = new int[16 * 8];
        java.util.Arrays.fill(pixels, 0xFFE8A447);
        PngCodec.write(directory.resolve("props/box.png"), new PixelImage(16, 8, pixels));
        var hero = new Actor("hero", "Hero", "s3k", "sonic", List.of(
                new ActorKey(0, 200, 900, 0, -1, Facing.RIGHT, true, 1, Interpolation.LINEAR),
                new ActorKey(10, 300, 900, 0, -1, Facing.LEFT, true, 1, Interpolation.HOLD)));
        var document = StageplayDocument.empty("s3k", 0, 0, 100, 800, 320, 224)
                .withSet(new SetSource("s3k", 0, 0, "", "")).withDurationFrames(60).withActors(List.of(hero));
        var box = new StageplayStaging.Prop("box", "Box", "props/box.png", 16, 8, 8, 4, 8, 3, false,
                List.of(new StageplayStaging.PropKey(0, 150, 900, Facing.RIGHT, true, -1, Interpolation.HOLD)));
        var scene = new StageplayScene(document, new StageplayStaging(List.of(box), List.of(
                new Hold("take", 5, "box", "hero", 7, 4, HoldLayer.FRONT),
                new Hold("swap", 20, "box", "hero", 7, 4, HoldLayer.BEHIND),
                Hold.drop("drop", 30, "box"))));
        try (var library = library(); var world = world(library)) {
            world.setAssetReader(path -> Files.readAllBytes(directory.resolve(path)));
            world.resolve(scene, StageplayTimeline.sample(document, 0));
            var free = world.propPlacement("box");
            assertEquals(150, free.x(), 0); assertEquals(900, free.y(), 0);
            assertEquals(3, free.bucket(), "an unheld prop uses its own display list");

            world.resolve(scene, StageplayTimeline.sample(document, 5));
            var right = world.propPlacement("box");
            assertEquals(250 + 7, right.x(), 0, "carried at the holder's offset");
            assertEquals(904, right.y(), 0);
            assertEquals(Facing.RIGHT, right.facing());
            assertEquals(RenderPriority.PLAYER_DEFAULT - 1, right.bucket(), "FRONT is one list nearer");

            world.resolve(scene, StageplayTimeline.sample(document, 15));
            var left = world.propPlacement("box");
            assertEquals(300 - 7, left.x(), 0, "a left-facing holder mirrors the offset");
            assertEquals(Facing.LEFT, left.facing(), "and the item");

            world.resolve(scene, StageplayTimeline.sample(document, 25));
            assertEquals(RenderPriority.PLAYER_DEFAULT + 1, world.propPlacement("box").bucket(), "BEHIND is one list further");

            var afterDrop = world.resolve(scene, StageplayTimeline.sample(document, 45));
            var dropped = world.propPlacement("box");
            assertEquals(293, dropped.x(), 0, "a dropped item stays where it was released");
            assertEquals(Facing.LEFT, dropped.facing());
            assertTrue(afterDrop.world().objects().stream().anyMatch(o -> "box".equals(o.actorId()) && o.x() == 293));

            // Seek back before the drop, then forward again: the landing spot is restored state, not recomputed.
            world.resolve(scene, StageplayTimeline.sample(document, 25));
            assertEquals(RenderPriority.PLAYER_DEFAULT + 1, world.propPlacement("box").bucket());
            world.resolve(scene, StageplayTimeline.sample(document, 3));
            assertEquals(150, world.propPlacement("box").x(), 0, "before the first hold the prop is free again");
            assertEquals(afterDrop, world.resolve(scene, StageplayTimeline.sample(document, 45)));
            assertEquals(dropped, world.propPlacement("box"));
        }
    }
}
