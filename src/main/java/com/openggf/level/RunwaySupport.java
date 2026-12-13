package com.openggf.level;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.MutatorPlacementClassifier;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.SolidRoutineProfile;
import com.openggf.level.objects.TopSolidLandingWindowProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/** A stationary solid, resolved by the ordinary object contact owner. The
 * room retains its identity across a scenery wrap and draws it separately. */
final class RunwaySupport implements ObjectInstance, SolidObjectProvider, TopSolidLandingWindowProvider {
    private final ObjectSpawn spawn;
    private final SolidObjectParams bounds;
    private final MutatorPlacementClassifier classifier;
    private final boolean monitorSides;
    private int origin, dip;

    static RunwaySupport platform(int left, int right, int top) {
        int half = (right - left) / 2;
        return new RunwaySupport(left + half, top + 8, SolidObjectParams.of(half, 8, 8), null, false);
    }

    static RunwaySupport monitor(int x, int y, MutatorPlacementClassifier classifier) {
        // Mon_Solid (_incObj/26, 2E Monitors and Power-Ups.asm:64-108),
        // SolidObject_Monitor_Sonic (s2.asm:25592-25622) and
        // SolidObject_Monitor_SonicKnux (sonic3k.asm:40599-40621).
        var body = classifier.monitorBody();
        return new RunwaySupport(x, y, body.bounds(), classifier, body.monitorSides());
    }

    private RunwaySupport(int x, int y, SolidObjectParams bounds,
                          MutatorPlacementClassifier classifier, boolean monitorSides) {
        spawn = new ObjectSpawn(x, y, 0, 0, 0, false, 0);
        this.bounds = bounds;
        this.classifier = classifier;
        this.monitorSides = monitorSides;
    }

    void place(int origin) { this.origin = origin; }
    void follow(int y) { dip = y - spawn.y(); }
    @Override public int getY() { return spawn.y() + dip; }
    @Override public ObjectSpawn getSpawn() { return spawn; }
    @Override public int getX() { return origin + spawn.x(); }
    @Override public SolidObjectParams getSolidParams() { return bounds; }
    @Override public boolean usesInstanceSolidStateLatchKey() { return true; }
    @Override public boolean usesStickyContactBuffer() { return false; }
    @Override public boolean bypassesOffscreenSolidGate() { return true; }
    @Override public boolean isTopSolidOnly() { return classifier == null; }
    @Override public boolean usesGroundHalfHeightForTopSolidContact() { return isTopSolidOnly(); }
    @Override public boolean usesCollisionHalfWidthForTopLanding() { return isTopSolidOnly(); }
    @Override public boolean rejectsZeroDistanceTopSolidLanding() { return isTopSolidOnly(); }

    // PlatformObject (_incObj/sub PlatformObject & SlopeObject.asm:21-51),
    // PlatformObject_ChkYRange (s2.asm:35968-35984) and loc_1E45A (sonic3k.asm:42044-42060).
    @Override public Integer getDirectTopLandingOverlapLimit() { return isTopSolidOnly() ? 0x11 : null; }
    @Override public boolean hasMonitorSolidity() { return monitorSides; }
    @Override public SolidRoutineProfile getSolidRoutineProfile() {
        return isTopSolidOnly() || monitorSides ? SolidRoutineProfile.fromProvider(this)
                : SolidRoutineProfile.fullSolid(false, true, true);
    }

    @Override public boolean isSolidFor(PlayableEntity entity) {
        // Mon_SolidSides checks Roll after the overlap. The full-solid
        // helpers skip a new landing for a roll, but retain an existing ride.
        if (isTopSolidOnly() || monitorSides || !(entity instanceof AbstractPlayableSprite player)
                || player.isOnObject() && player.getLatchedSolidObjectInstance() == this) return true;
        return player.getAnimationId() != player.resolveAnimationId(CanonicalAnimation.ROLL)
                && !classifier.breaksUprightMonitor(player);
    }

    @Override public void update(int frame, PlayableEntity player) { }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }
    @Override public boolean isHighPriority() { return false; }
    @Override public boolean isDestroyed() { return false; }
}
