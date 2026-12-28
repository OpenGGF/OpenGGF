package openggf.racing.server.master;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSqliteIdentityStore {
    @Test
    void displayNameSearchPreservesDistinctIdentitiesAndTreatsWildcardsLiterally(@TempDir Path dir) {
        try (var store = new SqliteIdentityStore(dir.resolve("lookup.db"))) {
            store.persistOnDurableEvent("first", 1, 10);
            store.persistOnDurableEvent("second", 1, 20);
            store.setDisplayName("first", "Player");
            store.setDisplayName("second", "PLAYER");
            assertEquals(java.util.List.of("second", "first"), store.lookup("player").stream()
                    .map(IdentityStore.IdentityRecord::fingerprint).toList());
            assertTrue(store.lookup("play%").isEmpty());
            store.setDisplayName("second", "other");
            assertEquals("first", store.lookup("PLAYER").getFirst().fingerprint());
        }
    }

    @Test
    void installsHotPathIndexesOnLegacyDatabaseAndReopen(@TempDir Path dir) throws Exception {
        Path db = dir.resolve("ids.db");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db.toAbsolutePath());
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE identities (fingerprint TEXT PRIMARY KEY, first_seen INTEGER, "
                    + "last_seen INTEGER, display_name TEXT, tier TEXT, clean_rounds INTEGER)");
            statement.execute("CREATE TABLE sanctions (id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT, "
                    + "type TEXT, reason TEXT, issuer TEXT, issued_at INTEGER, expiry INTEGER)");
            statement.execute("INSERT INTO sanctions VALUES (1, 'old', 'BAN', 'old reason', 'admin', 100, 9000)");
            statement.execute("INSERT INTO sanctions VALUES (2, 'old', 'TIMEOUT', 'other reason', 'admin', 110, 9500)");
            statement.execute("""
                    CREATE TABLE moderation_items (
                      id INTEGER PRIMARY KEY, fingerprint TEXT, room_id TEXT, track_key TEXT,
                      job_id TEXT, attempt_ref TEXT, recording_hash TEXT, result TEXT, worker_id TEXT,
                      opened_at INTEGER, decided_at INTEGER, outcome TEXT, decided_by TEXT, decision_reason TEXT)""");
            statement.execute("""
                    INSERT INTO moderation_items VALUES
                      (1, 'old', 'room', 's1:0:0', 'job', 'attempt', 'hash', 'FAIL_DIVERGENT',
                       'worker', 90, 100, 'CONFIRM', 'admin', 'old reason')""");
            statement.execute("CREATE TABLE verdicts (id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT, "
                    + "attempt_ref TEXT, input_recording_hash TEXT, result TEXT, verifier_signature TEXT, timestamp INTEGER)");
        }
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            var bans = store.bans(null, false, 300);
            assertEquals(1, bans.size(), "timeouts are separate from bans");
            assertEquals("old reason", bans.getFirst().sanction().reason());
            assertNull(bans.getFirst().sanction().moderationItem(), "do not infer links from timestamps");
            assertNull(store.moderationClaim(1));
            assertEquals("hash", store.moderationItem(1).orElseThrow().recordingHash());
        }
        try (SqliteIdentityStore ignored = new SqliteIdentityStore(db);
             var connection = DriverManager.getConnection("jdbc:sqlite:" + db.toAbsolutePath());
             var statement = connection.createStatement();
             var rows = statement.executeQuery(
                     "SELECT name FROM sqlite_master WHERE type='index'")) {
            var names = new java.util.HashSet<String>();
            while (rows.next()) names.add(rows.getString(1));
            assertTrue(names.contains("sanctions_fingerprint_expiry"));
            assertTrue(names.contains("identities_new_last_seen"));
        }
    }

    @Test
    void writeOnMeritPersistsAndFinds(@TempDir Path dir) throws Exception {
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            assertTrue(store.find("fp1").isEmpty());
            store.persistOnDurableEvent("fp1", 1000, 2000);
            IdentityStore.IdentityRecord record = store.find("fp1").orElseThrow();
            assertEquals(1000, record.firstSeenMillis());
            assertEquals("NEW", record.tier());
            assertEquals(0, record.cleanRounds());

            store.persistOnDurableEvent("fp1", 999_999, 3000);
            assertEquals(1000, store.find("fp1").orElseThrow().firstSeenMillis());
            assertEquals(3000, store.find("fp1").orElseThrow().lastSeenMillis());
        }
    }

    @Test
    void cleanRoundsTierAndNamePersistAcrossReopen(@TempDir Path dir) throws Exception {
        Path db = dir.resolve("ids.db");
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            store.persistOnDurableEvent("fp1", 1000, 1000);
            store.recordCleanRound("fp1", 2000);
            store.recordCleanRound("fp1", 3000);
            store.setDisplayName("fp1", "Farrell");
            store.setTier("fp1", "ESTABLISHED");
        }
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            IdentityStore.IdentityRecord record = store.find("fp1").orElseThrow();
            assertEquals(2, record.cleanRounds());
            assertEquals("Farrell", record.displayName());
            assertEquals("ESTABLISHED", record.tier());
        }
    }

    @Test
    void sanctionsSurviveIdentityGcAndExpire(@TempDir Path dir) throws Exception {
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            store.persistOnDurableEvent("banned", 1000, 1000);
            store.addSanction(new IdentityStore.SanctionRecord(
                    "banned", "BAN", "cheating", "operator", 1000, Long.MAX_VALUE));
            store.addSanction(new IdentityStore.SanctionRecord(
                    "banned", "TIMEOUT", "spam", "operator", 1000, 5000));

            assertEquals(2, store.activeSanctions("banned", 2000).size());
            assertEquals(1, store.activeSanctions("banned", 6000).size());
            assertEquals(1, store.gcInactiveNewIdentities(999_999));
            assertTrue(store.find("banned").isEmpty());
            assertEquals(1, store.activeSanctions("banned", 6000).size());
        }
    }

    @Test
    void gcSparesNonNewTiers(@TempDir Path dir) throws Exception {
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            store.persistOnDurableEvent("vet", 1000, 1000);
            store.setTier("vet", "TRUSTED");
            store.persistOnDurableEvent("noob", 1000, 1000);
            assertEquals(1, store.gcInactiveNewIdentities(999_999));
            assertTrue(store.find("vet").isPresent());
        }
    }

    @Test
    void hostAdmissionsKeepOneActiveRecordAndTheirHistoryAcrossReopen(@TempDir Path dir) {
        Path db = dir.resolve("ids.db");
        String host = "a".repeat(64);
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            assertTrue(store.addHostAdmission(new IdentityStore.HostAdmissionRecord(host,
                    "Operator A", "key read back on a call", "first room", 1000, 0, null, null)));
            assertFalse(store.addHostAdmission(new IdentityStore.HostAdmissionRecord(host,
                    "Operator B", "duplicate", "second grant", 2000, 0, null, null)),
                    "one identity holds at most one active admission");
        }
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            IdentityStore.HostAdmissionRecord active = store.activeHostAdmission(host).orElseThrow();
            assertEquals("Operator A", active.approvedBy());
            assertEquals("key read back on a call", active.identityCheck());
            assertEquals(1000, active.grantedAtMillis());
            assertTrue(store.withdrawHostAdmission(host, "Operator B", "players can host", 3000));
            assertFalse(store.withdrawHostAdmission(host, "Operator B", "again", 4000));
            assertTrue(store.activeHostAdmission(host).isEmpty());
            assertTrue(store.addHostAdmission(new IdentityStore.HostAdmissionRecord(host,
                    "Operator A", "key read back again", "substitute needed", 5000, 0, null, null)));
        }
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            var history = store.hostAdmissions();
            assertEquals(2, history.size());
            assertFalse(history.getFirst().active());
            assertEquals(3000, history.getFirst().withdrawnAtMillis());
            assertEquals("Operator B", history.getFirst().withdrawnBy());
            assertEquals("players can host", history.getFirst().withdrawalReason());
            assertTrue(history.getLast().active());
        }
    }

    @Test
    void verifierEnrollmentsKeepOneActiveRecordAndTheirHistoryAcrossReopen(@TempDir Path dir) {
        Path db = dir.resolve("ids.db");
        String worker = "b".repeat(64);
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            assertTrue(store.addVerifierEnrollment(new IdentityStore.VerifierEnrollmentRecord(
                    worker, "Operator A", "worker host 1", "pilot", 1000, 0, null, null)));
            assertFalse(store.addVerifierEnrollment(new IdentityStore.VerifierEnrollmentRecord(
                    worker, "Operator B", "worker host 2", "duplicate", 2000, 0, null, null)),
                    "one worker key holds at most one active enrollment");
            assertTrue(store.activeVerifierEnrollment("c".repeat(64)).isEmpty());
        }
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            var active = store.activeVerifierEnrollment(worker).orElseThrow();
            assertEquals("Operator A", active.enrolledBy());
            assertEquals("worker host 1", active.operatedBy());
            assertTrue(store.revokeVerifierEnrollment(worker, "Operator B", "key exposed", 3000));
            assertFalse(store.revokeVerifierEnrollment(worker, "Operator B", "again", 4000));
            assertTrue(store.activeVerifierEnrollment(worker).isEmpty());
        }
        try (SqliteIdentityStore store = new SqliteIdentityStore(db)) {
            var history = store.verifierEnrollments();
            assertEquals(1, history.size());
            assertFalse(history.getFirst().active());
            assertEquals(3000, history.getFirst().revokedAtMillis());
            assertEquals("key exposed", history.getFirst().revocationReason());
            assertTrue(store.activeVerifierEnrollment(worker).isEmpty(),
                    "revocation survives a restart");
        }
    }

    @Test
    void moderationFiltersMatchLiteralKeysAndKeepHistoryInIdOrder(@TempDir Path dir) {
        try (var store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            String player = "Player's %_";
            String worker = "Verifier's _%";
            long first = openItem(store, player, worker, 300);
            long other = openItem(store, "Player's 01", "Verifier's 01", 200);
            long last = openItem(store, player, "", 100);
            assertTrue(store.decideModerationItem(first, "CLEAR", "mod", "checked", 400));
            assertTrue(store.startSoftBan(player, first, 300));
            assertTrue(store.liftSoftBan(player, "mod", "checked", 400));
            assertTrue(store.startSoftBan("Player's 01", other, 200));
            assertTrue(store.startSoftBan(player, last, 100));

            var items = store.moderationItems();
            assertEquals(List.of(first, other, last),
                    items.stream().map(IdentityStore.ModerationItemRecord::id).toList());
            assertEquals(List.of(items.getFirst(), items.getLast()),
                    store.moderationItems(player, null));
            assertEquals(List.of(items.getFirst()), store.moderationItems(null, worker));
            assertEquals(List.of(items.getLast()), store.moderationItems(player, ""));
            assertTrue(store.moderationItems("player's %_", null).isEmpty());
            assertEquals(List.of(first, last), store.softBans(player).stream()
                    .map(IdentityStore.SoftBanRecord::triggerItemId).toList());
            assertTrue(store.softBans("").isEmpty());
        }
    }

    private static long openItem(IdentityStore store, String player, String worker, long openedAt) {
        return store.openModerationItem(new IdentityStore.ModerationItemRecord(0, player,
                "room", "track", "job", "attempt", "hash", "FAIL_DIVERGENT", worker,
                openedAt, 0, null, null, null));
    }

    @Test
    void newIdentityCacheBoundsAndResetsOnEviction() {
        long[] now = {1000};
        NewIdentityCache cache = new NewIdentityCache(2, 10_000, () -> now[0]);
        assertEquals(1000, cache.firstSeenOf("a"));
        now[0] = 2000;
        assertEquals(2000, cache.firstSeenOf("b"));
        assertEquals(1000, cache.firstSeenOf("a"));
        now[0] = 3000;
        cache.firstSeenOf("c");
        assertEquals(2, cache.size());
        now[0] = 4000;
        assertEquals(4000, cache.firstSeenOf("b"));

        now[0] = 20_000;
        assertEquals(20_000, cache.firstSeenOf("a"));
    }
}
