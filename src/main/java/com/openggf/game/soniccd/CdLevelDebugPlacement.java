package com.openggf.game.soniccd;

import com.openggf.camera.Camera;
import com.openggf.control.PlayerInputState;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.common.CdObject;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

import static com.openggf.control.InputActionMasks.ACTION_B;

final class CdLevelDebugPlacement implements LevelDebugPlacementProvider {
    // UpdateDebugMode (Level/Debug Mode.asm:7-39): $4000 idle, +$2000 per frame, max $80000.
    // The core scales (speed + 1) into 16.16, so those are 2, +1 and 64 units of 1/8 px.
    private static final CursorMotion MOTION = new CursorMotion(0, 1, 1, 1, 63, 3);
    private final CdSceneCoordinator scenes;

    CdLevelDebugPlacement(CdSceneCoordinator scenes) {
        this.scenes = scenes;
    }

    @Override public CursorMotion cursorMotion() { return MOTION; }
    @Override public boolean clampsCursor() { return false; }
    @Override public boolean restoresVerticalBounds() { return false; }
    @Override public boolean independentPlacementButtons() { return true; }
    @Override public int cursorTop(Camera camera) { return Short.MIN_VALUE; }
    @Override public int cursorBottom(Camera camera) { return Short.MAX_VALUE; }

    // UpdateHUD (Level/_Objects/HUD and Points/Main.asm:252-256) skips the timer
    // on debugCheat alone, before checking whether the timer would otherwise run.
    // loc_209902 (objects/hud_points.asm:210-214) does the same.
    @Override public boolean freezesLevelTimer() { return true; }

    @Override public boolean canArmWithA(LevelDebugPlacement placement) { return false; }

    @Override
    public boolean allowsPlacement(LevelManager level) {
        return !scenes.timeAttackMode() && level.getCurrentLevel() instanceof CdLevel cd && cd.demo() == null;
    }

    @Override
    public void onLevelLoad(LevelDebugPlacement placement, PlayerInputState input) {
        if (placement.isCheatUnlocked()) placement.enableCheat();
    }

    @Override
    public boolean canEnter(LevelManager level, AbstractPlayableSprite player,
                            PlayerInputState input, boolean cheatEnabled) {
        // ObjSonic (Level/_Objects/Sonic/Main.asm:56-74) and ObjSonic_Main (Level/_Objects/Sonic/Main.asm:285-299).
        return cheatEnabled && allowsPlacement(level) && !player.isHurt() && !player.getDead()
                && (input.actionPressedMask() & ACTION_B) != 0;
    }

    @Override
    public List<Entry> entries(LevelManager level) {
        return level.getCurrentLevel() instanceof CdLevel cd ? cd.debugEntries() : List.of();
    }

    @Override
    public boolean place(LevelManager level, int index, Entry entry, AbstractPlayableSprite player) {
        var item = ((CdLevel) level.getCurrentLevel()).debugItems().get(index);
        var spawn = entry.at(player.getCentreX(), player.getCentreY(), item.flips());
        return ObjectManagerInternalAccess.placeDebugObject(level.getObjectManager(), spawn, object -> {
            if (object instanceof CdObject cdObject) cdObject.setDebugPlacementSubtype2(item.subtype2());
        });
    }

    @Override
    public void resetPlayer(AbstractPlayableSprite player) {
        // UpdateDebugMode (Level/Debug Mode.asm:110-119): restore the presentation only.
        player.setAnimationId(player.resolveAnimationId(CanonicalAnimation.WALK));
        player.setMappingFrame(0);
        player.setRenderFlips(false, false);
    }
}
