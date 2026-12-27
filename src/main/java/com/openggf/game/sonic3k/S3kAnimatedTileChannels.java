package com.openggf.game.sonic3k;

import com.openggf.game.animation.AnimatedTileCachePolicy;
import com.openggf.game.animation.AnimatedTileChannel;
import com.openggf.game.animation.DestinationPlan;
import com.openggf.game.animation.strategies.ComposedTransferApplyStrategy;
import com.openggf.game.animation.strategies.SplitTransferApplyStrategy;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.animation.AniPlcScriptState;

import java.util.ArrayList;
import java.util.List;

final class S3kAnimatedTileChannels {
    private static final DestinationPlan HCZ1_WATERLINE = new DestinationPlan(0x2DC, 0x30B);
    private static final DestinationPlan HCZ2_STRIPS = new DestinationPlan(0x2D2, 0x31D);
    private static final DestinationPlan SOZ1_DUNES = new DestinationPlan(0x330, 0x341);
    private static final DestinationPlan SOZ2_TORCHES = new DestinationPlan(0x330, 0x335);
    private static final DestinationPlan CNZ_SCROLL = new DestinationPlan(0x308, 0x327);
    private static final DestinationPlan ICZ_SCROLL_X = new DestinationPlan(0x10E, 0x11D);
    private static final DestinationPlan ICZ1_SCROLL_Y = new DestinationPlan(0x122, 0x130);
    private static final DestinationPlan LBZ_SHARED = new DestinationPlan(0x160, 0x16F);
    private static final DestinationPlan LBZ1_SCROLL = new DestinationPlan(0x350, 0x364);
    private static final DestinationPlan LBZ2_SCROLL = new DestinationPlan(0x2E3, 0x2E4);
    private static final DestinationPlan LBZ2_WATERLINE = new DestinationPlan(0x2C3, 0x2E2);
    private static final DestinationPlan MHZ_BG1 = new DestinationPlan(0x1B8, 0x1BF);
    private static final DestinationPlan MHZ_BG2 = new DestinationPlan(0x1D5, 0x1F4);
    private static final DestinationPlan LRZ_BG2 = new DestinationPlan(0x344, 0x34F);

    private S3kAnimatedTileChannels() {
    }

    /** The tiles that an act redraws as its background moves over the screen; they fit no other scrolling. */
    static List<DestinationPlan> backgroundTiles(int zone, int act) {
        return switch (zone) {
            case Sonic3kZoneIds.ZONE_HCZ -> List.of(act == 0 ? HCZ1_WATERLINE : HCZ2_STRIPS);
            case Sonic3kZoneIds.ZONE_CNZ -> List.of(CNZ_SCROLL);
            case Sonic3kZoneIds.ZONE_ICZ -> act == 0 ? List.of(ICZ_SCROLL_X, ICZ1_SCROLL_Y) : List.of(ICZ_SCROLL_X);
            case Sonic3kZoneIds.ZONE_LBZ -> act == 0 ? List.of(LBZ1_SCROLL) : List.of(LBZ2_SCROLL, LBZ2_WATERLINE);
            case Sonic3kZoneIds.ZONE_MHZ -> List.of(MHZ_BG1, MHZ_BG2);
            case Sonic3kZoneIds.ZONE_SOZ -> act == 0 ? List.of(SOZ1_DUNES) : List.of();
            case Sonic3kZoneIds.ZONE_LRZ -> List.of(lrzBg1(Sonic3kPatternAnimator.LRZ_BG1_DEST_TILE), LRZ_BG2);
            case Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ -> act == 0 ? List.of(lrzBg1(Sonic3kPatternAnimator.LRZ3_BG1_DEST_TILE)) : List.of();
            default -> List.of();
        };
    }

    /** The tiles an act redraws all the time besides those of its AniPLC list. */
    static List<DestinationPlan> steadyTiles(int zone, int act) {
        if (zone == Sonic3kZoneIds.ZONE_LBZ) return List.of(LBZ_SHARED);
        return zone == Sonic3kZoneIds.ZONE_SOZ && act == 1 ? List.of(SOZ2_TORCHES) : List.of();
    }

    private static DestinationPlan lrzBg1(int tile) { return new DestinationPlan(tile, tile + 0x23); }

    static List<AnimatedTileChannel> buildMgzChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size());
        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            channels.add(new AnimatedTileChannel(
                    "s3k.mgz.script." + i,
                    owner::shouldRunMgzScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)
            ));
        }
        return channels;
    }

    static List<AnimatedTileChannel> buildFbzChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size());
        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            channels.add(new AnimatedTileChannel(
                    "s3k.fbz.script." + i,
                    owner::shouldRunScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)));
        }
        return channels;
    }

    static List<AnimatedTileChannel> buildHczChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts,
                                                      int actIndex) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size() + 1);
        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            channels.add(new AnimatedTileChannel(
                    "s3k.hcz.script." + i,
                    actIndex == 0 ? owner::shouldRunHcz1ScriptChannels : owner::shouldRunScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)
            ));
        }

        if (actIndex == 0) {
            // AnimateTiles_HCZ1 compares Events_bg+$10 with Anim_Counters+4 itself; at the
            // equilibrium it stores 1 and repeats the transfers on every pass.
            channels.add(new AnimatedTileChannel(
                    "s3k.hcz1.waterline",
                    owner::shouldRunHcz1CustomChannels,
                    ctx -> owner.computeHcz1WaterlineDelta(),
                    HCZ1_WATERLINE,
                    AnimatedTileCachePolicy.ALWAYS,
                    new ComposedTransferApplyStrategy(owner::updateHcz1BackgroundStripsForGraph)
            ));
        } else {
            channels.add(new AnimatedTileChannel(
                    "s3k.hcz2.strips",
                    owner::shouldRunHcz2CustomChannels,
                    ctx -> owner.computeHcz2CompositePhase(),
                    HCZ2_STRIPS,
                    AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                    new SplitTransferApplyStrategy(owner::updateHcz2BackgroundStripsForGraph)
            ));
        }

        return channels;
    }

    static List<AnimatedTileChannel> buildSozChannels(Sonic3kPatternAnimator owner, int actIndex) {
        if (actIndex == 1) {
            return List.of(new AnimatedTileChannel(
                    "s3k.soz2.torches",
                    owner::shouldRunSoz2CustomChannels,
                    ctx -> ctx.frameCounter(),
                    SOZ2_TORCHES,
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.updateSoz2TorchesForGraph(ctx.frameCounter())));
        }
        List<AnimatedTileChannel> channels = new ArrayList<>(1);

        channels.add(new AnimatedTileChannel(
                "s3k.soz1.scroll",
                owner::shouldRunSoz1CustomChannels,
                ctx -> owner.computeSoz1Phase(),
                SOZ1_DUNES,
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                new SplitTransferApplyStrategy(owner::updateSoz1BackgroundTilesForGraph)
        ));

        return channels;
    }

    static List<AnimatedTileChannel> buildCnzChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size() + 1);
        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            channels.add(new AnimatedTileChannel(
                    "s3k.cnz.script." + i,
                    owner::shouldRunScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)
            ));
        }

        channels.add(new AnimatedTileChannel(
                "s3k.cnz.scroll",
                owner::shouldRunCnzCustomChannels,
                ctx -> owner.computeCnzPhase(),
                CNZ_SCROLL,
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                new SplitTransferApplyStrategy(owner::updateCnzBackgroundTilesForGraph)
        ));

        return channels;
    }

    static List<AnimatedTileChannel> buildIczChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts,
                                                      int actIndex) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size() + 2);
        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            channels.add(new AnimatedTileChannel(
                    "s3k.icz.script." + i,
                    owner::shouldRunScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)
            ));
        }

        channels.add(new AnimatedTileChannel(
                "s3k.icz.scroll.x",
                owner::shouldRunIczHorizontalCustomChannels,
                ctx -> owner.computeIczHorizontalPhase(),
                ICZ_SCROLL_X,
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                new SplitTransferApplyStrategy(owner::updateIczHorizontalTilesForGraph)
        ));

        if (actIndex == 0) {
            channels.add(new AnimatedTileChannel(
                    "s3k.icz1.scroll.y",
                    owner::shouldRunIczAct1VerticalCustomChannels,
                    ctx -> owner.computeIczAct1VerticalCompositePhase(),
                    ICZ1_SCROLL_Y,
                    AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                    new SplitTransferApplyStrategy(owner::updateIczAct1VerticalTilesForGraph)
            ));
        }

        return channels;
    }

    static List<AnimatedTileChannel> buildLbzChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts,
                                                      int actIndex,
                                                      int regularScriptCount) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size() + 4);
        if (actIndex == 1) {
            channels.add(new AnimatedTileChannel(
                    "s3k.lbz2.rideTrigger",
                    owner::shouldRunLbz2RideTriggerChannel,
                    ctx -> ctx.frameCounter(),
                    DestinationPlan.single(0),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.consumeLbz2RideTriggerForGraph()
            ));
        }
        channels.add(new AnimatedTileChannel(
                "s3k.lbz.shared",
                owner::shouldRunLbzSharedChannel,
                ctx -> owner.computeLbzSharedPhase(ctx.frameCounter()),
                LBZ_SHARED,
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                ctx -> owner.updateLbzSharedTilesForGraph(ctx.frameCounter())
        ));

        if (actIndex == 0) {
            channels.add(new AnimatedTileChannel(
                    "s3k.lbz1.scroll",
                    owner::shouldRunLbz1CustomChannels,
                    ctx -> owner.computeLbz1ScrollPhase(),
                    LBZ1_SCROLL,
                    AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                    ctx -> owner.updateLbz1ScrollTilesForGraph()
            ));
        } else {
            channels.add(new AnimatedTileChannel(
                    "s3k.lbz2.scroll",
                    owner::shouldRunLbz2ScrollChannel,
                    ctx -> owner.computeLbz2ScrollPhase(),
                    LBZ2_SCROLL,
                    AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                    ctx -> owner.updateLbz2ScrollTilesForGraph()
            ));
            channels.add(new AnimatedTileChannel(
                    "s3k.lbz2.waterline",
                    owner::shouldRunLbz2WaterlineChannel,
                    ctx -> owner.computeLbz2WaterlinePhase(),
                    LBZ2_WATERLINE,
                    AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                    ctx -> owner.updateLbz2WaterlineTilesForGraph()
            ));
        }

        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            String prefix = actIndex == 0 && i >= regularScriptCount
                    ? "s3k.lbz1.spec." + (i - regularScriptCount)
                    : "s3k.lbz" + (actIndex + 1) + ".script." + i;
            if (actIndex == 0 && i < regularScriptCount) {
                channels.add(new AnimatedTileChannel(
                        prefix,
                        () -> owner.shouldRunLbz1AlarmScriptChannel(script),
                        ctx -> owner.computeLbz1AlarmScriptPhase(script, ctx.frameCounter()),
                        scriptDestination(script),
                        AnimatedTileCachePolicy.ALWAYS,
                        ctx -> owner.updateLbz1AlarmScriptForGraph(script)
                ));
                continue;
            }
            channels.add(new AnimatedTileChannel(
                    prefix,
                    owner::shouldRunScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)
            ));
        }

        return channels;
    }

    static List<AnimatedTileChannel> buildMhzChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size() + 3);
        channels.add(new AnimatedTileChannel(
                "s3k.mhz.bg1",
                owner::shouldRunMhzBackgroundLayer1Channel,
                ctx -> owner.computeMhzBackgroundLayer1Phase(),
                MHZ_BG1,
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                new SplitTransferApplyStrategy(owner::updateMhzBackgroundLayer1ForGraph)
        ));
        channels.add(new AnimatedTileChannel(
                "s3k.mhz.bg2",
                owner::shouldRunMhzBackgroundLayer2Channel,
                ctx -> owner.computeMhzBackgroundLayer2Phase(),
                MHZ_BG2,
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                new SplitTransferApplyStrategy(owner::updateMhzBackgroundLayer2ForGraph)
        ));
        channels.add(new AnimatedTileChannel(
                "s3k.mhz.mushroomCapCounter",
                owner::shouldRunMhzMushroomCapCounterChannel,
                ctx -> ctx.frameCounter(),
                DestinationPlan.single(0),
                AnimatedTileCachePolicy.ALWAYS,
                ctx -> owner.advanceMhzMushroomCapPositionCounterForGraph()
        ));

        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            channels.add(new AnimatedTileChannel(
                    "s3k.mhz.script." + i,
                    owner::shouldRunScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)
            ));
        }

        return channels;
    }

    /**
     * {@code AnimateTiles_LRZ1}/{@code AnimateTiles_LRZ2} (sonic3k.asm:55085-55094) set the two
     * destination bases and fall into {@code loc_282D0}, which runs its own split DMA for both
     * background channels and only then branches to {@code loc_286E8}, the shared AniPLC pass.
     * The channel order here is that ROM order.
     */
    static List<AnimatedTileChannel> buildLrzChannels(Sonic3kPatternAnimator owner,
                                                      List<AniPlcScriptState> scripts) {
        List<AnimatedTileChannel> channels = new ArrayList<>(scripts.size() + 2);
        channels.add(new AnimatedTileChannel(
                "s3k.lrz.bg1",
                owner::shouldRunLrzBackgroundLayer1Channel,
                ctx -> owner.computeLrzBackgroundLayer1Phase(),
                lrzBg1(owner.lrzBackgroundLayer1Destination()),
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                new SplitTransferApplyStrategy(owner::updateLrzBackgroundLayer1ForGraph)
        ));
        channels.add(new AnimatedTileChannel(
                "s3k.lrz.bg2",
                owner::shouldRunLrzBackgroundLayer2Channel,
                ctx -> owner.computeLrzBackgroundLayer2Phase(),
                LRZ_BG2,
                AnimatedTileCachePolicy.ON_PHASE_CHANGE,
                new SplitTransferApplyStrategy(owner::updateLrzBackgroundLayer2ForGraph)
        ));

        for (int i = 0; i < scripts.size(); i++) {
            AniPlcScriptState script = scripts.get(i);
            channels.add(new AnimatedTileChannel(
                    "s3k.lrz.script." + i,
                    owner::shouldRunScriptChannels,
                    ctx -> ctx.frameCounter(),
                    scriptDestination(script),
                    AnimatedTileCachePolicy.ALWAYS,
                    ctx -> owner.tickScript(script)
            ));
        }

        return channels;
    }

    private static DestinationPlan scriptDestination(AniPlcScriptState script) {
        int startTile = script.destinationTileIndex();
        if (script.tilesPerFrame() <= 1) {
            return DestinationPlan.single(startTile);
        }
        return new DestinationPlan(startTile, startTile + script.tilesPerFrame() - 1);
    }
}
