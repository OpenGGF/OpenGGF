package com.openggf.game.mutators;

import com.openggf.game.session.WorldSession;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectServices;

/** Engine queries always use the injected world and admitted immutable policies. */
public final class LevelMutatorPolicyAccess {
    private LevelMutatorPolicyAccess() { }
    public static LevelMutatorPolicy policy(WorldSession world) {
        var source = WorldSessionPolicyAccess.getService(world, LevelMutatorPolicySource.class);
        return source == null ? LevelMutatorPolicy.STOCK : source.policy();
    }
    /** Both newly created and rebound objects read the policy of their own run. */
    public static boolean hardBosses(ObjectServices services) {
        var run = services == null ? null : services.runPolicy();
        return run != null && run.hardBosses();
    }
    public static RingAcquisitionDomain domain(ObjectServices services) {
        if (hardBosses(services)) {
            var module = services.gameModule();
            var fuel = module == null ? null : module.getGameService(com.openggf.game.internal.FlightRingFuel.class);
            return fuel != null && fuel.required(services.currentZone(), services.currentAct())
                    ? RingAcquisitionDomain.FLIGHT_FUEL : RingAcquisitionDomain.NO_PICKUPS;
        }
        var provider = services == null ? null : services.bonusStageProviderOrNull();
        var type = provider == null ? null : provider.getActiveType();
        return type != null && type != com.openggf.game.BonusStageType.NONE
                ? RingAcquisitionDomain.STAGE_INTERIOR : RingAcquisitionDomain.MAIN_LEVEL;
    }
    public static boolean ringsAllowed(WorldSession world, RingAcquisitionDomain domain) {
        return switch (domain) {
            case NO_PICKUPS -> false;
            case FLIGHT_FUEL, STAGE_INTERIOR -> true;
            case MAIN_LEVEL -> !policy(world).noRings();
        };
    }
    public static boolean ringsAllowed(ObjectServices services) {
        return services == null || ringsAllowed(services.worldSession(), domain(services));
    }
    public static boolean ringsAllowed(LevelManager manager) {
        return manager == null || manager.getObjectManager() == null
                || ringsAllowed(manager.getObjectManager().getObjectServices());
    }
    public static int mainLevelRingRestore(ObjectServices services, int count) {
        // The host supplies flight fuel explicitly. A main-level restore must never
        // turn an old balance into a second grant or a free hit in another arena.
        if (hardBosses(services)) return 0;
        return services == null || ringsAllowed(services.worldSession(), RingAcquisitionDomain.MAIN_LEVEL) ? count : 0;
    }
    public static int mainLevelRingRestore(LevelManager manager, int count) {
        return manager == null || manager.getObjectManager() == null ? count
                : mainLevelRingRestore(manager.getObjectManager().getObjectServices(), count);
    }
    public static boolean entryAllowed(WorldSession world, StageEntryKind kind) {
        var policy = policy(world);
        return kind == StageEntryKind.SPECIAL ? !policy.noSpecialStages() : !policy.noBonusStages();
    }
    public static boolean entryAllowed(ObjectServices services, StageEntryKind kind) {
        return services == null || entryAllowed(services.worldSession(), kind);
    }
    public static LevelMutatorRuntime runtime(WorldSession world) {
        return WorldSessionPolicyAccess.getService(world, LevelMutatorRuntime.class);
    }
    public static long admit(ObjectServices services, StageEntryKind kind) {
        var runtime = services == null ? null : runtime(services.worldSession());
        return runtime != null ? runtime.tryAdmit(kind) : entryAllowed(services, kind) ? -1 : 0;
    }
    public static boolean publish(ObjectServices services, StageEntryKind kind, long permit, Runnable publication) {
        var runtime = services == null ? null : runtime(services.worldSession());
        if (runtime != null) return runtime.publish(kind, permit, publication);
        if (permit != -1) return false;
        publication.run(); return true;
    }
    public static void holdResultsPermit(ObjectServices services, long permit) {
        var runtime = services == null ? null : runtime(services.worldSession());
        if (runtime != null) runtime.holdResultsPermit(permit);
    }
    public static long resultsPermit(ObjectServices services) {
        var runtime = services == null ? null : runtime(services.worldSession());
        return runtime == null ? -1 : runtime.resultsPermit();
    }
    public static void discard(ObjectServices services, long permit) {
        var runtime = services == null ? null : runtime(services.worldSession());
        if (runtime != null) runtime.discard(permit);
    }
    public static boolean directEntryAllowed(WorldSession world, StageEntryKind kind) {
        var runtime = runtime(world);
        return runtime != null && runtime.isPublishing(kind) || entryAllowed(world, kind);
    }
}
