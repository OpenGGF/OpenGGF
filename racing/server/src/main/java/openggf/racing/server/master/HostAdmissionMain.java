package openggf.racing.server.master;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Operator command for audited host admissions on a running master. It reads the admin port
 * and token from the master YAML and talks only to the loopback admin listener, so it must
 * run on the master's host (inside its container for Docker). Secrets never appear in its
 * arguments or output.
 *
 * <pre>
 * racing-server host-admission --config master.yaml grant --fingerprint HEX \
 *     --approved-by NAME --identity-check HOW --reason WHY
 * racing-server host-admission --config master.yaml withdraw --fingerprint HEX \
 *     --withdrawn-by NAME --reason WHY
 * racing-server host-admission --config master.yaml list
 * </pre>
 */
public final class HostAdmissionMain {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String USAGE = """
            usage: racing-server host-admission --config master.yaml grant --fingerprint HEX \\
                       --approved-by NAME --identity-check HOW --reason WHY
                   racing-server host-admission --config master.yaml withdraw --fingerprint HEX \\
                       --withdrawn-by NAME --reason WHY
                   racing-server host-admission --config master.yaml list""";

    private HostAdmissionMain() { }

    public static void main(String[] args) {
        int status = run(args, System.out, System.err);
        if (status != 0) {
            System.exit(status);
        }
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length < 3 || !"--config".equals(args[0])) {
            err.println(USAGE);
            return 2;
        }
        Path config = Path.of(args[1]);
        String action = args[2];
        Map<String, String> options;
        try {
            options = options(List.of(args).subList(3, args.length));
        } catch (IllegalArgumentException invalid) {
            err.println(invalid.getMessage());
            err.println(USAGE);
            return 2;
        }
        Map<String, String> body = new LinkedHashMap<>();
        String method;
        switch (action) {
            case "grant" -> {
                method = "POST";
                if (!copy(options, body, err, "--fingerprint", "fingerprint",
                        "--approved-by", "approvedBy", "--identity-check", "identityCheck",
                        "--reason", "reason")) {
                    return 2;
                }
            }
            case "withdraw" -> {
                method = "POST";
                if (!copy(options, body, err, "--fingerprint", "fingerprint",
                        "--withdrawn-by", "withdrawnBy", "--reason", "reason")) {
                    return 2;
                }
            }
            case "list" -> {
                method = "GET";
                if (!options.isEmpty()) {
                    err.println(USAGE);
                    return 2;
                }
            }
            default -> {
                err.println(USAGE);
                return 2;
            }
        }
        try {
            MasterConfig master = MasterConfig.load(config);
            if (master.adminToken().isBlank()) {
                err.println("The master configuration has no admin token");
                return 1;
            }
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(
                            "http://127.0.0.1:" + master.adminPort() + "/admin/host-admission/"
                                    + action))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + master.adminToken());
            if ("POST".equals(method)) {
                request.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(
                                JSON.writeValueAsBytes(body)));
            } else {
                request.GET();
            }
            try (HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3)).build()) {
                HttpResponse<String> response = client.send(request.build(),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    out.println(response.body());
                    return 0;
                }
                err.println("Refused (" + response.statusCode() + "): " + response.body());
                return 1;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            err.println("Interrupted");
            return 1;
        } catch (Exception unavailable) {
            // Do not print the configuration or request: they carry the admin token.
            err.println("Master admin listener unavailable: "
                    + unavailable.getClass().getSimpleName());
            return 1;
        }
    }

    private static Map<String, String> options(List<String> args) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < args.size(); i += 2) {
            String flag = args.get(i);
            if (!flag.startsWith("--") || i + 1 >= args.size()) {
                throw new IllegalArgumentException("Expected --option value pairs");
            }
            if (options.put(flag, args.get(i + 1)) != null) {
                throw new IllegalArgumentException("Repeated option " + flag);
            }
        }
        return options;
    }

    /** Copies each required {@code flag, field} pair; any other flag is an error. */
    private static boolean copy(Map<String, String> options, Map<String, String> body,
                                PrintStream err, String... pairs) {
        Map<String, String> remaining = new LinkedHashMap<>(options);
        for (int i = 0; i < pairs.length; i += 2) {
            String value = remaining.remove(pairs[i]);
            if (value == null || value.isBlank()) {
                err.println("Missing " + pairs[i]);
                err.println(USAGE);
                return false;
            }
            body.put(pairs[i + 1], value);
        }
        if (!remaining.isEmpty()) {
            err.println("Unknown option " + remaining.keySet().iterator().next());
            err.println(USAGE);
            return false;
        }
        return true;
    }
}
