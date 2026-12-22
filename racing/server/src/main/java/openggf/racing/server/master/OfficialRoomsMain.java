package openggf.racing.server.master;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Operator command for a running master's official rooms. {@code list} prints each configured
 * room with whether it is open, closed by an operator, its player count and its last problem.
 * {@code close} removes a room from the browser and returns its players to the menu with a fixed
 * notice until {@code reopen} or the next restart; both are audited with their reason. The ID
 * is the configured {@code id}, not the {@code official-} room ID.
 *
 * <pre>
 * racing-server official-rooms --config master.yaml list
 * racing-server official-rooms --config master.yaml close --id ID --reason WHY
 * racing-server official-rooms --config master.yaml reopen --id ID --reason WHY
 * </pre>
 */
public final class OfficialRoomsMain {
    private static final String USAGE = """
            usage: racing-server official-rooms --config master.yaml list
                   racing-server official-rooms --config master.yaml close --id ID --reason WHY
                   racing-server official-rooms --config master.yaml reopen --id ID --reason WHY""";

    private OfficialRoomsMain() { }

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
            case "close", "reopen" -> {
                method = "POST";
                if (!AdminCommand.copy(options, body, err, USAGE, "--id", "id",
                        "--reason", "reason")) {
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
        return AdminCommand.send(config, "/admin/official-room/" + action, method, body, out, err);
    }
}
