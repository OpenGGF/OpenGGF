package com.openggf.game.sonic3k;

import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.sonic3k.objects.S3kFreshTitleCardOwnerObjectInstance;
import com.openggf.level.LevelEntryInitialization;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.FixedSstSlotSink;

/** Load-scoped fixed-SST installation for Level/loc_62B6, before Load_Sprites. */
public final class Sonic3kFreshTitleCardSst {
    private Selection selection = new Selection(false, false);
    private boolean prefixOnly;

    record Selection(boolean installing, boolean ownsRuntimeArtAdmission) { }

    void prepare(LevelLoadContext context) {
        prepare(select(context));
    }

    void prepare(Selection selection) { this.selection = selection; }

    Selection select(LevelLoadContext context) {
        var level = GameServices.level();
        boolean declaredReturn = LevelEntryInitialization.isDeclaredReturnEntry(level);
        boolean ownsRuntimeArtAdmission = context.isQueueFreshLevelRuntimeArt()
                || level.isBonusStageReturn();
        // A live bonus entry supplies its own overlay and art handoff. The
        // native title owner and two elements still take slots before the
        // board is placed (loc_62B6, loc_6468 and Obj_TitleCardCreate,
        // sonic3k.asm:7762-7767,7880-7887,62209-62225).
        var bonus = GameServices.bonusStageOrNull();
        boolean enteringBonus = bonus != null && bonus.getActiveType() != null
                && bonus.getActiveType() != com.openggf.game.BonusStageType.NONE;
        boolean installing = context.permitsInitialProcessSpritesRequest()
                && (ownsRuntimeArtAdmission || enteringBonus || LevelEntryInitialization.isDeclaredNativeStart(level)
                        || declaredReturn)
                && hasNativeTitleGraph(level, context.hasCheckpoint() || declaredReturn);
        return new Selection(installing, ownsRuntimeArtAdmission);
    }

    private static boolean hasNativeTitleGraph(LevelManager level, boolean savedPlacement) {
        int zone = level.getCurrentZone();
        int act = level.getCurrentAct();
        // loc_62B6 skips the whole graph for Act3 and $1701 (sonic3k.asm:7759-7767).
        if (com.openggf.level.LevelFrameRuntimeAccess.enteringEncounter(level)
                || com.openggf.level.LevelContinuationCarry.bypassesInitialPresentation(level)
                || LevelEntryInitialization.isDeclaredTitlelessContinuation(level)) return false;
        // Obj_TitleCardInit deletes at $D01 and competition zones $E..$12.
        if ((zone == 0x17 && act == 1) || (zone == 0x0D && act == 1)
                || (zone >= 0x0E && zone <= 0x12)) return false;
        return zone != 0 || act != 0 || savedPlacement || level.hasBigRingReturn()
                || level.isBonusStageReturn()
                || !GameServices.module().getZoneFeatureProvider().shouldSuppressInitialTitleCard(zone, act);
    }

    private static boolean isPositioningSavedReturn() {
        var level = GameServices.levelOrNull();
        // loc_62B6 (sonic3k.asm:7762-7767) installs the title before camera setup.
        // loc_6468 (sonic3k.asm:7880-7887) then loads and dispatches placements.
        // A standalone saved origin can rebuild that window before the pending
        // dispatch. Reserve the title's slots without a presentation lease.
        return level != null && level.hasPendingInitialProcessSpritesPass()
                && LevelEntryInitialization.isDeclaredReturnEntry(level)
                && hasNativeTitleGraph(level, true);
    }

    void finishInstallation() { selection = new Selection(false, false); prefixOnly=false; }
    boolean isInstalling() { return selection.installing(); }
    void beginPrefixOnly() { prefixOnly=true; }
    public boolean isPrefixOnly() { return prefixOnly; }
    public void completePrefixOnly() { prefixOnly=false; }

    public void install(int zone, int act, FixedSstSlotSink slots) {
        if (!isInstalling() && !isPositioningSavedReturn()) return;
        // Dynamic_object_RAM is absolute SST3; Level writes +5, hence SST8.
        var owner=(S3kFreshTitleCardOwnerObjectInstance) slots.install(8,
                () -> new S3kFreshTitleCardOwnerObjectInstance(
                        new com.openggf.level.objects.ObjectSpawn(0,0,0,0,0,false,0),
                        selection.ownsRuntimeArtAdmission()));
        owner.createNativeChildren(zone,act);
    }
}
