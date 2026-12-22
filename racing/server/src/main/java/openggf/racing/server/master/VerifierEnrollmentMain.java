package openggf.racing.server.master;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Operator command for audited verifier enrollments on a running master. Only an enrolled
 * worker key registers, so each worker is admitted, and revoked, on its own. Get a worker's
 * fingerprint from its operator ({@code racing-server verifier --data DIR --print-identity}).
 * Revoking stops the worker's token at once and returns its leased jobs to the queue.
 *
 * <pre>
 * racing-server verifier-enrollment --config master.yaml enroll --fingerprint HEX \
 *     --enrolled-by NAME --operated-by WHO --reason WHY
 * racing-server verifier-enrollment --config master.yaml revoke --fingerprint HEX \
 *     --revoked-by NAME --reason WHY
 * racing-server verifier-enrollment --config master.yaml list
 * </pre>
 */
public final class VerifierEnrollmentMain {
    private static final String USAGE = """
            usage: racing-server verifier-enrollment --config master.yaml enroll --fingerprint HEX \\
                       --enrolled-by NAME --operated-by WHO --reason WHY
                   racing-server verifier-enrollment --config master.yaml revoke --fingerprint HEX \\
                       --revoked-by NAME --reason WHY
                   racing-server verifier-enrollment --config master.yaml list""";

    private VerifierEnrollmentMain() { }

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
            options = AdminCommand.options(List.of(args).subList(3, args.length));
        } catch (IllegalArgumentException invalid) {
            err.println(invalid.getMessage());
            err.println(USAGE);
            return 2;
        }
        Map<String, String> body = new LinkedHashMap<>();
        String method;
        switch (action) {
            case "enroll" -> {
                method = "POST";
                if (!AdminCommand.copy(options, body, err, USAGE, "--fingerprint", "fingerprint",
                        "--enrolled-by", "enrolledBy", "--operated-by", "operatedBy",
                        "--reason", "reason")) {
                    return 2;
                }
            }
            case "revoke" -> {
                method = "POST";
                if (!AdminCommand.copy(options, body, err, USAGE, "--fingerprint", "fingerprint",
                        "--revoked-by", "revokedBy", "--reason", "reason")) {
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
        return AdminCommand.send(config, "/admin/verifier-enrollment/" + action, method, body,
                out, err);
    }
}
