package com.openggf.game.soniccd.special;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.specialstage.look.LookHost;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Palette;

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
    private CdLookPose.History history = new CdLookPose.History();
    private List<Actor> copied;
    private int margin;
    private boolean paused, ready, sampled;

    CdLookHost(Supplier<CdSpecialStageSession> session) {
        super(1, CdSpecialStageScreen.HEIGHT, () -> plain(session.get()), () -> new CdModernLook(session.get()));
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
        if (current == null) resume();
        // Keep Original during the entry fade.
        if (!ready && !paused) {
            pictures.scenery(6);
            motion.follow(now());
            return false;
        }
        margin = width > 320 && "LEFT_EDGE".equals(GameServices.configuration()
                .getString(SonicConfiguration.DISPLAY_HUD_ANCHOR)) ? (width - CdSpecialStageScreen.WIDTH) / 2 : 0;
        // The picture that nobody sees takes a frame() as well, and that
        // already advances the clock. Count this refresh only once.
        sampled = false;
        boolean drawn = draw(graphics, true, width);
        if (!sampled) motion.follow(now());
        return drawn;
    }

    /** Start halfway through a turn, even on a first switch while paused. */
    private void resume() {
        current = history.sample(game, pictures, map, false);
        previous = history.sample(game, pictures, map, true);
        ready = previous != null;
        if (current == null) {
            // Only the white entry screen precedes the first update.
            var stage = game.stage();
            var s = stage.sonic();
            var eye = new Eye(s.x / 65536.0, s.y / 65536.0, s.z >> 16, stage.view().yaw(), stage.view().cameraZ());
            current = new Tick(0, eye, s.routine, stage.rings(), stage.timer(), stage.ufoCount(), map.at(0, 0),
                    List.of(), List.of(), game.screen().sceneryScroll(null));
        }
        if (previous == null) previous = current;
        history.holding |= paused;
        copied = history.holding ? pictures.copied(game) : null;
        accept();
    }

    void before(CdSpecialStageSession session) { history.before(session); }

    void after(CdSpecialStageSession session) {
        history.after(session);
        if (pictures == null) return;
        copied = null;
        if (game.phase() == 2 && !game.ended()) {
            previous = current;
            current = history.sample(game, pictures, map, false);
            ready = previous != null && current.update() == previous.update() + 1;
        }
        accept();
    }

    private void accept() {
        int part = switch (game.phase()) { case 2 -> 0; case 0 -> 1; default -> 2; };
        motion.accept(game.frameCount(), previous, current, part, now());
    }

    @Override protected LookImage sky(GraphicsManager graphics) { return pictures.scenery(28); }

    @Override protected CdLookFrame frame(GraphicsManager graphics) {
        sampled = true;
        CdLookFrame frame = motion.show(now(), pictures.counters(margin));
        if (copied != null) frame.actors = copied;
        return frame;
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

    CdLookPose.History contacts() { return new CdLookPose.History(history); }

    void rewind(CdLookPose.History contacts) {
        history = contacts == null ? new CdLookPose.History() : new CdLookPose.History(contacts);
        motion.reset();
        previous = current = null;
        ready = false;
        copied = null;
        if (pictures != null) resume();
    }

    @Override public void close(GraphicsManager graphics) {
        super.close(graphics);
        pictures = null;
        map = null;
        game = null;
        paused(false);
        rewind(null);
    }
}
