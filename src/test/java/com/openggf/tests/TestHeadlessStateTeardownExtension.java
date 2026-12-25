package com.openggf.tests;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

/**
 * Runtime proof that {@link HeadlessStateTeardownExtension} is active without
 * any {@code @ExtendWith}: this class declares no extension, so its
 * {@code beforeAll} can only have run through the auto-detected service
 * registration that the ordinary suite and {@code -Pguards} both use.
 */
class TestHeadlessStateTeardownExtension {

    @Test
    void globalRegistrationObservedThisClass() {
        assertTrue(HeadlessStateTeardownExtension.observed(getClass()),
                "HeadlessStateTeardownExtension did not run beforeAll for "
                        + getClass().getName()
                        + "; check junit-platform.properties and the "
                        + "META-INF/services registration");
    }

    @Test
    void resetAllLeavesNoLevelRegistered() {
        TestEnvironment.activeGameplayMode();
        TestEnvironment.resetAll();
        assertNull(GameServices.levelOrNull() == null
                        ? null
                        : GameServices.levelOrNull().getCurrentLevel(),
                "resetAll must leave no loaded level for the next class");
        assertTrue(SessionManager.getCurrentGameplayMode() != null,
                "resetAll reopens a clean gameplay session");
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 528})
    void aWideSessionRestoresTheCallersProjection(int incomingWidth) {
        int previous = GraphicsManager.getInstance().getProjectionWidth();
        try {
            GraphicsManager.getInstance().setProjectionWidth(incomingWidth);
            var listener = new SummaryGeneratingListener();
            var request = LauncherDiscoveryRequestBuilder.request()
                    .selectors(selectClass(WideProjectionFixture.class))
                    .build();
            LauncherFactory.create().execute(request, listener);
            var summary = listener.getSummary();
            assertEquals(1, summary.getTestsSucceededCount(), () -> summary.getFailures().toString());
            assertEquals(0, summary.getTotalFailureCount(), () -> summary.getFailures().toString());
            assertEquals(incomingWidth, GraphicsManager.getInstance().getProjectionWidth());
        } finally {
            GraphicsManager.getInstance().setProjectionWidth(previous);
        }
    }
}

// Only a top-level class gets its own teardown. Exercise the width left by the
// mod-audio boot without requiring a ROM or a graphics context.
class WideProjectionFixture {
    @Test
    void leaveWideProjection() {
        var graphics = GraphicsManager.getInstance();
        assertNotEquals(400, graphics.getProjectionWidth(), "The fixture needs a different incoming width");
        graphics.setProjectionWidth(400);
        assertEquals(400, graphics.getProjectionWidth(), "Teardown must start with the wide projection");
    }
}
