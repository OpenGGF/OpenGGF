package tractor;

import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.SceneCanvas;

/** Observe Sonic's own movement. No replacement collision, camera or loop logic. */
final class TractorRun implements RunHost {
    final Tractor tractor;
    final boolean manual;
    final Scrap scrap = new Scrap();
    private final BarnBand band;
    RunHandle handle;
    Garage garage;
    boolean paused;
    boolean skipping;
    private boolean retrying;
    private boolean suppressJump;
    private int odometer;
    private int side;
    private PlayerPose player;
    private boolean iceCapIntro;

    TractorRun(Tractor tractor, boolean manual, BarnBand band) {
        this.tractor = tractor;
        this.manual = manual;
        this.band = band;
    }

    @Override public void onLevelReady(RunLevelStart start) {
        garage = new Garage(manual, handle.playerRings());
        scrap.reset();
        player = null;
        var spec = start.spec();
        iceCapIntro = Route.Game.THREE.code.equals(spec.gameId()) && spec.zone() == 5 && spec.act() == 0;
        retrying = false;
        odometer = 0;
        side = 1;
        paused = false;
        skipping = false;
        suppressJump = false;
        handle.setSignpostFace(FinishSign.portrait(start.spec().gameId()));
        present(handle.playerMotion(), 0, false, null);
    }

    void retry() {
        retrying = true;
        handle.retry();
    }

    // The garage exists during the title card. The first step supplies the driver's pose.
    // A retry keeps the old pose until the next load, even over a completely black frame.
    boolean showOverlay() {
        return paused || (player != null && !retrying);
    }

    void controls(boolean actionHeld, boolean boosting, boolean wasInMenu) {
        boolean menu = paused || garage.choosing();
        // A held part-selection button must not turn into a jump when the world unfreezes.
        suppressJump = actionHeld && (wasInMenu || suppressJump);
        garage.nitro.controls(boosting, menu || wasInMenu || suppressJump);
        handle.holdControls(menu);
        handle.setLevelCovered(menu);
    }

    @Override public boolean admitStep(RunInput input) {
        if (paused || garage.choosing()) return false;
        garage.nitro.request(handle, input.resumedAfterPause());
        return true;
    }

    @Override public boolean holdsPlayerInput() { return suppressJump; }

    @Override public void onSpikeBreak(int x, int y) {
        if (scrap.hit(x, y)) band.shatter();
    }

    @Override public void afterStep(RunStep step) {
        scrap.step();
        var previous = player;
        player = step.player();
        var motion = handle.playerMotion();
        if (!step.playerDead()) {
            garage.step(handle, step.ordinal(), motion);
            if (step.ordinal() == 0) band.ignition();
            if (garage.madeCircle()) band.circle();
            band.nitro(garage.nitro.firing());
            band.visit(garage);
            if (garage.time() == 0) {
                var view = handle.viewport();
                side = view != null && player.centreX() - view.left() > view.width() * 2 / 3 ? -1 : 1;
            }
        }
        present(motion, (int) step.ordinal() + 1, step.playerDead(), previous);
    }

    private void present(RunHandle.PlayerMotion motion, int tick, boolean wrecked, PlayerPose previous) {
        int speed = motion.airborne() ? motion.xSpeed() : motion.groundSpeed();
        odometer += motion.facingLeft() ? -speed : speed;
        var bend = iceCapIntro && motion.objectDriven() && previous != null && player.mappingFrame() == 0
                ? Tractor.Bend.downhill(player.centreX() - previous.centreX(), player.centreY() - previous.centreY())
                : Tractor.Bend.NORMAL;
        handle.setPlayerSprite(tractor.drive(garage, motion, tick, odometer >> 8, bend,
                wrecked || player != null && player.hurt()));
    }

    int screenY(SceneCanvas c) {
        var view = handle.viewport();
        return player == null || view == null ? c.height() / 2
                : Math.clamp(player.centreY() - view.top(), 24, c.height() - 18);
    }

    void drawVisit(SceneCanvas c, Crew crew) {
        if (!garage.visiting() || player == null) return;
        var view = handle.viewport();
        int x = view == null ? c.width() / 2 : Math.clamp(player.centreX() - view.left(), 24, c.width() - 24);
        crew.visit(c, garage.time(), x, screenY(c), side);
    }
}
