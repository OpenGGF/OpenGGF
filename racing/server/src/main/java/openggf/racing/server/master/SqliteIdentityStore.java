package openggf.racing.server.master;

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
import java.util.List;
import java.util.Optional;

/** Single-connection SQLite identity store, confined to the master broker loop. */
public final class SqliteIdentityStore implements IdentityStore {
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
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("failed to open identity store at " + dbFile, e);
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
                  (fingerprint, type, reason, issuer, issued_at, expiry)
                VALUES (?, ?, ?, ?, ?, ?)""", sanction.fingerprint(), sanction.type(),
                sanction.reason(), sanction.issuer(), sanction.issuedAtMillis(),
                sanction.expiryMillis());
    }

    @Override
    public List<SanctionRecord> activeSanctions(String fingerprint, long nowMillis) {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT type, reason, issuer, issued_at, expiry FROM sanctions
                WHERE fingerprint = ? AND expiry > ?""")) {
            statement.setString(1, fingerprint);
            statement.setLong(2, nowMillis);
            try (ResultSet row = statement.executeQuery()) {
                List<SanctionRecord> sanctions = new ArrayList<>();
                while (row.next()) {
                    sanctions.add(new SanctionRecord(fingerprint, row.getString(1),
                            row.getString(2), row.getString(3), row.getLong(4),
                            row.getLong(5)));
                }
                return List.copyOf(sanctions);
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
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM identities WHERE tier = 'NEW' AND last_seen < ?")) {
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
