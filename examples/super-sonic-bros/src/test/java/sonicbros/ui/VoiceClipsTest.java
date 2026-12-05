package sonicbros.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import sonicbros.content.Roster;

/**
 * The shipped clips, measured the way the mod measures them at registration: every OGG line in
 * the audio manifest has a length, and the lines said on a fixed beat fit that beat.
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
        Map<String, Integer> all = shipped().all();
        assertEquals(declared, all.size(), "one length per declared clip");
        all.forEach((id, ticks) -> assertTrue(ticks > 0 && ticks <= 3 * VoiceClips.TICK_RATE, id + " " + ticks));
    }

    @Test void countdownLinesFitTheirFiftyTickStepsAndIntrosTheirSlot() throws IOException {
        VoiceClips clips = shipped();
        // BattleScreen says a countdown line at countdown 160, 110, 60 and 10.
        for (String id : new String[] {"ann-three", "ann-two", "ann-one"}) {
            assertTrue(clips.ticks(id) <= 50, id + " " + clips.ticks(id));
        }
        // BattleScreen gives each fighter's intro line a 120-tick slot.
        for (var def : new Roster().all()) {
            String id = "voice-" + def.id + "-intro";
            assertTrue(clips.ticks(id) > 0 && clips.ticks(id) <= 120, id + " " + clips.ticks(id));
        }
    }

    @Test void announcerPlaysTwoAndFightersThreeAndAHalfDecibelsUnderTheirClips() throws IOException {
        String id = null;
        int checked = 0;
        for (String raw : new String(resource("audio/audio-manifest.yaml"), StandardCharsets.UTF_8).split("\n")) {
            String line = raw.strip();
            if (line.startsWith("- id:")) id = line.substring(5).strip();
            else if (line.startsWith("gain:")) {
                double gain = Double.parseDouble(line.substring(5).strip());
                double db = id.startsWith("ann-") ? -2.0 : -3.5;
                assertEquals(db, 20 * Math.log10(gain), 0.01, id);
                checked++;
            }
        }
        assertEquals(69, checked);
    }

    @Test void lengthsRoundUpToWholeTicks() throws IOException {
        byte[] ogg = resource("audio/voice/ann-go.ogg");
        long samples = VoiceClips.samples(ogg);
        int rate = VoiceClips.sampleRate(ogg);
        assertEquals(48_000, rate);
        assertEquals((samples * 60 + rate - 1) / rate, shipped().ticks("ann-go"));
    }
}
