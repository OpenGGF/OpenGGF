package openggf.racing.server.master;

import java.io.PrintStream;
import java.nio.file.Path;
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
            options = AdminCommand.options(List.of(args).subList(3, args.length));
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
                if (!AdminCommand.copy(options, body, err, USAGE, "--fingerprint", "fingerprint",
                        "--approved-by", "approvedBy", "--identity-check", "identityCheck",
                        "--reason", "reason")) {
                    return 2;
                }
            }
            case "withdraw" -> {
                method = "POST";
                if (!AdminCommand.copy(options, body, err, USAGE, "--fingerprint", "fingerprint",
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
        return AdminCommand.send(config, "/admin/host-admission/" + action, method, body,
                out, err);
    }
}
