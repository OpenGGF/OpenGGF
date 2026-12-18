package openggf.racing.server.master;

import com.openggf.net.protocol.VerdictCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TestVerdictPersistence {

    @Test
    void addVerdictRoundTripsThroughSqlite(@TempDir Path dir) {
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            store.persistOnDurableEvent("fp1", 0, 0);
            store.addVerdict(new IdentityStore.VerdictRecord("fp1", "r-1#2#3",
                    "abcd", VerdictCodec.RESULT_PASS, "sigB64", 42));
            var verdicts = store.verdictsFor("fp1");
            assertEquals(1, verdicts.size());
            assertEquals("r-1#2#3", verdicts.getFirst().attemptRef());
        }
    }

    @Test
    void failVerdictOpensModerationItemWithoutSanction(@TempDir Path dir) {
        long[] now = {1_000_000};
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            store.establishForTest("fp", 0, now[0], 10);
            TrustLadder ladder = new TrustLadder(store,
                    new NewIdentityCache(100, 60_000, () -> now[0]),
                    new TrustLadder.Thresholds(1, 1, Long.MAX_VALUE, Integer.MAX_VALUE),
                    () -> now[0]);
            assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf("fp"));
            VerdictConsequences consequences = new VerdictConsequences(
                    store, ladder, () -> now[0], 0);
            VerificationJobQueue.Job job = new VerificationJobQueue.Job("vj-1",
                    "official-s3k", 0, "fp", "r#1#1", "0.6:cafe", "s3k:0:0", "sonic",
                    100, 1, 101, "aa", "bb", true, now[0]);
            assertFalse(consequences.apply(new IdentityStore.VerdictRecord(
                    "fp", "r#1#1", "aa", VerdictCodec.RESULT_FAIL_DIVERGENT,
                    "sig", now[0]), "worker-1", job));
            assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf("fp"));
            assertEquals(0, store.activeSanctions("fp", now[0]).size());
            assertEquals(1, store.verdictsFor("fp").size());
            assertEquals(1, store.moderationItems().size());
            assertEquals("vj-1", store.moderationItems().getFirst().jobId());
            assertEquals(10, store.find("fp").orElseThrow().cleanRounds());
        }
    }

    @Test
    void voidNoUploadPersistsWithoutSanction(@TempDir Path dir) {
        long[] now = {100};
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            store.persistOnDurableEvent("fp", 0, now[0]);
            TrustLadder ladder = new TrustLadder(store,
                    new NewIdentityCache(100, 60_000, () -> now[0]),
                    TrustLadder.Thresholds.defaults(), () -> now[0]);
            VerdictConsequences consequences = new VerdictConsequences(
                    store, ladder, () -> now[0], 0);
            assertFalse(consequences.apply(new IdentityStore.VerdictRecord(
                    "fp", "r#1#1", "aa", VerdictCodec.RESULT_VOID_NO_UPLOAD,
                    null, now[0]), "master"));
            assertEquals(TrustLadder.Tier.NEW, ladder.tierOf("fp"));
            assertEquals(1, store.verdictsFor("fp").size());
            assertEquals(0, store.activeSanctions("fp", now[0]).size());
        }
    }
}
