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
import java.util.function.ToIntFunction;

/**
 * Shared transport for operator commands on a running master. It reads the admin port and
 * token from the master YAML and talks only to the loopback admin listener, so it must run on
 * the master's host (inside its container for Docker). Secrets never appear in arguments or
 * output.
 */
final class AdminCommand {
    private static final ObjectMapper JSON = new ObjectMapper();

    private AdminCommand() { }

    /** Sends one admin request; prints a 200 body to {@code out}, anything else to {@code err}. */
    static int send(Path config, String adminPath, String method, Map<String, String> body,
                    PrintStream out, PrintStream err) {
        return send(config, adminPath, method, body, response -> {
            out.println(response);
            return 0;
        }, err);
    }

    static int send(Path config, String adminPath, String method, Map<String, String> body,
                    ToIntFunction<String> onSuccess, PrintStream err) {
        try {
            MasterConfig master = MasterConfig.load(config);
            if (master.adminToken().isBlank()) {
                err.println("The master configuration has no admin token");
                return 1;
            }
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(
                            "http://127.0.0.1:" + master.adminPort() + adminPath))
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
                    return onSuccess.applyAsInt(response.body());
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

    static Map<String, String> options(List<String> args) {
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
    static boolean copy(Map<String, String> options, Map<String, String> body,
                        PrintStream err, String usage, String... pairs) {
        Map<String, String> remaining = new LinkedHashMap<>(options);
        for (int i = 0; i < pairs.length; i += 2) {
            String value = remaining.remove(pairs[i]);
            if (value == null || value.isBlank()) {
                err.println("Missing " + pairs[i]);
                err.println(usage);
                return false;
            }
            body.put(pairs[i + 1], value);
        }
        if (!remaining.isEmpty()) {
            err.println("Unknown option " + remaining.keySet().iterator().next());
            err.println(usage);
            return false;
        }
        return true;
    }
}
