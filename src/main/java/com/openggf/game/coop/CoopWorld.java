package com.openggf.game.coop;

import com.openggf.LevelFrameContext;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.LevelLoadCause;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.WorldSessionPolicyState;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.CoopCarry;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

import java.util.List;

/** A fresh policy per world. The ordinary campaign still owns the actors, clock and camera. */
final class CoopWorld implements WorldSessionPolicyState, RewindSnapshottable<CoopWorld.Snapshot> {
    private final CoopRoster roster;
    private final CoopHud hud;
    private GameplayModeContext gameplay;

    private final CoopSession session;

    CoopWorld(CoopSession launch) {
        session = launch;
        roster = new CoopRoster(launch.team(), launch.camera(), launch.spareRing());
        hud = new CoopHud(roster);
    }

    @Override public <T> T getService(Class<T> type) {
        if (type == com.openggf.game.save.CampaignSavePolicy.class)
            return type.cast(com.openggf.game.save.CampaignSavePolicy.UNSAVED);
        if (type == com.openggf.game.competition.NativePlayerDeathPass.class) return type.cast(roster.returns());
        return type == CoopRoster.class ? type.cast(roster) : null;
    }

    @Override public void bindGameplay(GameplayModeContext context) {
        // The prototype enters ordinary acts only. Solo challenges and team switching
        // require their own handoff. Never convert a hosted or timed run to co-op.
        if (!context.getRunPolicy().equals(GameplayRunPolicy.stock())) {
            throw new IllegalStateException("Co-op requires an ordinary campaign");
        }
        gameplay = context;
        roster.bindLevel(context.getLevelManager());
        com.openggf.camera.CameraMotionInternalAccess.bindCoop(context.getCamera(), roster.camera());
        context.beginGameplayRun(session.rules(), session.start().zone(), session.start().act());
    }

    @Override public void bindRoster(SpriteManager sprites) {
        SpriteManagerInternalAccess.bindCoop(sprites, roster);
        if (sprites.getSprite(roster.seats().getFirst().bodyCode()) != null) roster.bind(sprites);
    }

    @Override public void beforeAssembly(LevelLoadCause cause) {
        if (cause != LevelLoadCause.PREVIEW && cause != LevelLoadCause.DECODE_ONLY) roster.carries().reset();
        switch (cause) {
            case FULL_LEVEL_ASSEMBLY, FULL_RESTART -> {
                CoopLeadership.advance(gameplay, roster, true);
                roster.resetControls();
                roster.restoreGifts(CoopSpareRings.State.EMPTY);
            }
            case SEAMLESS_HANDOFF, CHECKPOINT_RESTORE -> CoopLeadership.advance(gameplay, roster, true);
            case DECODE_ONLY, PREVIEW -> { }
            default -> roster.resetControls();
        }
    }

    @Override public void observeTick(LevelFrameContext context, LogicalInputSnapshot input) {
        // This hook runs after setup/hold admission, before WorldPolicyHistory records
        // the accepted row. Replay restores it and skips observation entirely.
        roster.admit(SpriteManagerInternalAccess.coopInput(context.spriteManager()),
                SpriteManagerInternalAccess.previousCoopInput(context.spriteManager()));
    }

    @Override public void beforeNativeTick(LevelFrameContext context, LogicalInputSnapshot input) {
        CoopLeadership.advance(gameplay, roster, false);
        SpriteManagerInternalAccess.publishCoopInput(context.spriteManager());
    }

    @Override public void drawOverlay(com.openggf.mods.ui.PixelCanvas canvas) {
        if (gameplay == null || gameplay.getLevelManager().isLevelInactiveForTransition()) return;
        var clock = gameplay.getLevelManager().getLevelGamestate();
        if (clock != null && !clock.isTimerPaused()) hud.draw(canvas, gameplay.getCamera());
    }

    record Snapshot(List<CoopRoster.Seat> seats, int departed, CoopRoster.Controls controls,
                    List<Integer> banks, CoopCamera.State view, CoopReturns.State returns,
                    CoopSpareRings.State gifts, CoopCarry.State carries) { }

    @Override public RewindSnapshottable<?> rewindAdapter() { return this; }
    @Override public String key() { return "shared-screen"; }
    @Override public Snapshot capture() {
        return new Snapshot(roster.seats(), roster.departed(), roster.controls(), roster.captureRings(),
                roster.camera().capture(), roster.returns().capture(), roster.giftState(), roster.carries().capture());
    }
    @Override public void restore(Snapshot snapshot) {
        if (!snapshot.seats().equals(roster.seats())) throw new IllegalStateException("Co-op roster changed");
        roster.restoreDeparted(snapshot.departed());
        roster.restoreControls(snapshot.controls());
        roster.restoreRings(snapshot.banks());
        roster.camera().restore(snapshot.view());
        roster.returns().restore(snapshot.returns());
        roster.restoreGifts(snapshot.gifts());
        roster.carries().restore(snapshot.carries());
    }

    @Override public void failedAssembly(LevelLoadCause cause) { }
    @Override public void closeScreens() { }
    @Override public void retire() {
        roster.unbind();
        gameplay = null;
    }
}
