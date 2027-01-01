package com.openggf.game.coop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.configuration.FrameRateResolver;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.CoopLocalInput;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.recording.HostedMediaIdentity;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.mods.run.DeterminismFingerprint;
import com.openggf.route.InputTape;
import com.openggf.route.RomIdentity;
import com.openggf.route.RouteFiles;
import com.openggf.serialization.EngineMappers;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.trace.TraceCharacterState;
import com.openggf.version.AppVersion;

import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** #1750. A cold game and a controller tape. No state, clocks or timing come from the recording. */
final class OnlineAct implements AutoCloseable {
    enum Route {
        GHZ("sonic1.rom.path", "s1/ghz1_fullrun/ghz1_fullrun.bk2", 840, false),
        EHZ("sonic2.rom.path", null, 1261, true),
        AIZ("s3k.rom.path", "s3k/aiz1_to_hcz_fullrun/s3-aiz1-2-sonictails.bk2", 800, true),
        PPZ("soniccd.disc.path", "scd/runs/act-clear/act-clear.bk2", 2388, false);

        final String media;
        final String movie;
        final int first;
        final boolean team;

        Route(String media, String movie, int first, boolean team) {
            this.media = media;
            this.movie = movie;
            this.first = first;
            this.team = team;
        }
    }

    record Point(CompositeSnapshot game, GameplayCaptureSession.HostState host, CoopRoster.Controls pads,
                 int tick) { }

    private static final ObjectMapper JSON = EngineMappers.json();
    private final MessageDigest hash = MessageDigest.getInstance("SHA-256");
    final Route route;
    final GameplayCaptureSession game;
    private final CdDiscDataSource disc;
    private final Bk2Movie movie;
    private final InputTape hill;
    final CoopRoster roster;
    private int next;
    private int tick;

    // Zero selects the ordinary campaign team.
    OnlineAct(Route route, int seats) throws Exception {
        this.route = route;
        next = route.first;
        movie = route.movie == null ? null : new Bk2MovieLoader().load(Path.of("src/test/resources/traces", route.movie));
        // Take only the buttons from the route. Both JVMs boot an ordinary campaign.
        hill = route != Route.EHZ ? null : RouteFiles.read(Path.of(
                "src/test/resources/routes/s2/competition/ehz1-p1-finish-prefix.route.json")).tape();
        var media = Path.of(System.getProperty(route.media));
        var partner = route.team ? CharacterKey.TAILS : CharacterKey.SONIC;
        var others = switch (seats) {
            case 0 -> route.team ? List.of(partner) : List.<CharacterKey>of();
            case 2 -> List.of(partner);
            case 4 -> List.of(partner, CharacterKey.SONIC, partner);
            default -> throw new IllegalArgumentException();
        };
        String codes = String.join(",", others.stream().map(CharacterKey::persisted).toList());
        var settings = new GameplayCaptureSession.Settings(320, "sonic", codes,
                "off", null, null, null);
        disc = route == Route.PPZ ? CdDiscDataSource.open(media) : null;
        game = new GameplayCaptureSession(settings);
        if (seats > 1) {
            var launch = new CoopLaunch(new GameplayLaunchTeam(CharacterKey.SONIC, others), CoopLaunch.CameraRule.PACE);
            game.decorateModule(launch::decorate);
        }
        GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
        GameServices.configuration().setSessionOverride(SonicConfiguration.REGION, "NTSC");
        if (disc == null) game.boot(media, 0, 0, settings);
        else game.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A),
                SonicCdZoneRegistry.actIndex(CdStagePayload.R11A), settings);
        roster = CoopRoster.from(GameServices.level().getWorldSession());
        if (seats > 1 && (roster == null || roster.members().size() != seats
                || roster.members().stream().anyMatch(AbstractPlayableSprite::isCpuControlled))) {
            throw new IllegalStateException("Expected " + seats + " human players");
        }
        if (!game.usesNullAudioBackend()) throw new IllegalStateException("Expected no-device audio");
    }

    // The test runs the same stock code at both ends. Production also needs a clean build and a
    // complete effective rules and donor manifest. Never exchange paths or the media itself.
    byte[] launch() throws IOException {
        String id = GameServices.module().getGameCode();
        var media = disc == null ? RomIdentity.ofFile(id, Path.of(System.getProperty(route.media)))
                : HostedMediaIdentity.ofContentIdentity(id, disc.identity());
        var config = GameServices.configuration();
        return hash.digest(JSON.writeValueAsBytes(new Object[]{"coop-probe/1", route, media,
                AppVersion.engineBuild().exactName(), DeterminismFingerprint.thisBuild(),
                GameServices.camera().getWidth(), FrameRateResolver.simulation(config),
                config.getString(SonicConfiguration.REGION), roster == null ? null : roster.seats(), route.team}));
    }

    int nextPad() {
        // The AIZ tape starts with title navigation. Start the first walking input on release.
        if (route == Route.AIZ && next == 1939 && !GameServices.camera().isLevelStarted()) return 0;
        if (hill != null) {
            int row = next++;
            return row < hill.size() ? buttons(hill.row(row).toEngine(row)) : 8;
        }
        if (route == Route.PPZ && next >= route.first + 2950) return 8 | ((next++ - route.first) % 61 < 16 ? 16 : 0);
        if (next >= movie.getFrameCount()) throw new AssertionError("Tape exhausted " + here());
        return buttons(movie.getFrame(next++));
    }

    private static int buttons(Bk2FrameInput input) {
        return CoopInputFrame.encode(RecordedInputSnapshots.fromBk2(input, null).player1());
    }

    void step(CoopInputFrame input) {
        if (roster == null) {
            var a = input.input(0, CoopInputFrame.NEUTRAL);
            var b = input.input(1, CoopInputFrame.NEUTRAL);
            game.step(new Bk2FrameInput(tick++, a.heldMask(), a.actionHeldMask(), a.startHeld(),
                    b.heldMask(), b.actionHeldMask(), b.startHeld(), ""));
            GameServices.graphics().runPendingRenderThreadTasks();
            return;
        }
        long before = roster.controls().tick();
        for (int pass = 0; pass < 2000; pass++) {
            // A setup pass must not consume a pad edge. Use the world's actual admission clock.
            CoopLocalInput.withFrame(game.loop().getInputHandler(), input, game.loop()::step);
            GameServices.graphics().runPendingRenderThreadTasks();
            if (roster.controls().tick() == before + 1 || finished()) {
                tick++;
                return;
            }
            if (roster.controls().tick() != before) break;
        }
        throw new AssertionError("Admission stopped or reset " + here());
    }

    Point capture() {
        return new Point(SessionManager.getCurrentGameplayMode().getRewindRegistry().capture(),
                game.captureHostState(), roster == null ? null : roster.controls(), tick);
    }

    void restore(Point saved) {
        SessionManager.getCurrentGameplayMode().getRewindRegistry().restore(saved.game());
        game.restoreHostState(saved.host());
        tick = saved.tick();
        if (roster != null && !saved.pads().equals(roster.controls())) throw new AssertionError("Pad history lost on restore");
    }

    boolean finished() {
        return route == Route.AIZ ? GameServices.level().getCurrentAct() == 1
                : GameServices.gameState().isActCompletionSignalActive();
    }

    String here() {
        return route + " tick=" + tick + " next=" + next + " mode="
                + game.loop().getCurrentGameMode() + " p1=" + game.player().getCentreX() + ","
                + game.player().getCentreY() + " rings=" + game.player().getRingCount()
                + " dead=" + game.player().getDead() + " objects="
                + GameServices.level().getObjectManager().getActiveObjectSlotCount();
    }

    // Only plain value records have portable equality. Object storage order and live references don't.
    byte[] state() throws IOException { return digest(observation()); }

    byte[] digest(byte[] observation) { return hash.digest(observation); }

    byte[] observation() throws IOException {
        var level = GameServices.level();
        var hud = level.getLevelGamestate();
        var objects = level.getObjectManager();
        var active = new ArrayList<String>();
        for (var o : objects.getActiveObjects()) {
            int slot = o instanceof AbstractObjectInstance body ? body.getSlotIndex() : -1;
            // Some runtime-only effects have no placement. ObjectInstance's default X/Y need one.
            String position = o.getSpawn() == null ? "-" : o.getX() + "/" + o.getY();
            active.add(slot + "/" + o.getClass().getName() + "/" + position
                    + "/" + o.isDestroyed() + "/" + o.getPreUpdateCollisionFlags());
        }
        active.sort(null);
        var players = new ArrayList<Object>();
        if (roster == null) {
            players.add(player(game.player()));
            for (var p : GameServices.sprites().getRegisteredSidekicks()) players.add(player(p));
        } else {
            for (var p : roster.members()) players.add(player(p));
        }
        return JSON.writeValueAsBytes(new Object[]{
                tick, roster == null ? null : roster.controls(), roster == null ? null : roster.captureRings(),
                roster == null ? null : roster.camera().capture(), roster == null ? null : roster.returns().capture(),
                game.loop().getCurrentGameMode(), level.getCurrentZone(), level.getCurrentAct(),
                level.getFrameCounter(), objects.getFrameCounter(), objects.getVblaCounter(), GameServices.rng().getSeed(),
                hud.getTimerFrames(), hud.isTimerPaused(), hud.getRings(), hud.getRingExtraLifeFlags(),
                GameServices.gameState().capture(), finished(), GameServices.camera().capture(),
                players, active, level.getRingManager() == null ? null : level.getRingManager().capture()});
    }

    private static Object player(AbstractPlayableSprite p) {
        return List.of(p.getCode(), TraceCharacterState.fromSprite(p), p.getLogicalInputState(),
                p.getRingCount(), p.getInvulnerableFrames(), p.hasShield(), p.getDead(), p.isCpuControlled());
    }

    @Override public void close() throws IOException {
        try (disc; game) { }
    }
}
