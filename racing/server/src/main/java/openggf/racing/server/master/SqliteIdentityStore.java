package openggf.racing.server.master;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Single-connection SQLite identity store, confined to the master broker loop. */
public final class SqliteIdentityStore implements IdentityStore {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Connection connection;

    public SqliteIdentityStore(Path dbFile) {
        try {
            Path parent = dbFile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS identities (
                          fingerprint TEXT PRIMARY KEY, first_seen INTEGER, last_seen INTEGER,
                          display_name TEXT, tier TEXT, clean_rounds INTEGER)""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS sanctions (
                          id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT, type TEXT,
                          reason TEXT, issuer TEXT, issued_at INTEGER, expiry INTEGER)""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS verdicts (
                          id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT,
                          attempt_ref TEXT, input_recording_hash TEXT, result TEXT,
                          verifier_signature TEXT, timestamp INTEGER)""");
                statement.execute("""
                        CREATE INDEX IF NOT EXISTS sanctions_fingerprint_expiry
                        ON sanctions(fingerprint, expiry)""");
                statement.execute("""
                        CREATE INDEX IF NOT EXISTS identities_new_last_seen
                        ON identities(last_seen) WHERE tier = 'NEW'""");
                // Operator host admissions are audit history: rows are never deleted, and a
                // withdrawal only stamps them. At most one admission per identity is active.
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS host_admissions (
                          id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT NOT NULL,
                          approved_by TEXT NOT NULL, identity_check TEXT NOT NULL,
                          reason TEXT NOT NULL, granted_at INTEGER NOT NULL,
                          withdrawn_at INTEGER, withdrawn_by TEXT, withdrawal_reason TEXT)""");
                statement.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS host_admissions_active
                        ON host_admissions(fingerprint) WHERE withdrawn_at IS NULL""");
                // Verifier enrollments follow the same audit-history rule: a revocation
                // stamps the row, and at most one enrollment per worker key is active.
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS verifier_enrollments (
                          id INTEGER PRIMARY KEY AUTOINCREMENT, worker_id TEXT NOT NULL,
                          enrolled_by TEXT NOT NULL, operated_by TEXT NOT NULL,
                          reason TEXT NOT NULL, enrolled_at INTEGER NOT NULL,
                          revoked_at INTEGER, revoked_by TEXT, revocation_reason TEXT)""");
                statement.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS verifier_enrollments_active
                        ON verifier_enrollments(worker_id) WHERE revoked_at IS NULL""");
                // Moderation is audit history too. A failed check opens an item; a decision
                // stamps it. A soft ban, a ban lift and a clean-round hold are stamped the same
                // way, so every state an identity passed through stays readable.
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS moderation_items (
                          id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT NOT NULL,
                          room_id TEXT NOT NULL, track_key TEXT NOT NULL, job_id TEXT NOT NULL,
                          attempt_ref TEXT NOT NULL, recording_hash TEXT NOT NULL,
                          result TEXT NOT NULL, worker_id TEXT NOT NULL,
                          opened_at INTEGER NOT NULL, decided_at INTEGER, outcome TEXT,
                          decided_by TEXT, decision_reason TEXT)""");
                statement.execute("""
                        CREATE INDEX IF NOT EXISTS moderation_items_open
                        ON moderation_items(fingerprint, opened_at) WHERE decided_at IS NULL""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS soft_bans (
                          id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT NOT NULL,
                          started_at INTEGER NOT NULL, trigger_item INTEGER NOT NULL,
                          lifted_at INTEGER, lifted_by TEXT, lift_reason TEXT)""");
                statement.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS soft_bans_active
                        ON soft_bans(fingerprint) WHERE lifted_at IS NULL""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS sanction_lifts (
                          id INTEGER PRIMARY KEY AUTOINCREMENT,
                          sanction_id INTEGER NOT NULL UNIQUE, fingerprint TEXT NOT NULL,
                          lifted_at INTEGER NOT NULL, lifted_by TEXT NOT NULL,
                          reason TEXT NOT NULL)""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS clean_round_holds (
                          id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT NOT NULL,
                          cause TEXT NOT NULL, rounds INTEGER NOT NULL, held_at INTEGER NOT NULL,
                          released_at INTEGER, released_by TEXT, release_reason TEXT)""");
                // Keep existing databases readable. Never infer links from free-form reasons,
                // reused room slots or timestamps. The old verifier queue was memory-only.
                if (!hasColumn("sanctions", "moderation_item")) {
                    statement.execute("ALTER TABLE sanctions ADD COLUMN moderation_item INTEGER");
                }
                if (!hasColumn("moderation_items", "claim")) {
                    statement.execute("ALTER TABLE moderation_items ADD COLUMN claim BLOB");
                }
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("failed to open identity store at " + dbFile, e);
        }
    }

    private boolean hasColumn(String table, String column) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM pragma_table_info(?) WHERE name = ?")) {
            query.setString(1, table);
            query.setString(2, column);
            try (ResultSet row = query.executeQuery()) {
                return row.next();
            }
        }
    }

    @Override
    public Optional<IdentityRecord> find(String fingerprint) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT first_seen, last_seen, display_name, tier, clean_rounds
                FROM identities WHERE fingerprint = ?""")) {
            statement.setString(1, fingerprint);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new IdentityRecord(fingerprint, row.getLong(1),
                        row.getLong(2), row.getString(3), row.getString(4), row.getInt(5)));
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public void persistOnDurableEvent(String fingerprint, long firstSeenMillis, long nowMillis) {
        execute("""
                INSERT INTO identities
                  (fingerprint, first_seen, last_seen, display_name, tier, clean_rounds)
                VALUES (?, ?, ?, '', 'NEW', 0)
                ON CONFLICT(fingerprint) DO UPDATE SET last_seen = excluded.last_seen""",
                fingerprint, firstSeenMillis, nowMillis);
    }

    @Override
    public void recordCleanRound(String fingerprint, long nowMillis) {
        execute("""
                UPDATE identities SET clean_rounds = clean_rounds + 1, last_seen = ?
                WHERE fingerprint = ?""", nowMillis, fingerprint);
    }

    @Override
    public void resetCleanRounds(String fingerprint) {
        execute("UPDATE identities SET clean_rounds = 0 WHERE fingerprint = ?", fingerprint);
    }

    @Override
    public void setDisplayName(String fingerprint, String displayName) {
        execute("UPDATE identities SET display_name = ? WHERE fingerprint = ?",
                displayName, fingerprint);
    }

    @Override
    public void setTier(String fingerprint, String tier) {
        execute("UPDATE identities SET tier = ? WHERE fingerprint = ?", tier, fingerprint);
    }

    @Override
    public void addSanction(SanctionRecord sanction) {
        execute("""
                INSERT INTO sanctions
                  (fingerprint, type, reason, issuer, issued_at, expiry, moderation_item)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", sanction.fingerprint(), sanction.type(),
                sanction.reason(), sanction.issuer(), sanction.issuedAtMillis(),
                sanction.expiryMillis(), sanction.moderationItem());
    }

    @Override
    public List<SanctionRecord> activeSanctions(String fingerprint, long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT type, reason, issuer, issued_at, expiry, moderation_item FROM sanctions
                WHERE fingerprint = ? AND expiry > ?
                  AND id NOT IN (SELECT sanction_id FROM sanction_lifts)""")) {
            statement.setString(1, fingerprint);
            statement.setLong(2, nowMillis);
            try (ResultSet row = statement.executeQuery()) {
                List<SanctionRecord> sanctions = new ArrayList<>();
                while (row.next()) {
                    sanctions.add(new SanctionRecord(fingerprint, row.getString(1),
                            row.getString(2), row.getString(3), row.getLong(4),
                            row.getLong(5), nullableLong(row, 6)));
                }
                return List.copyOf(sanctions);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    private static Long nullableLong(ResultSet row, int column) throws SQLException {
        long value = row.getLong(column);
        return row.wasNull() ? null : value;
    }

    List<BanRecord> bans(String fingerprint, boolean history, long now) {
        // Keep a player's current bans on the sanctions_fingerprint_expiry index.
        String player = fingerprint == null ? "" : " AND s.fingerprint = ?";
        String active = history ? "" : " AND s.expiry > ? AND l.sanction_id IS NULL";
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT s.id, s.fingerprint, s.reason, s.issuer, s.issued_at, s.expiry,
                       s.moderation_item, i.display_name, m.recording_hash, l.lifted_at, l.lifted_by, l.reason
                FROM sanctions s LEFT JOIN sanction_lifts l ON l.sanction_id = s.id
                LEFT JOIN identities i ON i.fingerprint = s.fingerprint
                LEFT JOIN moderation_items m ON m.id = s.moderation_item AND m.fingerprint = s.fingerprint
                WHERE s.type = 'BAN'""" + player + active + " ORDER BY s.id DESC")) {
            int parameter = 1;
            if (fingerprint != null) query.setString(parameter++, fingerprint);
            if (!history) query.setLong(parameter, now);
            try (ResultSet row = query.executeQuery()) {
                List<BanRecord> result = new ArrayList<>();
                while (row.next()) {
                    SanctionRecord sanction = new SanctionRecord(row.getString(2), "BAN",
                            row.getString(3), row.getString(4), row.getLong(5), row.getLong(6),
                            nullableLong(row, 7));
                    result.add(new BanRecord(row.getLong(1), sanction, row.getString(8), row.getString(9),
                            row.getLong(10), row.getString(11), row.getString(12)));
                }
                return List.copyOf(result);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    /** Names can collide. A moderator must use a fingerprint for any action. */
    List<IdentityRecord> lookup(String displayName) {
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT fingerprint, first_seen, last_seen, display_name, tier, clean_rounds
                FROM identities WHERE display_name = ? COLLATE NOCASE
                ORDER BY last_seen DESC, fingerprint LIMIT 25""")) {
            query.setString(1, displayName);
            try (ResultSet row = query.executeQuery()) {
                List<IdentityRecord> matches = new ArrayList<>();
                while (row.next()) {
                    matches.add(new IdentityRecord(row.getString(1), row.getLong(2),
                            row.getLong(3), row.getString(4), row.getString(5), row.getInt(6)));
                }
                return List.copyOf(matches);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public void addVerdict(VerdictRecord verdict) {
        execute("""
                INSERT INTO verdicts
                  (fingerprint, attempt_ref, input_recording_hash, result,
                   verifier_signature, timestamp)
                VALUES (?, ?, ?, ?, ?, ?)""", verdict.fingerprint(),
                verdict.attemptRef(), verdict.inputRecordingHashHex(), verdict.result(),
                verdict.verifierSignatureBase64(), verdict.timestampMillis());
    }

    @Override
    public List<VerdictRecord> verdictsFor(String fingerprint) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT attempt_ref, input_recording_hash, result,
                       verifier_signature, timestamp
                FROM verdicts WHERE fingerprint = ? ORDER BY id""")) {
            statement.setString(1, fingerprint);
            try (ResultSet row = statement.executeQuery()) {
                List<VerdictRecord> verdicts = new ArrayList<>();
                while (row.next()) {
                    verdicts.add(new VerdictRecord(fingerprint, row.getString(1),
                            row.getString(2), row.getString(3), row.getString(4),
                            row.getLong(5)));
                }
                return List.copyOf(verdicts);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public int gcInactiveNewIdentities(long inactiveSinceMillis) {
        // An identity under moderation keeps its row: a decision may still restore its
        // clean rounds, and the tier they earn depends on the age recorded here.
        try (PreparedStatement statement = connection.prepareStatement("""
                DELETE FROM identities WHERE tier = 'NEW' AND last_seen < ?
                  AND fingerprint NOT IN (SELECT fingerprint FROM clean_round_holds
                                          WHERE released_at IS NULL)
                  AND fingerprint NOT IN (SELECT fingerprint FROM moderation_items
                                          WHERE decided_at IS NULL)
                  AND fingerprint NOT IN (SELECT fingerprint FROM soft_bans
                                          WHERE lifted_at IS NULL)""")) {
            statement.setLong(1, inactiveSinceMillis);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public boolean addHostAdmission(HostAdmissionRecord admission) {
        if (!admission.active()) {
            throw new IllegalArgumentException("a new host admission must be active");
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO host_admissions
                  (fingerprint, approved_by, identity_check, reason, granted_at)
                SELECT ?, ?, ?, ?, ?
                WHERE NOT EXISTS (SELECT 1 FROM host_admissions
                                  WHERE fingerprint = ? AND withdrawn_at IS NULL)""")) {
            statement.setString(1, admission.fingerprint());
            statement.setString(2, admission.approvedBy());
            statement.setString(3, admission.identityCheck());
            statement.setString(4, admission.reason());
            statement.setLong(5, admission.grantedAtMillis());
            statement.setString(6, admission.fingerprint());
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public Optional<HostAdmissionRecord> activeHostAdmission(String fingerprint) {
        List<HostAdmissionRecord> active = hostAdmissions(
                " WHERE fingerprint = ? AND withdrawn_at IS NULL", fingerprint);
        return active.isEmpty() ? Optional.empty() : Optional.of(active.getFirst());
    }

    @Override
    public boolean withdrawHostAdmission(String fingerprint, String withdrawnBy, String reason,
                                         long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE host_admissions
                SET withdrawn_at = ?, withdrawn_by = ?, withdrawal_reason = ?
                WHERE fingerprint = ? AND withdrawn_at IS NULL""")) {
            // A zero stamp would read back as active; withdrawal times are wall-clock.
            statement.setLong(1, Math.max(1, nowMillis));
            statement.setString(2, withdrawnBy);
            statement.setString(3, reason);
            statement.setString(4, fingerprint);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public List<HostAdmissionRecord> hostAdmissions() {
        return hostAdmissions("");
    }

    private List<HostAdmissionRecord> hostAdmissions(String where, String... arguments) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT fingerprint, approved_by, identity_check, reason, granted_at,
                       withdrawn_at, withdrawn_by, withdrawal_reason
                FROM host_admissions""" + where + " ORDER BY id")) {
            for (int i = 0; i < arguments.length; i++) {
                statement.setString(i + 1, arguments[i]);
            }
            try (ResultSet row = statement.executeQuery()) {
                List<HostAdmissionRecord> admissions = new ArrayList<>();
                while (row.next()) {
                    admissions.add(new HostAdmissionRecord(row.getString(1), row.getString(2),
                            row.getString(3), row.getString(4), row.getLong(5),
                            row.getLong(6), row.getString(7), row.getString(8)));
                }
                return List.copyOf(admissions);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public boolean addVerifierEnrollment(VerifierEnrollmentRecord enrollment) {
        if (!enrollment.active()) {
            throw new IllegalArgumentException("a new verifier enrollment must be active");
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO verifier_enrollments
                  (worker_id, enrolled_by, operated_by, reason, enrolled_at)
                SELECT ?, ?, ?, ?, ?
                WHERE NOT EXISTS (SELECT 1 FROM verifier_enrollments
                                  WHERE worker_id = ? AND revoked_at IS NULL)""")) {
            statement.setString(1, enrollment.workerId());
            statement.setString(2, enrollment.enrolledBy());
            statement.setString(3, enrollment.operatedBy());
            statement.setString(4, enrollment.reason());
            statement.setLong(5, enrollment.enrolledAtMillis());
            statement.setString(6, enrollment.workerId());
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public Optional<VerifierEnrollmentRecord> activeVerifierEnrollment(String workerId) {
        List<VerifierEnrollmentRecord> active = verifierEnrollments(
                " WHERE worker_id = ? AND revoked_at IS NULL", workerId);
        return active.isEmpty() ? Optional.empty() : Optional.of(active.getFirst());
    }

    @Override
    public boolean revokeVerifierEnrollment(String workerId, String revokedBy, String reason,
                                            long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE verifier_enrollments
                SET revoked_at = ?, revoked_by = ?, revocation_reason = ?
                WHERE worker_id = ? AND revoked_at IS NULL""")) {
            // A zero stamp would read back as active; revocation times are wall-clock.
            statement.setLong(1, Math.max(1, nowMillis));
            statement.setString(2, revokedBy);
            statement.setString(3, reason);
            statement.setString(4, workerId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public List<VerifierEnrollmentRecord> verifierEnrollments() {
        return verifierEnrollments("");
    }

    private List<VerifierEnrollmentRecord> verifierEnrollments(String where, String... arguments) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT worker_id, enrolled_by, operated_by, reason, enrolled_at,
                       revoked_at, revoked_by, revocation_reason
                FROM verifier_enrollments""" + where + " ORDER BY id")) {
            for (int i = 0; i < arguments.length; i++) {
                statement.setString(i + 1, arguments[i]);
            }
            try (ResultSet row = statement.executeQuery()) {
                List<VerifierEnrollmentRecord> enrollments = new ArrayList<>();
                while (row.next()) {
                    enrollments.add(new VerifierEnrollmentRecord(row.getString(1),
                            row.getString(2), row.getString(3), row.getString(4),
                            row.getLong(5), row.getLong(6), row.getString(7),
                            row.getString(8)));
                }
                return List.copyOf(enrollments);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public int liftActiveBans(String fingerprint, String liftedBy, String reason,
                              long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO sanction_lifts (sanction_id, fingerprint, lifted_at, lifted_by, reason)
                SELECT id, fingerprint, ?, ?, ? FROM sanctions
                WHERE fingerprint = ? AND type = 'BAN' AND expiry > ?
                  AND id NOT IN (SELECT sanction_id FROM sanction_lifts)""")) {
            statement.setLong(1, Math.max(1, nowMillis));
            statement.setString(2, liftedBy);
            statement.setString(3, reason);
            statement.setString(4, fingerprint);
            statement.setLong(5, nowMillis);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public int holdCleanRounds(String fingerprint, String cause, long nowMillis) {
        return inTransaction(() -> {
            int rounds = find(fingerprint).map(IdentityRecord::cleanRounds).orElse(0);
            if (rounds <= 0) {
                return 0;
            }
            execute("""
                    INSERT INTO clean_round_holds (fingerprint, cause, rounds, held_at)
                    VALUES (?, ?, ?, ?)""", fingerprint, cause, rounds, nowMillis);
            execute("UPDATE identities SET clean_rounds = 0 WHERE fingerprint = ?", fingerprint);
            return rounds;
        });
    }

    @Override
    public int releaseCleanRoundHolds(String fingerprint, String releasedBy, String reason,
                                      long nowMillis) {
        return inTransaction(() -> {
            int rounds;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT COALESCE(SUM(rounds), 0) FROM clean_round_holds
                    WHERE fingerprint = ? AND released_at IS NULL""")) {
                statement.setString(1, fingerprint);
                try (ResultSet row = statement.executeQuery()) {
                    row.next();
                    rounds = row.getInt(1);
                }
            }
            execute("""
                    UPDATE clean_round_holds
                    SET released_at = ?, released_by = ?, release_reason = ?
                    WHERE fingerprint = ? AND released_at IS NULL""",
                    Math.max(1, nowMillis), releasedBy, reason, fingerprint);
            if (rounds > 0) {
                execute("""
                        UPDATE identities SET clean_rounds = clean_rounds + ?
                        WHERE fingerprint = ?""", rounds, fingerprint);
            }
            return rounds;
        });
    }

    @Override
    public long openModerationItem(ModerationItemRecord item, VerificationJobQueue.Job claim) {
        if (!item.open()) {
            throw new IllegalArgumentException("a new moderation item must be open");
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO moderation_items
                  (fingerprint, room_id, track_key, job_id, attempt_ref, recording_hash,
                   result, worker_id, opened_at, claim)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, item.fingerprint());
            statement.setString(2, item.roomId());
            statement.setString(3, item.trackKey());
            statement.setString(4, item.jobId());
            statement.setString(5, item.attemptRef());
            statement.setString(6, item.recordingHash());
            statement.setString(7, item.result());
            statement.setString(8, item.workerId());
            statement.setLong(9, item.openedAtMillis());
            statement.setBytes(10, claim == null ? null : JSON.writeValueAsBytes(claim));
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        } catch (IOException e) {
            throw new IllegalStateException("cannot store moderation claim", e);
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    /** Keep one copy of each shared upload, within the normal store quota. */
    Set<String> retainedRecordings(long since) {
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT recording_hash FROM moderation_items
                WHERE (decided_at IS NULL AND opened_at >= ?)
                   OR (outcome = 'CONFIRM' AND decided_at >= ?)""")) {
            query.setLong(1, since);
            query.setLong(2, since);
            try (ResultSet row = query.executeQuery()) {
                Set<String> hashes = new HashSet<>();
                while (row.next()) hashes.add(row.getString(1));
                return hashes;
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    VerificationJobQueue.Job moderationClaim(long id) {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT claim FROM moderation_items WHERE id = ?")) {
            query.setLong(1, id);
            try (ResultSet row = query.executeQuery()) {
                byte[] claim = row.next() ? row.getBytes(1) : null;
                return claim == null ? null : JSON.readValue(claim, VerificationJobQueue.Job.class);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        } catch (IOException e) {
            throw new IllegalStateException("unreadable moderation claim", e);
        }
    }

    @Override
    public Optional<ModerationItemRecord> moderationItem(long id) {
        List<ModerationItemRecord> items = queryModerationItems(" WHERE id = ?", id);
        return items.isEmpty() ? Optional.empty() : Optional.of(items.getFirst());
    }

    @Override
    public List<ModerationItemRecord> moderationItems(String fingerprint, String workerId) {
        if (fingerprint != null && workerId != null) {
            return queryModerationItems(" WHERE fingerprint = ? AND worker_id = ?",
                    fingerprint, workerId);
        }
        if (fingerprint != null) {
            return queryModerationItems(" WHERE fingerprint = ?", fingerprint);
        }
        if (workerId != null) {
            return queryModerationItems(" WHERE worker_id = ?", workerId);
        }
        return queryModerationItems("");
    }

    private List<ModerationItemRecord> queryModerationItems(String where, Object... arguments) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT id, fingerprint, room_id, track_key, job_id, attempt_ref, recording_hash,
                       result, worker_id, opened_at, decided_at, outcome, decided_by,
                       decision_reason
                FROM moderation_items""" + where + " ORDER BY id")) {
            for (int i = 0; i < arguments.length; i++) {
                statement.setObject(i + 1, arguments[i]);
            }
            try (ResultSet row = statement.executeQuery()) {
                List<ModerationItemRecord> items = new ArrayList<>();
                while (row.next()) {
                    items.add(new ModerationItemRecord(row.getLong(1), row.getString(2),
                            row.getString(3), row.getString(4), row.getString(5),
                            row.getString(6), row.getString(7), row.getString(8),
                            row.getString(9), row.getLong(10), row.getLong(11),
                            row.getString(12), row.getString(13), row.getString(14)));
                }
                return List.copyOf(items);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public int openModerationItemsSince(String fingerprint, long sinceMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*) FROM moderation_items
                WHERE fingerprint = ? AND decided_at IS NULL AND opened_at >= ?""")) {
            statement.setString(1, fingerprint);
            statement.setLong(2, sinceMillis);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getInt(1);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public boolean decideModerationItem(long id, String outcome, String decidedBy, String reason,
                                        long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE moderation_items
                SET decided_at = ?, outcome = ?, decided_by = ?, decision_reason = ?
                WHERE id = ? AND decided_at IS NULL""")) {
            // A zero stamp would read back as open; decision times are wall-clock.
            statement.setLong(1, Math.max(1, nowMillis));
            statement.setString(2, outcome);
            statement.setString(3, decidedBy);
            statement.setString(4, reason);
            statement.setLong(5, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public boolean startSoftBan(String fingerprint, long triggerItemId, long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO soft_bans (fingerprint, started_at, trigger_item)
                SELECT ?, ?, ?
                WHERE NOT EXISTS (SELECT 1 FROM soft_bans
                                  WHERE fingerprint = ? AND lifted_at IS NULL)""")) {
            statement.setString(1, fingerprint);
            statement.setLong(2, nowMillis);
            statement.setLong(3, triggerItemId);
            statement.setString(4, fingerprint);
            return statement.executeUpdate() == 1;
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public boolean liftSoftBan(String fingerprint, String liftedBy, String reason,
                               long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE soft_bans SET lifted_at = ?, lifted_by = ?, lift_reason = ?
                WHERE fingerprint = ? AND lifted_at IS NULL""")) {
            statement.setLong(1, Math.max(1, nowMillis));
            statement.setString(2, liftedBy);
            statement.setString(3, reason);
            statement.setString(4, fingerprint);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public List<SoftBanRecord> softBans(String fingerprint) {
        String where = fingerprint == null ? "" : " WHERE fingerprint = ?";
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT id, fingerprint, started_at, trigger_item, lifted_at, lifted_by,
                       lift_reason
                FROM soft_bans""" + where + " ORDER BY id")) {
            if (fingerprint != null) {
                statement.setString(1, fingerprint);
            }
            try (ResultSet row = statement.executeQuery()) {
                List<SoftBanRecord> bans = new ArrayList<>();
                while (row.next()) {
                    bans.add(new SoftBanRecord(row.getLong(1), row.getString(2), row.getLong(3),
                            row.getLong(4), row.getLong(5), row.getString(6), row.getString(7)));
                }
                return List.copyOf(bans);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @FunctionalInterface
    private interface SqlWork<T> {
        T run() throws SQLException;
    }

    /** Runs several statements as one change: all of them apply, or none. */
    private <T> T inTransaction(SqlWork<T> work) {
        try {
            connection.setAutoCommit(false);
            try {
                T result = work.run();
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException failure) {
                connection.rollback();
                throw failure;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    private void execute(String sql, Object... arguments) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < arguments.length; i++) {
                statement.setObject(i + 1, arguments[i]);
            }
            statement.executeUpdate();
        } catch (SQLException e) {
            throw databaseFailure(e);
        }
    }

    void establishForTest(String fingerprint, long firstSeenMillis, long nowMillis,
                          int cleanRounds) {
        execute("""
                INSERT INTO identities
                  (fingerprint, first_seen, last_seen, display_name, tier, clean_rounds)
                VALUES (?, ?, ?, '', 'NEW', ?)
                ON CONFLICT(fingerprint) DO UPDATE SET first_seen = excluded.first_seen,
                  last_seen = excluded.last_seen, clean_rounds = excluded.clean_rounds,
                  tier = 'NEW'""", fingerprint, firstSeenMillis, nowMillis, cleanRounds);
    }

    private static IllegalStateException databaseFailure(SQLException cause) {
        return new IllegalStateException("identity store operation failed", cause);
    }
}
