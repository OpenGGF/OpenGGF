package openggf.racing.server.master;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

import static openggf.racing.server.master.RacingStats.Metric.*;

/** Reads a snapshot from the running master's authenticated loopback listener. */
public final class RacingStatsMain {
    private RacingStatsMain() { }

    public static void main(String[] args) {
        int status = run(args, System.out, System.err);
        if (status != 0) System.exit(status);
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        boolean json = args.length == 3 && "--json".equals(args[2]);
        if ((args.length != 2 && !json) || !"--config".equals(args[0]) || args[1].isBlank()) {
            err.println("usage: racing-server stats --config master.yaml [--json]");
            return 2;
        }
        return AdminCommand.send(Path.of(args[1]), json ? "/admin/stats" : "/admin/stats?format=text",
                "GET", Map.of(), out, err);
    }

    static String format(RacingStats.Report report) {
        var now = report.now();
        StringBuilder text = new StringBuilder();
        text.append("Multiplayer at ").append(report.asOfUtc())
                .append("   History ").append(report.persistence()).append('\n')
                .append("Master started ").append(report.startedUtc()).append('\n');
        text.append("Now   ").append(now.players()).append(now.players() == 1 ? " player in " : " players in ")
                .append(now.occupiedRooms()).append(now.occupiedRooms() == 1 ? " room, " : " rooms, ")
                .append(now.racing()).append(" racing\n")
                .append("Daily audiences are estimates. Completion excludes open and interrupted entries.\n");
        for (RacingStats.Day day : report.days()) {
            var totals = day.totals();
            text.append("\n").append(day.dateUtc()).append(" UTC   Peak in rooms ").append(day.peakPlayers())
                    .append(", racing ").append(day.peakRacing()).append('\n')
                    .append("  Players ").append(day.estimatedPlayers()).append(", racers ")
                    .append(day.estimatedRacers()).append(", finishers ").append(day.estimatedFinishers())
                    .append(", with race issues ").append(day.estimatedPlayersWithRaceIssues()).append('\n')
                    .append("  Master sessions ").append(totals.get(MASTER_ADMISSIONS)).append(", relay routes ")
                    .append(totals.get(RELAY_ROUTES)).append(", direct routes ").append(totals.get(DIRECT_ROUTES))
                    .append('\n');
            appendCounts(text, "Service totals", totals);
            day.byGroup().forEach((group, counts) -> appendCounts(text, group, counts));
        }
        return text.toString().stripTrailing();
    }

    private static void appendCounts(StringBuilder text, String label, Map<RacingStats.Metric, Long> counts) {
        long finished = counts.getOrDefault(FINISHED, 0L);
        long left = counts.getOrDefault(LEFT_UNFINISHED, 0L);
        long noFinish = counts.getOrDefault(NO_FINISH, 0L);
        long resolved = finished + left + noFinish;
        text.append("  ").append(label).append("   Joins ").append(counts.getOrDefault(JOINS, 0L))
                .append(", left before starting ").append(counts.getOrDefault(LEFT_WITHOUT_START, 0L))
                .append("\n    Rounds ").append(counts.getOrDefault(ROUNDS, 0L))
                .append(", with starts ").append(counts.getOrDefault(ROUNDS_WITH_STARTS, 0L))
                .append(", overlapping racers ").append(counts.getOrDefault(ROUNDS_WITH_OVERLAP, 0L))
                .append(", 2+ finishers ").append(counts.getOrDefault(ROUNDS_WITH_TWO_FINISHERS, 0L))
                .append("\n    Entries ").append(counts.getOrDefault(ENTRIES, 0L))
                .append(", attempts ").append(counts.getOrDefault(ATTEMPTS, 0L))
                .append(", resets ").append(counts.getOrDefault(RESETS, 0L)).append(". ");
        if (resolved > 0) {
            text.append(finished).append('/').append(resolved).append(" finished (")
                    .append(Math.round(100.0 * finished / resolved)).append("%)");
        } else {
            text.append("No resolved entries");
        }
        text.append("\n    Left unfinished ").append(left).append(", unfinished at round end ").append(noFinish)
                .append(", interrupted ").append(counts.getOrDefault(INTERRUPTED, 0L)).append('\n');
        StringJoiner issues = new StringJoiner(", ");
        for (var issue : EnumSet.range(HANDSHAKE_REJECTED, TRANSPORT_ERROR)) {
            long count = counts.getOrDefault(issue, 0L);
            String name = issue == BUILD_OR_ROM_MISMATCH ? "build or ROM mismatch"
                    : issue.name().toLowerCase(Locale.ROOT).replace('_', ' ');
            if (count > 0) issues.add(name + " " + count);
        }
        if (issues.length() > 0) text.append("    Signals   ").append(issues).append('\n');
    }
}
