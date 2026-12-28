package com.openggf.stageplay.runtime;

import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.RenderPriority;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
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

    /**
     * An item goes with its holder: hidden while the holder is hidden or not yet present, and still
     * hidden after the holder is removed, until a drop lands it where it was last carried.
     */
    @Test void itemsHideWithAnAbsentObjectHolderAndADropKeepsTheLastCarriedSpot() throws Exception {
        var original = StageplayStore.read(Path.of("examples/three-islands/src/main/resources/stageplay/death-egg-escape.stageplay"));
        var emerald = original.objectActors().stream().filter(a -> a.objectId() == 0xB0).findFirst().orElseThrow();
        var changes = original.sceneChanges().stream().map(SceneChange::frame).toList();
        var keys = new ArrayList<ObjectKey>();
        for (var key : emerald.keys()) if (key.frame() <= 144 || changes.contains(key.frame())) keys.add(key);
        var last = keys.stream().filter(k -> k.frame() <= 144).reduce((a, b) -> b).orElseThrow();
        // Hidden from 150, back at 160, removed by the world at 170.
        keys.add(keys.indexOf(last) + 1, new ObjectKey(150, last.x(), last.y(), last.animation(), last.pose(), last.facing(),
                false, Interpolation.HOLD, ObjectMode.POSE));
        keys.add(keys.indexOf(last) + 2, new ObjectKey(160, last.x(), last.y(), last.animation(), last.pose(), last.facing(),
                true, Interpolation.HOLD, ObjectMode.POSE));
        var holder = new ObjectActor(emerald.id(), emerald.name(), emerald.gameId(), emerald.zone(), emerald.act(),
                emerald.objectId(), emerald.subtype(), emerald.layoutIndex(), keys, emerald.commands(), emerald.sourceKind());
        // A second posed emerald is the object-role item.
        var itemKeys = new ArrayList<ObjectKey>();
        for (var key : keys) if (key.frame() == 0 || changes.contains(key.frame())) itemKeys.add(key);
        var item = new ObjectActor("carried", "Carried", emerald.gameId(), emerald.zone(), emerald.act(),
                emerald.objectId(), emerald.subtype(), -1, itemKeys, List.of(), emerald.sourceKind());
        var actors = new ArrayList<ObjectActor>();
        for (var actor : original.objectActors()) actors.add(actor == emerald ? holder : actor);
        actors.add(item);
        var commands = new ArrayList<>(original.worldCommands());
        commands.add(new WorldCommand("gone", 170, WorldCommandKind.REMOVE_OBJECT, emerald.id(),
                new ObjectTarget(-1, 0, 0, 0, 0)));
        commands.sort(java.util.Comparator.comparingInt(WorldCommand::frame));
        var document = original.withObjectActors(actors).withWorldCommands(commands);
        Files.createDirectories(directory.resolve("props"));
        int[] pixels = new int[8 * 8];
        java.util.Arrays.fill(pixels, 0xFFE8A447);
        PngCodec.write(directory.resolve("props/gem.png"), new PixelImage(8, 8, pixels));
        var gem = new StageplayStaging.Prop("gem", "Gem", "props/gem.png", 8, 8, 4, 4, 8, 3, false,
                List.of(new StageplayStaging.PropKey(0, 1700, 1900, Facing.RIGHT, true, -1, Interpolation.HOLD)));
        var scene = new StageplayScene(document, new StageplayStaging(List.of(gem), List.of(
                new Hold("gemTake", 120, "gem", emerald.id(), 0, -20, HoldLayer.FRONT),
                new Hold("itemTake", 120, "carried", emerald.id(), 0, 20, HoldLayer.BEHIND),
                Hold.drop("gemDrop", 180, "gem"),
                Hold.drop("itemDrop", 180, "carried"))));
        try (var library = library(); var world = world(library)) {
            world.setAssetReader(path -> Files.readAllBytes(directory.resolve(path)));
            java.util.function.IntFunction<StageplayTimeline.Frame> at = f -> StageplayTimeline.sample(document, f);
            // The last frame before the hold is an exact 120-frame checkpoint.
            var beforeHold = world.resolve(scene, at.apply(119));
            assertTrue(beforeHold.world().objects().stream().anyMatch(o -> "carried".equals(o.actorId())));
            var carried = world.resolve(scene, at.apply(148));
            var holderAt = carried.world().objects().stream().filter(o -> emerald.id().equals(o.actorId())).findFirst().orElseThrow();
            var held = world.propPlacement("gem");
            assertTrue(held.visible());
            assertEquals(holderAt.x(), held.x(), 1); assertEquals(holderAt.y() - 20, held.y(), 1);
            var itemAt = carried.world().objects().stream().filter(o -> "carried".equals(o.actorId())).findFirst().orElseThrow();
            assertEquals(holderAt.y() + 20, itemAt.y(), 1);

            for (int frame : new int[] {155, 175}) {
                var absent = world.resolve(scene, at.apply(frame));
                var hidden = world.propPlacement("gem");
                assertFalse(hidden.visible(), "the prop hides with its holder, frame " + frame);
                assertEquals(held.x(), hidden.x(), 1, "and stays at the last carried spot, frame " + frame);
                assertTrue(absent.world().objects().stream().noneMatch(o -> "carried".equals(o.actorId())),
                        "the held object hides too, frame " + frame);
            }
            var restored = world.resolve(scene, at.apply(119));
            assertEquals(beforeHold.world().objects(), restored.world().objects(),
                    "a later hidden holder must not suppress the item at the checkpoint");
            var shown = world.resolve(scene, at.apply(165));
            assertTrue(world.propPlacement("gem").visible(), "back with its holder");
            assertTrue(shown.world().objects().stream().anyMatch(o -> "carried".equals(o.actorId())));

            var dropped = world.resolve(scene, at.apply(190));
            var landed = world.propPlacement("gem");
            assertTrue(landed.visible(), "a drop after the holder is removed shows the item");
            assertEquals(held.x(), landed.x(), 1); assertEquals(held.y(), landed.y(), 1);
            var itemLanded = dropped.world().objects().stream().filter(o -> "carried".equals(o.actorId())).findFirst().orElseThrow();
            assertEquals(itemAt.y(), itemLanded.y(), 1);

            // Seek back across the disappearance and forward again.
            world.resolve(scene, at.apply(148));
            assertTrue(world.propPlacement("gem").visible());
            assertEquals(dropped, world.resolve(scene, at.apply(190)));
            assertEquals(landed, world.propPlacement("gem"));
        }
    }

    @Test void aPropHidesWithAHiddenPlayerHolder() throws Exception {
        Files.createDirectories(directory.resolve("props"));
        int[] pixels = new int[8 * 8];
        java.util.Arrays.fill(pixels, 0xFFE8A447);
        PngCodec.write(directory.resolve("props/box.png"), new PixelImage(8, 8, pixels));
        var hero = new Actor("hero", "Hero", "s3k", "sonic", List.of(
                new ActorKey(0, 200, 900, 0, -1, Facing.RIGHT, true, 1, Interpolation.HOLD),
                new ActorKey(10, 200, 900, 0, -1, Facing.RIGHT, false, 1, Interpolation.HOLD),
                new ActorKey(20, 200, 900, 0, -1, Facing.RIGHT, true, 1, Interpolation.HOLD)));
        var document = StageplayDocument.empty("s3k", 0, 0, 100, 800, 320, 224)
                .withSet(new SetSource("s3k", 0, 0, "", "")).withDurationFrames(40).withActors(List.of(hero));
        var box = new StageplayStaging.Prop("box", "Box", "props/box.png", 8, 8, 4, 4, 8, 3, false,
                List.of(new StageplayStaging.PropKey(0, 150, 900, Facing.RIGHT, true, -1, Interpolation.HOLD)));
        var scene = new StageplayScene(document, new StageplayStaging(List.of(box),
                List.of(new Hold("take", 5, "box", "hero", 7, 0, HoldLayer.FRONT))));
        try (var library = library(); var world = world(library)) {
            world.setAssetReader(path -> Files.readAllBytes(directory.resolve(path)));
            world.resolve(scene, StageplayTimeline.sample(document, 15));
            assertFalse(world.propPlacement("box").visible());
            world.resolve(scene, StageplayTimeline.sample(document, 25));
            var back = world.propPlacement("box");
            assertTrue(back.visible()); assertEquals(207, back.x(), 0);
        }
    }
}
