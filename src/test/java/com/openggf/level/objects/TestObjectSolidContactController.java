package com.openggf.level.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.rules.GameRules;
import com.openggf.sprites.playable.Sonic;
import com.openggf.game.solid.PlayerStandingState;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.camera.Camera;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModFaultBoundary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import com.openggf.tests.TestEnvironment;
import com.openggf.game.session.SessionManager;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

class TestObjectSolidContactController {

    @BeforeEach
    void openGameplayServices() {
        TestEnvironment.resetAll();
    }

    @AfterEach
    void closeGameplayServices() {
        SessionManager.clear();
    }


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0x10, 0x1F, 0x20, 0x21, 0x22, 0x23})
    void nonRollingKnucklesObjectLandingResetsOnlyNativeGlideAnimations(int animation) {
        var owner = new PieceSolid(spawn(), false, true);
        var manager = boundaryEnabledManager(owner);
        owner.snapshotPreUpdatePosition();
        var player = com.openggf.sprites.playable.SolidContactActorFixture.construct(ContactKnuckles::new);
        player.setAir(true);
        player.setRolling(false);
        player.applyCustomRadii(10, 10);
        player.setDoubleJumpFlag(1);
        player.setAnimationId(animation);
        player.setMappingFrame(0xC0);
        player.setAbilityMappingFrameControl(true);
        player.setForcedAnimationId(0x20);
        player.setCentreX((short) owner.getPieceX(0));
        int top = owner.getPieceParams(0).groundHalfHeight() + player.getYRadius();
        player.setCentreY((short) (owner.getPieceY(0) - 4 - top + 8));
        player.setYSpeed((short) 0x100);
        SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player);
        assertSame(owner, manager.getRidingObject(player));
        assertFalse(player.getAir());
        assertEquals(0, player.getDoubleJumpFlag());
        assertEquals(animation >= 0x20 ? 0 : animation, player.getAnimationId());
        assertEquals(0xC0, player.getMappingFrame(), "object landing follows the animation pass");
        assertEquals(-1, player.getForcedAnimationId());
    }

    private static final class ContactKnuckles extends com.openggf.sprites.playable.Knuckles {
        ContactKnuckles() {
            super("knuckles-contact", (short) 0, (short) 0);
            setGameRulesForTest(GameRules.SONIC_3K);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"0x14, 0", "0x10, 0x10"})
    void sonic2ObjectLandingClearsHang2WithoutRepublishingTheMapping(int animation, int expected) {
        TestEnvironment.configureGameModuleFixture(new com.openggf.game.sonic2.Sonic2GameModule());
        var owner = new PieceSolid(spawn(), false, true);
        var manager = boundaryEnabledManager(owner);
        owner.snapshotPreUpdatePosition();
        var player = new Sonic("sonic-contact", (short) 0, (short) 0);
        player.setCentreX((short) owner.getPieceX(0));
        int top = owner.getPieceParams(0).groundHalfHeight() + player.getYRadius();
        player.setCentreY((short) (owner.getPieceY(0) - 4 - top + 8));
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        player.setAnimationId(animation);
        player.setMappingFrame(0x6C);

        SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player);

        assertSame(owner, manager.getRidingObject(player));
        assertFalse(player.getAir());
        assertEquals(expected, player.getAnimationId());
        assertEquals(0x6C, player.getMappingFrame());
    }

    @Test
    void compatibilitySolidListenerRunsInsideCreatorFaultBoundary() {
        HostileSolidObject hostile = new HostileSolidObject(false, true);
        ObjectManager manager = boundaryEnabledManager(hostile);
        PlayableEntity player = mock(PlayableEntity.class);

        ModFaultBoundary.CallbackAborted aborted = assertThrows(
                ModFaultBoundary.CallbackAborted.class,
                () -> manager.processImmediateInlineSolidCheckpoint(
                        hostile, player, List.of()));

        assertEquals("solid-owner", aborted.owner());
        assertTrue(aborted.getCause() instanceof IllegalStateException);
    }

    @Test
    void realMultipartLandingsPublishIndependentChildStandingBits() {
        var owner = new PieceSolid(spawn(), false, true);
        var manager = boundaryEnabledManager(owner);
        // The ordinary object pass clears the constructor's first-frame solid-contact skip.
        owner.snapshotPreUpdatePosition();
        var lowerRider = landOnPiece(manager, owner, 0, "sonic-lower");
        var upperRider = landOnPiece(manager, owner, 1, "sonic-upper");

        var captured = manager.solidContacts().captureRewindState();
        assertEquals(List.of(new ObjectManagerSnapshot.SolidContactLatchKey(owner.getSpawn(), -1, false, 0)),
                keysFor(captured.standingBits(), lowerRider));
        assertEquals(List.of(new ObjectManagerSnapshot.SolidContactLatchKey(owner.getSpawn(), -1, false, 1)),
                keysFor(captured.standingBits(), upperRider));
        assertSame(owner.getSpawn(), keysFor(captured.standingBits(), lowerRider).getFirst().spawn());
        assertEquals(0, manager.getRidingPieceIndex(lowerRider));
        assertEquals(1, manager.getRidingPieceIndex(upperRider));
        assertFalse(manager.hasObjectStandingBit(lowerRider, owner),
                "the existing two-argument query is the unscoped object bit, not either child");
    }

    @Test
    void transitionContactsRetainLiveCarriedPieceWithoutRecreatingClearedOrNoncarriedBits() {
        var retained = new PieceSolid(spawn(), true, true);
        var source = boundaryEnabledManager(retained);
        var notCarried = new PieceSolid(new ObjectSpawn(300, 100, 0, 0, 0, false, 0), true, true);
        notCarried.setSlotIndex(retained.getSlotIndex() + 1);
        source.addDynamicObject(notCarried);
        retained.snapshotPreUpdatePosition();
        notCarried.snapshotPreUpdatePosition();
        var lower = landOnPiece(source, retained, 0, "sonic-transition-lower");
        var upper = landOnPiece(source, retained, 1, "tails-transition-upper");
        var excluded = landOnPiece(source, notCarried, 0, "excluded-transition-rider");

        // Use actual object-bit release and one ordinary continued-ride checkpoint:
        // both rides survive, but only lower's native piece bit is re-established.
        source.solidContacts().releaseObjectStandingLatchForAllPlayers(retained);
        SolidObjectPassTestSupport.participantCheckpoint(source, retained, lower, false);
        var sourceBefore = source.solidContacts().captureRewindState();
        var livePiece = new ObjectManagerSnapshot.SolidContactLatchKey(
                retained.getSpawn(), retained.getSlotIndex(), true, 0);
        assertEquals(List.of(livePiece), keysFor(sourceBefore.standingBits(), lower));
        assertTrue(keysFor(sourceBefore.standingBits(), upper).isEmpty());
        assertFalse(keysFor(sourceBefore.standingBits(), excluded).isEmpty());
        assertSame(retained, source.getRidingObject(lower));
        assertSame(retained, source.getRidingObject(upper));

        var target = boundaryEnabledManager(retained);
        ObjectTransitionContacts.inherit(target, source, List.of(retained));

        var transferred = target.solidContacts().captureRewindState();
        assertEquals(List.of(livePiece), keysFor(transferred.standingBits(), lower));
        assertTrue(keysFor(transferred.standingBits(), upper).isEmpty(),
                "a retained ride does not recreate an explicitly cleared piece bit");
        assertTrue(keysFor(transferred.standingBits(), excluded).isEmpty(),
                "the noncarried object's live bit belongs only to the old manager");
        assertSame(retained, target.getRidingObject(lower));
        assertSame(retained, target.getRidingObject(upper));
        assertEquals(0, target.getRidingPieceIndex(lower));
        assertEquals(1, target.getRidingPieceIndex(upper));
        assertNull(target.getRidingObject(excluded));
        assertTrue(lower.isOnObject());
        assertTrue(upper.isOnObject());
        assertSame(notCarried, source.getRidingObject(excluded));
        assertEquals(sourceBefore, source.solidContacts().captureRewindState(),
                "contact transfer must not mutate the source manager's memory");
    }

    @Test
    void freshMultipartLandingSurvivesSameFrameAirborneStateButReleasesAtTheNextFrame() {
        var owner = new PieceSolid(spawn(), true, true);
        var manager = boundaryEnabledManager(owner);
        owner.snapshotPreUpdatePosition();
        var player = landOnPiece(manager, owner, 0, "sonic-fresh-standing");
        int landingFrame = manager.solidContacts().captureRewindState().frameCounter();
        player.setAir(true);
        player.setYSpeed((short) -0x600);

        SolidObjectPassTestSupport.participantCheckpoint(manager, owner, player, false);

        assertSame(owner, manager.getRidingObject(player));
        assertTrue(player.isOnObject());
        assertEquals((short) -0x600, player.getYSpeed());
        assertEquals(landingFrame, manager.solidContacts().captureRewindState().frameCounter());
        assertFalse(keysFor(manager.solidContacts().captureRewindState().standingBits(), player).isEmpty());

        manager.solidContacts().beginInlineFrame(player, List.of(), false);
        SolidObjectPassTestSupport.participantCheckpoint(manager, owner, player, false);

        assertNull(manager.getRidingObject(player));
        assertFalse(player.isOnObject());
        assertTrue(player.getAir());
        assertEquals((short) -0x600, player.getYSpeed());
        assertTrue(keysFor(manager.solidContacts().captureRewindState().standingBits(), player).isEmpty());
    }

    @Test
    void keyProviderInvalidationCancelsTheProductionInitialDispatchAdapterBeforePublishingState() {
        ObjectManager[] manager = new ObjectManager[1];
        boolean[] armed = {false};
        int[] keyCalls = {0};
        var owner = new PieceSolid(spawn(), true, true) {
            @Override
            public boolean usesInstanceSolidStateLatchKey() {
                keyCalls[0]++;
                if (armed[0]) {
                    armed[0] = false;
                    manager[0].reset(0);
                }
                return true;
            }
        };
        manager[0] = boundaryEnabledManager(owner);
        var player = new ContactSonic("sonic-initial-key");
        try (var scope = manager[0].beginInitialProcessSprites(0, player, List.of())) {
            assertTrue(manager[0].hasActiveInitialProcessSpritesDispatch());
            keyCalls[0] = 0;
            armed[0] = true;

            RuntimeException failure = assertThrows(RuntimeException.class,
                    () -> manager[0].solidContacts().releaseObjectPushLatchForAllPlayers(owner));

            assertTrue(ObjectManagerInternalAccess.isInitialDispatchCancellation(failure));
            assertEquals(1, keyCalls[0], "the first invalidating callback must stop the key operation");
            assertFalse(manager[0].hasActiveInitialProcessSpritesDispatch());
            assertTrue(manager[0].solidContacts().captureRewindState().standingBits().isEmpty());
            assertTrue(manager[0].solidContacts().captureRewindState().pushingBits().isEmpty());
        }
    }

    @Test
    void survivorKeyInvalidationCancelsDynamicRetirementBeforeExpiry() {
        ObjectManager[] manager = new ObjectManager[1];
        boolean[] armed = {false};
        var owner = new PieceSolid(spawn(), false, false);
        var neighbor = new PieceSolid(spawn(), false, false) {
            @Override public boolean usesInstanceSolidStateLatchKey() {
                if (armed[0]) { armed[0] = false; manager[0].reset(0); }
                return false;
            }
        };
        manager[0] = boundaryEnabledManager(owner);
        manager[0].addDynamicObject(neighbor);
        try (var scope = manager[0].beginInitialProcessSprites(0,
                new ContactSonic("retirement-key-invalidation"), List.of())) {
            armed[0] = true;
            var failure = assertThrows(RuntimeException.class,
                    () -> manager[0].solidContacts().evictRetiredDynamic(owner));
            assertTrue(ObjectManagerInternalAccess.isInitialDispatchCancellation(failure));
            assertFalse(manager[0].hasActiveInitialProcessSpritesDispatch());
        }
    }

    @Test
    void removingDynamicMultipartSolidEndsBothRidesButKeepsThePlayersNativeContact() {
        var owner = new PieceSolid(spawn(), true, true);
        var manager = boundaryEnabledManager(owner);
        owner.snapshotPreUpdatePosition();
        var lowerRider = landOnPiece(manager, owner, 0, "sonic-lower-retirement");
        var upperRider = landOnPiece(manager, owner, 1, "sonic-upper-retirement");
        int lowerSlot = lowerRider.getInteractSlotIndex();
        int upperSlot = upperRider.getInteractSlotIndex();
        var before = manager.solidContacts().captureRewindState();
        assertEquals(2, before.standingBits().size(), "both real landings must establish an object-side bit");
        assertTrue(before.standingBits().stream()
                .flatMap(entry -> entry.keys().stream()).allMatch(key -> key.instanceKey()));

        manager.removeDynamicObject(owner);

        var retired = manager.solidContacts().captureRewindState();
        assertTrue(retired.standingBits().isEmpty(),
                "deleting a dynamic solid must not capture piece keys for its freed owner slot");
        assertTrue(retired.pushingBits().isEmpty());
        // DeleteObject zeroes only the object's slot (s2.asm:30329-30345): each
        // player keeps Status_OnObj and its interaction slot. The engine ride is a
        // live object reference, so it ends with the deleted instance.
        assertNull(manager.getRidingObject(lowerRider), "a ride ends with its deleted instance");
        assertNull(manager.getRidingObject(upperRider));
        assertTrue(lowerRider.isOnObject());
        assertTrue(upperRider.isOnObject());
        assertEquals(lowerSlot, lowerRider.getInteractSlotIndex());
        assertEquals(upperSlot, upperRider.getInteractSlotIndex());
    }

    @Test
    void pieceStandingSnapshotsKeepSiblingScopeAndCanonicalOrder() {
        var owner = new PieceSolid(spawn(), false, true);
        var player = mock(PlayableEntity.class);
        var manager = mock(ObjectManager.class);
        when(manager.findRestoredRidingObject(owner.getSpawn(), owner.getSlotIndex())).thenReturn(owner);
        var controller = new ObjectSolidContactController(manager);
        var first = new ObjectManagerSnapshot.SolidContactLatchKey(owner.getSpawn(), -1, false, 0);
        var second = new ObjectManagerSnapshot.SolidContactLatchKey(owner.getSpawn(), -1, false, 1);

        controller.restoreRewindState(contactState(player, owner, List.of(second, first)));
        var captured = controller.captureRewindState();
        assertEquals(List.of(first, second), keysFor(captured.standingBits(), player));
        assertFalse(controller.hasStandingLatch(player, owner), "piece keys never become an aggregate key");

        controller.restoreRewindState(contactState(player, owner, List.of(first, second)));
        assertEquals(captured, controller.captureRewindState(), "insertion order cannot change a saved world");
    }

    @Test
    void registeredPieceLatchesResolveFreshInstanceOwnersAndPlayersTwice() {
        var originalOwner = new PieceSolid(spawn(), true, true);
        var originalPlayer = mock(PlayableEntity.class);
        var originalManager = mock(ObjectManager.class);
        when(originalManager.findRestoredRidingObject(originalOwner.getSpawn(), originalOwner.getSlotIndex()))
                .thenReturn(originalOwner);
        var originalController = new ObjectSolidContactController(originalManager);
        var first = new ObjectManagerSnapshot.SolidContactLatchKey(
                originalOwner.getSpawn(), originalOwner.getSlotIndex(), true, 0);
        var second = new ObjectManagerSnapshot.SolidContactLatchKey(
                originalOwner.getSpawn(), originalOwner.getSlotIndex(), true, 1);
        originalController.restoreRewindState(contactState(
                originalPlayer, originalOwner, List.of(second, first)));
        var originalIds = new RewindIdentityTable();
        originalIds.registerPlayer(originalPlayer, PlayerRefId.mainPlayer());
        var captured = originalController.captureRewindState(RewindCaptureContext.withIdentityTable(originalIds));
        assertNull(captured.standingBits().getFirst().player());
        assertEquals(PlayerRefId.mainPlayer(), captured.standingBits().getFirst().playerId());

        for (int cycle = 0; cycle < 2; cycle++) {
            var freshOwner = new PieceSolid(originalOwner.getSpawn(), true, true);
            var freshPlayer = mock(PlayableEntity.class);
            var manager = mock(ObjectManager.class);
            when(manager.findRestoredRidingObject(freshOwner.getSpawn(), freshOwner.getSlotIndex()))
                    .thenReturn(freshOwner);
            var controller = new ObjectSolidContactController(manager);
            var ids = new RewindIdentityTable();
            ids.registerPlayer(freshPlayer, PlayerRefId.mainPlayer());
            var context = RewindCaptureContext.withIdentityTable(ids);

            controller.restoreRewindState(captured, context);
            assertSame(freshOwner, controller.getRidingObject(freshPlayer));
            assertNull(controller.getRidingObject(originalPlayer));
            assertEquals(0, controller.getRidingPieceIndex(freshPlayer));
            assertEquals(captured, controller.captureRewindState(context));
            controller.releaseObjectStandingLatchForAllPlayers(originalOwner);
            assertEquals(captured, controller.captureRewindState(context), "the discarded incarnation owns no bit");
            controller.releaseObjectStandingLatchForAllPlayers(freshOwner);
            var released = controller.captureRewindState(context);
            assertTrue(released.standingBits().isEmpty(), "the fresh raw owner owns both restored sibling bits");
        }
    }

    @Test
    void snapshotRestoreKeepsPieceRideWithoutManufacturingAnExplicitlyClearedStandingBit() {
        var owner = new PieceSolid(spawn(), false, true);
        var player = mock(PlayableEntity.class);
        var manager = mock(ObjectManager.class);
        when(manager.findRestoredRidingObject(owner.getSpawn(), owner.getSlotIndex())).thenReturn(owner);
        var controller = new ObjectSolidContactController(manager);
        controller.restoreRewindState(contactState(player, owner, List.of()));
        var captured = controller.captureRewindState();
        assertSame(owner, controller.getRidingObject(player));
        assertEquals(0, controller.getRidingPieceIndex(player));
        assertTrue(captured.standingBits().isEmpty(), "riding membership is not authority to recreate a live bit");
    }

    @Test
    void legacyLatchConstructorRetainsTheUnscopedObjectStandingBit() {
        var owner = new PieceSolid(spawn(), false, false);
        var player = mock(PlayableEntity.class);
        var manager = mock(ObjectManager.class);
        when(manager.findRestoredRidingObject(owner.getSpawn(), owner.getSlotIndex())).thenReturn(owner);
        var controller = new ObjectSolidContactController(manager);
        var legacy = new ObjectManagerSnapshot.SolidContactLatchKey(owner.getSpawn(), -1, false);

        controller.restoreRewindState(contactState(player, owner, List.of(legacy)));
        assertTrue(controller.hasStandingLatch(player, owner));
        var captured = controller.captureRewindState();
        assertEquals(-1, captured.standingBits().getFirst().keys().getFirst().pieceIndex());
        assertEquals(List.of(legacy), keysFor(captured.standingBits(), player));
    }

    private static ObjectSpawn spawn() {
        return new ObjectSpawn(100, 100, 0, 0, 0, false, 0);
    }

    private static final class ContactSonic extends Sonic {
        private ContactSonic(String code) {
            super(code, (short) 0, (short) 0);
            setGameRulesForTest(GameRules.SONIC_3K);
        }
    }

    private static Sonic landOnPiece(ObjectManager manager, PieceSolid owner, int piece, String code) {
        var player = com.openggf.sprites.playable.SolidContactActorFixture.construct(() -> new ContactSonic(code));
        player.setCentreX((short) owner.getPieceX(piece));
        int maxTop = owner.getPieceParams(piece).groundHalfHeight() + player.getYRadius();
        player.setCentreY((short) (owner.getPieceY(piece) - 4 - maxTop + 8));
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player);
        assertSame(owner, manager.getRidingObject(player), "ordinary solid resolution established the ride");
        return player;
    }

    private static List<ObjectManagerSnapshot.SolidContactLatchKey> keysFor(
            List<ObjectManagerSnapshot.SolidContactLatchEntry> entries, PlayableEntity player) {
        return entries.stream().filter(entry -> entry.player() == player)
                .flatMap(entry -> entry.keys().stream()).toList();
    }

    private static ObjectManagerSnapshot.SolidContactState contactState(PlayableEntity player, PieceSolid owner,
            List<ObjectManagerSnapshot.SolidContactLatchKey> live) {
        return new ObjectManagerSnapshot.SolidContactState(17,
                List.of(new ObjectManagerSnapshot.SolidContactRidingEntry(player, owner.getSpawn(),
                        owner.getSlotIndex(), 0)),
                live.isEmpty() ? List.of() : List.of(new ObjectManagerSnapshot.SolidContactLatchEntry(player, live)),
                List.of());
    }

    private static class PieceSolid extends AbstractObjectInstance implements MultiPieceSolidProvider {
        private final boolean instanceKey;
        private final boolean pieceScoped;

        private PieceSolid(ObjectSpawn spawn, boolean instanceKey, boolean pieceScoped) {
            super(spawn, "piece-solid");
            this.instanceKey = instanceKey;
            this.pieceScoped = pieceScoped;
            setSlotIndex(7);
        }

        @Override public int getPieceCount() { return 2; }
        @Override public int getPieceX(int piece) { return getSpawn().x() + piece * 64; }
        @Override public int getPieceY(int piece) { return getSpawn().y(); }
        @Override public SolidObjectParams getSolidParams() { return new SolidObjectParams(16, 8, 8); }
        @Override public boolean usesPieceScopedStandingBits() { return pieceScoped; }
        @Override public boolean usesInstanceSolidStateLatchKey() { return instanceKey; }
        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }

    private static ObjectManager boundaryEnabledManager(ObjectInstance instance) {
        ModFaultBoundary faultBoundary = new ModFaultBoundary(
                Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
        ObjectRegistry registry = new BoundaryRegistry(faultBoundary);
        ObjectServices services = mock(ObjectServices.class);
        SolidExecutionRegistry solidExecutionRegistry = mock(SolidExecutionRegistry.class);
        when(services.solidExecutionRegistry()).thenReturn(solidExecutionRegistry);
        when(solidExecutionRegistry.previousStanding(any(), any()))
                .thenReturn(PlayerStandingState.NONE);
        ObjectManager manager = new ObjectManager(List.of(), registry, 0, null, null,
                mock(GraphicsManager.class), mock(Camera.class), services);
        manager.reset(0);
        manager.addDynamicObject(instance);
        manager.objectCallbacks().register(instance, instance.getSpawn());
        return manager;
    }

    private record BoundaryRegistry(ModFaultBoundary faultBoundary)
            implements ObjectRegistry, Supplier<ModFaultBoundary> {
        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            return null;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "HOSTILE";
        }

        @Override
        public ModFaultBoundary get() {
            return faultBoundary;
        }
    }

    private static final class HostileSolidObject
            implements ObjectInstance, SolidObjectProvider, SolidObjectListener {
        private final ObjectSpawn spawn = new ObjectSpawn(
                100, 100, 0, 0, 0, false, 0, -1,
                "solid-owner", "solid-owner:hostile");
        private final boolean failProvider;
        private final boolean failListener;

        private HostileSolidObject(boolean failProvider, boolean failListener) {
            this.failProvider = failProvider;
            this.failListener = failListener;
        }

        @Override
        public ObjectSpawn getSpawn() {
            return spawn;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }

        @Override
        public boolean isSolidFor(PlayableEntity player) {
            if (failProvider) {
                throw new IllegalStateException("hostile solid provider");
            }
            return false;
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return new SolidObjectParams(16, 16, 16);
        }

        @Override
        public void onSolidContact(PlayableEntity player, SolidContact contact, int frameCounter) {
            if (failListener) {
                throw new IllegalStateException("hostile solid listener");
            }
        }

        @Override
        public void onSolidContactCleared(PlayableEntity player, int frameCounter) {
            if (failListener) {
                throw new IllegalStateException("hostile solid listener");
            }
        }
    }
}
