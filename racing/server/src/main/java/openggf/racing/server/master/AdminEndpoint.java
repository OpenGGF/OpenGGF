package openggf.racing.server.master;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Loopback-only operator endpoint for readiness, sanctions, host admissions, verifier
 * enrollments, official rooms, racing stats, moderation of failed checks, attack mode, and audit access.
 */
final class AdminEndpoint implements AutoCloseable {
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final int MAX_OPERATOR_TEXT = 500;
    private static final java.util.regex.Pattern FINGERPRINT =
            java.util.regex.Pattern.compile("[0-9a-f]{64}");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private final MasterConfig config;
    private final MasterServer master;
    private final Path auditPath;
    private final HttpServer server;
    private final ExecutorService executor;

    private AdminEndpoint(MasterConfig config, MasterServer master, Path dataDir,
                          HttpServer server, ExecutorService executor) {
        this.config = config;
        this.master = master;
        this.auditPath = dataDir.resolve("admin-audit.jsonl");
        this.server = server;
        this.executor = executor;
    }

    static AdminEndpoint start(MasterConfig config, MasterServer master, Path dataDir)
            throws IOException {
        if (config.adminToken() == null || config.adminToken().isBlank()) {
            throw new IllegalArgumentException("admin token is required");
        }
        HttpServer http = HttpServer.create(
                new InetSocketAddress("127.0.0.1", config.adminPort()), 0);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        AdminEndpoint endpoint = new AdminEndpoint(config, master, dataDir, http, executor);
        http.createContext("/admin/sanction", endpoint::sanction);
        http.createContext("/admin/attack-mode", endpoint::attackMode);
        http.createContext("/admin/host-admission/", endpoint::hostAdmission);
        http.createContext("/admin/verifier-enrollment/", endpoint::verifierEnrollment);
        http.createContext("/admin/official-room/", endpoint::officialRoom);
        http.createContext("/admin/stats", endpoint::stats);
        http.createContext("/admin/moderation/", endpoint::moderation);
        http.createContext("/admin/audit", endpoint::audit);
        http.createContext("/admin/health", endpoint::health);
        http.setExecutor(executor);
        http.start();
        return endpoint;
    }

    int port() {
        return server.getAddress().getPort();
    }

    private void stats(HttpExchange exchange) throws IOException {
        if (!authorize(exchange) || !requireMethod(exchange, "GET")) return;
        if (!"/admin/stats".equals(exchange.getRequestURI().getPath())) {
            respond(exchange, 404, "not found");
            return;
        }
        String query = exchange.getRequestURI().getRawQuery();
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        if ("format=text".equals(query)) {
            respond(exchange, 200, RacingStatsMain.format(master.stats()));
        } else if (query == null) {
            byte[] json = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(master.stats());
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, json.length);
            exchange.getResponseBody().write(json);
            exchange.close();
        } else {
            respond(exchange, 400, "unknown stats format");
        }
    }

    private void health(HttpExchange exchange) throws IOException {
        if (!authorize(exchange) || !requireMethod(exchange, "GET")) {
            return;
        }
        // MasterServer starts this endpoint only after binding its public listener.
        // No identity, audit or job state is changed by frequent container probes.
        exchange.sendResponseHeaders(204, -1);
        exchange.close();
    }

    private void sanction(HttpExchange exchange) throws IOException {
        if (!authorize(exchange) || !requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            String fingerprint = fingerprint(body);
            String type = requiredString(body, "type");
            String reason = requiredString(body, "reason");
            if (!("BAN".equals(type) || "TIMEOUT".equals(type))) {
                throw new IllegalArgumentException("type must be BAN or TIMEOUT");
            }
            long durationHours = number(body, "durationHours");
            long now = System.currentTimeMillis();
            long expiry = durationHours <= 0 ? Long.MAX_VALUE
                    : Math.addExact(now, Math.multiplyExact(durationHours, 3_600_000L));
            // Refuse the action before it can affect the player when its durable
            // operator evidence cannot be written. Once this succeeds, a later
            // broker failure still leaves an attributable audit record to inspect.
            appendAudit("sanction:" + type, reason, now, Map.of("fingerprint", fingerprint));
            runBroker(() -> master.sanction(new IdentityStore.SanctionRecord(
                    fingerprint, type, reason, actor(), now, expiry)));
            respond(exchange, 200, "ok");
        } catch (IllegalArgumentException | ArithmeticException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    /**
     * Official rooms: {@code list} shows each configured room, {@code close} closes one (its
     * players are told an operator closed it) until {@code reopen} or a master restart. Close and reopen are
     * audited and run on the broker loop.
     */
    private void officialRoom(HttpExchange exchange) throws IOException {
        if (!authorize(exchange)) {
            return;
        }
        switch (exchange.getRequestURI().getPath()) {
            case "/admin/official-room/list" -> listOfficialRooms(exchange);
            case "/admin/official-room/close" -> changeOfficialRoom(exchange, true);
            case "/admin/official-room/reopen" -> changeOfficialRoom(exchange, false);
            default -> respond(exchange, 404, "not found");
        }
    }

    private void changeOfficialRoom(HttpExchange exchange, boolean close) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            String id = requiredString(body, "id");
            String reason = operatorText(body, "reason");
            runBroker(() -> {
                OfficialRoomDirector rooms = master.officialRooms();
                if (rooms.status().stream().noneMatch(room -> room.id().equals(id))) {
                    throw new Refused(404, "no official room with this id");
                }
                appendAudit(close ? "official-room:close" : "official-room:reopen", reason,
                        System.currentTimeMillis(), Map.of("id", id));
                // Players see a fixed notice; the operator's reason stays in the audit log.
                if (close) rooms.close(id, "official room closed by the server operator");
                else rooms.reopen(id);
            });
            respond(exchange, 200, "ok");
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void listOfficialRooms(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) {
            return;
        }
        try {
            AtomicReference<java.util.List<OfficialRoomDirector.Status>> rooms = new AtomicReference<>();
            runBroker(() -> rooms.set(master.officialRooms().status()));
            java.util.List<Map<String, Object>> rows = new java.util.ArrayList<>();
            for (OfficialRoomDirector.Status room : rooms.get()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", room.id());
                row.put("roomId", room.roomId());
                row.put("name", room.name());
                row.put("game", room.game());
                row.put("open", room.open());
                row.put("closedByAdmin", room.closedByAdmin());
                row.put("playerCount", room.playerCount());
                row.put("lastProblem", room.lastProblem());
                rows.add(row);
            }
            byte[] json = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(rows);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, json.length);
            exchange.getResponseBody().write(json);
            exchange.close();
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    /**
     * Operator host admission for a fresh service (see {@link TrustLadder}). The check, the
     * audit record and the change run together on the broker loop: a refused request leaves
     * no record, and an unwritable audit log refuses the change.
     */
    private void hostAdmission(HttpExchange exchange) throws IOException {
        if (!authorize(exchange)) {
            return;
        }
        switch (exchange.getRequestURI().getPath()) {
            case "/admin/host-admission/grant" -> grantHost(exchange);
            case "/admin/host-admission/withdraw" -> withdrawHost(exchange);
            case "/admin/host-admission/list" -> listHosts(exchange);
            default -> respond(exchange, 404, "not found");
        }
    }

    private void grantHost(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            String fingerprint = fingerprint(body);
            String approvedBy = operatorText(body, "approvedBy");
            String identityCheck = operatorText(body, "identityCheck");
            String reason = operatorText(body, "reason");
            runBroker(() -> {
                String problem = master.hostAdmissionProblem(fingerprint);
                if (problem != null) {
                    throw new Refused(409, problem);
                }
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("fingerprint", fingerprint);
                details.put("approvedBy", approvedBy);
                details.put("identityCheck", identityCheck);
                appendAudit("host-admission:grant", reason, System.currentTimeMillis(), details);
                master.admitHost(fingerprint, approvedBy, identityCheck, reason);
            });
            respond(exchange, 200, "ok");
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void withdrawHost(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            String fingerprint = fingerprint(body);
            String withdrawnBy = operatorText(body, "withdrawnBy");
            String reason = operatorText(body, "reason");
            runBroker(() -> {
                boolean active = master.hostAdmissions().stream().anyMatch(admission ->
                        admission.active() && admission.fingerprint().equals(fingerprint));
                if (!active) {
                    throw new Refused(404, "no active host admission for this identity");
                }
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("fingerprint", fingerprint);
                details.put("withdrawnBy", withdrawnBy);
                appendAudit("host-admission:withdraw", reason, System.currentTimeMillis(),
                        details);
                master.withdrawHostAdmission(fingerprint, withdrawnBy, reason);
            });
            respond(exchange, 200, "ok");
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void listHosts(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) {
            return;
        }
        try {
            AtomicReference<java.util.List<IdentityStore.HostAdmissionRecord>> admissions =
                    new AtomicReference<>();
            runBroker(() -> admissions.set(master.hostAdmissions()));
            java.util.List<Map<String, Object>> rows = new java.util.ArrayList<>();
            for (IdentityStore.HostAdmissionRecord admission : admissions.get()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("fingerprint", admission.fingerprint());
                row.put("active", admission.active());
                row.put("approvedBy", admission.approvedBy());
                row.put("identityCheck", admission.identityCheck());
                row.put("reason", admission.reason());
                row.put("grantedAt", java.time.Instant.ofEpochMilli(
                        admission.grantedAtMillis()).toString());
                row.put("withdrawnAt", admission.active() ? null : java.time.Instant
                        .ofEpochMilli(admission.withdrawnAtMillis()).toString());
                row.put("withdrawnBy", admission.withdrawnBy());
                row.put("withdrawalReason", admission.withdrawalReason());
                rows.add(row);
            }
            byte[] json = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(rows);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, json.length);
            exchange.getResponseBody().write(json);
            exchange.close();
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    /**
     * Operator enrollment of verifier signing keys. Like host admissions, the check, the audit
     * record and the change run together on the broker loop.
     */
    private void verifierEnrollment(HttpExchange exchange) throws IOException {
        if (!authorize(exchange)) {
            return;
        }
        switch (exchange.getRequestURI().getPath()) {
            case "/admin/verifier-enrollment/enroll" -> enrollVerifier(exchange);
            case "/admin/verifier-enrollment/revoke" -> revokeVerifier(exchange);
            case "/admin/verifier-enrollment/list" -> listVerifiers(exchange);
            default -> respond(exchange, 404, "not found");
        }
    }

    private void enrollVerifier(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            String fingerprint = fingerprint(body);
            String enrolledBy = operatorText(body, "enrolledBy");
            String operatedBy = operatorText(body, "operatedBy");
            String reason = operatorText(body, "reason");
            runBroker(() -> {
                boolean active = master.verifierEnrollments().stream().anyMatch(enrollment ->
                        enrollment.active() && enrollment.workerId().equals(fingerprint));
                if (active) {
                    throw new Refused(409, "verifier key is already enrolled");
                }
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("fingerprint", fingerprint);
                details.put("enrolledBy", enrolledBy);
                details.put("operatedBy", operatedBy);
                appendAudit("verifier-enrollment:enroll", reason, System.currentTimeMillis(),
                        details);
                master.enrollVerifier(fingerprint, enrolledBy, operatedBy, reason);
            });
            respond(exchange, 200, "ok");
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void revokeVerifier(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            String fingerprint = fingerprint(body);
            String revokedBy = operatorText(body, "revokedBy");
            String reason = operatorText(body, "reason");
            AtomicReference<Integer> released = new AtomicReference<>();
            runBroker(() -> {
                boolean active = master.verifierEnrollments().stream().anyMatch(enrollment ->
                        enrollment.active() && enrollment.workerId().equals(fingerprint));
                if (!active) {
                    throw new Refused(404, "no active enrollment for this verifier key");
                }
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("fingerprint", fingerprint);
                details.put("revokedBy", revokedBy);
                appendAudit("verifier-enrollment:revoke", reason, System.currentTimeMillis(),
                        details);
                released.set(master.revokeVerifier(fingerprint, revokedBy, reason));
            });
            respond(exchange, 200, "ok: returned " + released.get()
                    + " leased job(s) to the queue");
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void listVerifiers(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) {
            return;
        }
        try {
            java.util.List<Map<String, Object>> rows = new java.util.ArrayList<>();
            runBroker(() -> {
                for (IdentityStore.VerifierEnrollmentRecord enrollment
                        : master.verifierEnrollments()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("fingerprint", enrollment.workerId());
                    row.put("active", enrollment.active());
                    row.put("enrolledBy", enrollment.enrolledBy());
                    row.put("operatedBy", enrollment.operatedBy());
                    row.put("reason", enrollment.reason());
                    row.put("enrolledAt", java.time.Instant.ofEpochMilli(
                            enrollment.enrolledAtMillis()).toString());
                    row.put("revokedAt", enrollment.active() ? null : java.time.Instant
                            .ofEpochMilli(enrollment.revokedAtMillis()).toString());
                    row.put("revokedBy", enrollment.revokedBy());
                    row.put("revocationReason", enrollment.revocationReason());
                    // Live state: whether the worker is registered now, and for which builds.
                    var live = enrollment.active()
                            ? master.verifiers().registered(enrollment.workerId())
                            : java.util.Optional.<VerifierRegistry.Worker>empty();
                    row.put("registered", live.isPresent());
                    row.put("buildFingerprints", live.map(worker ->
                            worker.fingerprints().stream().sorted().toList()).orElse(null));
                    rows.add(row);
                }
            });
            byte[] json = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(rows);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, json.length);
            exchange.getResponseBody().write(json);
            exchange.close();
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    /**
     * Private moderation records and actions. The broker owns all database and sanction
     * access. Recording reads and response encoding stay on the admin request thread.
     * Identity filters apply to both histories. Worker filters apply only to checks.
     */
    private void moderation(HttpExchange exchange) throws IOException {
        if (!authorize(exchange)) {
            return;
        }
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        switch (exchange.getRequestURI().getPath()) {
            case "/admin/moderation/list" -> listModeration(exchange, false);
            case "/admin/moderation/bans" -> listModeration(exchange, true);
            case "/admin/moderation/lookup" -> lookupPlayers(exchange);
            case "/admin/moderation/ban" -> ban(exchange);
            case "/admin/moderation/export" -> exportRecording(exchange);
            case "/admin/moderation/decide" -> decideModeration(exchange);
            case "/admin/moderation/lift-ban" -> liftBan(exchange);
            default -> respond(exchange, 404, "not found");
        }
    }

    private void listModeration(HttpExchange exchange, boolean bansOnly) throws IOException {
        if (!requireMethod(exchange, "GET")) {
            return;
        }
        try {
            Map<String, String> query = query(exchange);
            String identity = optionalFingerprint(query.remove("fingerprint"), "fingerprint");
            String worker = bansOnly ? null : optionalFingerprint(query.remove("worker"), "worker");
            String status = bansOnly ? query.remove("status") : null;
            if (status != null && !"active".equals(status) && !"all".equals(status)) {
                throw new IllegalArgumentException("status must be active or all");
            }
            if (!query.isEmpty()) throw new IllegalArgumentException("unknown filter");
            boolean history = !bansOnly || "all".equals(status);
            Map<String, Object> result = new LinkedHashMap<>();
            List<Map<String, Object>> rows = new java.util.ArrayList<>();
            result.put(bansOnly ? "bans" : "items", rows);
            runBroker(() -> {
                if (bansOnly) {
                    long now = master.moderationTime();
                    for (var ban : master.bans(identity, history, now)) rows.add(banRow(ban, now));
                } else {
                    for (var item : master.moderationItems(identity, worker)) rows.add(itemRow(item));
                }
                List<Map<String, Object>> softBans = new java.util.ArrayList<>();
                for (var ban : master.softBans(identity)) {
                    if (!history && !ban.active()) continue;
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("fingerprint", ban.fingerprint());
                    row.put("active", ban.active());
                    row.put("startedAt", instant(ban.startedAtMillis()));
                    row.put("triggerItem", ban.triggerItemId());
                    row.put("liftedAt", ban.active() ? null : instant(ban.liftedAtMillis()));
                    row.put("liftedBy", ban.liftedBy());
                    row.put("liftReason", ban.liftReason());
                    softBans.add(row);
                }
                result.put("softBans", softBans);
            });
            // File checks and export I/O run off the broker. Availability is a hint only.
            for (var row : rows) {
                row.put("recordingAvailable", master.recordingBlobs().present((String) row.get("recordingHash")));
            }
            sendJson(exchange, result);
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private static Map<String, Object> itemRow(IdentityStore.ModerationItemRecord item) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", item.id());
        row.put("open", item.open());
        row.put("fingerprint", item.fingerprint());
        row.put("roomId", item.roomId());
        row.put("trackKey", item.trackKey());
        row.put("jobId", item.jobId());
        row.put("attemptRef", item.attemptRef());
        row.put("recordingHash", item.recordingHash());
        row.put("result", item.result());
        row.put("worker", item.workerId());
        row.put("openedAt", instant(item.openedAtMillis()));
        row.put("decidedAt", item.open() ? null : instant(item.decidedAtMillis()));
        row.put("outcome", item.outcome() == null ? null : item.outcome().toLowerCase(java.util.Locale.ROOT));
        row.put("decidedBy", item.decidedBy());
        row.put("decisionReason", item.decisionReason());
        return row;
    }

    private static Map<String, Object> banRow(IdentityStore.BanRecord ban, long now) {
        var sanction = ban.sanction();
        boolean lifted = ban.liftedAtMillis() != 0;
        boolean permanent = sanction.expiryMillis() == Long.MAX_VALUE;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", ban.id());
        row.put("fingerprint", sanction.fingerprint());
        row.put("displayName", ban.displayName());
        row.put("status", lifted ? "lifted" : sanction.expiryMillis() <= now ? "expired" : "active");
        row.put("issuedAt", instant(sanction.issuedAtMillis()));
        row.put("expiresAt", permanent ? null : instant(sanction.expiryMillis()));
        String issuer = sanction.issuer();
        row.put("issuer", issuer != null && issuer.startsWith("token:") ? "admin" : issuer);
        row.put("reason", sanction.reason());
        row.put("moderationItem", sanction.moderationItem());
        row.put("recordingHash", ban.recordingHash());
        row.put("liftedAt", lifted ? instant(ban.liftedAtMillis()) : null);
        row.put("liftedBy", ban.liftedBy());
        row.put("liftReason", ban.liftReason());
        return row;
    }

    private void lookupPlayers(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;
        try {
            var query = query(exchange);
            if (query.size() != 1 || !query.containsKey("name")) {
                throw new IllegalArgumentException("expected a player name");
            }
            String name = operatorText(Map.of("name", query.get("name")), "name");
            List<Map<String, Object>> players = new java.util.ArrayList<>();
            runBroker(() -> {
                for (var player : master.lookupPlayers(name)) {
                    players.add(Map.of("displayName", player.displayName(),
                            "fingerprint", player.fingerprint(), "lastSeen", instant(player.lastSeenMillis()),
                            "banned", master.hasActiveBan(player.fingerprint()),
                            "softBanned", master.isSoftBanned(player.fingerprint())));
                }
            });
            sendJson(exchange, Map.of("players", players));
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void ban(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;
        try {
            var body = body(exchange);
            String fingerprint = fingerprint(body);
            String by = operatorText(body, "by");
            String reason = operatorText(body, "reason");
            String duration = requiredString(body, "duration");
            if (!"permanent".equals(duration) && !duration.matches("[1-9][0-9]{0,8}[hd]")) {
                throw new IllegalArgumentException("duration must be a positive number of hours or days (24h, 7d) or permanent");
            }
            runBroker(() -> {
                if (master.hasActiveBan(fingerprint)) throw new Refused(409, "identity already banned");
                long now = master.moderationTime();
                long expiry = Long.MAX_VALUE;
                if (!"permanent".equals(duration)) {
                    long count = Long.parseLong(duration.substring(0, duration.length() - 1));
                    var unit = duration.endsWith("d") ? TimeUnit.DAYS : TimeUnit.HOURS;
                    expiry = Math.addExact(now, unit.toMillis(count));
                }
                appendAudit("moderation:ban", reason, now,
                        Map.of("fingerprint", fingerprint, "by", by, "duration", duration));
                master.sanction(new IdentityStore.SanctionRecord(fingerprint, "BAN", reason,
                        "moderator:" + by, now, expiry));
            });
            respond(exchange, 200, "ok: identity banned (" + duration + ")");
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void exportRecording(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;
        try {
            var body = body(exchange);
            long id = positiveNumber(body, "item");
            String by = operatorText(body, "by");
            String reason = operatorText(body, "reason");
            var item = new AtomicReference<IdentityStore.ModerationItemRecord>();
            var claim = new AtomicReference<VerificationJobQueue.Job>();
            runBroker(() -> {
                item.set(master.moderationItem(id)
                        .orElseThrow(() -> new Refused(404, "no moderation item with this id")));
                claim.set(master.moderationClaim(id));
            });
            String hash = item.get().recordingHash();
            ModerationEvidence evidence;
            try {
                byte[] recording = master.recordingBlobs().readForReview(hash)
                        .orElseThrow(() -> new Refused(410, "recording expired or unavailable"));
                evidence = new ModerationEvidence(ModerationEvidence.VERSION, item.get(), claim.get(), recording);
            } catch (IllegalArgumentException | IOException damaged) {
                throw new Refused(409, "recording integrity check failed");
            }
            appendAudit("moderation:export", reason, master.moderationTime(),
                    Map.of("item", id, "by", by, "recordingHash", hash));
            sendJson(exchange, evidence);
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private static void sendJson(HttpExchange exchange, Object result) throws IOException {
        byte[] json = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(result);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, json.length);
        exchange.getResponseBody().write(json);
        exchange.close();
    }

    private void decideModeration(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            long item = positiveNumber(body, "item");
            ModerationQueue.Outcome outcome = ModerationQueue.Outcome.parse(
                    requiredString(body, "outcome"));
            String by = operatorText(body, "by");
            String reason = operatorText(body, "reason");
            AtomicReference<ModerationQueue.Decision> decided = new AtomicReference<>();
            runBroker(() -> {
                IdentityStore.ModerationItemRecord current = master.moderationItem(item)
                        .orElseThrow(() -> new Refused(404, "no moderation item with this id"));
                if (!current.open()) {
                    throw new Refused(409, "moderation item already decided: "
                            + current.outcome().toLowerCase(java.util.Locale.ROOT));
                }
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("item", item);
                details.put("fingerprint", current.fingerprint());
                details.put("by", by);
                appendAudit("moderation:" + outcome.label(), reason, master.moderationTime(),
                        details);
                decided.set(master.decideModeration(item, outcome, by, reason));
            });
            ModerationQueue.Decision decision = decided.get();
            StringBuilder message = new StringBuilder("ok: item ").append(item).append(' ')
                    .append(outcome == ModerationQueue.Outcome.CLEAR ? "cleared" : "confirmed");
            if (outcome == ModerationQueue.Outcome.CONFIRM) message.append("; identity banned");
            message.append("; ").append(decision.openItemsLeft()).append(" open item(s) left");
            if (decision.softBanLifted()) {
                message.append("; soft ban lifted; restored ")
                        .append(decision.cleanRoundsRestored()).append(" clean round(s)");
            }
            respond(exchange, 200, message.toString());
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void liftBan(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            String fingerprint = fingerprint(body);
            String by = operatorText(body, "by");
            String reason = operatorText(body, "reason");
            AtomicReference<TrustLadder.BanLift> lifted = new AtomicReference<>();
            runBroker(() -> {
                if (!master.hasActiveBan(fingerprint)) {
                    throw new Refused(404, "no active ban for this identity");
                }
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("fingerprint", fingerprint);
                details.put("by", by);
                appendAudit("moderation:lift-ban", reason, master.moderationTime(), details);
                try {
                    lifted.set(master.liftBan(fingerprint, by, reason));
                } catch (ModerationQueue.Refused none) {
                    throw new Refused(404, none.getMessage());
                }
            });
            TrustLadder.BanLift lift = lifted.get();
            respond(exchange, 200, "ok: lifted " + lift.bansLifted() + " ban(s); restored "
                    + lift.cleanRoundsRestored() + " clean round(s); tier "
                    + lift.tier().name());
        } catch (Refused e) {
            respond(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private static Map<String, String> query(HttpExchange exchange) {
        Map<String, String> values = new LinkedHashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null || raw.isEmpty()) {
            return values;
        }
        for (String pair : raw.split("&")) {
            int split = pair.indexOf('=');
            if (split <= 0) throw new IllegalArgumentException("invalid query");
            String key = java.net.URLDecoder.decode(pair.substring(0, split), StandardCharsets.UTF_8);
            String value = java.net.URLDecoder.decode(pair.substring(split + 1), StandardCharsets.UTF_8);
            if (values.put(key, value) != null) throw new IllegalArgumentException("repeated " + key);
        }
        return values;
    }

    private static String optionalFingerprint(String value, String name) {
        if (value == null) return null;
        if (!FINGERPRINT.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    name + " must be 64 lowercase hexadecimal characters");
        }
        return value;
    }

    private static long positiveNumber(Map<String, Object> body, String key) {
        Object value = body.get(key);
        long number;
        if (value instanceof Number given && given.doubleValue() == given.longValue()) {
            number = given.longValue();
        } else if (value instanceof String text && text.matches("[0-9]{1,18}")) {
            number = Long.parseLong(text);
        } else {
            throw new IllegalArgumentException(key + " must be a positive whole number");
        }
        if (number < 1) throw new IllegalArgumentException(key + " must be a positive whole number");
        return number;
    }

    private static String instant(long millis) {
        return java.time.Instant.ofEpochMilli(millis).toString();
    }

    private static String fingerprint(Map<String, Object> body) {
        String fingerprint = requiredString(body, "fingerprint");
        if (!FINGERPRINT.matcher(fingerprint).matches()) {
            throw new IllegalArgumentException(
                    "fingerprint must be 64 lowercase hexadecimal characters");
        }
        return fingerprint;
    }

    /** A named operator's single-line statement, kept short enough to read in the audit log. */
    private static String operatorText(Map<String, Object> body, String key) {
        String text = requiredString(body, key).strip();
        if (text.length() > MAX_OPERATOR_TEXT || text.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(key + " must be one line of at most "
                    + MAX_OPERATOR_TEXT + " characters");
        }
        return text;
    }

    /** A request the operator must correct; carries its HTTP status. */
    private static final class Refused extends RuntimeException {
        private final int status;

        Refused(int status, String message) {
            super(message, null, false, false);
            this.status = status;
        }
    }

    private void attackMode(HttpExchange exchange) throws IOException {
        if (!authorize(exchange) || !requireMethod(exchange, "POST")) {
            return;
        }
        try {
            Map<String, Object> body = body(exchange);
            Object enabledValue = body.get("enabled");
            if (!(enabledValue instanceof Boolean enabled)) {
                throw new IllegalArgumentException("enabled must be boolean");
            }
            appendAudit("attack-mode", Boolean.toString(enabled), System.currentTimeMillis());
            runBroker(() -> master.broker().setAttackMode(enabled));
            respond(exchange, 200, "ok");
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage());
        } catch (RuntimeException e) {
            respond(exchange, 500, "admin action failed");
        }
    }

    private void audit(HttpExchange exchange) throws IOException {
        if (!authorize(exchange) || !requireMethod(exchange, "GET")) {
            return;
        }
        respond(exchange, 200, Files.exists(auditPath)
                ? Files.readString(auditPath) : "");
    }

    private boolean authorize(HttpExchange exchange) throws IOException {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        if (!("Bearer " + config.adminToken()).equals(authorization)) {
            respond(exchange, 401, "unauthorized");
            return false;
        }
        return true;
    }

    private static boolean requireMethod(HttpExchange exchange, String method)
            throws IOException {
        if (!method.equals(exchange.getRequestMethod())) {
            respond(exchange, 405, "method not allowed");
            return false;
        }
        return true;
    }

    private static Map<String, Object> body(HttpExchange exchange) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) {
            throw new IllegalArgumentException("request body too large");
        }
        try {
            Map<String, Object> decoded = JSON.readValue(bytes, new TypeReference<>() { });
            if (decoded == null) throw new IllegalArgumentException("expected JSON object");
            return decoded;
        } catch (com.fasterxml.jackson.core.JacksonException e) {
            throw new IllegalArgumentException("invalid JSON body", e);
        }
    }

    private static String requiredString(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(key + " is required");
        }
        return text;
    }

    private static long number(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException(key + " must be numeric");
        }
        long hours = new java.math.BigDecimal(number.toString()).longValueExact();
        if (hours < 0) throw new IllegalArgumentException("negative duration");
        return hours;
    }

    private void runBroker(Runnable action) {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<RuntimeException> failure = new AtomicReference<>();
        master.execute(() -> {
            try {
                action.run();
            } catch (RuntimeException e) {
                failure.set(e);
            } finally {
                done.countDown();
            }
        });
        try {
            if (!done.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("broker action timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("broker action interrupted", e);
        }
        if (failure.get() != null) {
            throw failure.get();
        }
    }

    private void appendAudit(String action, String reason, long timestamp) {
        appendAudit(action, reason, timestamp, Map.of());
    }

    private synchronized void appendAudit(String action, String reason, long timestamp,
                                          Map<String, Object> details) {
        try {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("actor", actor());
            line.put("action", action);
            line.put("reason", reason);
            line.put("timestamp", timestamp);
            line.putAll(details);
            Files.writeString(auditPath, JSON.writeValueAsString(line)
                            + System.lineSeparator(), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException("failed to append admin audit", e);
        }
    }

    private String actor() {
        String token = config.adminToken();
        return "token:..." + token.substring(Math.max(0, token.length() - 6));
    }

    private static void respond(HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = (body == null ? "" : body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
