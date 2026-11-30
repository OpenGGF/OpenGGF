package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesMhz2Instance;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.Arguments;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Ordinary MHZ2 entry must retain the placed Knuckles actor until its camera gate opens. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kMhzAct2EntryHeadless {
    @AfterEach void reset() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
    }

    static Stream<Arguments> nativeEntryCases() {
        return Stream.of(WidescreenAspect.values()).flatMap(width -> Stream.of(
                Arguments.of(width, "sonic", ""), Arguments.of(width, "tails", ""),
                Arguments.of(width, "sonic", "tails")));
    }

    @ParameterizedTest @MethodSource("nativeEntryCases")
    void coldEntryPressesLiftsAndReleasesNativeTeamWithReplay(
            WidescreenAspect aspect, String main, String sidekick) {
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, main);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, sidekick);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.resolveDisplayAspect();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, aspect.pixelWidth());
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear(); TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(7, 1)
                .withFreshLevelStartLifecycle().build();
        assertEquals(aspect.pixelWidth(), fixture.camera().getWidth());
        boolean press = false, lift = false, release = false, retired = false;
        boolean floorGrabReplayed = false;
        boolean followerWasLifted = false;
        var mhz = (MhzZoneRuntimeState) GameServices.zoneRuntimeState();
        var floorGrabCharacters = new java.util.HashSet<com.openggf.game.CharacterKey>();
        var registry = fixture.gameplayMode().getRewindRegistry();
        for (int frame = 0; frame < 1400; frame++) {
            right(fixture);
            var player = fixture.sprite();
            assertFalse(player.getDead(), "entry death at " + frame);
            var participants = new java.util.ArrayList<com.openggf.sprites.playable.AbstractPlayableSprite>();
            participants.add(player);
            participants.addAll(GameServices.sprites().getRegisteredSidekicks());
            for (var participant : participants) {
                if (participant.isObjectMappingFrameControl() && participant.getRenderVFlip()) {
                    int base = participant.characterKey().equals(com.openggf.game.CharacterKey.TAILS)
                            ? 0xA7 : 0xB4;
                    assertTrue(participant.getMappingFrame() == base
                                    || participant.getMappingFrame() == base + 1,
                            "RawAni_65EB0 must use character identity: " + participant.getCode());
                    floorGrabCharacters.add(participant.characterKey());
                }
            }
            boolean replay = false;
            if (!floorGrabReplayed && player.isObjectMappingFrameControl() && player.getRenderVFlip()) {
                floorGrabReplayed = true;
                replay = true;
            }
            if (!press && player.isObjectControlled()) { press = true; replay = true; }
            if (!lift && press && player.getCentreY() < 1700 && player.isObjectControlled()) {
                assertTrue(player.isHighPriority(), "loc_6339C puts the lifted player in front of terrain");
                lift = true; replay = true;
            }
            if (lift && player.isObjectControlled()) {
                assertEquals(0, player.getYSpeed(), "carrier motion must not overwrite player y_vel");
                var follower = participants.size() > 1 ? participants.get(1) : null;
                followerWasLifted |= follower != null && follower.isObjectControlled()
                        && follower.isHighPriority();
                boolean followerReleasedFirst = followerWasLifted && follower != null
                        && !follower.isObjectControlled();
                // loc_633D6 (sonic3k.asm:130585-130608) clears the shared flag
                // on either carrier's release. P1 can still be in flight.
                assertEquals(!followerReleasedFirst, mhz.isLeafBlowerCutsceneFlagSet(),
                        "the cutscene flag stays set until a carrier releases");
                // loc_54E24 (sonic3k.asm:112550-112564) selects the ordinary
                // minimum from P1's Y once the shared flag clears.
                int minimum = followerReleasedFirst
                        ? (player.getCentreY() >= 0x5C0 ? 0x98 : 0x380)
                        : com.openggf.camera.NativeViewportFraming.visibleLeft(0x3D0, aspect.pixelWidth());
                assertEquals(minimum, fixture.camera().getMinX(),
                        "the shared flag selects the owner of the camera minimum");
                assertTrue(player.getCentreY() >= fixture.camera().getY()
                                && player.getCentreY() < fixture.camera().getY() + 224,
                        "camera must follow the carrier above the lower-route Y limit at frame " + frame);
            }
            boolean controllerAlive = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .anyMatch(o -> o instanceof com.openggf.game.sonic3k.objects.CutsceneKnucklesMhz2Instance
                            && !o.isDestroyed());
            if (lift && !controllerAlive && !retired && player.isObjectControlled()) {
                retired = true;
                replay = true; // restore the independent carrier after Knuckles has gone
            }
            if (replay) {
                var saved = registry.capture(); String before = observed(fixture);
                for (int n = 0; n < 30; n++) right(fixture);
                String expected = observed(fixture);
                registry.restore(saved); assertEquals(before, observed(fixture), "restore at " + frame);
                for (int n = 0; n < 30; n++) right(fixture);
                assertEquals(expected, observed(fixture), "forward replay at " + frame);
                registry.restore(saved);
                // Input is held Right throughout, so the runner's input history is unchanged.
            }
            if (lift && !player.isObjectControlled()) { release = true; break; }
        }
        assertTrue(floorGrabReplayed, "floor-grab phase must restore and replay");
        assertTrue(floorGrabCharacters.contains(com.openggf.game.CharacterKey.parsePersisted(main)), "leader floor-grab phase must be observed");
        if (!sidekick.isEmpty()) assertTrue(floorGrabCharacters.contains(com.openggf.game.CharacterKey.parsePersisted(sidekick)),
                "follower floor-grab phase must be observed");
        assertTrue(press, "placed controller must survive pre-activation loading");
        assertTrue(lift, "leaf blower must carry Sonic above the blocked lower passage");
        assertTrue(retired, "offscreen Knuckles must retire while the independent lift continues");
        assertTrue(release, "the lift must return player control");
        assertFalse(fixture.sprite().isHighPriority(), "loc_633D6 clears lift priority on release");
        assertEquals(7, GameServices.level().getCheckpointState().getLastCheckpointIndex());
    }

    @ParameterizedTest @EnumSource(WidescreenAspect.class)
    void knucklesSwitchRetainsNativeOwnershipAfterParentDeletionAndReplays(WidescreenAspect aspect) {
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.resolveDisplayAspect();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, aspect.pixelWidth());
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear(); TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(7, 1)
                .withFreshLevelStartLifecycle().build();
        assertEquals(aspect.pixelWidth(), fixture.camera().getWidth());
        var level = GameServices.level(); var manager = level.getObjectManager();
        var placement = level.getCurrentLevel().getObjects().stream()
                .filter(p -> p.objectId() == Sonic3kObjectIds.CUTSCENE_KNUCKLES && p.subtype() == 0x20)
                .findFirst().orElseThrow();
        // Shipped Object Pos/2.bin row14; decoded through the actual ROM level.
        assertEquals(0x4E8, placement.x()); assertEquals(0x7EC, placement.y());
        AbstractObjectInstance child = null;
        for (int frame = 0; frame < 400; frame++) {
            right(fixture);
            assertFalse(fixture.sprite().getDead(), "native switch approach death at " + frame);
            child = switchChild(manager.getActiveObjects());
            if (child != null) break;
        }
        assertNotNull(child, "ordinary native MHZ2 entry must admit its actual placed switch owner");
        assertTrue(manager.activeObjectsOfType(CutsceneKnucklesMhz2Instance.class).isEmpty(),
                "loc_6311A deletes the placed parent after allocating its independent switch");
        assertEquals(0x4E0, child.getX()); assertEquals(0x7EC, child.getY());
        assertFalse(fixture.sprite().isControlLocked(), "Knuckles does not enter the Sonic press sequence");
        var registry = fixture.gameplayMode().getRewindRegistry();
        var saved = registry.capture(); // must not retain an ObjectRef to the native-erased parent
        fixture.stepIdleFrames(30); var forward = registry.capture();
        manager.removeDynamicObject(switchChild(manager.getActiveObjects()));
        registry.restore(saved); sameWorld(saved, registry.capture(), "independent switch recreation");
        var restored = switchChild(manager.getActiveObjects());
        assertNotNull(restored); assertNotSame(child, restored);
        assertEquals(0x4E0, restored.getX()); assertEquals(0x7EC, restored.getY());
        fixture.stepIdleFrames(30); sameWorld(forward, registry.capture(), "independent switch replay");
    }

    private static AbstractObjectInstance switchChild(java.util.Collection<ObjectInstance> objects) {
        return objects.stream().filter(o -> !o.isDestroyed()
                        && o.getClass().getSimpleName().equals("Mhz2KnucklesRouteSwitchChild"))
                .map(AbstractObjectInstance.class::cast).findFirst().orElse(null);
    }

    private static void sameWorld(CompositeSnapshot expected, CompositeSnapshot actual, String label) {
        assertEquals(expected.entries().keySet(), actual.entries().keySet(), label);
        for (var key : expected.entries().keySet()) {
            var differences = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(differences.isEmpty(), () -> label + " " + key + ": " + differences);
        }
    }

    private static void right(HeadlessTestFixture fixture) {
        fixture.stepFrame(false, false, false, true, false);
    }

    private static String observed(HeadlessTestFixture fixture) {
        var p = fixture.sprite(); var c = fixture.camera();
        var objects = GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> !o.isDestroyed())
                .map(o -> o.getClass().getName() + (o.getSpawn() == null ? ":fixed" : ":" + o.getX() + ":" + o.getY()))
                .sorted().toList();
        return p.getCentreX() + ":" + p.getCentreY() + ":" + p.getXSpeed() + ":" + p.getYSpeed()
                + ":" + p.isObjectControlled() + ":" + p.isHighPriority() + ":" + p.getRenderVFlip()
                + ":" + p.getAnimationId() + ":" + p.getMappingFrame()
                + ":" + c.getX() + ":" + c.getY() + ":" + c.getMinX() + ":" + objects;
    }
}
