package openggf.racing.server.verifier;

import com.openggf.capture.CaptureException;
import com.openggf.capture.CapturedFrame;
import com.openggf.capture.FfmpegEncoder;
import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.game.GameServices;
import com.openggf.game.arena.HostedArenaSession;
import com.openggf.game.arena.RaceSwapRuntime;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.level.LevelManager.LevelRenderOptions;
import com.openggf.tools.HeadlessGameBoot;
import openggf.racing.server.master.VerificationJobQueue.SwapReceipt;
import openggf.timeattack.AttemptInputRecording;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Draws the same steps as a verifier and publishes a movie only if the replay still agrees. */
final class ReplayVideo implements AttemptReplayHarness.Presentation {
    private static final int WIDTH = 320, HEIGHT = 224;
    private final GlReadPixelsGrabber pixels;
    private final FfmpegEncoder encoder;
    private int frame;

    private ReplayVideo(GlReadPixelsGrabber pixels, FfmpegEncoder encoder) {
        this.pixels = pixels;
        this.encoder = encoder;
    }

    static void render(Path video, AttemptInputRecording input, Path rom, List<SwapReceipt> receipts,
                       AttemptReplayHarness.Result reference) throws IOException {
        var encoder = new FfmpegEncoder("ffmpeg", 3);
        encoder.setCommandOverrides("""
                -y -hide_banner -loglevel error -f rawvideo -pixel_format rgba
                -video_size {width}x{height} -framerate {fps} -i pipe:0
                -vf vflip,scale={scaledWidth}:{scaledHeight}:flags=neighbor -an
                -c:v libx264 -threads 3 -preset veryfast -crf 18 -pix_fmt yuv420p
                -movflags +faststart -f mp4 "{videoOut}"
                """, "");
        Path staged = Files.createTempFile(video.toAbsolutePath().getParent(), ".replay-", ".mp4");
        try {
            try (var boot = new HeadlessGameBoot(WIDTH, HEIGHT);
                 var pixels = new GlReadPixelsGrabber(WIDTH, HEIGHT)) {
                encoder.open(staged, WIDTH, HEIGHT, 60, 0);
                var output = new ReplayVideo(pixels, encoder);
                var rendered = AttemptReplayHarness.replay(input, rom, ignored -> { }, receipts, output);
                if (!rendered.equals(reference) || output.frame != reference.framesSimulated()) {
                    throw new IOException("rendered replay differs from verifier replay");
                }
                encoder.finish();
            }
            Files.move(staged, video);
        } catch (CaptureException failure) {
            throw new IOException("video encoding failed", failure);
        } finally {
            encoder.abort();
            Files.deleteIfExists(staged);
        }
    }

    @Override public void draw(HostedArenaSession arena) throws IOException {
        drawScene(arena);
        try {
            encoder.encode(new CapturedFrame(pixels.grab(), WIDTH, HEIGHT, new short[0], 0, frame++));
        } catch (CaptureException failure) {
            throw new IOException("cannot encode frame", failure);
        }
    }

    static void drawScene(HostedArenaSession arena) {
        var graphics = GameServices.graphics();
        GL11.glViewport(0, 0, WIDTH, HEIGHT);
        graphics.setViewport(0, 0, WIDTH, HEIGHT);
        graphics.runPendingRenderThreadTasks();
        var mode = SessionManager.getCurrentGameplayMode();
        var swaps = arena == null ? RaceSwapRuntime.applier(mode.getWorldSession().getGameModule())
                : arena.raceSwaps();
        // Keep the same visual cue as a live race when the host moves the player.
        if (swaps != null && mode.getRunPolicy().swapEnabled()) {
            swaps.draw(mode, graphics, () -> drawWorld(arena, graphics));
        } else {
            drawWorld(arena, graphics);
        }
    }

    private static void drawWorld(HostedArenaSession arena, GraphicsManager graphics) {
        if (arena == null) {
            var level = GameServices.level();
            level.setClearColor();
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            level.drawWithRenderOptions(GameServices.sprites(), LevelRenderOptions.gameplay());
            GraphicsSceneInternalAccess.flushHostScene(graphics);
        } else {
            arena.draw();
            graphics.flushScreenSpace();
        }
    }
}
