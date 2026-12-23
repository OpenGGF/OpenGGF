import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline Ed25519 catalog signing helper for OpenGGF isolated mod catalogs.
 * Run directly with JDK 25 without external dependencies:
 *
 *   java tools/mod-isolation/catalog/SignCatalog.java keygen --key-id <id> --out-dir <dir>
 *   java tools/mod-isolation/catalog/SignCatalog.java sign --key-id <id> --private-key <file> \
 *       --payload <catalog.json> --out <catalog.signed.json>
 *   java tools/mod-isolation/catalog/SignCatalog.java verify --public-key <base64> \
 *       --envelope <catalog.signed.json>
 *
 * Signs the exact UTF-8 catalog payload bytes prefixed with the domain separator
 * "openggf-isolated-catalog-v1\0", producing a formatVersion 1 SignedCatalogEnvelope JSON.
 */
public final class SignCatalog {
    private static final String ALGORITHM = "Ed25519";
    private static final byte[] DOMAIN_PREFIX = "openggf-isolated-catalog-v1\0".getBytes(StandardCharsets.UTF_8);
    private static final byte[] ED25519_SPKI_PREFIX = new byte[]{
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00
    };
    private static final Pattern KEY_ID_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,63}");
    private static final Pattern PAYLOAD_B64 = Pattern.compile("\"payloadBase64\"\\s*:\\s*\"([A-Za-z0-9+/=]+)\"");
    private static final Pattern SIG_ENTRY = Pattern.compile(
            "\\{\\s*\"keyId\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"algorithm\"\\s*:\\s*\"Ed25519\"\\s*,\\s*\"signatureBase64\"\\s*:\\s*\"([A-Za-z0-9+/=]+)\"\\s*}");

    private SignCatalog() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            printUsage();
            System.exit(2);
        }
        switch (args[0]) {
            case "keygen" -> runKeygen(args);
            case "sign" -> runSign(args);
            case "verify" -> runVerify(args);
            default -> {
                printUsage();
                System.exit(2);
            }
        }
    }

    private static void runKeygen(String[] args) throws Exception {
        String keyId = requireArg(args, "--key-id");
        validateKeyId(keyId);
        Path outDir = Path.of(requireArg(args, "--out-dir"));
        Files.createDirectories(outDir);

        KeyPairGenerator gen = KeyPairGenerator.getInstance(ALGORITHM);
        KeyPair kp = gen.generateKeyPair();
        byte[] pkcs8 = kp.getPrivate().getEncoded();
        byte[] spki = kp.getPublic().getEncoded();

        Path privatePath = outDir.resolve(keyId + ".ed25519.pkcs8.b64");
        Path publicPath = outDir.resolve(keyId + ".ed25519.spki.b64");
        if (Files.exists(privatePath) || Files.exists(publicPath)) {
            throw new IOException("Refusing to overwrite existing key files in " + outDir);
        }

        String privB64 = Base64.getEncoder().encodeToString(pkcs8);
        String pubB64 = Base64.getEncoder().encodeToString(spki);
        // Limit key permissions at creation. Never create a group-readable secret then chmod it.
        var mode = java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        var options = Set.of(java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE);
        if (!Files.getFileStore(outDir).supportsFileAttributeView("posix")) {
            throw new IOException("Create offline keys in a private POSIX directory");
        }
        try (var channel = Files.newByteChannel(privatePath, options, mode)) {
            var secret = StandardCharsets.UTF_8.encode(privB64 + "\n");
            while (secret.hasRemaining()) channel.write(secret);
        }
        Files.writeString(publicPath, pubB64 + "\n", StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE_NEW);

        System.out.println("Wrote private key (keep offline, never commit): " + privatePath);
        System.out.println("Wrote public key: " + publicPath);
        System.out.println("Distribution property line:");
        System.out.println("catalog.key." + keyId + "=" + pubB64);
    }

    private static void runSign(String[] args) throws Exception {
        String keyId = requireArg(args, "--key-id");
        validateKeyId(keyId);
        Path privateKeyPath = Path.of(requireArg(args, "--private-key"));
        Path payloadPath = Path.of(requireArg(args, "--payload"));
        Path outPath = Path.of(requireArg(args, "--out"));

        byte[] pkcs8 = Base64.getDecoder().decode(Files.readString(privateKeyPath, StandardCharsets.UTF_8).trim());
        PrivateKey privateKey = KeyFactory.getInstance(ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        byte[] payloadBytes = Files.readAllBytes(payloadPath);
        if (payloadBytes.length == 0) {
            throw new IOException("Catalog payload file is empty: " + payloadPath);
        }

        Signature signer = Signature.getInstance(ALGORITHM);
        signer.initSign(privateKey);
        signer.update(signingInput(payloadBytes));
        byte[] signatureBytes = signer.sign();

        String payloadB64 = Base64.getEncoder().encodeToString(payloadBytes);
        String sigB64 = Base64.getEncoder().encodeToString(signatureBytes);

        List<String[]> signatures = new ArrayList<>();
        if (hasFlag(args, "--append") && Files.exists(outPath)) {
            String existing = Files.readString(outPath, StandardCharsets.UTF_8);
            String existingPayload = extractPayloadBase64(existing);
            if (!existingPayload.equals(payloadB64)) {
                throw new IOException("Existing envelope payloadBase64 does not match --payload");
            }
            Matcher m = SIG_ENTRY.matcher(existing);
            while (m.find()) {
                if (m.group(1).equals(keyId)) {
                    throw new IOException("Envelope already contains signature for keyId: " + keyId);
                }
                signatures.add(new String[]{m.group(1), m.group(2)});
            }
        }
        signatures.add(new String[]{keyId, sigB64});

        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"formatVersion\" : 1,\n");
        json.append("  \"payloadBase64\" : \"").append(payloadB64).append("\",\n");
        json.append("  \"signatures\" : [ ");
        for (int i = 0; i < signatures.size(); i++) {
            String[] entry = signatures.get(i);
            if (i > 0) {
                json.append(", ");
            }
            json.append("{\n");
            json.append("    \"keyId\" : \"").append(entry[0]).append("\",\n");
            json.append("    \"algorithm\" : \"Ed25519\",\n");
            json.append("    \"signatureBase64\" : \"").append(entry[1]).append("\"\n");
            json.append("  }");
        }
        json.append(" ]\n");
        json.append("}\n");

        Path parent = outPath.toAbsolutePath().normalize().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(outPath, json.toString(), StandardCharsets.UTF_8);
        System.out.println("Wrote signed catalog envelope (" + signatures.size() + " signature(s)): " + outPath);
    }

    private static void runVerify(String[] args) throws Exception {
        String pubB64 = requireArg(args, "--public-key").trim();
        Path envelopePath = Path.of(requireArg(args, "--envelope"));
        byte[] decodedPub = Base64.getDecoder().decode(pubB64);
        byte[] spki;
        if (decodedPub.length == 32) {
            spki = new byte[ED25519_SPKI_PREFIX.length + 32];
            System.arraycopy(ED25519_SPKI_PREFIX, 0, spki, 0, ED25519_SPKI_PREFIX.length);
            System.arraycopy(decodedPub, 0, spki, ED25519_SPKI_PREFIX.length, 32);
        } else if (decodedPub.length == ED25519_SPKI_PREFIX.length + 32) {
            spki = decodedPub;
        } else {
            throw new IllegalArgumentException("Public key must decode to 32 raw bytes or 44 SPKI bytes");
        }
        PublicKey publicKey = KeyFactory.getInstance(ALGORITHM).generatePublic(new X509EncodedKeySpec(spki));

        String json = Files.readString(envelopePath, StandardCharsets.UTF_8);
        byte[] payloadBytes = Base64.getDecoder().decode(extractPayloadBase64(json));
        byte[] message = signingInput(payloadBytes);

        Matcher m = SIG_ENTRY.matcher(json);
        int verified = 0;
        while (m.find()) {
            String keyId = m.group(1);
            byte[] sigBytes = Base64.getDecoder().decode(m.group(2));
            Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(message);
            if (verifier.verify(sigBytes)) {
                System.out.println("Verified Ed25519 signature for keyId: " + keyId);
                verified++;
            }
        }
        if (verified == 0) {
            System.err.println("No valid Ed25519 signature matched the provided public key.");
            System.exit(1);
        }
    }

    private static byte[] signingInput(byte[] payloadBytes) {
        byte[] message = new byte[DOMAIN_PREFIX.length + payloadBytes.length];
        System.arraycopy(DOMAIN_PREFIX, 0, message, 0, DOMAIN_PREFIX.length);
        System.arraycopy(payloadBytes, 0, message, DOMAIN_PREFIX.length, payloadBytes.length);
        return message;
    }

    private static String extractPayloadBase64(String json) throws IOException {
        Matcher m = PAYLOAD_B64.matcher(json);
        if (!m.find()) {
            throw new IOException("Envelope missing payloadBase64 field");
        }
        return m.group(1);
    }

    private static void validateKeyId(String keyId) {
        if (!KEY_ID_PATTERN.matcher(keyId).matches() || keyId.contains("..")) {
            throw new IllegalArgumentException("Invalid keyId: " + keyId);
        }
    }

    private static String requireArg(String[] args, String flag) {
        for (int i = 1; i < args.length - 1; i++) {
            if (flag.equals(args[i])) {
                return args[i + 1];
            }
        }
        throw new IllegalArgumentException("Missing required option: " + flag);
    }

    private static boolean hasFlag(String[] args, String flag) {
        for (int i = 1; i < args.length; i++) {
            if (flag.equals(args[i])) {
                return true;
            }
        }
        return false;
    }

    private static void printUsage() {
        System.err.println("Usage:");
        System.err.println("  java tools/mod-isolation/catalog/SignCatalog.java keygen --key-id <id> --out-dir <dir>");
        System.err.println("  java tools/mod-isolation/catalog/SignCatalog.java sign --key-id <id> --private-key <file> --payload <catalog.json> --out <catalog.signed.json> [--append]");
        System.err.println("  java tools/mod-isolation/catalog/SignCatalog.java verify --public-key <base64> --envelope <catalog.signed.json>");
    }
}
