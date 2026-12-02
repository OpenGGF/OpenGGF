package com.openggf.game.sonic3k;

import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.sonic3k.objects.S3kFreshTitleCardOwnerObjectInstance;
import com.openggf.level.LevelEntryInitialization;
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
        // loc_62B6 installs the owner before layout placement (sonic3k.asm:7762-7767).
        // A standalone fresh load still reaches that object-lifecycle boundary,
        // even without the runtime art admission held by a production entry.
        int zone=GameServices.level().getCurrentZone(), act=GameServices.level().getCurrentAct();
        boolean ownsRuntimeArtAdmission = context.isQueueFreshLevelRuntimeArt()
                || GameServices.level().isBonusStageReturn();
        boolean installing = context.permitsInitialProcessSpritesRequest()
                && (ownsRuntimeArtAdmission || LevelEntryInitialization.isDeclaredNativeStart(GameServices.level()));
        // loc_63C14/loc_7F310 set Act3_flag before StartNewLevel. loc_62B6
        // bypasses the whole fixed title graph, not only its presentation.
        if (com.openggf.level.LevelContinuationCarry.bypassesInitialPresentation(GameServices.level())
                || LevelEntryInitialization.isDeclaredTitlelessContinuation(GameServices.level())) {
            installing = false;
        }
        // loc_62B6 bypasses $1701. Obj_TitleCardInit deletes at $D01 and
        // competition zones $E..$12 before creating archives or children.
        if ((zone==0x17 && act==1) || (zone==0x0D && act==1)
                || (zone>=0x0E && zone<=0x12)) installing=false;
        if (zone==0 && act==0 && !context.hasCheckpoint()
                && !GameServices.level().hasBigRingReturn()
                && !GameServices.level().isBonusStageReturn()
                && GameServices.module().getZoneFeatureProvider()
                        .shouldSuppressInitialTitleCard(zone,act)) installing=false;
        return new Selection(installing, ownsRuntimeArtAdmission);
    }

    void finishInstallation() { selection = new Selection(false, false); prefixOnly=false; }
    boolean isInstalling() { return selection.installing(); }
    void beginPrefixOnly() { prefixOnly=true; }
    public boolean isPrefixOnly() { return prefixOnly; }
    public void completePrefixOnly() { prefixOnly=false; }

    public void install(int zone, int act, FixedSstSlotSink slots) {
        if (!isInstalling()) return;
        // Dynamic_object_RAM is absolute SST3; Level writes +5, hence SST8.
        var owner=(S3kFreshTitleCardOwnerObjectInstance) slots.install(8,
                () -> new S3kFreshTitleCardOwnerObjectInstance(
                        new com.openggf.level.objects.ObjectSpawn(0,0,0,0,0,false,0),
                        selection.ownsRuntimeArtAdmission()));
        owner.createNativeChildren(zone,act);
    }
}
