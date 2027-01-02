package com.openggf.game.soniccd.special;

import com.openggf.configuration.FrameRateResolver;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookHost;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Palette;

import java.util.List;
import java.util.function.Supplier;

import static com.openggf.game.soniccd.special.CdLookFrame.*;

/** Follows the CD program's sprite copy. The stage never reads this history. */
final class CdLookHost extends LookHost<CdLookFrame, CdLookMotion> {
    private CdSpecialStageSession game;
    private CdLookPictures pictures;
    private CdLookMap map;
    private Tick previous, current;
    private CdLookPose.History history = new CdLookPose.History();
    private List<Actor> copied;
    private int margin;

    CdLookHost(Supplier<CdSpecialStageSession> session) {
        super(new CdLookMotion(), 1, CdSpecialStageScreen.HEIGHT, () -> plain(session.get()), () -> new CdModernLook(session.get()));
    }

    private static CdPlainLook plain(CdSpecialStageSession session) {
        return new CdPlainLook(session.stage().floor().pictures(), session.screen().fixedScenery());
    }

    @Override protected String choice() {
        return GameServices.configuration().getString(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY);
    }

    static int videoRate(CdReleaseVariant disc, SonicConfigurationService config) {
        // HostedMediaLaunch binds the game disc unless a recording already owns the clock.
        // A tool can also start a stage directly, without going through the launcher.
        if (config.hasSessionOverride(SonicConfiguration.REGION)) return FrameRateResolver.simulation(config);
        return disc.pal() ? 50 : 60;
    }

    boolean draw(GraphicsManager graphics, CdSpecialStageSession session, int width) {
        if (!canDraw(graphics) || pictures == null && !smooth()) return false;
        if (pictures == null) {
            game = session;
            motion.start(videoRate(game.stage().assets().variant(), GameServices.configuration()));
            pictures = new CdLookPictures(game);
            map = game.stage().floor().pictures();
        }
        // The player can pause with Original still on screen while the
        // other display opens. Hold its sprite copy even with warm poses.
        boolean fromOriginal = paused() && !history.holding && smooth() && shown().display().equals("ORIGINAL");
        if (current == null || fromOriginal) {
            history.holding |= paused();
            resume();
        }
        margin = width > 320 && "LEFT_EDGE".equals(GameServices.configuration()
                .getString(SonicConfiguration.DISPLAY_HUD_ANCHOR)) ? (width - CdSpecialStageScreen.WIDTH) / 2 : 0;
        // The displays open behind the white that the fade starts from.
        return draw(graphics, !game.fadingIn() || game.fadedIn() > 0, width);
    }

    /** Start halfway through a turn, even on a first switch while paused. */
    private void resume() {
        current = history.sample(game, pictures, map, false);
        previous = history.sample(game, pictures, map, true);
        if (previous == null) previous = current;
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
        }
        accept();
    }

    private void accept() {
        int waits = game.waitsForTitle();
        if (waits > 0) {
            int updates = Math.ceilDiv(waits, CdSpecialStageSession.FRAMES_PER_UPDATE);
            motion.accept(game.frameCount(), current.earlier(updates), current.earlier(updates - 1),
                    Math.floorMod(-waits, CdSpecialStageSession.FRAMES_PER_UPDATE), now());
            return;
        }
        int part = switch (game.phase()) { case 2 -> 0; case 0 -> 1; default -> 2; };
        motion.accept(game.frameCount(), previous, current, part, now());
    }

    @Override protected LookImage sky(GraphicsManager graphics) { return pictures.scenery(); }

    @Override protected CdLookFrame frame(GraphicsManager graphics) {
        CdLookFrame frame = motion.show(now(), pictures.counters(margin));
        if (copied != null) frame.actors = copied;
        return frame;
    }

    @Override protected void colours(GraphicsManager graphics, CdLookFrame frame) {
        var screen = game.screen();
        colours(screen.cram, frame.palette);
        boolean fading = game.fadingIn();
        colours(fading ? screen.fadeTarget : screen.cram, frame.plainPalette);
        frame.fade = fading ? LookFrame.Fade.FROM_WHITE_IN_TURN : LookFrame.Fade.NONE;
        frame.fadeProgress = game.fadedIn() / 3;
    }

    private static void colours(int[] console, float[] out) {
        var colour = new Palette.Color();
        for (int i = 0; i < console.length; i++) {
            colour.fromSegaFormat(console[i]);
            out[i * 3] = (colour.r & 255) / 255f;
            out[i * 3 + 1] = (colour.g & 255) / 255f;
            out[i * 3 + 2] = (colour.b & 255) / 255f;
        }
    }

    /** For a new stage to fill in from its first update on. */
    CdLookPose.History poses() { return history; }

    CdLookPose.History contacts() { return new CdLookPose.History(history); }

    void rewind(CdLookPose.History contacts) {
        history = contacts == null ? new CdLookPose.History() : new CdLookPose.History(contacts);
        motion.reset();
        previous = current = null;
        copied = null;
        if (pictures != null) resume();
    }

    @Override public void close(GraphicsManager graphics) {
        super.close(graphics);
        pictures = null;
        map = null;
        game = null;
        rewind(null);
    }
}
