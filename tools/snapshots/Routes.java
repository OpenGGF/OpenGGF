package com.openggf.tools;

import com.openggf.game.*;
import com.openggf.game.launch.*;
import com.openggf.game.session.*;
import com.openggf.game.soniccd.*;
import com.openggf.debug.playback.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import static com.openggf.configuration.SonicConfiguration.*;
import static com.openggf.game.MasterTitleScreen.GameEntry.*;
/** Recorded buttons and stock launch settings for the four December 2026 close/reopen trials. */
class Routes {
    static Path media = Path.of(System.getenv("MEDIA")), dir = Path.of(System.getenv("T"));
    static String game;
    static GameplayCaptureSession session;
    static GameplayCaptureSession.Settings settings;
    static Bk2Movie movie;
    static Bk2FrameInput[] tape = new Bk2FrameInput[40000];
    static int count = 0;
    static void inputs(String spec) throws Exception {
        for (String part : spec.split(",")) {
            String[] s = part.split(":");
            int n = Integer.parseInt(s[1]);
            for (int j = 0; j < n; j++) {
                int m = s[0].startsWith("m") ? 0 : Integer.parseInt(s[0]);
                if (s[0].startsWith("m"))
                    tape[count] = movie.getFrame(Integer.parseInt(s[0].substring(1)) + j);
                else {
                    if (s.length > 2 && j % Integer.parseInt(s[2]) < Integer.parseInt(s[3]))
                        m |= 16;
                    tape[count] = new Bk2FrameInput(count, m, (m & 16) == 0 ? 0 : 1, false, "");
                }
                count++;
            }
        }
    }
    static void boot(int act) throws Exception {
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
        var profile = LaunchProfile.stockFor(g);
        if (game.equals("s1"))
            profile = profile.withDonations(
                DonationPlan.parse(GameId.fromCode(game), List.of("sonic", "tails"), game + ",s2"));
        new LaunchProfileApplier(c).apply(profile, g);
        c.setSessionOverride(HEROES_MODE, false);
        c.setSessionOverride(S3K_SKIP_INTROS, act != 0);
        if (game.equals("scd") && act == 0)
            session.startAtTitle();
        if (game.equals("scd"))
            session.boot(CdDiscDataSource.open(media.resolve("Sonic CD (USA).chd")), new SonicCdGameModule(),
                0, act, settings);
        else
            session.boot(media.resolve(game + ".gen"), 0, act, settings);
        if (game.equals("scd") && act == 0) {
            var title =
                (com.openggf.game.soniccd.title.CdTitleScreen) session.loop().getTitleScreenProvider();
            for (int i = 0; i < 3000 && (title.program() == null || !title.program().acceptsMenuInput()); i++)
                session.step(null);
            var start = new Bk2FrameInput(0, 0, 0, true, "");
            session.step(start);
            for (int i = 0; i < 60; i++) session.step(null);
            session.step(start);
            for (int i = 0; i < 900 && !session.loop().getCurrentGameMode().name().equals("LEVEL"); i++)
                session.step(null);
        }
        System.out.println("TEAM " + GameServices.sprites().getSidekicks().size());
    }
    static void prepare(String code) throws Exception {
        game = code;
        String source = switch (game) {
            case "s1" -> "ghz1_fullrun/ghz1_fullrun.bk2";
            case "s2" -> "runs/s2-sonic-tails-complete-emeralds/sonic-2-sonic-tails-complete-emeralds.bk2";
            case "s3k" -> "aiz1_to_hcz_fullrun/s3-aiz1-2-sonictails.bk2";
            case "scd" -> "runs/present-to-future/movie.bk2";
            default -> throw new IllegalArgumentException(code);
        };
        movie = new Bk2MovieLoader().load(Path.of("src/test/resources/traces/" + game + "/" + source));
        inputs(switch (game) {
            case "s1" -> "8:5700:48:15";
            case "s2" -> "m769:9723,m10334:3030,8:720,8:1950:60:20";
            case "s3k" -> "m800:8900";
            default -> "m2388:1240,4:70,0:100,8:900,8:740:42:20,10:450,8:1000:56:25";
        });
        settings = new GameplayCaptureSession.Settings(320, "sonic", "", "", null, null, null);
    }
    static int cut() {
        return switch (game) {
            case "s1" -> 4170;
            case "s2" -> 13000;
            case "s3k" -> 6420;
            default -> 2500;
        };
    }
    static int act() {
        return switch (game) {
            case "s3k" -> 1;
            case "scd" -> 3;
            default -> 0;
        };
    }
}
