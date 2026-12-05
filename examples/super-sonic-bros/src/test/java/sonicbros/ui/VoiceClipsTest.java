package sonicbros.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The shipped clips, measured the way the mod measures them at registration: every OGG line in
 * the audio manifest has a speech length and a file length, the lines said on a fixed beat speak
 * within that beat, and every announcer clip carries its baked speech length.
 */
class VoiceClipsTest {
    private static byte[] resource(String path) throws IOException {
        try (InputStream in = VoiceClipsTest.class.getResourceAsStream("/" + path)) {
            assertNotNull(in, path);
            return in.readAllBytes();
        }
    }

    private static VoiceClips shipped() throws IOException {
        return VoiceClips.read(new String(resource("audio/audio-manifest.yaml"), StandardCharsets.UTF_8),
                VoiceClipsTest::resource);
    }

    @Test void everyManifestClipIsMeasured() throws IOException {
        String manifest = new String(resource("audio/audio-manifest.yaml"), StandardCharsets.UTF_8);
        long declared = manifest.lines().filter(l -> l.strip().startsWith("- id:")).count();
        VoiceClips clips = shipped();
        Map<String, Integer> all = clips.all();
        assertEquals(declared, all.size(), "one length per declared clip");
        all.forEach((id, ticks) -> {
            assertTrue(ticks > 0 && ticks <= 3 * VoiceClips.TICK_RATE, id + " speaks for " + ticks);
            assertTrue(ticks <= clips.fileTicks(id), id + " speaks no longer than its clip");
        });
    }

    @Test void noClipRingsLongerThanThreeSeconds() throws IOException {
        VoiceClips clips = shipped();
        clips.all().keySet().forEach(id -> assertTrue(clips.fileTicks(id) <= 3 * VoiceClips.TICK_RATE,
                id + " lasts " + clips.fileTicks(id) + " ticks with its tail"));
    }

    @Test void everyAnnouncerClipCarriesItsSpeechLength() throws IOException {
        VoiceClips clips = shipped();
        long announcer = clips.all().keySet().stream().filter(id -> id.startsWith("ann-"))
                .peek(id -> assertTrue(clips.tagged(id), id + " has no " + VoiceClips.SPEECH_TAG
                        + " (bake it with tools/bake_announcer.py)"))
                .count();
        assertEquals(48, announcer);
    }

    @Test void anUntaggedClipSpeaksForItsWholeLength() throws IOException {
        VoiceClips clips = shipped();
        for (String id : clips.all().keySet()) {
            if (!clips.tagged(id)) assertEquals(clips.fileTicks(id), clips.ticks(id), id);
        }
        assertTrue(clips.all().keySet().stream().anyMatch(id -> !clips.tagged(id)), "the fighters' clips are dry");
    }

    @Test void countdownLinesSpeakWithinTheirFiftyTickSteps() throws IOException {
        VoiceClips clips = shipped();
        // BattleScreen says a countdown line at countdown 160, 110, 60 and 10; each line's tail rings on under the next.
        for (String id : new String[] {"ann-three", "ann-two", "ann-one"}) {
            assertTrue(clips.ticks(id) <= 50, id + " " + clips.ticks(id));
        }
    }

    @Test void announcerPlaysFourAndFightersThreeAndAHalfDecibelsUnderTheirClips() throws IOException {
        String id = null;
        int checked = 0;
        for (String raw : new String(resource("audio/audio-manifest.yaml"), StandardCharsets.UTF_8).split("\n")) {
            String line = raw.strip();
            if (line.startsWith("- id:")) id = line.substring(5).strip();
            else if (line.startsWith("gain:")) {
                double gain = Double.parseDouble(line.substring(5).strip());
                double db = id.startsWith("ann-") ? -4.0 : -3.5;
                assertEquals(db, 20 * Math.log10(gain), 0.01, id);
                checked++;
            }
        }
        assertEquals(55, checked);
    }

    @Test void lengthsRoundUpToWholeTicks() throws IOException {
        byte[] ogg = resource("audio/voice/ann-go.ogg");
        long samples = VoiceClips.samples(ogg);
        int rate = VoiceClips.sampleRate(ogg);
        assertEquals(48_000, rate);
        assertEquals((samples * 60 + rate - 1) / rate, shipped().fileTicks("ann-go"));
        long speech = VoiceClips.speechSamples(ogg);
        assertTrue(speech > 0 && speech < samples, "ann-go's tail rings past its words");
        assertEquals((speech * 60 + rate - 1) / rate, shipped().ticks("ann-go"));
    }
}
