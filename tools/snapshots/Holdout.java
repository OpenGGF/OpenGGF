package com.openggf.tools;

import com.openggf.game.*;
import com.openggf.game.launch.*;
import com.openggf.game.soniccd.*;
import com.openggf.game.soniccd.timetravel.*;
import com.openggf.debug.playback.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import static com.openggf.configuration.SonicConfiguration.*;
import static com.openggf.game.MasterTitleScreen.GameEntry.*;
import static com.openggf.tools.SnapshotTrial.*;

/** Black box exercise of the frozen round two codec. Only the launch, stop and inputs vary. */
class Holdout {
    static int zone, initial, stop, width;
    static String name;
    static Bk2FrameInput[] pads;
    static void launch(int act) throws Exception {
        if (zone == 0 && initial == 0) {
            boot(act);
            return;
        }
        var c = GameServices.configuration();
        c.setSessionOverride(DISCORD_RICH_PRESENCE_ENABLED, false);
        c.setSessionOverride(SONIC_1_ROM, media.resolve("s1.gen").toString());
        c.setSessionOverride(SONIC_2_ROM, media.resolve("s2.gen").toString());
        c.setSessionOverride(SONIC_3K_ROM, media.resolve("s3k.gen").toString());
        c.setSessionOverride(SONIC_CD_DISC, media.resolve("Sonic CD (USA).chd").toString());
        var g = switch (game) {
            case "s1" -> SONIC_1;
            case "s2" -> SONIC_2;
            case "s3k" -> SONIC_3K;
            default -> SONIC_CD;
        };
        new LaunchProfileApplier(c).apply(LaunchProfile.stockFor(g), g);
        c.setSessionOverride(HEROES_MODE, false);
        if (game.equals("scd"))
            session.boot(CdDiscDataSource.open(media.resolve("Sonic CD (USA).chd")), new SonicCdGameModule(),
                zone, act, settings);
        else
            session.boot(media.resolve(game + ".gen"), zone, act, settings);
    }
    static String describe(int frame) {
        var p = session.player();
        var l = GameServices.level();
        var carrier = world().getObjectManager().getRidingObject(p);
        var side = GameServices.sprites().getSidekicks();
        var drown = p.getDrowningController();
        var cd = CdTimeTravel.of(GameServices.module());
        return frame + " " + session.loop().getCurrentGameMode() + " " + l.getCurrentAct() + " "
            + p.getCentreX() + "," + p.getCentreY() + " dead=" + p.getDead() + " water=" + p.isInWater() + "/"
            + (drown == null ? "-" : drown.getRemainingAir() + "/" + drown.isDrowningMusicPlaying())
            + " ride="
            + (carrier == null
                    ? "-"
                    : carrier.getClass().getSimpleName() + "/" + carrier.getX() + "," + carrier.getY())
            + " shield=" + p.getShieldType() + " inv=" + p.getInvincibleFrames() + " super="
            + p.isSuperSonic() + " boss=" + GameServices.gameState().getCurrentBossId() + " partner="
            + (side.isEmpty() ? "-"
                              : (side.getFirst().getCentreX() - GameServices.camera().getX()) + ","
                        + (side.getFirst().getCentreY() - GameServices.camera().getY()))
            + " actors=" + world().getObjectManager().getActiveObjects().size()
            + " warp=" + (cd == null ? "-" : cd.warpTimer());
    }
    static void checkpoint(int at) throws Exception {
        System.out.println("AT " + describe(at));
        tape[cut() - 1] = pads[at - 1];
        save();
    }
    public static void main(String[] args) throws Exception {
        name = args[0];
        String mode = args[1];
        String[] parts = Files.readAllLines(Path.of("tools/snapshots/holdouts.txt"))
                             .stream()
                             .filter(s -> s.startsWith(name + " "))
                             .findFirst()
                             .orElseThrow()
                             .split(" ");
        prepare(parts[1]);
        zone = Integer.parseInt(parts[2]);
        initial = Integer.parseInt(parts[3]);
        width = Integer.parseInt(parts[4]);
        stop = Integer.parseInt(parts[5]);
        int duration = Integer.parseInt(parts[6]);
        count = 0;
        if (parts.length > 8)
            movie = new Bk2MovieLoader().load(Path.of("src/test/resources/traces/" + parts[8]));
        inputs(parts[7]);
        pads = tape.clone();
        if (stop + duration > count)
            throw new IllegalArgumentException("short input");
        settings = new GameplayCaptureSession.Settings(
            width, "sonic", "", "", null, null, null, null, name.equals("title"), false);
        dir = Files.createDirectories(dir.resolve(name));
        identity = System.getenv("BUILD") + "/" + name;
        boolean first = mode.equals("write"), scout = mode.equals("scout"), again = mode.equals("again");
        try (var cap = new GameplayCaptureSession(settings); var art = new RetainedArt()) {
            session = cap;
            Wire.art = art;
            launch(first || scout ? initial : Integer.parseInt(Files.readString(file("act"))));
            if (scout) {
                for (int i = 0; i < count; i++) {
                    session.step(pads[i]);
                    if (i % 20 == 19)
                        System.out.println("AT " + describe(i + 1));
                }
                return;
            }
            if (first) {
                for (int i = 0; i < stop; i++) session.step(pads[i]);
                Files.writeString(file("act"), "" + GameServices.level().getCurrentAct());
                checkpoint(stop);
            } else
                restore();
            Comparison.observe();
            var firstDiff = new LinkedHashMap<String, Integer>();
            try (var out = first
                    ? new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file("oracle"))))
                    : null;
                var in = first
                    ? null
                    : new DataInputStream(new BufferedInputStream(Files.newInputStream(file("oracle"))))) {
                var bad = new LinkedHashMap<String, Integer>();
                var last = new LinkedHashMap<String, Integer>();
                int j = 0;
                try {
                    for (; j <= duration; j++) {
                        if (again && j < duration / 2) {
                            for (var k : Comparison.keys) in.readUTF();
                            continue;
                        }
                        if (j > 0 && (!again || j > duration / 2))
                            session.step(pads[stop + j - 1]);
                        if (!first && !again && name.equals("twice") && j == duration / 2) {
                            checkpoint(stop + j);
                            break;
                        }
                        if (j == 0 || j == 1 || j == 2 || j == 30 || j == 120) {
                            try (var w = Files.newBufferedWriter(file(mode + j))) {
                                for (var e : registry().capture().entries().entrySet()) {
                                    try {
                                        w.write(e.getKey() + " " + Comparison.hash(Wire.pack(e.getValue()))
                                            + "\n");
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                        }
                        var row = Comparison.row(stop + j);
                        for (int k = 0; k < row.length; k++) {
                            if (first)
                                out.writeUTF(row[k]);
                            else {
                                String expected = in.readUTF();
                                if (!expected.equals(row[k])) {
                                    bad.merge(Comparison.keys[k], 1, Integer::sum);
                                    last.put(Comparison.keys[k], j);
                                    if (firstDiff.putIfAbsent(Comparison.keys[k], j) == null)
                                        System.out.printf("DIFF %s %d %.150s / %.150s%n", Comparison.keys[k],
                                            j, expected, row[k]);
                                }
                            }
                        }
                    }
                } finally {
                    System.out.println("RESULT " + name + " checked=" + j + " first=" + firstDiff
                        + " bad=" + bad + " last=" + last);
                }
                System.out.println(
                    "RESULT " + name + " " + mode + " " + firstDiff + " " + describe(stop + duration));
            }
        }
    }
}
