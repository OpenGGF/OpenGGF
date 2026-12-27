package openggf.racing.server.master;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestTrustLadder {
    private long now = 1_000_000;
    private final List<IdentityStore> stores = new ArrayList<>();

    private TrustLadder ladder(Path dir) {
        IdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"));
        stores.add(store);
        NewIdentityCache cache = new NewIdentityCache(1000, 3_600_000, () -> now);
        return new TrustLadder(store, cache, TrustLadder.Thresholds.defaults(), () -> now);
    }

    @AfterEach
    void closeStores() {
        stores.forEach(IdentityStore::close);
        stores.clear();
    }

    @Test
    void freshIdentityIsNewAndCannotCreateRooms(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        assertEquals(TrustLadder.Tier.NEW, ladder.tierOf("fp"));
        assertFalse(ladder.canCreateRoom("fp"));
        assertFalse(ladder.canChatYet("fp", now));
        assertTrue(ladder.canChatYet("fp", now - TrustLadder.NEW_CHAT_MUTE_MILLIS - 1));
    }

    @Test
    void ageAloneNeverPromotesRoundsAloneNeitherBothDo(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        ladder.onCleanRound("fp");
        now += TrustLadder.Thresholds.defaults().establishedAgeMillis() + 1;
        assertEquals(TrustLadder.Tier.NEW, ladder.tierOf("fp"));

        for (int i = 0; i < 9; i++) {
            now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            ladder.onCleanRound("fp");
        }
        assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf("fp"));
        assertTrue(ladder.canCreateRoom("fp"));

        TrustLadder fastFarm = ladder(dir.resolve("sub"));
        for (int i = 0; i < 60; i++) {
            now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            fastFarm.onCleanRound("farmer");
        }
        assertEquals(TrustLadder.Tier.NEW, fastFarm.tierOf("farmer"));
    }

    @Test
    void trustedRequiresBothLongAgeAndFiftyRounds(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        ladder.onCleanRound("fp");
        now += TrustLadder.Thresholds.defaults().trustedAgeMillis() + 1;
        for (int i = 0; i < 49; i++) {
            now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            ladder.onCleanRound("fp");
        }
        assertEquals(TrustLadder.Tier.TRUSTED, ladder.tierOf("fp"));
    }

    @Test
    void banRejectsAtHandshakeAndDestroysStanding(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        ladder.onCleanRound("fp");
        now += TrustLadder.Thresholds.defaults().establishedAgeMillis() + 1;
        for (int i = 0; i < 9; i++) {
            now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            ladder.onCleanRound("fp");
        }
        assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf("fp"));

        ladder.sanction(new IdentityStore.SanctionRecord("fp", "BAN", "cheating",
                "operator", now, Long.MAX_VALUE));
        assertEquals(TrustLadder.Tier.SANCTIONED, ladder.tierOf("fp"));
        assertTrue(ladder.isBanned("fp"));
        assertFalse(ladder.canCreateRoom("fp"));
    }

    @Test
    void timeoutSanctionExpires(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        ladder.sanction(new IdentityStore.SanctionRecord("fp", "BAN", "spam",
                "operator", now, now + 10_000));
        assertTrue(ladder.isBanned("fp"));
        now += 10_001;
        assertFalse(ladder.isBanned("fp"));
        assertEquals(TrustLadder.Tier.NEW, ladder.tierOf("fp"));
    }

    @Test
    void timeoutBlocksPrivilegesUntilExpiryWithoutErasingStanding(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        ladder.onCleanRound("fp");
        now += TrustLadder.Thresholds.defaults().establishedAgeMillis() + 1;
        for (int i = 0; i < 9; i++) {
            now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            ladder.onCleanRound("fp");
        }
        assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf("fp"));
        ladder.sanction(new IdentityStore.SanctionRecord("fp", "TIMEOUT", "spam",
                "operator", now, now + 10_000));
        assertEquals(TrustLadder.Tier.SANCTIONED, ladder.tierOf("fp"));
        assertFalse(ladder.canCreateRoom("fp"));
        now += 10_001;
        assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf("fp"));
        assertTrue(ladder.canCreateRoom("fp"));
    }

    private static final String HOST = "1".repeat(64);
    private static final String OTHER = "2".repeat(64);

    @Test
    void firstRoundAndFirstNameKeepCachedAgeAndSurviveLaterClaims(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        IdentityStore store = stores.getFirst();
        long firstSeen = now;
        ladder.tierOf(HOST);
        ladder.tierOf(OTHER);

        now += 1000;
        ladder.onCleanRound(HOST);
        ladder.onDisplayNameClaim(OTHER, "Kit");
        assertEquals(new IdentityStore.IdentityRecord(HOST, firstSeen, now, "", "NEW", 1),
                store.find(HOST).orElseThrow());
        assertEquals(new IdentityStore.IdentityRecord(OTHER, firstSeen, now, "Kit", "NEW", 0),
                store.find(OTHER).orElseThrow());

        ladder.admitHost(HOST, "Operator", "checked", "first room");
        now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS;
        ladder.onDisplayNameClaim(HOST, "Ray");
        ladder.onCleanRound(OTHER);
        long roundTime = now;
        now++;
        ladder.onDisplayNameClaim(HOST, "Ray");
        stores.removeFirst().close();

        try (IdentityStore reopened = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            assertEquals(new IdentityStore.IdentityRecord(HOST, firstSeen, now, "Ray", "ESTABLISHED", 1),
                    reopened.find(HOST).orElseThrow());
            assertEquals(new IdentityStore.IdentityRecord(OTHER, firstSeen, roundTime, "Kit", "NEW", 1),
                    reopened.find(OTHER).orElseThrow());
        }
    }

    @Test
    void rejectedWritesLeaveLastSeenAndRoundEligibilityIntact(@TempDir Path dir) throws Exception {
        TrustLadder ladder = ladder(dir);
        IdentityStore store = stores.getFirst();
        ladder.onDisplayNameClaim(HOST, "Ray");
        var before = store.find(HOST).orElseThrow();
        now++;
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("ids.db"));
             var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TRIGGER reject_event BEFORE UPDATE OF clean_rounds, display_name ON identities
                    BEGIN SELECT RAISE(ABORT, 'event rejected'); END""");
            assertThrows(IllegalStateException.class, () -> ladder.onCleanRound(HOST));
            assertEquals(before, store.find(HOST).orElseThrow());
            assertThrows(IllegalStateException.class, () -> ladder.onDisplayNameClaim(HOST, "Kit"));
            assertEquals(before, store.find(HOST).orElseThrow());
            statement.execute("""
                    CREATE TRIGGER reject_new_name BEFORE INSERT ON identities WHEN NEW.display_name = 'Kit'
                    BEGIN SELECT RAISE(ABORT, 'name rejected'); END""");
            assertThrows(IllegalStateException.class, () -> ladder.onDisplayNameClaim(OTHER, "Kit"));
            assertTrue(store.find(OTHER).isEmpty(), "a failed first claim must not create an identity");
            statement.execute("DROP TRIGGER reject_event");
            statement.execute("DROP TRIGGER reject_new_name");
        }

        ladder.onCleanRound(HOST);
        ladder.onCleanRound(HOST);
        assertEquals(new IdentityStore.IdentityRecord(HOST, before.firstSeenMillis(), now, "Ray", "NEW", 1),
                store.find(HOST).orElseThrow());
    }

    @Test
    void operatorAdmissionLetsOneIdentityHostAndSurvivesRestartUntilWithdrawn(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        assertFalse(ladder.canCreateRoom(HOST));
        assertEquals("fingerprint must be 64 lowercase hexadecimal characters",
                ladder.hostAdmissionProblem("ABC"));
        assertNull(ladder.hostAdmissionProblem(HOST));
        ladder.admitHost(HOST, "Operator A", "fingerprint read back on a call", "first room");
        assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf(HOST));
        assertTrue(ladder.canCreateRoom(HOST));
        assertEquals("identity already has an active host admission",
                ladder.hostAdmissionProblem(HOST));
        assertEquals(TrustLadder.Tier.NEW, ladder.tierOf(OTHER), "the defaults still apply to everyone else");
        assertFalse(ladder.canCreateRoom(OTHER));

        // The floor is ESTABLISHED only: verified rooms still need earned TRUSTED standing.
        now += TrustLadder.Thresholds.defaults().trustedAgeMillis() + 1;
        assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf(HOST));

        // A restarted master reopens the same database.
        stores.getFirst().close();
        TrustLadder restarted = ladder(dir);
        assertTrue(restarted.canCreateRoom(HOST));
        assertTrue(restarted.withdrawHostAdmission(HOST, "Operator B", "players can host now"));
        assertFalse(restarted.withdrawHostAdmission(HOST, "Operator B", "again"));
        assertFalse(restarted.canCreateRoom(HOST));
        assertFalse(ladder(dir).canCreateRoom(HOST), "withdrawal also survives restart");

        // An identity that earned ESTABLISHED needs no admission.
        restarted.onCleanRound(OTHER);
        now += TrustLadder.Thresholds.defaults().establishedAgeMillis() + 1;
        for (int i = 0; i < 9; i++) {
            now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            restarted.onCleanRound(OTHER);
        }
        assertEquals("identity can already create rooms", restarted.hostAdmissionProblem(OTHER));
    }

    @Test
    void sanctionsOverrideAnAdmissionAndABanWithdrawsIt(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        ladder.admitHost(HOST, "Operator A", "checked", "first room");
        ladder.sanction(new IdentityStore.SanctionRecord(HOST, "TIMEOUT", "spam",
                "operator", now, now + 10_000));
        assertFalse(ladder.canCreateRoom(HOST));
        assertEquals("identity is sanctioned", ladder.hostAdmissionProblem(HOST));
        now += 10_001;
        assertTrue(ladder.canCreateRoom(HOST), "a timeout pauses the admission");

        ladder.sanction(new IdentityStore.SanctionRecord(HOST, "BAN", "abuse",
                "operator", now, now + 10_000));
        assertFalse(ladder.canCreateRoom(HOST));
        now += 10_001;
        assertEquals(TrustLadder.Tier.NEW, ladder.tierOf(HOST), "a ban ends the admission");
        assertFalse(ladder.canCreateRoom(HOST));
        IdentityStore store = stores.getFirst();
        IdentityStore.HostAdmissionRecord ended = store.hostAdmissions().getFirst();
        assertFalse(ended.active());
        assertEquals("operator", ended.withdrawnBy());
        assertEquals("BAN: abuse", ended.withdrawalReason());
    }

    @Test
    void accrualPacingIgnoresBackToBackRounds(@TempDir Path dir) {
        TrustLadder ladder = ladder(dir);
        ladder.onCleanRound("fp");
        ladder.onCleanRound("fp");
        now += TrustLadder.Thresholds.defaults().establishedAgeMillis() + 1;
        for (int i = 0; i < 8; i++) {
            now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            ladder.onCleanRound("fp");
        }
        assertEquals(TrustLadder.Tier.NEW, ladder.tierOf("fp"));
        now += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
        ladder.onCleanRound("fp");
        assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf("fp"));
    }
}
