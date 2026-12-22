package com.openggf.stageplay.runtime;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayStore;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.tools.StageplayScriptCompiler;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Stageplay facing prevalence probe. For every shot of the given scenes it runs the production
 * capture path (StageplayResources.resolveFrame and drawLiveWorld) headlessly and, for each Live
 * player and frame, decides the authored intent: the shot-entry key facing, then the travel
 * direction of a move from its start (a reversal only when the mark is left more than 24 pixels
 * behind, or on an OVERSHOOT return), then FACE_LEFT/FACE_RIGHT once they finish; hurt frames are
 * exempt. For the first 240 frames of a shot the facing is proved in pixels: the drawn frame is
 * compared with the same frame redrawn with the player's render flip forced to the intent, and a
 * redraw with the inverse flip proves the detector can see a wrong-facing picture (frames where it
 * cannot are marked '?'). Later frames use the published render flip.
 * Outputs in -Dprobe.out: prevalence.tsv (one row per shot and player: wrong frames, wrong frames
 * while standing still on the ground, longest runs, first wrong and first fixed frame, run-length
 * sequence where l/r are correct and L/R are wrongly drawn left/right), trace.csv (per-frame
 * native state and kernel input) and PNG stills of each shot's first frame and the first wrong frames.
 * Inputs: -Dprobe.out=DIR, -Dprobe.scenes=comma list of .stageplay/.screenplay.json paths, ROMs;
 * optional -Dprobe.stills=scene-file-name@frame,... saves the drawn picture at those scene frames.
 * Origin: Stageplay settle-facing fix (bugfix/ai-stageplay-facing-startup), 21 December 2026.
 */
class ProbeStageplayFacingPrevalence {
    static final int WINDOW = 240;
    /** Optional -Dprobe.stills=scene-file-name@frame,...: also saves the drawn picture at those frames. */
    static final Set<String> STILLS = new HashSet<>(Arrays.asList(System.getProperty("probe.stills", "").split(",")));
    static final StringBuilder TRACE = new StringBuilder("scene,shot,f,actor,drawn,status,x,xs,gs,air,anim,goal,command,held,pstatus\n");

    @Test
    void measure() throws Exception {
        String outProp = System.getProperty("probe.out");
        org.junit.jupiter.api.Assumptions.assumeTrue(outProp != null, "probe only");
        Path out = Path.of(outProp);
        Files.createDirectories(out);
        var report = new StringBuilder("scene\tshot\tstartFrame\tactor\tmode\tanchor\tfirstVisible\twrongFrames\twrongStanding\tlongestStandingRun\twrongRuns\tlongestRun\tfirstWrong\tfirstFix\tdrawnSeq\n");
        for (String scene : System.getProperty("probe.scenes").split(",")) {
            Path path = Path.of(scene.trim());
            StageplayDocument document = path.toString().endsWith(".json")
                    ? StageplayScriptCompiler.compile(Files.readAllBytes(path))
                    : StageplayStore.read(path);
            try {
                measureScene(path, document, out, report);
            } catch (Throwable t) {
                report.append(path.getFileName()).append("\tERROR\t").append(t).append('\n');
                t.printStackTrace();
            }
            Files.writeString(out.resolve("prevalence.tsv"), report);
            Files.writeString(out.resolve("trace.csv"), TRACE);
        }
        System.out.println(report);
    }

    private static void measureScene(Path path, StageplayDocument document, Path out, StringBuilder report) throws Exception {
        var config = GameServices.configuration();
        Map<String, SonicConfiguration> keys = Map.of("sonic1.rom.path", SonicConfiguration.SONIC_1_ROM,
                "sonic2.rom.path", SonicConfiguration.SONIC_2_ROM, "s3k.rom.path", SonicConfiguration.SONIC_3K_ROM,
                "soniccd.disc.path", SonicConfiguration.SONIC_CD_DISC);
        for (var e : keys.entrySet()) {
            String v = System.getProperty(e.getKey());
            if (v != null && !v.isBlank()) config.setSessionOverride(e.getValue(), Path.of(v).toAbsolutePath().toString());
        }
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        String game = document.set().gameId();
        int w = document.width(), h = document.height();
        try (var library = StageplayRomTransport.openLibrary(StageplayRomTransport.configured(
                StageplayRomTransport.requiredGames(document), GameServices.rom()), game);
             var boot = new HeadlessGameBoot(w, h, w, h, 320, 224)) {
            boot.setBootToTitle(true);
            var source = library.source(game);
            if (source.rom().isPresent())
                boot.boot(com.openggf.data.RomByteReader.fromRom(source.rom().orElseThrow()), "facing probe " + game,
                        document.set().zone(), document.set().act());
            else boot.boot(source, library.module(game), document.set().zone(), document.set().act());
            try (var resources = new StageplayResources(library, false);
                 var grabber = new GlReadPixelsGrabber(w, h)) {
                resources.setProjectRoot(path.toAbsolutePath().getParent());
                resources.validate(document);
                var world = StageplayLiveWorld.adoptOffline(library, com.openggf.game.session.SessionManager.getCurrentGameplayMode());
                resources.setLiveWorld(world);
                List<Integer> starts = new ArrayList<>(List.of(0));
                for (var c : document.sceneChanges()) if (c.frame() > 0) starts.add(c.frame());
                Collections.sort(starts);
                for (int s = 0; s < starts.size(); s++) {
                    int start = starts.get(s);
                    int end = s + 1 < starts.size() ? starts.get(s + 1) : document.durationFrames();
                    measureShot(path, document, resources, world, grabber, start, end, s, out, report);
                }
            }
        }
    }

    record Row(String actor, String mode, boolean anchorLeft, List<Character> drawn, List<Boolean> standing, int[] firstVisible) { }

    /** The authored intent: anchor facing, then toward an active move goal, then FACE_* commands. */
    private static Boolean intent(StageplayLiveWorld world, Object performer, AbstractPlayableSprite sprite, Boolean previous) throws Exception {
        if (sprite.isHurt() || sprite.getDead()) return null;
        var goal = (StageplayDocument.PuppetCommand) field(performer, "goal");
        var command = (StageplayDocument.PuppetCommand) field(performer, "command");
        if (command != null && command.kind() == StageplayDocument.PuppetCommandKind.FACE_LEFT && goal == null && command != LAST_FACE.get(performer)) {
            LAST_FACE.put(performer, command); return true; }
        if (command != null && command.kind() == StageplayDocument.PuppetCommandKind.FACE_RIGHT && goal == null && command != LAST_FACE.get(performer)) {
            LAST_FACE.put(performer, command); return false; }
        if (goal != null) {
            var kind = goal.kind();
            double tx;
            if (kind == StageplayDocument.PuppetCommandKind.SPINDASH) tx = goal.x();
            else if (kind == StageplayDocument.PuppetCommandKind.MOVE_TO || kind == StageplayDocument.PuppetCommandKind.FLY_TO
                    || kind == StageplayDocument.PuppetCommandKind.GLIDE_TO) {
                var m = StageplayLiveWorld.class.getDeclaredMethod("target", performer.getClass(), StageplayDocument.PuppetCommand.class);
                m.setAccessible(true);
                tx = ((double[]) m.invoke(world, performer, goal))[0];
                if (goal.motion().endingAction() == StageplayDocument.EndingAction.OVERSHOOT && !(boolean) field(performer, "routeReturning"))
                    tx += (int) field(performer, "routeApproach") * 24;
            } else return previous;
            double dx = tx - sprite.getCentreX();
            // A move faces its travel direction from its start; overrunning the mark keeps that
            // facing, and only a mark left well behind (beyond the 24-pixel overshoot band) is a reversal.
            if (LAST_GOAL.get(performer) != goal) { LAST_GOAL.put(performer, goal); if (Math.abs(dx) > 6) return dx < 0; return previous; }
            if (goal.motion().endingAction() == StageplayDocument.EndingAction.OVERSHOOT && (boolean) field(performer, "routeReturning")
                    && Math.abs(dx) > 6) return dx < 0;
            if (previous != null && dx * (previous ? -1 : 1) < -24) return dx < 0;
        }
        return previous;
    }
    static final Map<Object, Object> LAST_FACE = new IdentityHashMap<>();
    static final Map<Object, Object> LAST_GOAL = new IdentityHashMap<>();

    private static void measureShot(Path path, StageplayDocument document, StageplayResources resources,
                                    StageplayLiveWorld world, GlReadPixelsGrabber grabber, int start, int end, int shotIndex,
                                    Path out, StringBuilder report) throws Exception {
        String sceneName = path.getFileName().toString();
        String shotName = "shot" + shotIndex;
        var rows = new LinkedHashMap<String, Row>();
        var intended = new HashMap<String, Boolean>();
        for (int frame = start; frame < end; frame++) {
            var actual = resources.resolveFrame(document, StageplayTimeline.sample(document, frame));
            boolean pixels = frame - start < WINDOW;
            byte[] drawn = pixels ? draw(resources, actual, grabber) : null;
            if (STILLS.contains(sceneName + "@" + frame))
                savePng(drawn != null ? drawn : draw(resources, actual, grabber), document.width(), document.height(),
                        out.resolve(sceneName + ".still-f" + frame + ".png"));
            if (frame == start) savePng(drawn, document.width(), document.height(),
                    out.resolve(sceneName + "." + shotIndex + "." + shotName + ".first.png"));
            for (Object performer : performers(world)) {
                var actor = (StageplayDocument.Actor) field(performer, "actor");
                var anchor = (StageplayDocument.ActorKey) field(performer, "anchor");
                var sprite = (AbstractPlayableSprite) field(performer, "sprite");
                boolean posed = (boolean) field(performer, "posed");
                boolean anchorLeft = anchor.facing() == StageplayDocument.Facing.LEFT;
                var row = rows.computeIfAbsent(actor.id(), id -> new Row(id, posed ? "POSED" : "LIVE", anchorLeft,
                        new ArrayList<>(), new ArrayList<>(), new int[]{-1}));
                if (!intended.containsKey(actor.id())) intended.put(actor.id(), anchorLeft);
                row.standing().add(!sprite.getAir() && sprite.getGSpeed() == 0);
                if (posed || sprite.isHidden()) { row.drawn().add('-'); continue; }
                Boolean want = intent(world, performer, sprite, intended.get(actor.id()));
                if (want == null) { intended.put(actor.id(), sprite.getDirection() == Direction.LEFT); row.drawn().add('h'); continue; }
                intended.put(actor.id(), want);
                char d;
                if (pixels) {
                    boolean hflip = sprite.getRenderHFlip(), vflip = sprite.getRenderVFlip();
                    sprite.setRenderFlips(want, vflip);
                    byte[] forced = draw(resources, actual, grabber);
                    int diff = differences(drawn, forced);
                    sprite.setRenderFlips(!want, vflip);
                    int breakDiff = differences(forced, draw(resources, actual, grabber));
                    sprite.setRenderFlips(hflip, vflip);
                    boolean on = breakDiff > 0;
                    if (on && row.firstVisible()[0] < 0) row.firstVisible()[0] = frame - start;
                    d = !on ? '?' : diff > 0 ? (want ? 'R' : 'L') : (want ? 'l' : 'r');
                    if (diff > 0 && on && row.drawn().stream().filter(c -> c == 'L' || c == 'R').count() < 2) {
                        savePng(drawn, document.width(), document.height(),
                            out.resolve(sceneName + "." + shotIndex + "." + actor.id() + ".wrong-f" + (frame - start) + ".png"));
                        savePng(forced, document.width(), document.height(),
                            out.resolve(sceneName + "." + shotIndex + "." + actor.id() + ".intended-f" + (frame - start) + ".png"));
                    }
                } else {
                    // Beyond the pixel window: the render flip the pixel window proved is the drawn facing.
                    boolean left = sprite.getRenderHFlip();
                    d = left == want ? (want ? 'l' : 'r') : (want ? 'R' : 'L');
                }
                row.drawn().add(d);
                var goal = (StageplayDocument.PuppetCommand) field(performer, "goal");
                var command = (StageplayDocument.PuppetCommand) field(performer, "command");
                TRACE.append(sceneName).append(',').append(shotIndex).append(',').append(frame - start).append(',').append(actor.id())
                        .append(',').append(d).append(',').append(sprite.getDirection() == Direction.LEFT ? 'L' : 'R')
                        .append(',').append(sprite.getCentreX()).append(',').append(sprite.getXSpeed()).append(',').append(sprite.getGSpeed())
                        .append(',').append(sprite.getAir()).append(',').append(sprite.getAnimationId())
                        .append(',').append(goal == null ? "" : goal.kind()).append(',').append(command == null ? "" : command.kind())
                        .append(',').append(field(performer, "previousHeld")).append(',').append(field(performer, "status")).append('\n');
            }
        }
        for (var row : rows.values()) {
            int wrong = 0, runs = 0, longest = 0, current = 0, firstWrong = -1, firstFix = -1;
            // Standing wrong: drawn against the intent while at rest on the ground, the owner-visible
            // symptom (an actor settles facing the wrong way). Wrong frames in motion include the
            // native air-control turn during an airborne brake.
            int standingWrong = 0, standingRun = 0, standingLongest = 0;
            for (int i = 0; i < row.drawn().size(); i++) {
                char c = row.drawn().get(i);
                boolean isWrong = c == 'L' || c == 'R';
                if (isWrong && row.standing().get(i)) { standingWrong++; standingLongest = Math.max(standingLongest, ++standingRun); }
                else standingRun = 0;
                if (isWrong) { wrong++; if (current++ == 0) runs++; if (firstWrong < 0) firstWrong = i; longest = Math.max(longest, current); }
                else { if (current > 0 && firstFix < 0) firstFix = i; current = 0; }
            }
            report.append(sceneName).append('\t').append(shotName).append('\t').append(start).append('\t')
                    .append(row.actor()).append('\t').append(row.mode()).append('\t').append(row.anchorLeft() ? "LEFT" : "RIGHT")
                    .append('\t').append(row.firstVisible()[0]).append('\t').append(wrong).append('\t').append(standingWrong)
                    .append('\t').append(standingLongest).append('\t').append(runs)
                    .append('\t').append(longest).append('\t').append(firstWrong).append('\t').append(firstFix)
                    .append('\t').append(compress(row.drawn())).append('\n');
        }
    }

    private static String compress(List<Character> seq) {
        var b = new StringBuilder();
        for (int i = 0; i < seq.size();) {
            int j = i; while (j < seq.size() && seq.get(j).equals(seq.get(i))) j++;
            b.append(seq.get(i)).append(j - i).append(' ');
            i = j;
        }
        return b.toString().trim();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> performers(StageplayLiveWorld world) throws Exception {
        Field f = StageplayLiveWorld.class.getDeclaredField("cast");
        f.setAccessible(true);
        return (List<Object>) f.get(world);
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static byte[] draw(StageplayResources resources, StageplayTimeline.Frame frame, GlReadPixelsGrabber grabber) {
        org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT | org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
        resources.drawLiveWorld(frame);
        return grabber.grab().clone();
    }

    private static int differences(byte[] a, byte[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i += 4)
            if (a[i] != b[i] || a[i + 1] != b[i + 1] || a[i + 2] != b[i + 2]) n++;
        return n;
    }

    private static void savePng(byte[] rgba, int w, int h, Path file) throws Exception {
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = ((h - 1 - y) * w + x) * 4;
            image.setRGB(x, y, (rgba[i] & 255) << 16 | (rgba[i + 1] & 255) << 8 | rgba[i + 2] & 255);
        }
        ImageIO.write(image, "png", file.toFile());
    }
}
