package com.openggf.tools;

import com.openggf.bench.SectionTimeline;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.BonusStageType;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageEntryRequest;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.sonic3k.Sonic3kLevelResourceProfile;
import com.openggf.game.soniccd.special.CdSpecialStageEntry;
import com.openggf.game.soniccd.special.CdSpecialStageProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.lwjgl.opengl.GL11.GL_RENDERER;
import static com.openggf.platform.gl.GL.glFinish;
import static org.lwjgl.opengl.GL11.glGetString;

/**
 * Frame-hitch probe over an engine-authored route movie.
 *
 * <p>Purpose: find the frames a player would feel as stutter on a real route.
 * {@link TraceBenchmarkTool} replays recorded traces, which leave their route
 * wherever the engine still diverges from the ROM; a route movie authored
 * against the engine stays on its route. This drives the movie through
 * {@link GameplayCaptureSession} (the real {@code GameLoop}, live rewind
 * recording when asked, offscreen GL rendering with a {@code glFinish}) and
 * writes one CSV row per frame: wall time, every profiler section, bytes the
 * thread allocated, garbage collections that completed and the player's zone,
 * act and position, so a spike can be placed on the route.
 *
 * <p>Inputs: {@code --route <bk2-or-input-log>} or {@code --opening --zone Z --frames N}
 * (the solo hold-Right workload used by the ART and iOS benchmark, with drawing).
 * Add {@code --jump} for the repeating jump pattern from GameplayProfileScenes.
 * Use {@code --enter SPECIAL_STAGE} or a bonus type with an opening to exercise a
 * real stage transition after one second of neutral input, as in GameplayProfileScenes.
 * Select a numbered board with {@code --special-layout 2}, {@code super-1} or
 * {@code secret}. The first stage uses the ordinary unforced entry by default.
 * Super Emerald visits start at {@code --zone 23 --act 1 --emeralds 2222222}.
 * {@code --frame-details} adds per-frame CPU time, GL counters and observable state.
 * {@code --game s1|s2|s3k|scd} (default s3k), {@code --zone}/{@code --act}
 * (zero-based boot level, default LRZ1 for cartridge games).
 * Sonic CD uses the configured disc ({@code -Dsoniccd.disc.path}), defaults to
 * Palmtree Panic 1 Present, and accepts zone initials such as {@code ppz} or a
 * stage program such as {@code R11A} that includes the act and period.
 * Other launch flags are
 * {@code --main}/{@code --sidekick} (an empty sidekick is solo),
 * {@code --width} (default 320), {@code --title-card}, {@code --intros}
 * (S3K intros on), {@code --emeralds <states>} and
 * {@code --vint-run-count N} (the authored launch state of a route),
 * {@code --setup-step} (one neutral step before the movie, as captures that
 * consume the one-shot setup pass do) and {@code --input-start N} (first movie
 * row to drive),
 * {@code --frames N} (default whole movie), {@code --rewind}, {@code --audio}
 * (presents one outer audio frame per step, as {@code GameLoop} and
 * {@link TraceBenchmarkTool} do; without it the SMPS driver never advances,
 * so an extra-life jingle never restores and queued commands drain in bursts),
 * {@code --paced} (sleep to 60 Hz so background preparers get real wall time)
 * and {@code --frame-log <csv>}. Origin: 2026-11-12 LRZ frame-budget study;
 * launch-state flags added by the 2026-11-13 all-level performance sweep
 * ({@code tools/performance/level_sweep.py}).
 */
public final class RouteFrameBudgetProbe {
    private RouteFrameBudgetProbe() {
    }

    public static void main(String[] argv) throws Exception {
        Path route = null;
        Path frameLog = null;
        String zone = null;
        int act = 0;
        int frames = -1;
        String main = "sonic";
        String sidekick = "tails";
        boolean rewind = false;
        boolean audio = false;
        boolean paced = false;
        boolean opening = false;
        boolean jump = false;
        String enter = null;
        String layout = null;
        boolean frameDetails = false;
        String game = "s3k";
        int width = 320;
        boolean titleCard = false;
        boolean intros = false;
        String emeralds = null;
        Integer vIntRunCount = null;
        boolean setupStep = false;
        int inputStart = 0;
        for (int i = 0; i < argv.length; i++) {
            switch (argv[i]) {
                case "--route" -> route = Path.of(argv[++i]);
                case "--frame-log" -> frameLog = Path.of(argv[++i]);
                case "--zone" -> zone = argv[++i];
                case "--act" -> act = Integer.parseInt(argv[++i]);
                case "--frames" -> frames = Integer.parseInt(argv[++i]);
                case "--main" -> main = argv[++i];
                case "--sidekick" -> sidekick = argv[++i];
                case "--rewind" -> rewind = true;
                case "--audio" -> audio = true;
                case "--paced" -> paced = true;
                case "--opening" -> opening = true;
                case "--jump" -> jump = true;
                case "--enter" -> enter = argv[++i];
                case "--special-layout" -> layout = argv[++i];
                case "--frame-details" -> frameDetails = true;
                case "--game" -> game = argv[++i];
                case "--width" -> width = Integer.parseInt(argv[++i]);
                case "--title-card" -> titleCard = true;
                case "--intros" -> intros = true;
                case "--emeralds" -> emeralds = argv[++i];
                case "--vint-run-count" -> vIntRunCount = Integer.parseInt(argv[++i]);
                case "--setup-step" -> setupStep = true;
                case "--input-start" -> inputStart = Integer.parseInt(argv[++i]);
                default -> throw new IllegalArgumentException("Unknown argument: " + argv[i]);
            }
        }
        if (opening == (route != null) || frameLog == null) {
            throw new IllegalArgumentException("Supply --frame-log and exactly one of --route or --opening");
        }
        if (opening && (zone == null || frames < 1 || inputStart != 0)) {
            throw new IllegalArgumentException("--opening requires --zone, a positive --frames and no input offset");
        }
        if (jump && (!opening || enter != null)) {
            throw new IllegalArgumentException("--jump requires an ordinary level opening");
        }
        if (enter != null && (!opening || frames <= 60)) {
            throw new IllegalArgumentException("--enter requires an opening longer than 60 frames");
        }
        BonusStageType bonus = enter == null || enter.equals("SPECIAL_STAGE") ? null : BonusStageType.valueOf(enter);
        GameMode target = enter == null ? null : bonus == null ? GameMode.SPECIAL_STAGE : GameMode.BONUS_STAGE;
        if (layout != null && target != GameMode.SPECIAL_STAGE) {
            throw new IllegalArgumentException("--special-layout requires --enter SPECIAL_STAGE");
        }
        var request = layout == null ? null : specialRequest(game, layout);
        var hostedModule = HostedTraceCapture.hostedModule(game);
        var hostedMedia = HostedGameMedia.of(hostedModule);
        var levelToBoot = hostedMedia == null
                ? new HostedGameMedia.Level(zone == null ? 9 : Integer.parseInt(zone), act)
                : hostedMedia.levelNamed(zone == null ? "0" : zone, act + 1);
        // Direct entry has no saved Big Ring origin, so the return flow must be
        // able to rebuild the sanctuary in place, even when the visit ends late.
        if (request != null && request.rewardKind() == EmeraldRewardKind.SUPER_EMERALD
                && !Sonic3kLevelResourceProfile.isHpzSanctuary(levelToBoot.zone(), levelToBoot.act())) {
            throw new IllegalArgumentException("Super Emerald visits require --zone 23 --act 1 (the sanctuary)");
        }
        Bk2Movie movie = opening ? null : new Bk2MovieLoader().loadMovieOrInputLog(route);
        if (frameDetails && !opening) BenchmarkFrameDetails.identifyMovie(route);
        int available = opening ? frames : Math.max(0, movie.getFrameCount() - inputStart);
        int count = frames < 0 ? available : Math.min(frames, available);
        var settings = new GameplayCaptureSession.Settings(width, main, sidekick, "off", null, null, null,
                emeralds, titleCard, false, vIntRunCount, null, false, null, false);

        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        threads.setThreadAllocatedMemoryEnabled(true);
        List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
        SectionTimeline timeline = new SectionTimeline(count);
        double[] wall = new double[count];
        double[] stepMs = new double[count];
        long[] epochMicros = new long[count];
        double[] renderMs = new double[count];
        long[] alloc = new long[count];
        long[] gcCount = new long[count];
        long[] gcMs = new long[count];
        int[][] where = new int[count][6];

        GameDataSource source = hostedMedia == null ? null : hostedMedia.openConfiguredMedia();
        BenchmarkFrameDetails details;
        try (AutoCloseable closeSource = () -> { if (source instanceof AutoCloseable owned) owned.close(); };
             var session = new GameplayCaptureSession(settings)) {
            if (opening) {
                GameServices.configuration().setSessionOverride(SonicConfiguration.REWIND_HISTORY_SECONDS, 10);
                GameServices.configuration().setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, "never");
            }
            if (intros) {
                GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            }
            if (rewind) {
                session.enableLiveRewind();
            }
            if (audio) {
                session.enableAudio();
            }
            if (source != null) {
                session.boot(source, hostedModule, levelToBoot.zone(), levelToBoot.act(), settings);
            } else {
                Path rom = TraceToolRomLocations.resolve(game, GameServices.configuration(), Path.of(""));
                if (frameDetails) BenchmarkFrameDetails.identify(rom);
                session.boot(rom, levelToBoot.zone(), levelToBoot.act(), settings, opening ? 0L : null);
            }
            if (rewind) {
                GameServices.configuration().setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
            }
            if (opening && (!GameServices.module().getGameId().code().equals(game)
                    || GameServices.level().getCurrentZone() != levelToBoot.zone()
                    || GameServices.level().getCurrentAct() != levelToBoot.act())) {
                throw new IllegalStateException("The requested game, zone and act did not boot");
            }
            if (target == GameMode.SPECIAL_STAGE && "scd".equals(game)) {
                var cd = (CdSpecialStageProvider) GameServices.module().getSpecialStageProvider();
                // Direct entry has no IPX campaign waiting for the result. The loop still runs
                // the stage and tally. Only the callback to the absent caller is disconnected.
                cd.onEnded(ignored -> { });
                if ("secret".equals(layout)) {
                    cd.prepare(CdSpecialStageEntry.secret());
                }
            }
            if (setupStep) {
                session.step(null);
                if (audio) {
                    HeadlessGameBoot.presentHeadlessOuterAudioFrame();
                }
            }
            PerformanceProfiler profiler = GameServices.profiler();
            profiler.reset();
            profiler.setEnabled(true);
            profiler.setSampleSink(timeline);
            System.out.println("OpenGL renderer: " + glGetString(GL_RENDERER));
            if (frameDetails) System.out.println("Game module: " + GameServices.module().getClass().getSimpleName());
            System.out.printf(Locale.ROOT, "Route %s: %d frames, rewind=%s audio=%s paced=%s%n",
                    opening ? (jump ? "run-jump" : "hold-right") : route.getFileName(), count, rewind, audio, paced);
            boolean entered = false;
            details = frameDetails ? new BenchmarkFrameDetails(count) : null;
            try (details) {
                for (int frame = 0; frame < count; frame++) {
                    var input = opening ? openingInput(frame, jump, target) : null;
                    long start = System.nanoTime();
                    if (details != null) details.begin(start);
                    java.time.Instant now = java.time.Instant.now();
                    epochMicros[frame] = now.getEpochSecond() * 1_000_000L + now.getNano() / 1000;
                    long allocStart = threads.getCurrentThreadAllocatedBytes();
                    long gcStart = collections(collectors, false);
                    long gcMsStart = collections(collectors, true);
                    profiler.beginFrame();
                    if (target != null && frame == 60) {
                        if (bonus != null) {
                            GameServices.level().requestBonusStageEntry(bonus);
                        } else if (request == null) {
                            session.loop().enterSpecialStage();
                        } else {
                            GameServices.level().requestSpecialStageEntry(request);
                        }
                    }
                    session.step(opening ? input : movie.getFrame(inputStart + frame));
                    long stepped = System.nanoTime();
                    if (details != null) details.stepped(stepped);
                    session.renderFrame();
                    long rendered = System.nanoTime();
                    if (details != null) details.rendered(rendered);
                    if (audio) {
                        profiler.beginSection("audio");
                        HeadlessGameBoot.presentHeadlessOuterAudioFrame();
                        profiler.endSection("audio");
                    }
                    stepMs[frame] = (stepped - start) / 1e6;
                    renderMs[frame] = (rendered - stepped) / 1e6;
                    profiler.beginSection("render.gpu_wait");
                    glFinish();
                    profiler.endSection("render.gpu_wait");
                    profiler.endFrame();
                    long end = System.nanoTime();
                    if (details != null) details.end(frame, session.loop(), end);
                    if (!entered && target != null && session.loop().getCurrentGameMode() == target) {
                        if (target == GameMode.SPECIAL_STAGE) {
                            var provider = session.loop().getActiveSpecialStageProvider();
                            checkLayout(request, provider.getCurrentStage(), session.loop().getSpecialStageRewardKind());
                        }
                        entered = true;
                    }
                    wall[frame] = (end - start) / 1e6;
                    alloc[frame] = threads.getCurrentThreadAllocatedBytes() - allocStart;
                    gcCount[frame] = collections(collectors, false) - gcStart;
                    gcMs[frame] = collections(collectors, true) - gcMsStart;
                    var level = GameServices.levelOrNull();
                    var player = session.player();
                    var camera = GameServices.camera();
                    where[frame][0] = level != null ? level.getCurrentZone() : -1;
                    where[frame][1] = level != null ? level.getCurrentAct() : -1;
                    where[frame][2] = player != null ? player.getCentreX() : -1;
                    where[frame][3] = player != null ? player.getCentreY() : -1;
                    where[frame][4] = camera.getX();
                    where[frame][5] = camera.getY();
                    if (paced) {
                        paceTo(start + 16_666_667L);
                    }
                    if (frame % 5000 == 0) {
                        System.out.printf(Locale.ROOT, "  frame %d zone %d act %d at %d,%d%n",
                                frame, where[frame][0], where[frame][1], where[frame][2], where[frame][3]);
                    }
                }
            } finally {
                profiler.setSampleSink(null);
            }
            if (target != null && !entered) throw new IllegalStateException("Never reached " + target);
        }
        if (target == GameMode.SPECIAL_STAGE) {
            System.out.println("Verified special layout: " + (layout == null ? "1" : layout));
        }
        write(frameLog, timeline, epochMicros, wall, stepMs, renderMs, alloc, gcCount, gcMs, where, details);
        if (details != null) System.out.println("Benchmark frames: " + timeline.frameCount());
        System.out.println("Wrote per-frame log -> " + frameLog.toAbsolutePath());
    }

    /** CLI numbers start at one. The provider takes a zero-based index in the chosen set. */
    static SpecialStageEntryRequest specialRequest(String game, String layout) {
        if ("scd".equals(game) && "secret".equals(layout)) {
            return new SpecialStageEntryRequest(CdSpecialStageEntry.secret().stageId(), EmeraldRewardKind.CHAOS_EMERALD);
        }
        boolean superSet = layout.startsWith("super-");
        String number = superSet ? layout.substring("super-".length()) : layout;
        // The two S3K layout banks include an eighth stage reachable from level select.
        int last = switch (game) {
            case "s1" -> 6;
            case "s3k" -> 8;
            default -> 7;
        };
        if ((superSet && !"s3k".equals(game)) || !number.matches("[1-8]") || Integer.parseInt(number) > last) {
            throw new IllegalArgumentException("Invalid special layout " + layout + " for " + game);
        }
        return new SpecialStageEntryRequest(Integer.parseInt(number) - 1,
                superSet ? EmeraldRewardKind.SUPER_EMERALD : EmeraldRewardKind.CHAOS_EMERALD);
    }

    static void checkLayout(SpecialStageEntryRequest request, int played, EmeraldRewardKind reward) {
        int expected = request == null ? 0 : request.forcedStageIndex();
        var kind = request == null ? EmeraldRewardKind.CHAOS_EMERALD : request.rewardKind();
        if (played != expected || reward != kind) {
            throw new IllegalStateException("Expected " + kind + " layout " + expected
                    + ", entered " + reward + " layout " + played);
        }
    }

    /** Fixed controller input. This never inspects the route, obstacles or player state. */
    static Bk2FrameInput openingInput(int frame, boolean jump, GameMode target) {
        int buttons = target != null && frame < 60 ? 0 : AbstractPlayableSprite.INPUT_RIGHT;
        // PlayerInputState reconstructs jump edges from the individual A/B/C
        // buttons. Supply both fields just as the movie reader does.
        boolean held = jump && (frame + 1) % 81 < 21;
        if (held) buttons |= AbstractPlayableSprite.INPUT_JUMP;
        return new Bk2FrameInput(frame, buttons, held ? InputActionMasks.ACTION_A : 0, false, "");
    }

    private static long collections(List<GarbageCollectorMXBean> collectors, boolean time) {
        long total = 0;
        for (var collector : collectors) {
            total += Math.max(0, time ? collector.getCollectionTime() : collector.getCollectionCount());
        }
        return total;
    }

    private static void paceTo(long deadline) {
        long now;
        while ((now = System.nanoTime()) < deadline) {
            if (deadline - now > 2_000_000L) {
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            } else {
                Thread.onSpinWait();
            }
        }
    }

    private static void write(Path path, SectionTimeline timeline, long[] epochMicros, double[] wall, double[] stepMs,
                              double[] renderMs, long[] alloc,
                              long[] gcCount, long[] gcMs, int[][] where, BenchmarkFrameDetails details) throws java.io.IOException {
        List<String> sections = timeline.sectionNames();
        StringBuilder out = new StringBuilder("frame,epoch_us,wall_ms,step_ms,render_ms,alloc_kb,gc_count,gc_ms,zone,act,"
                + "player_x,player_y,camera_x,camera_y");
        if (details != null) out.append(BenchmarkFrameDetails.HEADER);
        for (String section : sections) {
            out.append(',').append(section.replace(',', '_'));
        }
        out.append('\n');
        for (int i = 0; i < timeline.frameCount(); i++) {
            out.append(String.format(Locale.ROOT, "%d,%d,%.3f,%.3f,%.3f,%.1f,%d,%d", i, epochMicros[i], wall[i], stepMs[i],
                    renderMs[i], alloc[i] / 1024.0,
                    gcCount[i], gcMs[i]));
            for (int value : where[i]) {
                out.append(',').append(value);
            }
            if (details != null) details.appendRow(out, i);
            for (String section : sections) {
                out.append(',').append(String.format(Locale.ROOT, "%.3f", timeline.rawSection(section)[i] / 1e6));
            }
            out.append('\n');
        }
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        Files.writeString(path, out.toString());
    }
}
