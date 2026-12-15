package com.openggf.tests.rules;

import com.openggf.data.Rom;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Jupiter extension backing {@link RequiresRom}.
 * <p>
 * Reads the nearest {@link RequiresRom} annotation on the test method or class, checks ROM
 * availability, and disables the test when the ROM is absent. When the ROM
 * is present it rebuilds the gameplay mode around the selected ROM before
 * each test method.
 * <p>
 * Usage:
 * <pre>
 * {@literal @}RequiresRom(SonicGame.SONIC_3K)
 * class MyJupiterTest {
 *     // ...
 * }
 * </pre>
 */
public class RequiresRomCondition implements ExecutionCondition, BeforeAllCallback, BeforeEachCallback {

    private static final ExtensionContext.Namespace NS =
            ExtensionContext.Namespace.create(RequiresRomCondition.class);

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        RequiresRom annotation = annotationFor(context);
        if (annotation == null) {
            return ConditionEvaluationResult.enabled("No @RequiresRom annotation");
        }

        SonicGame game = annotation.value();
        Rom rom = RomCache.getRom(game);
        if (rom == null) {
            return ConditionEvaluationResult.disabled(
                    game.getDisplayName() + " ROM not available — skipping test");
        }
        return ConditionEvaluationResult.enabled(game.getDisplayName() + " ROM available");
    }

    @Override
    public void beforeAll(ExtensionContext context) {
        configureRomFixture(context);
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        configureRomFixture(context);
    }

    private void configureRomFixture(ExtensionContext context) {
        Class<?> testClass = context.getRequiredTestClass();
        if (testClass.isAnnotationPresent(RequiresGameModule.class)) {
            throw new IllegalStateException(
                    "@RequiresRom and @RequiresGameModule are mutually exclusive on " + testClass.getName());
        }
        RequiresRom annotation = annotationFor(context);
        if (annotation == null) {
            return;
        }

        // Store rom in extension store for test access
        context.getStore(NS).put("rom", configureRomFixture(annotation.value()));
    }

    /** Same bootstrap for parameterised tests whose game is known only at invocation time. */
    public static Rom configureRomFixture(SonicGame game) {
        Rom rom = RomCache.getRom(game);
        Assumptions.assumeTrue(rom != null, game.getDisplayName() + " ROM not available");
        TestEnvironment.configureRomFixture(rom);
        return rom;
    }

    private RequiresRom annotationFor(ExtensionContext context) {
        RequiresRom methodAnnotation = context.getTestMethod()
                .map(method -> method.getAnnotation(RequiresRom.class))
                .orElse(null);
        return methodAnnotation != null
                ? methodAnnotation
                : context.getRequiredTestClass().getAnnotation(RequiresRom.class);
    }

    /**
     * Retrieves the loaded ROM from the extension context.
     */
    public static Rom getRom(ExtensionContext context) {
        return context.getStore(NS).get("rom", Rom.class);
    }
}

