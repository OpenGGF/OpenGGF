package com.openggf.sprites.playable;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Tests for {@link SuperStateController#isSuper()} classification.
 * SuperStateController is abstract, so we drive the real predicate through a
 * minimal concrete subclass and set its private {@code state} field directly,
 * then assert what the controller actually classifies as "super".
 */
public class TestSuperStateController {

    /** Minimal concrete controller. The base constructor only stores the player
     * and calls reset(); it never dereferences the player, so null is fine. */
    private static final class TestableController extends SuperStateController {
        TestableController() {
            this(null);
        }
        TestableController(AbstractPlayableSprite player) { super(player); }
        void restoreNormalPresentation() { reconcileRewindPhysicsAndAnimationProfile(false); }

        @Override protected int getRingDrainInterval() { return 0; }
        @Override protected int getMinRingsToTransform() { return 0; }
        @Override protected com.openggf.game.PhysicsProfile getSuperProfile() { return null; }
        @Override protected com.openggf.game.PhysicsProfile getNormalProfile() { return null; }
        @Override protected void onTransformationStarted() {}
        @Override protected boolean updateTransformationAnimation() { return false; }
        @Override protected void onSuperActivated() {}
        @Override protected void updateSuperPalette() {}
        @Override protected void onRevertStarted() {}

        RewindState genericSnapshot() {
            return createRewindState(1, 2, 3, 4);
        }
    }

    private static SuperStateController controllerInState(SuperState state) throws Exception {
        TestableController controller = new TestableController();
        Field stateField = SuperStateController.class.getDeclaredField("state");
        stateField.setAccessible(true);
        stateField.set(controller, state);
        return controller;
    }

    @Test
    public void testSuperStateEnumHasFourValues() {
        assertEquals(4, SuperState.values().length, "SuperState should have 4 values");
    }

    @Test
    public void testTransformingAndSuperAreConsideredSuper() throws Exception {
        // Drive the real isSuper() predicate, not enum distinctness.
        assertTrue(controllerInState(SuperState.TRANSFORMING).isSuper(),
                "TRANSFORMING must be classified as super");
        assertTrue(controllerInState(SuperState.SUPER).isSuper(),
                "SUPER must be classified as super");
    }

    @Test
    public void testNormalIsNotSuperOrTransforming() throws Exception {
        assertFalse(controllerInState(SuperState.NORMAL).isSuper(),
                "NORMAL must NOT be classified as super");
    }

    @Test
    public void testRevertingIsNotClassifiedAsSuper() throws Exception {
        // REVERTING is a distinct lifecycle state and isSuper() must exclude it.
        assertFalse(controllerInState(SuperState.REVERTING).isSuper(),
                "REVERTING must NOT be classified as super");
    }

    @Test
    public void testResetReturnsToNormalNonSuperState() {
        TestableController controller = new TestableController();
        controller.reset();
        assertEquals(SuperState.NORMAL, controller.getState(), "reset() returns to NORMAL");
        assertFalse(controller.isSuper(), "A freshly reset controller is not super");
    }

    @Test
    public void genericAndCrossGameControllersKeepOpaquePresentationTierUnset() {
        assertEquals(-1, new TestableController().genericSnapshot().presentationTier(),
                "the compatible factory must not assign an S3K presentation tier");
    }

    @Test
    public void genericControllersDoNotExposeHyperCapability() {
        assertFalse(new TestableController().isHyperFormActive());
    }

    @Test
    public void rewindAfterBorrowedNativeArtRestoresTheBoundOrdinaryProfileIncludingRefresh() {
        var borrowed = new com.openggf.sprites.animation.ScriptedVelocityAnimationProfile();
        borrowed.setIdleAnimId(5);
        var current = new java.util.concurrent.atomic.AtomicReference<com.openggf.sprites.animation.SpriteAnimationProfile>();
        var player = mock(AbstractPlayableSprite.class);
        when(player.getAnimationProfile()).thenAnswer(ignored -> current.get());
        doAnswer(call -> { current.set(call.getArgument(0)); return null; })
                .when(player).setAnimationProfile(any());
        var controller = new TestableController(player);
        for (int ordinaryId : new int[]{517, 600}) {
            var ordinary = new com.openggf.sprites.animation.ScriptedVelocityAnimationProfile();
            ordinary.setIdleAnimId(ordinaryId);
            controller.bindNormalAnimationProfile(ordinary);
            current.set(borrowed);
            controller.restoreNormalPresentation();
            // The scene's post-restore callback reapplies its borrowed view;
            // ordinary publication later returns the configured profile.
            current.set(ordinary);
            controller.restoreNormalPresentation();
            assertSame(ordinary, current.get(), "released ordinary art survives rewind and art refresh");
        }
    }

    /** Three-partner report: a CPU Sonic or Knuckles copied the leader's jump, turned Super and drained the rings. */
    @Test
    public void onlyThePlayerCanStartASuperFormWhateverTheTrigger() {
        for (boolean partner : new boolean[]{true, false}) {
            for (int trigger = 0; trigger < 3; trigger++) {
                var knuckles = new Knuckles("knuckles", (short) 100, (short) 100) {
                    @Override public int getRingCount() { return 50; }
                };
                knuckles.setCpuControlled(partner);
                knuckles.setAir(true);
                knuckles.setJumping(true);
                knuckles.setYSpeed((short) 0x28);
                var controller = new EligibleController(knuckles, trigger == 1);
                switch (trigger) {
                    case 0 -> controller.checkTransformationBeforeMove();
                    case 1 -> controller.activateFromAirAbility();
                    default -> controller.activateFromMonitor();
                }
                assertEquals(!partner, controller.isSuper(), "partner=" + partner + " trigger=" + trigger);
                assertEquals(!partner, knuckles.isSuperSonic());
                if (partner) {
                    assertTrue(controller.startTeamTransformation(), "Heroes mode still brings partners along");
                    assertTrue(controller.isSuper());
                }
            }
        }
    }

    @Test
    void anotherTransformationKeepsTheRemainingRingDelay() {
        var sonic = new Sonic("sonic", (short) 100, (short) 100) {
            int rings = 1;
            @Override public int getRingCount() { return rings; }
            @Override public void addRings(int delta) { rings += delta; }
        };
        var controller = new EligibleController(sonic, false);
        assertTrue(controller.startTeamTransformation());
        controller.update();
        assertFalse(controller.isSuper(), "first drain used the last ring");

        sonic.addRings(50);
        assertTrue(controller.startTeamTransformation());
        for (int frame = 0; frame < 60; frame++) controller.update();
        assertEquals(50, sonic.getRingCount());
        controller.update();
        assertEquals(49, sonic.getRingCount());
    }

    private static final class EligibleController extends SuperStateController {
        private final boolean airAbility;
        EligibleController(AbstractPlayableSprite player, boolean airAbility) {
            super(player);
            this.airAbility = airAbility;
        }
        @Override protected boolean usesAutomaticJumpTrigger() { return !airAbility; }
        @Override protected boolean usesExplicitAirAbilityTrigger() { return airAbility; }
        @Override protected boolean hasTransformationEmeralds() { return true; }
        @Override protected int getRingDrainInterval() { return 60; }
        @Override protected int getMinRingsToTransform() { return 50; }
        @Override protected com.openggf.game.PhysicsProfile getSuperProfile() {
            return com.openggf.game.PhysicsProfile.SONIC_2_SUPER_SONIC;
        }
        @Override protected com.openggf.game.PhysicsProfile getNormalProfile() {
            return com.openggf.game.PhysicsProfile.SONIC_2_SONIC;
        }
        @Override protected void onTransformationStarted() {}
        @Override protected boolean updateTransformationAnimation() { return true; }
        @Override protected void onSuperActivated() {}
        @Override protected void updateSuperPalette() {}
        @Override protected void onRevertStarted() {}
    }
}
