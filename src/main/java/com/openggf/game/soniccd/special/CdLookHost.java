package com.openggf.game.soniccd.special;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.specialstage.look.LookHost;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Palette;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static com.openggf.game.soniccd.special.CdLookFrame.*;

/** Follows the CD program's sprite copy. The stage never reads this history. */
final class CdLookHost extends LookHost<CdLookFrame> {
    private final CdLookMotion motion = new CdLookMotion();
    private CdSpecialStageSession game;
    private CdLookPictures pictures;
    private CdLookMap map;
    private Tick previous, current;
    private int yaw, z, margin;
    private float[] start;
    private boolean paused, ready, sampled;

    CdLookHost(Supplier<CdSpecialStageSession> session) {
        // Modern has its own pace and opening sequence. For now it uses the same art as High.
        super(1, CdSpecialStageScreen.HEIGHT, () -> plain(session.get()), () -> plain(session.get()));
    }

    private static CdPlainLook plain(CdSpecialStageSession session) {
        return new CdPlainLook(session.stage().floor().pictures(), session.screen().fixedScenery());
    }

    @Override protected String choice() {
        return GameServices.configuration().getString(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY);
    }

    boolean draw(GraphicsManager graphics, CdSpecialStageSession session, int width) {
        if (!canDraw(graphics) || pictures == null && !smooth()) return false;
        if (pictures == null) {
            game = session;
            pictures = new CdLookPictures(game);
            map = game.stage().floor().pictures();
        }
        // A cold switch can fall between two 60 Hz waits. Start the clock on
        // a real wait, even on a display that draws several pictures per wait.
        if (current == null && (paused || game.fadingIn())) still();
        // Keep Original during the entry fade, and while collecting the first
        // two poses after a cold mid-stage change. Paused choices work at once.
        if (!ready && !paused) {
            pictures.scenery(6);
            motion.follow(now());
            return false;
        }
        margin = width > 320 && "LEFT_EDGE".equals(GameServices.configuration()
                .getString(SonicConfiguration.DISPLAY_HUD_ANCHOR)) ? (width - CdSpecialStageScreen.WIDTH) / 2 : 0;
        // During rehearsal frame() already advanced the clock, even though
        // the original stays on screen. Count that refresh only once.
        sampled = false;
        boolean drawn = draw(graphics, true, width);
        if (!sampled) motion.follow(now());
        return drawn;
    }

    /** No pair to interpolate on a first paused choice or on restoring an
     * earlier frame. Hold the restored pose until the next sprite copy. */
    private void still() {
        var view = game.stage().view();
        yaw = view.yaw();
        z = view.cameraZ();
        pictures.read();
        current = sample(pictures.actors(game.titleX()));
        previous = game.fadingIn() ? current : sample(pictures.copied(game));
        ready = !game.fadingIn();
        motion.accept(game.frameCount(), previous, current, 0, now());
    }

    void before() {
        if (pictures == null || game.fadingIn() || game.phase() != 0) return;
        var stage = game.stage();
        yaw = stage.view().yaw();
        z = stage.view().cameraZ();
        start = game.screen().sceneryScroll(null);
        pictures.begin();
        stage.sprites().observe(pictures);
    }

    void after() {
        if (pictures == null) return;
        game.stage().sprites().observe(null);
        // CopySprites (scddisasm/src/Special Stage/Main.asm:1013-1016) runs on wait two.
        if (game.phase() == 2 && start != null) {
            previous = current;
            current = sample(pictures.actors(game.titleX()));
            ready = previous != null && previous.update() + 1 == current.update();
            if (previous == null) previous = current;
            start = null;
        } else if (game.phase() == 2 && current != null && !game.ended()) {
            // Restored between the update and its second wait.
            previous = sample(pictures.copied(game));
        }
        if (current == null) return;
        int part = switch (game.phase()) { case 2 -> 0; case 0 -> 1; default -> 2; };
        motion.accept(game.frameCount(), previous, current, part, now());
    }

    private Tick sample(List<Actor> actors) {
        var stage = game.stage();
        var player = stage.sonic();
        var floor = stage.floor();
        var eye = new Eye(player.x / 65536.0, player.y / 65536.0, player.z >> 16, yaw, z);
        var flights = new ArrayList<Flight>();
        for (var u : stage.ufos().ufos()) add(flights, u);
        if (stage.ufos().timeUfo() != null) add(flights, stage.ufos().timeUfo());
        return new Tick(stage.updates(), eye, player.routine, stage.rings(), stage.timer(), stage.ufoCount(),
                map.at(floor.hazardAnimFrame() >> 1, floor.fanAnimFrame() >> 1), List.copyOf(flights),
                actors, game.screen().sceneryScroll(start));
    }

    private static void add(List<Flight> flights, CdSpecialStageUfos.Ufo u) {
        flights.add(new Flight(flights.size(), u.timeUfo, u.item, u.routine, u.timer, u.pathIndex / 5,
                u.x / 65536.0, u.y / 65536.0));
    }

    @Override protected LookImage sky(GraphicsManager graphics) { return pictures.scenery(28); }

    @Override protected CdLookFrame frame(GraphicsManager graphics) {
        sampled = true;
        return motion.show(now(), pictures.counters(margin));
    }

    @Override protected void colours(GraphicsManager graphics, CdLookFrame frame) {
        var screen = game.screen();
        var colour = new Palette.Color();
        for (int i = 0; i < 64; i++) {
            colour.fromSegaFormat(screen.cram[i]);
            frame.palette[i * 3] = (colour.r & 255) / 255f;
            frame.palette[i * 3 + 1] = (colour.g & 255) / 255f;
            frame.palette[i * 3 + 2] = (colour.b & 255) / 255f;
        }
        System.arraycopy(frame.palette, 0, frame.plainPalette, 0, frame.plainPalette.length);
    }

    void paused(boolean paused) {
        this.paused = paused;
        motion.paused(paused);
    }

    void rewind() {
        motion.reset();
        previous = current = null;
        ready = false;
        start = null;
        if (pictures != null) still();
    }

    @Override public void close(GraphicsManager graphics) {
        super.close(graphics);
        pictures = null;
        map = null;
        game = null;
        paused(false);
        rewind();
    }
}
