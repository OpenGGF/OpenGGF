package com.openggf.game.coop;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.trace.TraceCharacterState;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * #1750. Standalone solo reproducers, also runnable on develop without any co-op code.
 * Explicit opt-in only. Raw registry restore inside a pending fade is deliberate for diagnosis.
 * Normal live rewind must reject it. Compare immediate reads and replay with the same inputs.
 */
class OnlineRewindWindowProbe {
    enum Case {
        FADE("sonic2.rom.path", "fademanager", 301),
        FLAME("sonic2.rom.path", "object-manager", 1241),
        AIZ("s3k.rom.path", "object-manager", 2736),
        CD("soniccd.disc.path", "soniccd-subcpu-audio", 244);

        final String media, key;
        final int start;

        Case(String media, String key, int start) {
            this.media = media;
            this.key = key;
            this.start = start;
        }
    }

    @ParameterizedTest
    @EnumSource(Case.class)
    void compare(Case example) throws Exception {
        var media = Path.of(System.getProperty(example.media));
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var disc = example == Case.CD ? CdDiscDataSource.open(media) : null;
             var game = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            GameServices.configuration().setSessionOverride(SonicConfiguration.REGION, "NTSC");
            if (disc == null) game.boot(media, 0, 0, settings);
            else game.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R11A), settings);
            assertTrue(game.usesNullAudioBackend());
            assertTrue(GameServices.sprites().getRegisteredSidekicks().isEmpty(), "Expected one player");
            run(game, example);
        }
    }

    private static void run(GameplayCaptureSession game, Case example) throws Exception {
        var traces = Path.of("src/test/resources/traces");
        var movie = switch (example) {
            case AIZ -> new Bk2MovieLoader().load(traces.resolve("s3k/aiz1_to_hcz_fullrun/s3-aiz1-2-sonictails.bk2"));
            case CD -> new Bk2MovieLoader().load(traces.resolve("scd/runs/act-clear/act-clear.bk2"));
            default -> null;
        };
        int next = example == Case.AIZ ? 1939 : 2388;
        int start = example.start;
        for (int i = 0; i < start; i++) {
            var row = switch (example) {
                case AIZ -> GameServices.camera().isLevelStarted() ? movie.getFrame(next++) : pad(i, 0);
                case CD -> movie.getFrame(next++);
                case FLAME -> pad(i - 60, 70);
                case FADE -> pad(i, 43);
            };
            step(game, row);
        }

        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var floor = registry.capture();
        var host = game.captureHostState();
        String key = example.key;
        boolean stable = RewindSnapshotDiff.keyEquals(key, floor.get(key), registry.capture().get(key));
        boolean pending = GameServices.fade().hasPendingCompletion();
        if (example == Case.FADE) assertTrue(pending, "Missed the pending fade");
        if (example == Case.FLAME) assertTrue(hasFlameOverExplosion((ObjectManagerSnapshot) floor.get(key)),
                "Missed the live flame and replacement explosion");
        var tape = new Bk2FrameInput[4];
        var observations = new ArrayList<List<?>>();
        var originals = new Object[4];
        // The later attack loads shield art. Four steps alone fail to expose its effect on restore.
        for (int i = 0; i < (example == Case.AIZ ? 8 : 4); i++) {
            var row = switch (example) {
                case FADE -> pad(start + i, 43);
                case FLAME -> pad(start + i - 60, 70);
                default -> movie.getFrame(next++);
            };
            step(game, row);
            if (i < 4) {
                tape[i] = row;
                observations.add(observe(game));
                originals[i] = registry.capture().get(key);
            }
        }
        registry.restore(floor);
        game.restoreHostState(host);
        System.out.printf("DIFF %s start=%d stable=%s pendingFade=%s immediate=%s%n", example, start,
                stable, pending, diff(key, floor.get(key), registry.capture().get(key)));
        for (int i = 0; i < tape.length; i++) {
            step(game, tape[i]);
            System.out.printf("DIFF %s tick=%d playerAndCameraMatch=%s key=%s%n", example, start + i + 1,
                    observations.get(i).equals(observe(game)), diff(key, originals[i], registry.capture().get(key)));
        }
    }

    private static Bk2FrameInput pad(int tick, int period) {
        boolean moving = period > 0 && tick >= 0;
        return new Bk2FrameInput(Math.max(0, tick), moving ? AbstractPlayableSprite.INPUT_RIGHT : 0,
                moving && tick % period < 16 ? InputActionMasks.ACTION_B : 0, false, "");
    }

    private static void step(GameplayCaptureSession game, Bk2FrameInput input) {
        game.step(input);
        GameServices.graphics().runPendingRenderThreadTasks();
    }

    private static List<?> observe(GameplayCaptureSession game) {
        return List.of(TraceCharacterState.fromSprite(game.player()), game.player().getRingCount(),
                GameServices.camera().capture(), GameServices.rng().getSeed());
    }

    private static boolean hasFlameOverExplosion(ObjectManagerSnapshot snapshot) {
        for (var child : snapshot.dynamicObjects()) {
            if (child.state().objectSubclassExtra() instanceof PerObjectRewindSnapshot.BuzzerFlameRewindExtra flame
                    && snapshot.dynamicObjects().stream().anyMatch(e -> e.slotIndex() == flame.parentSlotIndex()
                    && e.className().endsWith(".ExplosionObjectInstance"))) {
                System.out.printf("AT flame slot=%d x=%d y=%d explosionSlot=%d%n", child.slotIndex(),
                        flame.currentX(), flame.currentY(), flame.parentSlotIndex());
                return true;
            }
        }
        return false;
    }

    private static String diff(String key, Object expected, Object actual) {
        var differences = RewindSnapshotDiff.diffKey(key, expected, actual);
        if (differences.isEmpty()) return "match";
        String first = differences.getFirst();
        if (expected instanceof ObjectManagerSnapshot objects) {
            for (var entry : objects.dynamicObjects()) {
                if (entry.className().endsWith("$BuzzerFlameChild") && actual instanceof ObjectManagerSnapshot after
                        && after.dynamicObjects().stream().noneMatch(o -> entry.className().equals(o.className())
                        && entry.slotIndex() == o.slotIndex())) {
                    return "missing " + entry.className() + " in slot " + entry.slotIndex() + ", " + first;
                }
                if (first.contains(".dynamic[" + entry.slotIndex() + "]")) {
                    first = entry.className() + " " + first;
                    break;
                }
            }
        }
        return first.substring(0, Math.min(first.length(), 320));
    }
}
