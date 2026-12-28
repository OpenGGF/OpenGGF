package openggf.racing.server.master;

import openggf.racing.server.verifier.ModerationReplay;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Operator command for bans and failed verification checks on a running master. A failed
 * check opens a moderation item, and repeated failures soft-ban the
 * identity until its items are decided (see {@link ModerationQueue}). {@code list} prints every
 * item and soft ban, optionally for one identity ({@code --fingerprint}) or one verifier key
 * ({@code --worker}). {@code decide} clears an item (once none is open the soft ban lifts and
 * held clean rounds return) or confirms it (a ban). {@code lift-ban} lifts an identity's bans,
 * including ones from before moderation existed, and restores its tier. Every decision and lift
 * is audited with its moderator and reason.
 *
 * {@code bans} shows active bans or their history. {@code lookup} finds candidates by display
 * name, and {@code ban} acts only on a fingerprint. {@code export} creates a private file for
 * {@code replay} on an offline review machine.
 */
public final class ModerationMain {
    private static final String USAGE = """
            usage: racing-server moderation --config master.yaml list [--fingerprint HEX] [--worker HEX]
                   racing-server moderation --config master.yaml bans [--fingerprint HEX] [--status active|all]
                   racing-server moderation --config master.yaml lookup --name NAME
                   racing-server moderation --config master.yaml ban --fingerprint HEX \\
                       --duration 24h|7d|permanent --by NAME --reason WHY
                   racing-server moderation --config master.yaml export --item ID --out FILE \\
                       --by NAME --reason WHY
                   racing-server moderation replay --file FILE --rom ROM [--video OUTPUT.mp4]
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
        if (args.length > 0 && "replay".equals(args[0])) {
            try {
                var options = AdminCommand.options(List.of(args).subList(1, args.length));
                String video = options.remove("--video");
                var required = new LinkedHashMap<String, String>();
                if (!AdminCommand.copy(options, required, err, USAGE, "--file", "file", "--rom", "rom")) return 2;
                return ModerationReplay.run(Path.of(required.get("file")), Path.of(required.get("rom")),
                        video == null ? null : Path.of(video), out, err);
            } catch (IllegalArgumentException invalid) {
                err.println(USAGE);
                return 2;
            }
        }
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
            case "ban" -> {
                method = "POST";
                if (!AdminCommand.copy(options, body, err, USAGE, "--fingerprint", "fingerprint",
                        "--duration", "duration", "--by", "by", "--reason", "reason")) return 2;
            }
            case "export" -> {
                if (!AdminCommand.copy(options, body, err, USAGE, "--item", "item",
                        "--by", "by", "--reason", "reason", "--out", "out")) return 2;
                Path destination = Path.of(body.remove("out"));
                if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
                    err.println("Output file already exists");
                    return 1;
                }
                return AdminCommand.send(config, path, "POST", body, response -> {
                    try {
                        ModerationEvidence.save(destination, response, Long.parseLong(body.get("item")));
                        out.println("Saved moderation evidence to " + destination);
                        return 0;
                    } catch (IOException failure) {
                        err.println("Cannot save evidence (" + failure.getClass().getSimpleName() + ")");
                        return 1;
                    }
                }, err);
            }
            case "lookup" -> {
                method = "GET";
                if (!AdminCommand.copy(options, body, err, USAGE, "--name", "name")) return 2;
                path += "?name=" + URLEncoder.encode(body.get("name"), StandardCharsets.UTF_8);
            }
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
            case "list", "bans" -> {
                method = "GET";
                Map<String, String> filters = new LinkedHashMap<>(options);
                StringJoiner query = new StringJoiner("&", "?", "").setEmptyValue("");
                for (String filter : List.of("--fingerprint", action.equals("bans") ? "--status" : "--worker")) {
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
