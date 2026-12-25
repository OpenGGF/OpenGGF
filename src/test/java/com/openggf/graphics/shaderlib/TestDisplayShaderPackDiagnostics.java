package com.openggf.graphics.shaderlib;

import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL11.GL_VERSION;
import static org.lwjgl.opengl.GL11.glGetString;
import static org.lwjgl.opengl.GL20.GL_SHADING_LANGUAGE_VERSION;

public class TestDisplayShaderPackDiagnostics {
    private static final String ENABLED_PROPERTY = "shaderlib.diagnostic.enabled";
    private static final String ROOT_PROPERTY = "shaderlib.diagnostic.root";
    private static final String REPORT_PROPERTY = "shaderlib.diagnostic.report";
    private static final String MAX_PROPERTY = "shaderlib.diagnostic.max";
    private static final String ALLOWED_FAILURES_PROPERTY = "shaderlib.diagnostic.allowedFailures";

    @Test
    public void writeCompatibilityReportForLocalShaderPack() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean(ENABLED_PROPERTY),
                "Set -D" + ENABLED_PROPERTY + "=true to scan a local shader pack");

        Path root = Path.of(System.getProperty(ROOT_PROPERTY, "shaders")).toAbsolutePath().normalize();
        Assumptions.assumeTrue(Files.isDirectory(root), "Shader root does not exist: " + root);
        String defaultReport = TestSessionOutputPaths.diagnostics("shaderlib")
                .resolve("display-shader-failures.txt").toString();
        Path report = Path.of(System.getProperty(REPORT_PROPERTY, defaultReport))
                .toAbsolutePath().normalize();
        int maxEntries = Integer.getInteger(MAX_PROPERTY, Integer.MAX_VALUE);

        DisplayShaderLibrary library = DisplayShaderLibrary.scan(root);
        DisplayShaderPresetLoader loader = new DisplayShaderPresetLoader();
        List<String> failures = new ArrayList<>();
        int attempted = 0;
        int passed = 0;

        String context;
        try (var ignored = PresentationOffscreenTestContext.openConfigured(64, 64,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            context = glGetString(GL_VERSION) + " / GLSL " + glGetString(GL_SHADING_LANGUAGE_VERSION);
            DisplayShaderPipeline pipeline = new DisplayShaderPipeline();
            pipeline.resize(320, 224, 640, 448);
            for (DisplayShaderPresetRef ref : library.entries()) {
                if (ref.kind() == DisplayShaderPresetRef.Kind.OFF) {
                    continue;
                }
                if (attempted >= maxEntries) {
                    break;
                }
                attempted++;
                pipeline.dispose();
                pipeline.resize(320, 224, 640, 448);
                try {
                    DisplayShaderPreset preset = loader.load(ref, ShaderPhase.PRESENTATION);
                    if (pipeline.activate(preset)) {
                        passed++;
                    } else {
                        failures.add(ref.relativePath() + "\n  " + pipeline.lastActivationFailure());
                    }
                } catch (Exception e) {
                    failures.add(ref.relativePath() + "\n  " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }
            pipeline.dispose();
        }

        Files.createDirectories(report.getParent());
        String reportText = reportText(root, context, attempted, passed, failures);
        Files.writeString(report, reportText);
        System.out.println("Display shader diagnostic report: " + report);
        System.out.println("Attempted " + attempted + ", passed " + passed + ", failed " + failures.size());

        // Guard against vacuous runs: when the diagnostic is opted in, it must actually
        // exercise at least one shader preset, otherwise an empty/misconfigured pack
        // would trivially "pass" with zero failures.
        Assertions.assertTrue(attempted > 0,
                "Diagnostic was enabled but no shader presets were attempted under " + root
                        + " -- check the shader root/library contents");

        // Fail on real shader-compat regressions. The opt-in path only runs when the
        // operator sets -Dshaderlib.diagnostic.enabled=true; once it does, a shader that
        // fails to compile/activate must fail the test. An optional documented budget
        // (-Dshaderlib.diagnostic.allowedFailures=N, default 0) covers packs with known,
        // accepted incompatibilities; any overage fails with the full report attached.
        int allowedFailures = Integer.getInteger(ALLOWED_FAILURES_PROPERTY, 0);
        Assertions.assertTrue(failures.size() <= allowedFailures,
                "Display shader compatibility regression: " + failures.size()
                        + " failure(s) exceed the allowed budget of " + allowedFailures
                        + ".\n" + reportText);
    }

    private static String reportText(Path root, String context, int attempted, int passed, List<String> failures) {
        StringBuilder out = new StringBuilder();
        out.append("Display shader compatibility report\n");
        out.append("Context: ").append(context).append('\n');
        out.append("Root: ").append(root).append('\n');
        out.append("Attempted: ").append(attempted).append('\n');
        out.append("Passed: ").append(passed).append('\n');
        out.append("Failed: ").append(failures.size()).append("\n\n");
        for (String failure : failures) {
            out.append(failure).append("\n\n");
        }
        return out.toString();
    }
}
