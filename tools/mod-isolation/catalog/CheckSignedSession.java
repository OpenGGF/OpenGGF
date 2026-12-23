import com.openggf.desktop.DesktopSessionLauncher;
import com.openggf.isolation.SessionPlan;
import com.openggf.isolation.SessionProfiles;
import com.openggf.isolation.catalog.SessionCatalog;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.ModCatalogue;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pass two signed releases through the installed player's HTTPS, package and game paths.
 * Inputs: the private classpath and TLS certificate created by check_session.py.
 * Origin: December 2026 isolated catalogue qualification. Run only in the disposable test JVM.
 */
public final class CheckSignedSession {
    private static final String ID = "session-probe";
    private static final Path PLAYER = Path.of("player").toAbsolutePath();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile byte[] metadata;
    private volatile byte[] asset;
    private volatile byte[] gallery;
    private volatile byte[] gallerySignature;
    private volatile boolean changeOrigin;

    public static void main(String[] args) throws Exception {
        System.clearProperty(CatalogueClient.URL_PROPERTY);
        System.clearProperty(CatalogueClient.DIRECTORY_PROPERTY);
        System.clearProperty(CatalogueClient.KEY_PROPERTY);
        var check = new CheckSignedSession();
        var server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(localTls()));
        server.createContext("/", check::respond);
        server.start();
        try {
            check.configure("https://127.0.0.1:" + server.getAddress().getPort());
            check.exercise();
        } finally {
            server.stop(0);
        }
        // Reopen the package store without a server, including the persisted revocation.
        try (var offline = open()) {
            var first = SessionPlan.Artifact.local(Path.of("first/session-probe.jar"));
            refuse("loose revoked bytes after restart", () -> offline.checkRevocations(List.of(first)));
            play(offline, false);
            offline.uninstall(ID);
            require(offline.list().stream().noneMatch(SessionCatalog.Item::installed), "Uninstall failed");
        }
        System.out.println("PASS signed HTTPS catalogue to isolated game with " + check.requests + " requests");
    }

    private static SessionCatalog open() throws IOException {
        return SessionCatalog.open(PLAYER, PLAYER.resolve("mods"));
    }

    private void exercise() throws Exception {
        Path marker = Files.writeString(Path.of("player-only").toAbsolutePath(), "private");
        var first = CheckProfile.pack(Files.createDirectory(Path.of("first")), marker, "1.0.0");
        var second = CheckProfile.pack(Files.createDirectory(Path.of("second")), marker, "1.0.1");
        byte[] one = Files.readAllBytes(first);
        byte[] two = Files.readAllBytes(second);
        String digest = SessionPlan.Artifact.local(first).sha256();
        asset = one;
        try (var store = open()) {
            require(store.configured() && store.list().isEmpty() && requests.get() == 0, "Expected offline start");
            var packs = CatalogueClient.forSessions(PLAYER, Set.of(), null, true,
                    (file, release) -> { throw new AssertionError("Unexpected WebZone install"); });
            require(packs != null && packs.sessionPacks().isEmpty() && requests.get() == 0, "Expected offline WebZone start");
            var shelf = packs.refresh();
            require(!shelf.offline() && shelf.index().revision() == 1 && shelf.index().releases().isEmpty()
                    && requests.get() == 2, "Expected a verified empty WebZone catalogue");
            metadata = sign(1, "1.0.0", one, null, 1);
            refuse("one of two required signatures", store::refresh);
            byte[] initial = sign(1, "1.0.0", one, null, 2);
            metadata = initial;
            store.refresh();
            require(!store.list().getFirst().installed(), "Refresh installed a package");
            changeOrigin = true;
            int before = requests.get();
            refuse("redirect outside approved origin", () -> store.installOrUpdate(ID));
            require(requests.get() == before + 1, "Followed a refused redirect");
            changeOrigin = false;
            asset = new byte[one.length];
            refuse("wrong download of the expected size", () -> store.installOrUpdate(ID));
            asset = one;
            play(store, true);
            require(!store.list().getFirst().installed() && !Files.exists(PLAYER.resolve("isolated-profiles")),
                    "Trial persisted data");
            store.installOrUpdate(ID);
            require(store.list().getFirst().installed(), "Install failed");

            metadata = sign(2, "1.0.1", two, null, 2);
            store.refresh();
            require(store.list().getFirst().update(), "No update offered");
            refuse("obsolete artifact for updated catalogue", () -> store.installOrUpdate(ID));
            require(store.prepare(ID, false).getFirst().sha256().equals(digest), "Failed update damaged install");
            asset = two;
            store.installOrUpdate(ID);
            require(store.list().getFirst().version().equals("1.0.1"), "Update failed");
            store.rollback();
            require(store.list().getFirst().version().equals("1.0.0"), "Rollback failed");
            metadata = initial;
            refuse("stale signed catalogue", store::refresh);
        }

        int before = requests.get();
        try (var store = open()) {
            play(store, false);
            require(requests.get() == before, "Network access during local playback");
            metadata = sign(3, "1.0.1", two, digest, 2);
            store.refresh();
            require(store.list().getFirst().revoked(), "Revocation missing");
            refuse("revoked install", () -> store.prepare(ID, false));
            refuse("loose copy of revoked package",
                    () -> store.checkRevocations(List.of(SessionPlan.Artifact.local(first))));
            store.installOrUpdate(ID);
            refuse("rollback to revoked package", store::rollback);
        }
    }

    private static void play(SessionCatalog store, boolean trial) throws Exception {
        try {
            var plan = new SessionPlan(store.prepare(ID, trial), List.of(), true);
            store.checkRevocations(plan.artifacts());
            var launcher = DesktopSessionLauncher.installed();
            require(launcher != null, "Missing isolation runtime");
            CheckProfile.visit(launcher, plan, trial ? null : new SessionProfiles(PLAYER));
            if (!trial) {
                Path slot = PLAYER.resolve("isolated-profiles").resolve(plan.profile() + ".bin");
                require(Files.size(slot) > 0, "No persistent storage from the installed worker");
            }
        } finally {
            store.releaseTrial();
        }
    }

    private void configure(String origin) throws Exception {
        var config = new StringBuilder("catalog.url=" + origin + "/catalog\ncatalog.allowedOrigins=" + origin
                + "\ncatalog.signatureThreshold=2\n");
        for (String key : List.of("test-1", "test-2")) {
            SignCatalog.main(new String[]{"keygen", "--key-id", key, "--out-dir", "keys"});
            var publicKey = Files.readString(Path.of("keys", key + ".ed25519.spki.b64")).strip();
            config.append("catalog.key.").append(key).append('=').append(publicKey).append('\n');
        }
        Path resource = Path.of("classes/META-INF/openggf/isolated-catalog.properties");
        Files.createDirectories(resource.getParent());
        Files.writeString(resource, config, java.nio.file.StandardOpenOption.CREATE_NEW);

        // A second distribution resource supplies WebZone's own public pair. No operator settings.
        var key = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        var pin = Base64.getEncoder().encodeToString(key.getPublic().getEncoded());
        Files.writeString(resource.resolveSibling("webzone-catalogue.properties"),
                "PUBLIC_MOD_CATALOGUE_URL=" + origin + "/packs/\nPUBLIC_MOD_CATALOGUE_KEY=" + pin + "\n",
                java.nio.file.StandardOpenOption.CREATE_NEW);
        gallery = new ModCatalogue(ModCatalogue.GALLERY_FORMAT, 1, Instant.now().plusSeconds(7200).toString(),
                List.of(), List.of(), List.of()).encode();
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(key.getPrivate());
        signer.update(gallery);
        gallerySignature = signer.sign();
    }

    private static byte[] sign(int sequence, String version, byte[] data, String revoked, int signatures)
            throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        String revocation = revoked == null ? "" : """
                {"sha256":"%s","reason":"Test revocation","revokedAt":"%s"}
                """.formatted(revoked, Instant.now().minusSeconds(120));
        String payload = """
                {"formatVersion":1,"catalogId":"loopback","catalogVersion":%d,"publishedAt":"%s","expiresAt":"%s",
                 "packages":[{"modId":"session-probe","displayName":"Session probe","summary":"Local fixture",
                 "releases":[{"version":"%s","modApiRange":"%s","dependencies":[],
                 "artifact":{"fileName":"session-probe.jar","sha256":"%s","sizeBytes":%d,
                 "downloadUri":"files/session-probe.jar","isolationMode":"ISOLATED_CODE"}}]}],
                 "revocations":[%s]}
                """.formatted(sequence, Instant.now().minusSeconds(60), Instant.now().plusSeconds(7200),
                version, ModApiVersion.CURRENT, hash, data.length, revocation);
        Files.writeString(Path.of("data.json"), payload);
        var envelope = Path.of("envelope.json");
        Files.deleteIfExists(envelope);
        for (int i = 1; i <= signatures; i++) {
            String key = "test-" + i;
            SignCatalog.main(new String[]{"sign", "--key-id", key, "--private-key",
                    "keys/" + key + ".ed25519.pkcs8.b64", "--payload", "data.json", "--out",
                    envelope.toString(), "--append"});
        }
        return Files.readAllBytes(envelope);
    }

    private static SSLContext localTls() throws Exception {
        char[] password = System.getenv("LOCAL_TEST_STORE").toCharArray();
        var keys = KeyStore.getInstance(Path.of("test.p12").toFile(), password);
        var server = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        server.init(keys, password);
        var pinned = KeyStore.getInstance("PKCS12");
        pinned.load(null, null);
        pinned.setCertificateEntry("test", keys.getCertificate("local"));
        var certs = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        certs.init(pinned);
        var client = SSLContext.getInstance("TLS");
        client.init(null, certs.getTrustManagers(), null);
        SSLContext.setDefault(client);
        var context = SSLContext.getInstance("TLS");
        context.init(server.getKeyManagers(), null, null);
        return context;
    }

    private void respond(HttpExchange request) throws IOException {
        try (request) {
            requests.incrementAndGet();
            String path = request.getRequestURI().getPath();
            if (path.equals("/files/session-probe.jar")) {
                String target = changeOrigin ? "https://localhost:" + request.getLocalAddress().getPort() : "";
                request.getResponseHeaders().set("Location", target + "/content");
                request.sendResponseHeaders(302, -1);
                return;
            }
            byte[] data = switch (path) {
                case "/packs/catalogue.json" -> gallery;
                case "/packs/catalogue.sig" -> gallerySignature;
                case "/catalog" -> metadata;
                case "/content" -> asset;
                default -> null;
            };
            if (data == null) {
                request.sendResponseHeaders(404, -1);
                return;
            }
            request.sendResponseHeaders(200, data.length);
            request.getResponseBody().write(data);
        }
    }

    @FunctionalInterface
    private interface IoAction { void run() throws IOException; }

    private static void refuse(String problem, IoAction work) throws IOException {
        try {
            work.run();
        } catch (IOException expected) {
            System.out.println("Rejected " + problem);
            return;
        }
        throw new AssertionError("Accepted " + problem);
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
