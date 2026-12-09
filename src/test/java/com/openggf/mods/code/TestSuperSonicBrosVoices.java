package com.openggf.mods.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.OggPcmDecoder;
import com.openggf.mods.PcmData;
import com.openggf.mods.testing.CreatorTestLauncher;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Super Sonic Bros.' voice channel and select poses without a ROM: the mod's own {@code ui} tests
 * (one line at a time, superseded picks, stale lines dropped on a screen change, clip lengths and
 * gains from the shipped files, confirm poses stepped on the ROM scripts' timings) run against its
 * compiled sources, and the length the mod reads from each clip's Ogg pages equals the frame count
 * the engine's stb_vorbis decoder plays.
 */
class TestSuperSonicBrosVoices {
    private static final Path PROJECT = Path.of("examples/super-sonic-bros");
    private static final Path VOICE = PROJECT.resolve("src/main/resources/audio/voice");

    @TempDir
    Path work;

    @Test
    void voiceChannelSuitePassesAndClipLengthsMatchTheDecoder() throws Exception {
        Path main = Files.createDirectories(work.resolve("main"));
        Path tests = Files.createDirectories(work.resolve("tests"));
        compile(PROJECT.resolve("src/main/java"), System.getProperty("java.class.path"), main);
        copyResources(PROJECT.resolve("src/main/resources"), main);
        compile(PROJECT.resolve("src/test/java/sonicbros/ui"), main + java.io.File.pathSeparator
                + System.getProperty("java.class.path"), tests);
        try (var loader = new URLClassLoader(new java.net.URL[] {tests.toUri().toURL(), main.toUri().toURL()},
                getClass().getClassLoader())) {
            assertEquals(0, CreatorTestLauncher.scan(loader, tests, new PrintWriter(System.out, true),
                    new PrintWriter(System.err, true)), "the mod's voice tests passed");

            Class<?> clips = loader.loadClass("sonicbros.ui.VoiceClips");
            Method samples = clips.getMethod("samples", byte[].class);
            Method rate = clips.getMethod("sampleRate", byte[].class);
            OggPcmDecoder decoder = new OggPcmDecoder();
            List<Path> oggs;
            try (Stream<Path> files = Files.list(VOICE)) {
                oggs = files.filter(p -> p.toString().endsWith(".ogg")).sorted().toList();
            }
            assertTrue(oggs.size() >= 55, "the shipped voice clips");
            for (Path ogg : oggs) {
                byte[] bytes = Files.readAllBytes(ogg);
                PcmData pcm = decoder.decode(bytes, ModInputLimits.production());
                assertEquals(pcm.sampleRate(), rate.invoke(null, (Object) bytes), ogg + " sample rate");
                assertEquals((long) pcm.sampleCount() / pcm.channels(), samples.invoke(null, (Object) bytes),
                        ogg + " stb_vorbis frame count");
            }
        }
    }

    private static void compile(Path sources, String classpath, Path out) throws Exception {
        List<String> args = new ArrayList<>(List.of("--release", "25", "-nowarn", "-cp", classpath, "-d", out.toString()));
        try (Stream<Path> files = Files.walk(sources)) {
            files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> args.add(p.toString()));
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)),
                "compiling " + sources);
    }

    private static void copyResources(Path from, Path to) throws Exception {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                Files.createDirectories(target.getParent());
                Files.copy(p, target);
            }
        }
    }
}
