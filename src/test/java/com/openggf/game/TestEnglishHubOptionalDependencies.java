package com.openggf.game;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.i18n.UiMessages;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestEnglishHubOptionalDependencies {
    @TempDir Path directory;

    @Test
    void englishHubDoesNotLoadOptionalNetworkAndFontClasses() throws Exception {
        Path log = directory.resolve("hub.log");
        String launcher = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var command = new java.util.ArrayList<String>();
        command.add(launcher);
        if (System.getProperty("os.name").startsWith("Mac")) command.add("-XstartOnFirstThread");
        command.addAll(java.util.List.of("--enable-native-access=ALL-UNNAMED", "-Xlog:class+load=info",
                "-Dopenggf.headless.gl=" + System.getProperty("openggf.headless.gl", ""),
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                TestEnglishHubOptionalDependencies.class.getName(), directory.toString()));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "English hub probe timed out");
            String output = Files.readString(log);
            if (process.exitValue() == 77) Assumptions.abort("Offscreen OpenGL unavailable");
            assertEquals(0, process.exitValue(), () -> output.substring(Math.max(0, output.length() - 5000)));
            assertTrue(output.contains("English hub rendered"));
            for (String dependency : java.util.List.of("java.net.http.", "jdk.internal.net.http.", "javax.naming.",
                    "com.openggf.net.client.MasterClient", "com.openggf.net.client.RaceClient",
                    "com.openggf.net.client.JndiSrvLookup", "com.openggf.graphics.text.OpenTypeFace",
                    "org.lwjgl.util.freetype.", "org.lwjgl.util.harfbuzz.", "org.lwjgl.stb.STBImage",
                    "com.openggf.util.RetroArchGlslShaderPackDownloader$JavaHttpTransport")) {
                assertFalse(output.lines().anyMatch(line -> line.contains("] " + dependency)),
                        () -> "English hub loaded " + dependency);
            }
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    public static void main(String[] args) throws Exception {
        var config = SonicConfigurationService.createStandalone(Path.of(args[0]));
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        AudioManager.getInstance().setBackend(new NullAudioBackend());
        UiMessages.selectLanguage("en");
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var hub = new MasterTitleScreen(config);
            try {
                hub.initialize();
                hub.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                hub.draw();
                System.out.println("English hub rendered");
            } finally {
                hub.cleanup();
            }
        } catch (TestAbortedException unavailable) {
            System.exit(77);
        }
    }
}
