// #1750. Observe fresh campaign starts. No trace state or native timing imported.
import com.openggf.control.*;
import com.openggf.game.*;
import com.openggf.game.coop.*;
import com.openggf.game.soniccd.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.GameplayCaptureSession;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class Survey {
    record Sample(int x, int y, int vx, int vy, int rings, int cx, int cy, String flags) {
        String diff(Sample b) {
            if (x != b.x || y != b.y)
                return "position";
            if (vx != b.vx || vy != b.vy)
                return "speed";
            if (!flags.equals(b.flags))
                return "state";
            return "";
        }
    }
    static String flags(AbstractPlayableSprite p) {
        return (p.getDead()                     ? "dead"
                       : p.isHurt()             ? "hurt"
                       : p.isObjectControlled() ? "script"
                       : p.isOnObject()         ? "ride"
                       : p.getAir()             ? "air"
                                                : "ground")
            + (p.isInWater() ? "+wet" : "") + (p.isHidden() ? "+hidden" : "");
    }
    static Path out;
    static PrintWriter log;
    static boolean full;
    static String modes;
    static class Case {
        String id, g, hero, other;
        int z, a;
        byte[] tape;
        PollSchedule schedule;
        boolean soloCleared;
        List<Sample> baseline = new ArrayList<>();
        Case(String l) throws Exception {
            String[] f = l.split("\t");
            id = f[0];
            g = f[1];
            z = Integer.parseInt(f[2]);
            a = Integer.parseInt(f[3]);
            hero = f[4];
            other = g.equals("s3k") || g.equals("s2") && !id.equals("ehz2") ? "tails" : "sonic";
            tape = Files.readAllBytes(out.resolve(id + ".pad"));
            schedule = new PollSchedule(out, id, g, tape);
        }
        int pad(int i) {
            return i < 0 || i >= tape.length ? 0 : tape[i] & 255;
        }
        void run(String test) {
            boolean solo = test.equals("solo");
            int frame = 0, x = 0, y = 0, maxX = 0, still = 0, nearX = 0, nearY = 0, direction = 0, firstDeath = 0,
                firstHurt = 0;
            int ring = 0, camera = 0, lead = 0, firstBoss = 0, wait = 0, peak = 0, hidden = 0, peakHidden = 0,
                dead2 = 0, wet = 0, ride = 0, script = 0;
            int lead2 = 0, waiting = 0, clearing = 0, reset = 0;
            String cause = "tape", phase = "", riding = "", diff = "", status = "blocked";
            Set<String> rides = new LinkedHashSet<>();
            List<String> events = new ArrayList<>();
            CoopEvent last = null;
            var random = new Random(1750);
            var ending = new ArrayList<String>();
            int exitPass = 0, holds = 0;
            var settings =
                new GameplayCaptureSession.Settings(320, hero, solo ? "" : other, "off", null, null, null);
            boolean cd = g.equals("scd");
            var media = Path.of(System.getenv(g));
            var rule = test.equals("p1") ? CoopLaunch.CameraRule.P1 : CoopLaunch.CameraRule.PACE;
            var desc = new CoopSession(1, GameId.fromCode(g), new CoopSession.Start(z, a),
                List.of(new CoopSession.Seat(hero, null), new CoopSession.Seat(other, null)), rule, false,
                CoopSession.WorldSettings.STOCK);
            try (var disc = cd ? CdDiscDataSource.open(media) : null;
                var s = new GameplayCaptureSession(settings)) {
                if (!solo) {
                    desc.apply(GameServices.configuration());
                    s.decorateModule(desc::decorate);
                }
                if (cd)
                    s.boot(disc, new SonicCdGameModule(), z, a, settings);
                else
                    s.boot(media, z, a, settings);
                if (!s.usesNullAudioBackend())
                    throw new IllegalStateException("Audio device");
                var module = GameServices.module();
                var hosted = com.openggf.game.internal.HostedGameMedia.of(module);
                if (hosted != null)
                    hosted.prepareDirectCampaign(module, z, a);
                var loop = s.loop();
                var input = loop.getInputHandler();
                var pacing = schedule.driver(s.player(), loop);

                var prev = CoopInputFrame.NEUTRAL;
                int varied = 0;
                int limit = Math.min(tape.length + 800, Integer.getInteger("limit", 65000));
                var initial = GameServices.level();
                int apparent = initial.getApparentAct();
                int lives = GameServices.gameState().getLives();
                for (int i = 0; i < limit; i++) {
                    frame = i + 1;
                    if (i % 17 == 0)
                        varied = new int[] {0, 2, 4, 8, 8, 8, 10, 16, 24, 24, 20, 72}[random.nextInt(12)];
                    int b = switch (test) {
                        case "idle", "solo" -> 0;
                        case "seed" -> varied;
                        default -> pad(i - 6);
                    };
                    var row = exitPass > 0 ? CoopInputFrame.NEUTRAL : new CoopInputFrame(pad(i), b, 0, 0);
                    GameServices.level().skipPendingInitialTitleCardPresentation();
                    boolean held = exitPass == 0 && schedule.serviceHold(pacing, i);
                    if (held) {
                        holds++;
                    } else if (solo) {
                        var snap = LogicalInputSnapshot.ofPlayers(row.input(0, prev), PlayerInputState.neutral());
                        InputHandlerInternalAccess.withNativeInput(input, snap, () -> {
                            loop.step();
                            return null;
                        });
                    } else
                        CoopLocalInput.withFrame(input, row, loop::step);
                    if (!held) prev = row;
                    GameMode mode = loop.getCurrentGameMode();
                    if (exitPass > 0) {
                        String marker = mode.name();
                        if (ending.isEmpty() || !ending.getLast().equals(marker))
                            ending.add(marker);
                        if (mode == GameMode.TITLE_SCREEN || mode == GameMode.MASTER_TITLE_SCREEN
                            || mode == GameMode.TRY_AGAIN_END || mode == GameMode.SPECIAL_STAGE
                            || mode == GameMode.BONUS_STAGE)
                            break;
                        continue;
                    }
                    if (mode != GameMode.LEVEL && mode != GameMode.TITLE_CARD) {
                        cause = "mode " + mode;
                        if (mode == GameMode.ENDING_CUTSCENE || mode == GameMode.CREDITS_TEXT
                            || mode == GameMode.TRY_AGAIN_END) {
                            status = "cleared";
                            exitPass = frame;
                            limit = frame + 18000;
                            ending.add(mode.name());
                            continue;
                        }
                        break;
                    }
                    var level = GameServices.level();
                    var state = GameServices.gameState();
                    boolean change = level.getCurrentZone() != z
                        || (cd ? level.getCurrentAct() / 4 != a / 4
                               : level.getCurrentAct() != a && !(g.equals("s3k") && z == 0 && a == 0));
                    if (change
                        || g.equals("s3k") && z == 0 && a == 0 && level.getApparentAct() != apparent
                            && clearing > 0) {
                        cause = "next " + level.getCurrentZone() + "." + level.getCurrentAct() + " " + mode;
                        status = "cleared";
                        if (id.equals("fz1") || id.equals("ddz")) {
                            exitPass = frame;
                            limit = frame + 18000;
                            continue;
                        }
                        break;
                    }
                    var party = CoopRoster.from(level.getWorldSession());
                    if (!solo
                        && (party == null || party.members().size() != 2
                            || party.members().stream().anyMatch(
                                p -> p.isCpuControlled() || p.getCpuController() != null))) {
                        status = "lost";
                        cause = "roster or CPU";
                        break;
                    }
                    var p = solo ? s.player() : party.members().getFirst();
                    var cam = GameServices.camera();
                    x = p.getCentreX();
                    y = p.getCentreY();
                    maxX = Math.max(maxX, x);
                    phase = flags(p);
                    if (p.isInWater())
                        wet++;
                    if (p.isOnObject()) {
                        ride++;
                        var obj = level.getObjectManager().getRidingObject(p);
                        if (obj != null) {
                            riding = obj.getClass().getSimpleName();
                            rides.add(riding);
                        }
                    }
                    if (p.isObjectControlled())
                        script++;
                    if (state.getCurrentBossId() != 0 && firstBoss == 0)
                        firstBoss = frame;
                    if ((state.isEndOfLevelActive() || state.isEndOfLevelFlag()) && clearing == 0)
                        clearing = frame;
                    if (p.isHurt() && firstHurt == 0)
                        firstHurt = frame;
                    if (p.getDead() && firstDeath == 0)
                        firstDeath = frame;
                    if (state.getLives() < lives && reset == 0)
                        reset = frame;
                    var sample = new Sample(
                        x, y, p.getXSpeed(), p.getYSpeed(), p.getRingCount(), cam.getX(), cam.getY(), phase);
                    if (solo)
                        baseline.add(sample);
                    else {
                        var partner = party.members().get(1);
                        var event = party.recoveryEvent();
                        if (event != null && last == null)
                            events.add(event.kind() + "@" + frame + "(tick " + event.pass() + ")");
                        last = event;
                        if (party.camera().runner() == 1) {
                            lead2++;
                            if (lead == 0)
                                lead = frame;
                        }
                        if (partner.getDead() && dead2 == 0)
                            dead2 = frame;
                        // A partner without an eligible form sits out scripted flight by design.
                        boolean benched = GameServices.zoneRuntimeState() instanceof
                            com.openggf.game.internal.ScriptedTeamFlight flight && flight.teamInFlight();
                        wait = party.returning(partner) && !benched ? wait + 1 : 0;
                        peak = Math.max(peak, wait);
                        hidden = partner.isHidden() && !party.returning(partner) ? hidden + 1 : 0;
                        peakHidden = Math.max(peakHidden, hidden);
                        waiting = party.returning(p) ? waiting + 1 : 0;
                        if (i < baseline.size()) {
                            var one = baseline.get(i);
                            if (ring == 0 && sample.rings != one.rings)
                                ring = frame;
                            if (camera == 0 && (sample.cx != one.cx || sample.cy != one.cy))
                                camera = frame;
                            if (diff.isEmpty() && !sample.diff(one).isEmpty()) {
                                diff = frame + ":" + sample.diff(one) + ":" + one.flags + "/" + phase + "@" + x
                                    + "," + y;
                            }
                        }
                    }
                    if (full
                        && (i % 60 == 0 || frame == firstDeath || frame == firstHurt || frame == lead
                            || frame == clearing || frame == firstBoss))
                        System.out.println(id + " " + test + " " + frame + " " + sample + " " + riding + " "
                            + (solo ? ""
                                    : party.members().get(1).getCentreX() + ","
                                        + party.members().get(1).getCentreY() + ":"
                                        + flags(party.members().get(1)))
                            + " " + wait + " " + waiting);
                    if (Math.abs(x - nearX) > 32 || Math.abs(y - nearY) > 48) {
                        nearX = x;
                        nearY = y;
                        still = 0;
                        direction = 0;
                    } else {
                        still++;
                        if ((row.p1() & 12) != 0)
                            direction++;
                    }
                    if (still >= 1200 && direction > 320 && clearing == 0 && firstBoss == 0 && lead2 == 0) {
                        cause = "stationary " + still;
                        break;
                    }
                    if (reset > 0 && frame > reset + 260) {
                        cause = "life spent";
                        break;
                    }
                    if (i == limit - 1 && tape.length > limit)
                        cause = "cap";
                }
            } catch (Exception | AssertionError | LinkageError e) {
                Throwable root = e;
                while (root.getCause() != null && root.getCause() != root)
                    root = root.getCause();
                cause = root.toString().split(";")[0].replaceAll("[\\r\\n\\t]", " ");
                status = "crashed";
                System.out.println("FAIL " + id + " " + test + " " + frame);
                e.printStackTrace(System.out);
            }
            String result = String.join("\t", id, test, status, cause,
                "" + (exitPass > 0 && status.equals("cleared") ? exitPass : frame), x + "," + y, phase, "" + maxX,
                diff, "" + ring, "" + camera, "" + lead, "" + firstDeath, "" + firstHurt, "" + reset,
                "" + firstBoss, "" + clearing, "" + dead2, "" + peak, "" + wait, "" + peakHidden, "" + wet,
                "" + ride, "" + script, "" + waiting, String.join(",", rides), String.join(",", events),
                String.join(">", ending), "" + (exitPass == 0 ? 0 : frame - exitPass));
            if (solo) soloCleared = status.equals("cleared");
            log.println(result + "\t" + holds);
            log.flush();
            System.out.println("RESULT " + result);
        }
    }
    public static void main(String[] args) throws Exception {
        out = Path.of(args[0]);
        full = Boolean.getBoolean("details");
        modes = args[3];
        if (!modes.matches("solo(,(copy|idle|seed|p1))*"))
            throw new IllegalArgumentException("List solo first, then copy, idle, seed or p1");
        java.util.logging.LogManager.getLogManager().reset();
        try (var file = new PrintWriter(Files.newBufferedWriter(out.resolve(args[1] + ".tsv")))) {
            log = file;
            log.println("id\ttest\tstatus\tcause\tframe\txy\tphase\tmaxX\tdiff\tring\tcamera\tlead\tdeath\thurt\t"
                        + "reset\tboss\tresults\tdeath2\tlongest\taway\thidden\twet\tride\tscript\tp1away\trides"
                        + "\tfallback\tending\tafterExit\tholds");
            for (String line : Files.readAllLines(out.resolve("cases.tsv"))) {
                var c = new Case(line);
                if (c.id.matches(args[2]))
                    for (String mode : modes.split(",")) {
                        if (mode.equals("solo") || c.soloCleared) c.run(mode);
                    }
            }
        }
    }
}
