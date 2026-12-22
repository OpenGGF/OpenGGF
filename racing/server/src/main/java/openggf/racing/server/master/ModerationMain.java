package openggf.racing.server.master;

import java.io.PrintStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Operator command for reviewing failed verification checks on a running master. A failed
 * check never bans by itself: it opens a moderation item, and repeated failures soft-ban the
 * identity until its items are decided (see {@link ModerationQueue}). {@code list} prints every
 * item and soft ban, optionally for one identity ({@code --fingerprint}) or one verifier key
 * ({@code --worker}). {@code decide} clears an item (once none is open the soft ban lifts and
 * held clean rounds return) or confirms it (a ban). {@code lift-ban} lifts an identity's bans,
 * including ones from before moderation existed, and restores its tier. Every decision and lift
 * is audited with its moderator and reason.
 *
 * <pre>
 * racing-server moderation --config master.yaml list [--fingerprint HEX] [--worker HEX]
 * racing-server moderation --config master.yaml decide --item ID --outcome clear|confirm \
 *     --by NAME --reason WHY
 * racing-server moderation --config master.yaml lift-ban --fingerprint HEX --by NAME --reason WHY
 * </pre>
 */
public final class ModerationMain {
    private static final String USAGE = """
            usage: racing-server moderation --config master.yaml list [--fingerprint HEX] [--worker HEX]
                   racing-server moderation --config master.yaml decide --item ID \\
                       --outcome clear|confirm --by NAME --reason WHY
                   racing-server moderation --config master.yaml lift-ban --fingerprint HEX \\
                       --by NAME --reason WHY""";

    private ModerationMain() { }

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
        String path = "/admin/moderation/" + action;
        switch (action) {
            case "decide" -> {
                method = "POST";
                if (!AdminCommand.copy(options, body, err, USAGE, "--item", "item",
                        "--outcome", "outcome", "--by", "by", "--reason", "reason")) {
                    return 2;
                }
            }
            case "lift-ban" -> {
                method = "POST";
                if (!AdminCommand.copy(options, body, err, USAGE, "--fingerprint", "fingerprint",
                        "--by", "by", "--reason", "reason")) {
                    return 2;
                }
            }
            case "list" -> {
                method = "GET";
                Map<String, String> filters = new LinkedHashMap<>(options);
                StringJoiner query = new StringJoiner("&", "?", "").setEmptyValue("");
                for (String filter : List.of("--fingerprint", "--worker")) {
                    String value = filters.remove(filter);
                    if (value != null) {
                        query.add(filter.substring(2) + "="
                                + URLEncoder.encode(value, StandardCharsets.UTF_8));
                    }
                }
                if (!filters.isEmpty()) {
                    err.println("Unknown option " + filters.keySet().iterator().next());
                    err.println(USAGE);
                    return 2;
                }
                path += query;
            }
            default -> {
                err.println(USAGE);
                return 2;
            }
        }
        return AdminCommand.send(config, path, method, body, out, err);
    }
}
