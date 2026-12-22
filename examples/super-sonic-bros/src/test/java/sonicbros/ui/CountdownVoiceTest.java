package sonicbros.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import sonicbros.sim.Match;

/**
 * The countdown's lines land on its beats. The stage's name, said as the stage is picked, used
 * to be still talking when the 10-tick lead-in ran out, so "Three!" came a whole beat late (on
 * the second beep) and "Two!" between beeps; sudden death's line did the same to "Two!". The
 * timeline here is BattleScreen's: the battle screen opens six ticks after the pick (the fade),
 * "Three!" is cued on the (COUNTDOWN - FIRST_STEP + 1)th update, then every 50 ticks.
 */
class CountdownVoiceTest {
    private static final int FADE = 6;
    private static final String[] STAGES = {"aiz", "hcz", "mgz", "cnz", "icz", "lbz", "mhz", "soz", "ssz", "dez"};

    private static byte[] resource(String path) throws IOException {
        try (InputStream in = CountdownVoiceTest.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new IOException("missing " + path);
            return in.readAllBytes();
        }
    }

    private static VoiceClips shipped() throws IOException {
        return VoiceClips.read(new String(resource("audio/audio-manifest.yaml"), StandardCharsets.UTF_8),
                CountdownVoiceTest::resource);
    }

    /** Runs the stage pick at {@code pick} ticks after "Choose your stage!" and returns what was said when. */
    private static List<String> pickAndCountDown(VoiceClips clips, String stage, long pick) {
        List<String> said = new ArrayList<>();
        long[] now = {0};
        VoiceChannel channel = new VoiceChannel(clips::ticks, id -> said.add(now[0] + ":" + id));
        channel.say("ann-choose-stage");
        for (now[0] = 1; now[0] <= pick; now[0]++) channel.tick(now[0]);
        now[0] = pick;
        channel.say("ann-stage-" + stage);
        long enter = pick + FADE;
        for (now[0] = pick + 1; now[0] <= enter; now[0]++) channel.tick(now[0]);
        now[0] = enter;
        channel.fitBefore(enter + Match.COUNTDOWN - Match.FIRST_STEP + 1);
        long three = enter + Match.COUNTDOWN - Match.FIRST_STEP + 1;
        String[] beats = {"ann-three", "ann-two", "ann-one", "ann-go"};
        for (now[0] = enter + 1; now[0] <= three + 160; now[0]++) {
            channel.tick(now[0]);
            long beat = now[0] - three;
            if (beat >= 0 && beat % 50 == 0 && beat / 50 < beats.length) channel.cue(beats[(int) (beat / 50)]);
        }
        return said;
    }

    @Test void theCountdownSpeaksOnItsBeatsWhenTheStageIsPickedAtOnce() throws IOException {
        VoiceClips clips = shipped();
        for (String stage : STAGES) {
            List<String> said = pickAndCountDown(clips, stage, 10);
            long three = 10 + FADE + Match.COUNTDOWN - Match.FIRST_STEP + 1;
            assertEquals(List.of("0:ann-choose-stage", three + ":ann-three", (three + 50) + ":ann-two",
                    (three + 100) + ":ann-one", (three + 150) + ":ann-go"), said,
                    stage + ": a name that cannot finish before \"Three!\" is dropped");
        }
    }

    @Test void theStageIsNamedAndTheCountdownStillSpeaksOnItsBeats() throws IOException {
        VoiceClips clips = shipped();
        for (String stage : STAGES) {
            long pick = clips.ticks("ann-choose-stage") + 20;
            List<String> said = pickAndCountDown(clips, stage, pick);
            long three = pick + FADE + Match.COUNTDOWN - Match.FIRST_STEP + 1;
            assertEquals(List.of("0:ann-choose-stage", pick + ":ann-stage-" + stage, three + ":ann-three",
                    (three + 50) + ":ann-two", (three + 100) + ":ann-one", (three + 150) + ":ann-go"), said, stage);
        }
    }

    @Test void everyLineSaidJustBeforeTheCountdownFitsItsLeadIn() throws IOException {
        VoiceClips clips = shipped();
        int leadIn = Match.COUNTDOWN - Match.FIRST_STEP;
        for (String stage : STAGES) {
            assertTrue(clips.ticks("ann-stage-" + stage) <= leadIn + FADE, stage + " " + clips.ticks("ann-stage-" + stage));
        }
        // Sudden death's line is cued as the countdown restarts, with no fade before it.
        assertTrue(clips.ticks("ann-sudden-death") <= leadIn, "ann-sudden-death " + clips.ticks("ann-sudden-death"));
    }
}
