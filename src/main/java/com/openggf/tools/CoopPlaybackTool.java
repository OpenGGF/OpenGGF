package com.openggf.tools;

import com.openggf.camera.CameraMotionInternalAccess;
import com.openggf.control.CoopLocalInput;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.coop.CoopInputFrame;
import com.openggf.game.coop.CoopLaunch;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.objects.boss.AbstractBossInstance;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;

/**
 * Shared-screen #1750. Compare cameras on the same uninterrupted campaign inputs.
 * Arguments: media, movie, output dir, width, PACE|P1|GROUP, comma-separated team,
 * optionally EDGE|NATIVE, pictures (1-based ranges or -), live|normal, zone and act (0-based).
 * A movie row is a repeat count then a hexadecimal held mask per player, in seat order.
 * Negative counts hold rewind in live mode. Only the normal game loop writes gameplay state.
 */
public final class CoopPlaybackTool {
    private CoopPlaybackTool() { }

    public static void main(String[] args) throws Exception {
        if (args.length < 6 || args.length > 11 || args.length == 10) {
            throw new IllegalArgumentException("media movie output width rule team [view [frames [live|normal [zone act]]]]");
        }
        Path media = Path.of(args[0]);
        Path movie = Path.of(args[1]);
        Path output = Files.createDirectories(Path.of(args[2]));
        int width = Integer.parseInt(args[3]);
        var rule = CoopLaunch.CameraRule.valueOf(args[4]);
        var names = List.of(args[5].split(",", -1));
        var party = names.stream().map(CharacterKey::parsePersisted).toList();
        var team = new GameplayLaunchTeam(party.getFirst(), party.subList(1, party.size()));
        var launch = new CoopLaunch(team, rule, Boolean.getBoolean("openggf.coop.spareRing"));
        String view = args.length > 6 ? args[6] : "EDGE";
        var pictures = pictures(args.length > 7 ? args[7] : "-");
        boolean live = args.length > 8 && args[8].equals("live");
        int zone = args.length == 11 ? Integer.decode(args[9]) : 0;
        int act = args.length == 11 ? Integer.decode(args[10]) : 0;
        var settings = new GameplayCaptureSession.Settings(width, names.getFirst(),
                String.join(",", names.subList(1, names.size())), "off", null, null, null, null, false, false,
                null, null, false, null, false, false, view, "NORMAL");
        boolean cd = media.toString().toLowerCase(Locale.ROOT).endsWith(".chd");
        try (var disc = cd ? CdDiscDataSource.open(media) : null;
             var session = new GameplayCaptureSession(settings);
             var out = Files.newBufferedWriter(output.resolve("rows.csv"))) {
            session.decorateModule(launch::decorate);
            if (live) session.enableLiveRewind();
            if (cd) session.boot(disc, new SonicCdGameModule(), zone, act, settings);
            else session.boot(media, zone, act, settings);
            // A bare headless stage has no campaign to receive its clear. Establish
            // the same unsaved hosted-media route as startLevelDirectly before
            // admitting input, including the act selected by the caller.
            var module = GameServices.module();
            var hosted = com.openggf.game.internal.HostedGameMedia.of(module);
            if (hosted != null) hosted.prepareDirectCampaign(module, zone, act);
            if (!session.usesNullAudioBackend()) throw new IllegalStateException("Expected headless audio");
            header(out, names.size());
            int frame = 0;
            for (String src : Files.readAllLines(movie)) {
                String line = src.split("#", -1)[0].trim();
                if (line.isEmpty()) continue;
                var fields = line.split("\\s+");
                if (fields.length != names.size() + 1) throw new IllegalArgumentException(line);
                int count = Integer.parseInt(fields[0]);
                if (count == 0 || count < 0 && !live) throw new IllegalArgumentException(line);
                int[] pad = new int[4];
                for (int i = 1; i < fields.length; i++) pad[i - 1] = Integer.parseInt(fields[i], 16);
                var row = new CoopInputFrame(pad[0], pad[1], pad[2], pad[3]);
                if (live) session.holdLiveRewind(count < 0);
                for (int i = 0; i < Math.absExact(count); i++) {
                    GameServices.level().skipPendingInitialTitleCardPresentation();
                    CoopLocalInput.withFrame(session.loop().getInputHandler(), row, session.loop()::step);
                    recordFrame(out, ++frame, session, names.size());
                    if (pictures.get(frame)) {
                        ScreenshotCapture.savePNG(session.render(), output.resolve("%06d.png".formatted(frame)));
                    }
                }
            }
            System.out.printf("Completed %d steps to %s%n", frame, output);
        }
    }

    private static BitSet pictures(String ranges) {
        var result = new BitSet();
        if (ranges.equals("-")) return result;
        for (String range : ranges.split(",")) {
            var ends = range.split("-", 2);
            result.set(Integer.parseInt(ends[0]), 1 + Integer.parseInt(ends[ends.length - 1]));
        }
        return result;
    }

    private static void header(BufferedWriter out, int seats) throws IOException {
        out.write("frame,tick,zone,act,mode,cx,cy,width,minX,maxX,minY,maxY,score,lives");
        for (int i = 1; i <= seats; i++) {
            for (String field : "pad x y xs ys gs angle mode rings flags".split(" ")) out.write("," + field + i);
        }
        out.write(",runner,wipe,boss,bossDefeated,end,endFlag,bx,by,hp,flags");
        out.write(",tx,ty,lookX,biasY,cap,recentres,fgX,bgX,fgY,bgY,wrap,previewX");
        out.newLine();
    }

    private static void recordFrame(BufferedWriter out, int frame, GameplayCaptureSession session,
                                    int expectedSeats) throws IOException {
        var level = GameServices.level();
        var roster = CoopRoster.from(level.getWorldSession());
        var cam = GameServices.camera();
        var state = GameServices.gameState();
        if (roster == null || roster.members().size() != expectedSeats) {
            throw new IllegalStateException("Lost the party at frame " + frame);
        }
        var row = new StringBuilder().append(frame).append(',').append(roster.controls().tick())
                .append(',').append(level.getCurrentZone()).append(',').append(level.getCurrentAct())
                .append(',').append(session.loop().getCurrentGameMode())
                .append(',').append(cam.getX()).append(',').append(cam.getY()).append(',').append(cam.getWidth())
                .append(',').append(cam.getMinX()).append(',').append(cam.getMaxX())
                .append(',').append(cam.getMinY()).append(',').append(cam.getMaxY())
                .append(',').append(state.getScore()).append(',').append(state.getLives());
        for (var player : roster.members()) {
            if (player.isCpuControlled() || player.getCpuController() != null) {
                throw new IllegalStateException("CPU claimed a human player at frame " + frame);
            }
            row.append(',').append(roster.controls().held().held(roster.slotOf(player)))
                    .append(',').append(player.getCentreX()).append(',').append(player.getCentreY())
                    .append(',').append(player.getXSpeed()).append(',').append(player.getYSpeed())
                    .append(',').append(player.getGSpeed()).append(',').append(player.getAngle() & 255)
                    .append(',').append(player.getGroundMode()).append(',').append(player.getRingCount())
                    .append(',').append(player.getAir() ? 'a' : 'g').append(player.getRolling() ? "r" : "")
                    .append(player.isOnObject() ? "O" : "").append(player.isControlLocked() ? "L" : "")
                    .append(player.isObjectControlled() ? "C" : "").append(player.getDead() ? "D" : "")
                    .append(player.isHurt() ? "H" : "").append(roster.returning(player) ? "B" : "")
                    .append(player.isHidden() ? "I" : "");
        }
        row.append(',').append(roster.camera().runner() + 1).append(',').append(roster.wipe())
                .append(',').append(state.getCurrentBossId()).append(',').append(state.isBossDefeatedFlag())
                .append(',').append(state.isEndOfLevelActive()).append(',').append(state.isEndOfLevelFlag());
        AbstractBossInstance boss = null;
        if (state.isBossFightActive() && level.getObjectManager() != null) {
            for (var obj : level.getObjectManager().getActiveObjects()) {
                if (obj instanceof AbstractBossInstance active && !obj.isDestroyed()) {
                    boss = active;
                    break;
                }
            }
        }
        if (boss == null) row.append(",,,,");
        else row.append(',').append(boss.getX()).append(',').append(boss.getY())
                .append(',').append(boss.hitsRemaining()).append(',').append(boss.getCollisionFlags());
        var parallax = GameServices.parallax();
        var lines = parallax.getHScroll();
        int centreLine = lines.length == 0 ? 0 : lines[lines.length / 2];
        row.append(',').append(roster.camera().x()).append(',').append(roster.camera().y())
                .append(',').append(cam.getHorizontalFocusOffset()).append(',').append(cam.getYPosBias())
                .append(',').append(cam.getFastScrollCap()).append(',').append(CameraMotionInternalAccess.forcedRecentreSerial(cam))
                .append(',').append((short) -(centreLine >> 16)).append(',').append((short) -centreLine)
                .append(',').append(parallax.getVscrollFactorFG()).append(',').append(parallax.getVscrollFactorBG())
                .append(',').append(cam.isVerticalWrapEnabled() ? cam.getVerticalWrapRange() : 0).append(',').append(cam.previewNextX());
        out.write(row.toString());
        out.newLine();
    }
}
