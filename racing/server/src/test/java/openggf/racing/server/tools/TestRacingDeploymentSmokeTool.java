package openggf.racing.server.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.net.client.GhostStreamPublisher;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.ControlJsonCodec;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.VerdictCodec;
import openggf.racing.server.master.SqliteIdentityStore;
import openggf.racing.server.master.VerificationJobQueue;
import openggf.racing.server.verifier.AttemptReplayHarness;
import openggf.racing.server.verifier.VerifierWorker;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TestRacingDeploymentSmokeTool {
    private static final String HASH = "ab".repeat(32);

    @Test
    void deploymentFinishMustMatchIndependentReplayOfUploadedInputs(@TempDir Path dir) throws Exception {
        Path rom = Path.of(System.getProperty("sonic1.rom.path", "s1.gen"));
        Assumptions.assumeTrue(Files.isRegularFile(rom), "S1 ROM unavailable");
        var attempt = RacingDeploymentSmokeTool.replay(rom,
                Path.of("src/test/resources/traces/s1/ghz1_fullrun/ghz1_fullrun.bk2"), 840);
        var publisher = new GhostStreamPublisher(ignored -> { });
        publisher.beginAttempt(1);
        attempt.frames().forEach(publisher::onFrame);
        var finish = attempt.finish(publisher);
        assertFalse(attempt.result().splitFrames().isEmpty(), "The reference run must cross a split");
        assertEquals(attempt.frames().size(), attempt.recording().frameCount());
        byte[] upload = attempt.recording().encode();
        String fingerprint = attempt.recording().start().fingerprint();
        PlayerIdentity worker = PlayerIdentity.loadOrCreate(dir.resolve("worker"));
        verifyFinish(rom, worker, upload, fingerprint, finish, VerdictCodec.RESULT_PASS);

        // The old short constructor dropped every split, even with both hashes intact.
        var missingSplit = new ControlMessage.AttemptFinish(finish.attemptId(), finish.timeFrames(),
                finish.clockStartFrame(), finish.finishFrame(), finish.inputRecordingHashHex(),
                finish.ghostStreamHashHex(), finish.inputRecordingRef());
        verifyFinish(rom, worker, upload, fingerprint, missingSplit, VerdictCodec.RESULT_FAIL_TIME_MISMATCH);
        var inventedLap = new ControlMessage.AttemptFinish(finish.attemptId(), finish.timeFrames(),
                finish.clockStartFrame(), finish.finishFrame(), List.of(finish.timeFrames()), finish.splitFrames(),
                finish.inputRecordingHashHex(), finish.ghostStreamHashHex(), finish.inputRecordingRef());
        verifyFinish(rom, worker, upload, fingerprint, inventedLap, VerdictCodec.RESULT_FAIL_TIME_MISMATCH);
    }

    private static void verifyFinish(Path rom, PlayerIdentity worker, byte[] upload, String fingerprint,
                                     ControlMessage.AttemptFinish submitted, String expected) throws Exception {
        var codec = new ControlJsonCodec();
        var finish = (ControlMessage.AttemptFinish) codec.decodeRoomClient(codec.encode(null, submitted)).message();
        var job = new VerificationJobQueue.Job("vj-1", "room", 1, "player", "room#1#1",
                fingerprint, "s1:0:0", "sonic", finish.timeFrames(), finish.clockStartFrame(), finish.finishFrame(),
                finish.inputRecordingHashHex(), finish.ghostStreamHashHex(), false, 0, List.of(),
                finish.lapFrames(), finish.splitFrames());
        // Substitute only the transport. The worker decodes the submitted bytes and
        // replays them from scratch before signing its decision.
        var api = mock(VerifierWorker.MasterApi.class);
        when(api.pollJobJson()).thenReturn(Optional.of(new ObjectMapper().writeValueAsString(job)));
        when(api.fetchRecording(job.inputRecordingHashHex())).thenReturn(upload);
        when(api.postVerdict(eq(job.jobId()), eq(expected), any(byte[].class))).thenReturn(true);
        var verifier = new VerifierWorker(api, (recording, key) -> AttemptReplayHarness.replay(recording, rom),
                worker);
        assertTrue(verifier.pollOnce());
        byte[] verdict = VerdictCodec.canonicalBytes(job.jobId(), job.attemptRef(),
                job.inputRecordingHashHex(), expected);
        verify(api).postVerdict(eq(job.jobId()), eq(expected),
                argThat(signature -> PlayerIdentity.verify(worker.publicKeyEncoded(), verdict, signature)));
    }

    @Test
    void preparationRefusesToAlterExistingData(@TempDir Path parent) throws Exception {
        Path data = parent.resolve("fixture");
        RacingDeploymentSmokeTool.main(new String[]{"prepare", "--data", data.toString()});
        String fingerprint = PlayerIdentity.loadOrCreate(data.resolve("client")).fingerprint();
        assertThrows(FileAlreadyExistsException.class, () -> RacingDeploymentSmokeTool.main(
                new String[]{"prepare", "--data", data.toString()}));
        try (SqliteIdentityStore store = new SqliteIdentityStore(data.resolve("master/master-identities.db"))) {
            assertEquals(50, store.find(fingerprint).orElseThrow().cleanRounds());
            assertEquals(0, store.verdictsFor(fingerprint).size());
        }
        assertEquals(fingerprint, PlayerIdentity.loadOrCreate(data.resolve("client")).fingerprint());
    }

    @Test
    void witnessRequiresTlsAndOriginWithoutCredentials() {
        for (String bad : new String[]{"http://localhost:27900", "https://user@localhost",
                "https://localhost/master", "https://localhost?x=y", "https://localhost#fragment"}) {
            assertThrows(IllegalArgumentException.class, () -> RacingDeploymentSmokeTool.masterUri(bad));
        }
        assertEquals(URI.create("https://localhost:27900"),
                RacingDeploymentSmokeTool.masterUri("https://localhost:27900"));
    }

    @Test
    void uploadCannotSendPlayerTokenToAnotherOriginOrResource() {
        URI base = URI.create("https://localhost");
        assertDoesNotThrow(() -> RacingDeploymentSmokeTool.requireSameOriginUpload(
                base, URI.create("https://localhost:443/recordings/" + HASH), HASH));
        for (String bad : new String[]{"https://elsewhere/recordings/", "http://localhost/recordings/",
                "https://localhost:27900/recordings/", "https://user@localhost/recordings/",
                "https://localhost/other/"}) {
            assertThrows(IllegalStateException.class, () -> RacingDeploymentSmokeTool.requireSameOriginUpload(
                    base, URI.create(bad + HASH), HASH));
        }
    }
}
