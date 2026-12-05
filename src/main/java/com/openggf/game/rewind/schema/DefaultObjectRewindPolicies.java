package com.openggf.game.rewind.schema;

import com.openggf.game.rewind.FieldKey;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.rewind.RewindDeferred;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.level.objects.ObjectInstance;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class DefaultObjectRewindPolicies {
    private static final FieldKey CNZ_RING_PRIZE_COUNTER = new FieldKey(
            "com.openggf.game.sonic2.objects.RingPrizeObjectInstance", "prizeCounter");
    // The one-word array keeps its ordinary parent/caller alias. Native prizes
    // can rebind the field by exact parent slot before their next update.
    private static final Set<FieldKey> IN_PLACE_ARRAYS = Set.of(CNZ_RING_PRIZE_COUNTER);

    private static final FieldKey REXON_PARENT = new FieldKey(
            "com.openggf.game.sonic2.objects.badniks.RexonHeadObjectInstance", "parent");
    private static final FieldKey REXON_NEXT_HEAD = new FieldKey(
            "com.openggf.game.sonic2.objects.badniks.RexonHeadObjectInstance", "linkedHead");
    private static final FieldKey SOL_PARENT = new FieldKey(
            "com.openggf.game.sonic2.objects.badniks.SolFireballObjectInstance", "parent");
    private static final FieldKey AIZ_INTRO_COLLECTOR = new FieldKey(
            "com.openggf.game.sonic3k.objects.AizPlaneIntroInstance", "knuckles");
    private static final FieldKey AIZ_EMERALD_COLLECTOR = new FieldKey(
            "com.openggf.game.sonic3k.objects.AizEmeraldScatterInstance", "knuckles");
    // Public context-free forms leave these links alone; managed captures remain strict.
    private static final Set<FieldKey> CONTEXT_COMPATIBLE_COLLECTORS = Set.of(
            AIZ_INTRO_COLLECTOR, AIZ_EMERALD_COLLECTOR);
    private static final FieldKey LBZ_SWING_PARENT = new FieldKey(
            "com.openggf.game.sonic3k.objects.CutsceneKnucklesLbz2Instance$SwingChild", "parent");
    // These native links may outlive a retired or rejected SST target. Reuse the exact-policy
    // keys so the existing field audit also rejects stale optional metadata.
    private static final Set<FieldKey> OPTIONAL_OBJECT_REFERENCES = Set.of(
            REXON_PARENT, REXON_NEXT_HEAD, SOL_PARENT, LBZ_SWING_PARENT);

    private static final Set<String> STRUCTURAL_OBJECT_FIELD_NAMES = Set.of(
            "anchor",
            "arm",
            "armChild",
            "backForearm",
            "backLowerLeg",
            "backThigh",
            "ball",
            "barrel",
            "barrierWall",
            "beam",
            "boss",
            "button",
            "buttonObject",
            "chainChild",
            "child",
            "childInstance",
            "container",
            "currentPipe",
            "deathEggRobot",
            "dezWindow",
            "dispenser",
            "emeraldMaster",
            "emeralds",
            "eyes",
            "fanParent",
            "flame",
            "flameChild",
            "frontForearm",
            "frontLowerLeg",
            "frontThigh",
            "glowChild1",
            "glowChild2",
            "head",
            "hurtChild",
            "jet",
            "knuckles",
            "laser",
            "laserShooter",
            "launcher",
            "ledWindow",
            "leftArm",
            "leftLauncher",
            "leftWall",
            "linkedHead",
            "linkedLog",
            "linkedPlatform",
            "linkedSplash",
            "mainBoss",
            "mainWall",
            "makerParent",
            "parent",
            "parentBlock",
            "parentCheckpoint",
            "parentGeyser",
            "parentPipe",
            "parentPlatform",
            "parentRing",
            "parentStarPost",
            "placeholder",
            "planeChild",
            "plasmaLauncher",
            "platformChild",
            "platformParent",
            "platformReleaser",
            "propeller",
            "pump",
            "reflectionChild",
            "rider",
            "rightArm",
            "rightLauncher",
            "rightWall",
            "robotnik",
            "robotnikParent",
            "robotnikPlatform",
            "seesaw",
            "sensorChild",
            "shell",
            "shellChild",
            "ship",
            "shipChild",
            "shoulder",
            "sourceShip",
            "spikeChild",
            "targetingSensor",
            "topSpike",
            "trailEmitter",
            "turbine",
            "upperArm",
            "walkerFire",
            "waterColumn",
            "wreckingBall"
    );

    private static final Map<FieldKey, RewindFieldPolicy> EXACT_FIELD_POLICIES = Map.ofEntries(
            Map.entry(CNZ_RING_PRIZE_COUNTER, RewindFieldPolicy.CAPTURED),
            // Original-slot fan platform retains its allocated fan by stable object identity.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZCGZFanObjectInstance$FanPlatformChild", "fanChild"), RewindFieldPolicy.CAPTURED),
            // HCZ independently lived ship family: exact parent3/$44, including after boss removal.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossRobotnikShip", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossRobotnikHead", "ship"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossRobotnikHead", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossRobotnikFlame", "ship"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossShipExplosionController", "ship"), RewindFieldPolicy.CAPTURED),
            // MHZ following bursts retain the exact boss even when another graph is nearer.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.MhzEndBossExplosionController", "parent"), RewindFieldPolicy.CAPTURED),
            // Immutable ROM scripts are reloaded through the live slot controller on recreation.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kSlotRingRewardObjectInstance", "spinScript"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kSlotRingRewardObjectInstance", "sparkleScript"), RewindFieldPolicy.TRANSIENT),
            // S1 visual SSTs retain their exact ship identity across independent recreation.
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.S1EggmanVisualComponent", "shipOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(REXON_PARENT, RewindFieldPolicy.CAPTURED),
            Map.entry(REXON_NEXT_HEAD, RewindFieldPolicy.CAPTURED),
            Map.entry(SOL_PARENT, RewindFieldPolicy.CAPTURED),
            // Actual native control owners must survive recreation by stable team identity.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizPlaneIntroInstance", "ownedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczSnowboardIntroInstance", "ownedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszCranePlayerRelease", "ownedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kSSEntryRingObjectInstance", "directedHiddenPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kSSEntryFlashObjectInstance", "directedHiddenPlayer"), RewindFieldPolicy.CAPTURED),
            // The finale triggers this exact Knuckles slot; emeralds keep collecting after the intro retires.
            Map.entry(AIZ_INTRO_COLLECTOR, RewindFieldPolicy.CAPTURED),
            Map.entry(AIZ_EMERALD_COLLECTOR, RewindFieldPolicy.CAPTURED),
            // These lists rebuild from recreated managed children. Exact graph checks own the evidence.
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.FZPlasmaLauncher", "activeBalls"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance", "childBlocks"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.CaterkillerJrHeadInstance", "bodySegments"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.bosses.CPZBossPipe", "segments"), RewindFieldPolicy.TRANSIENT),
            // Settled child identities rebuild these inventories, including flying Sol fireballs.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.badniks.RexonBadnikInstance", "heads"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.badniks.SolBadnikInstance", "fireballs"), RewindFieldPolicy.TRANSIENT),
            // The captured spawn selects the mapping frame/piece from the current art owner.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SmashableGroundObjectInstance$SmashableGroundFragmentInstance", "pieceList"), RewindFieldPolicy.TRANSIENT),
            // The SLZ cache re-scans the restored seesaws before its next gameplay dispatch.
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.Sonic1SLZBossInstance", "seesaws"), RewindFieldPolicy.TRANSIENT),
            // Fresh title child parent2 is native graph identity, not a nearest owner hint.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kFreshTitleCardElementObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kInLevelTitleCardElementObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            // SSZ constructor-only scalars are rebuilt from each immutable recreation spawn.
            // Keep their existing exclusion explicit here; live motion and graph links remain captured.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszBouncyCloudObjectInstance", "baseY"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszBouncyCloudObjectInstance", "x"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszElevatorBarObjectInstance", "x"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszElevatorBarObjectInstance", "baseY"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRetractingSpringObjectInstance", "x"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRetractingSpringObjectInstance", "y"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRetractingSpringObjectInstance", "launches"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRotatingPlatformCarrierObjectInstance", "x"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRotatingPlatformCarrierObjectInstance", "y"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRotatingPlatformCarrierObjectInstance", "widthPixels"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRotatingPlatformObjectInstance", "x"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRotatingPlatformObjectInstance", "y"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierArcObjectInstance", "baseX"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierArcObjectInstance", "baseY"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierArcObjectInstance", "segmentCount"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierBarObjectInstance", "rotator"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierObjectInstance", "x"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierObjectInstance", "y"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierObjectInstance", "rotator"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierObjectInstance", "widthPixels"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierObjectInstance", "mappingFrame"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.EggRoboBadnikInstance", "mode"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.EggRoboBadnikInstance", "group"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.EggRoboShotInstance", "facingLeft"), RewindFieldPolicy.TRANSIENT),
            // loc_9176C reads the exact allocating Gun through parent3 until its last charging tail.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.EggRoboShotInstance", "chargingGun"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaScreenFlash", "holdWhite"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaSonicTrailChild", "subtype"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaSonicTrailChild", "childDx"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaSonicTrailChild", "childDy"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaSonicTrailChild", "priorityWord"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalEscapeShip", "exitFade"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalShipDecoration", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalEscapeScenery", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalEmerald", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalMouth", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalMouth$Button", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalBeam", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalBeam", "mouth"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalCore", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalHand", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalHand$Finger", "parent"), RewindFieldPolicy.CAPTURED),
            // The DEZ eye publishes damage into its exact parent SST, including after recreation.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossEye", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezEndBossBumper", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezEndBossEscape", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezFinalEntrySprite", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezEndBossEnemy", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezEndBossEnemy$Shot", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezEndBossShield", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezEndBossShield$Visor", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossOrb", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossExplosionController", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossArm", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossArm", "crossLink"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossArm$Spike", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossBeam", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossBeam$Foot", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.DezMinibossInstance$Mask", "parent"), RewindFieldPolicy.CAPTURED),
            // The tunnel controller advances its exact independently allocated trail slot.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kDezTunnelLauncherObjectInstance$Controller", "spawner"), RewindFieldPolicy.CAPTURED),
            // Lift geometry writes its exact Draw_Sprite arm slot; preserve it through graph recreation.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kDezLiftPadObjectInstance", "arm"), RewindFieldPolicy.CAPTURED),
            // Tilting sections accumulate into the exact controller SST slot.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kDezTiltingBridgeObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            // DEZ staircase sections read four words on their exact native parent.
            // The identity codec relinks them after complete graph recreation.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kDezStaircaseObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            // LRZ3 undersides must bind to their exact recreated moving platform.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LrzBossPlatformObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LrzEndBossChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LrzAutoscrollObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LrzAutoscrollObjectInstance", "fade"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LrzEndBossExplosion", "parent"), RewindFieldPolicy.CAPTURED),
            // Launcher must retain the exact managed ball after recreation.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LrzSpikeBallLauncherObjectInstance", "ball"), RewindFieldPolicy.CAPTURED),
            // These SOZ SST links remain mutable during native graph teardown.
            // Capture their identities explicitly so both schema restore and the
            // coverage audit agree; constructors deliberately recreate null links.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozHyudoroBodyObjectInstance", "controller"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozHyudoroBodyObjectInstance", "pendingContacts"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozHyudoroCapsuleObjectInstance$Button", "parentRef"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozMinibossChild", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozMinibossChild$Explosions", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozRapelWireObjectInstance", "endpoint"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozRapelWireObjectInstance", "first"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozRapelWireObjectInstance$Segment", "next"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozRapelWireObjectInstance$Segment", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozRapelWireObjectInstance$Segment", "preceding"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozSwingingPlatformObjectInstance", "display"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.RocknBadnikInstance$Legs", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.RocknBadnikInstance$Shell", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SandwormBadnikInstance$Segment", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SkorpBadnikInstance$Tail", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SkorpBadnikInstance$Tail", "previous"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AbstractS3kUprightEggCapsuleInstance", "resultsSolidContactPlayers"), RewindFieldPolicy.CAPTURED),
            // SOZ2 has two previous-link arms and a charge/terminal-particle cycle.
            // Preserve exact identities, including partial allocation prefixes.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozEndBossChild", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozEndBossChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SozEndBossChild", "terminal"), RewindFieldPolicy.CAPTURED),
            // ExplosionRewindState captures the exact configured factory references and
            // rebinds them on recreation. TRANSIENT excludes them only from the generic
            // codec; these construction policies are not omitted from rewind state.
            Map.entry(new FieldKey("com.openggf.level.objects.ExplosionObjectInstance", "animalFactory"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.ExplosionObjectInstance", "pointsFactory"), RewindFieldPolicy.TRANSIENT),
            // FBZ end-boss topology is derived from captured role/subtype words after all SST slots settle.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossInstance", "arms"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossInstance", "joints"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossInstance", "chainLinks"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossInstance", "ship"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossInstance", "weapon"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossInstance", "shipExplosionController"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossInstance", "shipFlame"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AbstractFbzEndBossChild", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossShipExplosionController", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossShipFlameChild", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzRobotnikHeadChild", "ship"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossJointChild", "arm"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossChainLinkChild", "arm"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossChainLinkChild", "joint"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossFlameChild", "weapon"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossShipExplosionController", "ship"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndBossShipFlameChild", "ship"), RewindFieldPolicy.CAPTURED),
            // S3K Caterkiller bodies retain their exact head identity; the head's
            // structural list is rebuilt only after these references resolve.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.CaterkillerJrBodyInstance", "ownerRef"), RewindFieldPolicy.CAPTURED),
            // The prison button is a separate SST object. Preserve its exact parent
            // identity through the compact ObjectReferenceCodec; never infer a parent
            // from coordinates or neighbouring slots after restore.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEggPrisonButtonInstance", "parentRef"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzEndEggCapsuleButtonInstance", "parentRef"), RewindFieldPolicy.CAPTURED),
            // HPZ controller/master child links and Hyper stars use typed
            // ObjectRefId/PlayerRefId sidecars and are relinked through the
            // restore identity table.
            // The glow sidecar owns its optional parent after native slot retirement.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZMasterEmeraldGlowObjectInstance", "parentRef"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZMasterEmeraldObjectInstance", "parentRef"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZMasterEmeraldObjectInstance", "paletteScript"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZMasterEmeraldObjectInstance", "progression"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZMasterEmeraldObjectInstance", "runtime"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZSuperEmeraldReturnEffectObjectInstance", "parentRef"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZSuperEmeraldObjectInstance", "progression"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZSuperEmeraldObjectInstance", "runtime"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HyperSonicStarsObjectInstance", "owner"), RewindFieldPolicy.CAPTURED),
            // HPZ teleporter, beam and route helper relink through typed ObjectRefId sidecars;
            // TestS3kHpzCompatibilityMatrix replays restore across charge, rise, settle and beam deletion.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SSZHPZTeleporterObjectInstance", "beam"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.TeleporterBeamObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HpzTeleporterRouteHelperObjectInstance", "teleporter"), RewindFieldPolicy.CAPTURED),
            // loc_44BF8 reads its collapsing column through $2E(a0) every frame, both to hang
            // from it and to report back with subq.b #1,routine(a1); the debris captures it as a
            // typed ObjectRefId sidecar. TestS3kSszTraversalPlatforms drives the whole collapse.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszCollapsingColumnDebrisObjectInstance", "column"), RewindFieldPolicy.CAPTURED),
            // Obj_SSZGHZBoss's ball and chain is a CreateChild9_TreeList: each link's parent3 is
            // the link before it, not the ship, and the ship keeps the emitter and the whole list.
            // All three are captured as typed ObjectRefId sidecars and relinked on restore;
            // TestS3kSszGhzArenaHeadless drives the drop, the swing and the defeat across it.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszGhzBossChainLinkChild", "chainParent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszGhzBossObjectInstance", "shield"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszGhzBossObjectInstance", "chain"), RewindFieldPolicy.CAPTURED),
            // Obj_SSZMTZBoss allocates one slot that turns itself into the first of seven orbs
            // and allocates the other six; the ship keeps the whole list, each orb keeps the ship
            // through a typed ObjectRefId sidecar. TestS3kSszMtzArenaHeadless drives the orbit,
            // the launch and the defeat across a restore.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMtzBossObjectInstance", "orbs"), RewindFieldPolicy.CAPTURED),
            // Obj_SSZEndBoss keeps the ChildObjDat_7D47A/_7D486/_7D480 after-images in a list and
            // each one keeps the boss; loc_7C91C deletes itself the moment $38 bit 2 clears, so
            // both sides are captured and relinked through typed ObjectRefId sidecars.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaSonicObjectInstance", "trail"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaSonicTrailChild", "parent"), RewindFieldPolicy.CAPTURED),
            // SSZ traversal links are captured as ObjectRefId sidecars and resolved after
            // recreation. Carrier graph and cold-route replay checks exercise their lifetime.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszRotatingPlatformObjectInstance", "carrier"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierArcObjectInstance", "bar"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierArcObjectInstance", "hub"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierBarObjectInstance", "arc"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SszSwingingCarrierObjectInstance", "arc"), RewindFieldPolicy.CAPTURED),
            // loc_7BCB0 polls the final white fade; preserve its managed identity across rewind.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.SszMechaSonicObjectInstance", "finalFade"), RewindFieldPolicy.CAPTURED),
            // SSZ2 crane parent3 graph: generic managed identity capture; cold crane/fight replay
            // recreates the linked claw, decoration and debris instead of a parallel sidecar.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AbstractSszCraneChild", "parent"), RewindFieldPolicy.CAPTURED),
            // $30(a0) on the Mecha Sonic spawner pad: loc_45AB0 reads the boss slot back every
            // frame to decide when to explode, so the pad's reference survives a restore.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SSZHPZTeleporterObjectInstance", "mechaBoss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzExitHallInstance", "hallRecord"), RewindFieldPolicy.TRANSIENT),
            // Boss childComponents is an identity-bearing live graph. The compact collection
            // codec retains its exact managed children and their roles for restore/relink.
            Map.entry(new FieldKey("com.openggf.level.objects.boss.AbstractBossInstance", "childComponents"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.Sonic1BossBlockInstance", "grabbingBoss"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance", "cylinders"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.Sonic1ScrapEggmanInstance$ScrapEggmanButton", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.bosses.Sonic1SYZBossInstance", "grabbedBlock"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1EggPrisonButtonObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1EggPrisonObjectInstance", "buttonObject"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1EggPrisonObjectInstance", "lastPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1EndingSonicObjectInstance", "emeraldMaster"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1EndingSonicObjectInstance", "emeralds"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1TryAgainEggmanObjectInstance", "textRenderer"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1GrassFireObjectInstance", "children"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1GrassFireObjectInstance", "parentPlatform"), RewindFieldPolicy.CAPTURED),
            // Grass Fire must remain compact-schema eligible so required parent/list refs are captured.
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1GrassFireObjectInstance", "slopeData"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1GlassBlockObjectInstance", "reflectionChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1JunctionObjectInstance", "childInstance"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1JunctionObjectInstance", "controlledPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1LargeGrassyPlatformObjectInstance", "fireChildren"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1LargeGrassyPlatformObjectInstance", "walkerFire"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1LavaGeyserObjectInstance", "makerParent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1LavaGeyserObjectInstance", "parentGeyser"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1LavaWallObjectInstance", "mainWall"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1BumperObjectInstance", "pendingTouchedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1BumperObjectInstance", "extraPendingTouchCentreX"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1BumperObjectInstance", "extraPendingTouchCentreY"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1SeesawObjectInstance", "extraStandingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1PoleThatBreaksObjectInstance", "controlledPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1PoleThatBreaksObjectInstance", "touchPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1FloatingBlockObjectInstance", "syz3TunnelRealBlock"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1FloatingBlockObjectInstance", "syz3TunnelProxyBlock"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1SpikedBallChainObjectInstance$ChainChild", "artKey"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1SpikedBallChainObjectInstance$ChainChild", "frame"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1SpikedBallChainObjectInstance$ChainChild", "collisionType"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1SpikedBallChainObjectInstance$ChainChild", "originX"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1TeleporterObjectInstance", "controlledPlayer"), RewindFieldPolicy.CAPTURED),
            // Caterkiller head/body linkage is structural, rebuilt on restore: each restored
            // body re-registers with the nearest live head (adoptBodySegmentForRewind) and the
            // parent chain + back-reference are rebuilt from restore order (relinkForRewind),
            // mirroring the already-structural 'head' ref (STRUCTURAL_OBJECT_FIELD_NAMES).
            // Capturing these identity references instead would fight the relink rebuild.
            // Covered by TestS1BadnikChildGraphRewind.
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.badniks.Sonic1CaterkillerBadnikInstance", "bodySegments"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.badniks.Sonic1CaterkillerBodyInstance", "parentState"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.badniks.Sonic1OrbinautBadnikInstance", "spikes"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.badniks.GrabberBadnikInstance", "grabbedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.badniks.GrabberBadnikInstance", "pendingGrabPlayer"), RewindFieldPolicy.CAPTURED),
            // CPZ spin tube fully object-controls each rider along a per-character path; losing the
            // per-player traversal slot across rewind strands a mid-path player frozen (the tube restarts
            // every character at state 0 and only re-detects players inside the entry box).
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.CPZSpinTubeObjectInstance", "characterStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.EggPrisonButtonObjectInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.EggPrisonObjectInstance", "buttonObject"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.EggPrisonObjectInstance", "lastPlayer"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.BreakablePlatingObjectInstance", "lastNativeMainPlayer"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.FallingPillarObjectInstance", "childInstance"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.FlipperObjectInstance", "animationState"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.FlipperObjectInstance", "launchCooldown"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.FlipperObjectInstance", "lockedPlayerPrevSuppressed"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.FlipperObjectInstance", "playerFlipperState"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.LauncherBallObjectInstance", "playerCooldowns"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.LauncherBallObjectInstance", "playerStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.LauncherSpringObjectInstance", "playerStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MCZRotPformsObjectInstance", "children"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MCZRotPformsObjectInstance", "initialized"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MCZRotPformsObjectInstance", "moveTable"), RewindFieldPolicy.TRANSIENT),
            // Inverse Obj6A owner linkage is rebuilt from captured children after restore settles.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MCZRotPformsObjectInstance", "owner"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MCZBrickObjectInstance", "displayChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZLauncherObjectInstance", "playerStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SidewaysPformObjectInstance", "linkedPlatform"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SlidingSpikeObjectInstance", "peer"), RewindFieldPolicy.CAPTURED),
            // The speed launcher consumes the standing mask from its last platform pass.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SpeedLauncherObjectInstance", "standingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SpiralObjectInstance", "cylinderAngles"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SpiralObjectInstance", "ridingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.bosses.ARZBossArrow", "mainBoss"), RewindFieldPolicy.CAPTURED),
            // Obj11 bridge subsprite children (s2.asm:21966-21988) are real SST
            // occupants, but the parent/child links between them are rebuilt by
            // the segment's own recreate path
            // (BridgeSegmentObjectInstance#recreateForRewind ->
            // BridgeObjectInstance#adoptSegmentForRewind), exactly like
            // LbzTubeElevatorInstance#overlayChild and
            // SnaleBlasterBadnikInstance#cover. The links are declared
            // `transient` on the fields themselves; no policy entry belongs here.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.PointPokeyObjectInstance", "slotMachineManager"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.ForcedSpinObjectInstance", "sonicStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.ForcedSpinObjectInstance", "tailsStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.ForcedSpinObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZPoppingPlatformObjectInstance", "mainLockOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZPoppingPlatformObjectInstance", "sidekickLockOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZPoppingPlatformObjectInstance", "extensionLockedPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZSpringObjectInstance", "extensionPendingHorizontalLaunch"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZSpringObjectInstance", "extensionHorizontalPushingThisFrame"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZSpringObjectInstance", "mainHorizontalStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.OOZSpringObjectInstance", "sidekickHorizontalStateOwner"), RewindFieldPolicy.CAPTURED),
            // recreateForRewind passes the spring wall's immutable program choice to its constructor.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MTZSpringWallObjectInstance", "cancelsGlide"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MTZSpinTubeObjectInstance", "mainStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MTZSpinTubeObjectInstance", "sidekickStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MTZSpinTubeObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.NutObjectInstance", "mainStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.NutObjectInstance", "sidekickStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.NutObjectInstance", "extensionPlayerStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.RivetObjectInstance", "lastNativeMainPlayer"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SeesawBallObjectInstance", "originalSpawn"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SeesawObjectInstance", "standingPlayer1"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SeesawObjectInstance", "standingPlayer2"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SeesawObjectInstance", "extensionStandingPlayers"), RewindFieldPolicy.CAPTURED),
            // Engine-extension sidekicks need independent durable Obj80 grab/cooldown state.
            // The map codec stores PlayableEntity keys as PlayerRefId values through the
            // ObjectManager identity context, preserving identity across recreated players.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MovingVineObjectInstance", "extraPlayerGrabbed"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MovingVineObjectInstance", "extraPlayerReleaseDelay"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MovingVineObjectInstance", "player1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.MovingVineObjectInstance", "player2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SpringboardObjectInstance", "launchPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SuperSonicStarsObjectInstance", "player"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.SwingingPlatformObjectInstance", "displayChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.TornadoObjectInstance", "controlledPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.TornadoObjectInstance", "thrusterFollowerChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.VineSwitchObjectInstance", "player1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.VineSwitchObjectInstance", "player2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.VineSwitchObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            // Extra sidekicks extend Obj8B beyond its native P2 byte; keep each crossing
            // latch keyed by the stable rewind player id rather than live object identity.
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.WFZPalSwitcherObjectInstance", "extraPlayerPastTrigger"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic1.objects.Sonic1RunningDiscObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.WFZPalSwitcherObjectInstance", "mainStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.WFZPalSwitcherObjectInstance", "sidekickStateOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.BridgeObjectInstance", "extensionLogIndices"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance", "endingControlledPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AbstractS3kFloatingEndEggCapsuleInstance", "explosionController"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AbstractS3kUprightEggCapsuleInstance", "explosionController"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzLoweringGrappleObjectInstance", "player1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzLoweringGrappleObjectInstance", "player2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzLoweringGrappleObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzRollingDrumInstance", "player1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzRollingDrumInstance", "player2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzRollingDrumInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzExplodingTriggerInstance", "extensionTouchers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzExplodingTriggerInstance", "pendingPlayer1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzExplodingTriggerInstance", "pendingPlayer2Owner"), RewindFieldPolicy.CAPTURED),
            // Compatibility owner references are live player identities. Compact capture
            // serializes them as PlayerRefId values so recreated player instances replace,
            // rather than coexist with, stale pre-rewind references.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Aiz2EndEggCapsuleInstance", "nativeP2EndingPoseOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Aiz2EndEggCapsuleInstance", "extensionEndingPoseStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizHollowTreeObjectInstance", "mainOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizHollowTreeObjectInstance", "nativeP2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizHollowTreeObjectInstance", "extensionRideStates"), RewindFieldPolicy.CAPTURED),
            // These admitted native graphs must rebind their live owner/child identities.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizHollowTreeObjectInstance", "exitLookout"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizBombExplosionInstance", "difficultyOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizHollowTreeObjectInstance", "lastDecision"), RewindFieldPolicy.TRANSIENT),
            // AIZ collapsing log bridge: once collapsing it stops being a solid surface (onSolidContact no longer
            // fires), so an empty standingPlayers cannot self-heal and the collapse/final loops never knock the
            // stranded rider off; ejectedPlayers guards a knocked-off rider from re-standing/double-ejecting.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizCollapsingLogBridgeObjectInstance", "standingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizCollapsingLogBridgeObjectInstance", "ejectedPlayers"), RewindFieldPolicy.CAPTURED),
            // AIZ drawbridge loc_2B452 returns without a solid pass throughout its countdown.
            // Retain the native standing latch, including riders who jumped, for the delayed eject.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizDrawBridgeObjectInstance", "standingPlayers"), RewindFieldPolicy.CAPTURED),
            // AIZ flipping bridge never terminates; each per-segment solid frame re-adds standing players via
            // onSolidContact, so an empty list self-heals next frame (mirrors SeesawObjectInstance standing refs).
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizFlippingBridgeObjectInstance", "standingPlayers"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizEndBossInstance", "defeatExplosionController"), RewindFieldPolicy.DEFERRED),
            // Hardware queue facades/handles are rebound from their captured ledger ordinals after restore.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizEndBossInstance", "bossArtQueue"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizEndBossInstance", "bossArtHandle"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizPlaneIntroInstance", "introSpriteArtQueue"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizPlaneIntroInstance", "planeArtHandle"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizPlaneIntroInstance", "emeraldArtHandle"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZLargeFanObjectInstance", "artQueue"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZLargeFanObjectInstance", "artHandle"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZWaterWallObjectInstance", "artQueue"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZWaterWallObjectInstance", "artHandle"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance", "queuedResultsArt"), RewindFieldPolicy.TRANSIENT),
            // Results checkpoints share the immutable output in their typed subclass extra.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance", "claimedResultsArt"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossGeyserCutscene", "artQueue"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossGeyserCutscene", "artHandle"), RewindFieldPolicy.TRANSIENT),
            // LBZ2 swing children can be captured before their owner. Bind native parent3
            // by identity after graph reconstruction, never by the nearest cameo.
            Map.entry(LBZ_SWING_PARENT, RewindFieldPolicy.CAPTURED),
            // The ship child rebinds to the nearest recreated live ship; its accumulator remains captured.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Lbz2RobotnikShipInstance$GradualCameraMaxXChild", "parent"), RewindFieldPolicy.TRANSIENT),
            // Three live AIZ miniboss barrels make nearest-object reconstruction
            // ambiguous after FallingShot teleports to its camera-relative drop.
            // FallingShot captures its live barrel by ObjectRefId; the grandparent
            // control address is a captured scalar and survives physical replacement.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizMinibossNapalmProjectile", "barrel"), RewindFieldPolicy.CAPTURED),
            // Common/falling shots can belong to the cutscene or fight graph. Their
            // camera-relative launch XY cannot identify the firing barrel/boss.
            // A pure spawn shell binds these exact live ObjectRefs in phase two.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizMinibossDebrisChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizMinibossBarrelShotChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizMinibossBarrelShotChild", "barrel"), RewindFieldPolicy.CAPTURED),
            // Barrel-shot flares capture numeric parent3: cleared/recycled SST headers remain readable.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizFallingLogObjectInstance$FallingLogChild", "linkedSplash"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizFallingLogObjectInstance$SplashChild", "linkedLog"), RewindFieldPolicy.CAPTURED),
            // Ride-vine link chains carry the rendered swing/deploy state of a ride mechanic.
            // A live rewind hold renders restored state WITHOUT re-running update(), so a
            // dropped chain would show the vine links detached from the captured root/handle
            // mid-ride. The sibling root Segment `first` is already captured (it matches the
            // in-place plain-state-holder gate); capturing the Segment[] keeps the whole vine
            // coherent. CAPTURED is safe: Segment is a codec-backed plain-state-holder and the
            // final array restores in place (fixed length 3 / segmentCount-1 from the spawn
            // subtype, so the recreated length always matches). Covered by TestAizRideVineRewind.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizGiantRideVineObjectInstance", "chain"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizRideVineObjectInstance", "chain"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizSpikedLogObjectInstance$SpikedLogCollisionChild", "parent"), RewindFieldPolicy.CAPTURED),
            // Cross-frame per-player fire-refresh reject counter; without an explicit CAPTURED
            // policy the identity-keyed map drops the class onto the generic scalar path.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizTransitionFloorObjectInstance", "zeroDistanceRejects"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.ClamerObjectInstance", "springChildSlot"), RewindFieldPolicy.CAPTURED),
            // Collapsing bridge wave: riders are seeded once at the collapse trigger and isSolidFor is true only
            // for seeded riders during the wave; an empty set after a mid-wave restore drops every rider early
            // (support lost immediately) and never re-seeds (the trigger will not re-run).
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CollapsingBridgeObjectInstance", "collapseWaveRiders"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CutsceneKnucklesRockChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CutsceneKnucklesCnz2AInstance", "blockingWall"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CutsceneKnuxCnz2WallInstance", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CutsceneKnucklesMhz2Instance$Mhz2KnucklesLiftChild", "player"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CutsceneKnucklesMhz2Instance$Mhz2KnucklesRouteSwitchChild", "parent"), RewindFieldPolicy.CAPTURED),
            // Capture both sides of the live boss/proxy identity link.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance", "hitProxy"), RewindFieldPolicy.CAPTURED),
            // loc_764C4 follows the exact native parent3; proximity is never reconstruction authority.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.MhzEndBossHitProxyChild", "parent"), RewindFieldPolicy.CAPTURED),
            // loc_76674 retires spikes through that same exact parent status owner.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.MhzEndBossSpikeChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MadmoleBadnikInstance$SideDrillChild", "capturedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MadmoleBadnikInstance$SideDrillChild", "releaseTargetPlayer"), RewindFieldPolicy.CAPTURED),
            // Per-frame TouchResponse scratch, cleared at the start of every update before any snapshot
            // boundary (always null when captured). Central TRANSIENT instead of a per-object annotation.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MadmoleBadnikInstance$SideDrillChild", "pendingCapturePlayer"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MegaChopperBadnikInstance", "capturedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MegaChopperBadnikInstance", "pendingMainPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MegaChopperBadnikInstance", "pendingSidekickPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MushmeanieBadnikInstance", "shellChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.MushmeanieBadnikInstance$ShellChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.DragonflyBadnikInstance$LinkedBodyChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.DragonflyBadnikInstance$LinkedBodyChild", "followAnchor"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.DragonflyBadnikInstance$WingChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SnaleBlasterBadnikInstance", "cover"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SpikerBadnikInstance", "leftLauncher"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SpikerBadnikInstance", "pendingLaunchPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SpikerBadnikInstance", "rightLauncher"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SpikerBadnikInstance", "topSpike"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SpikerBadnikInstance$SpikerSideLauncherChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.SpikerBadnikInstance$SpikerTopSpikeChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TurboSpikerBadnikInstance", "shellChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TurboSpikerBadnikInstance", "waterfallOverlayChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TurboSpikerBadnikInstance$TurboSpikerShellChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TurboSpikerBadnikInstance$TurboSpikerShellChild", "trailEmitter"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TurboSpikerBadnikInstance$TurboSpikerTrailEmitter", "shell"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TurboSpikerBadnikInstance$TurboSpikerWaterfallOverlayChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MgzEndBossKnuxEggCapsuleInstance", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.CnzEndBossInstance", "endCannon"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.CnzEndBossInstance", "magnetChild"), RewindFieldPolicy.CAPTURED),
            // ChildObjDat_6EDE4 encodes the signed field offset in the captured spawn subtype;
            // CnzEndBossFieldChild.recreateForRewind() deterministically reconstructs it.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.CnzEndBossFieldChild", "xOffset"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossInstance", "cameraGate"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance", "arenaCameraGate"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance", "effectChildren"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance", "extendedFrostCaptures"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance", "nativeP1FrostCaptureOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance", "nativeP2FrostCaptureOwner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance", "robotnikExplosionController"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance", "structuralChildren"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance$MhzEndBossWalkoffPrepChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.MhzEndBossRobotnikShipFlameInstance", "parent"), RewindFieldPolicy.CAPTURED),
            // Per-player pole ride state: latch flag + trackFixed position accumulator (integrates
            // x-speed each frame) + inner-track flag. Cross-frame; identity-keyed map needs an
            // explicit CAPTURED policy or the whole map is silently skipped from the compact set.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzBarberPoleObjectInstance", "riders"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzBumperObjectInstance", "pendingPrimaryTouch"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzBumperObjectInstance", "pendingSidekickTouch"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Cnz2CutsceneButtonInstance", "spawnedFlash"), RewindFieldPolicy.CAPTURED),
            // The button's captured spawnedFlash identity is authoritative; the flash relinks
            // this inverse owner reference in afterRewindRestoreSettled().
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzLightsFlashChildInstance", "owner"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzCannonInstance", "capturedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzCannonInstance", "releasedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzCylinderInstance", "releasedJumpSolidSkipPlayer"), RewindFieldPolicy.CAPTURED),
            // Per-player attach latch that gates the one-time attach setup (animation restart +
            // stick_to_convex); dropping it re-runs the setup and restarts the ride animation
            // one frame after a mid-ride rewind restore.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzGiantWheelInstance", "attachedPlayers"), RewindFieldPolicy.CAPTURED),
            // Native teleporter/beam links retain exact managed identities through generic restore.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzTeleporterInstance", "beam"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczTeleporterInstance", "beam"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzMinibossCoilInstance", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzMinibossSparkInstance", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzMinibossInstance", "defeatExplosionController"), RewindFieldPolicy.DEFERRED),
            // Per-player lift countdown (subtype-scaled timer decremented each lift frame);
            // dropping it resets or aborts the tube lift on a mid-lift rewind restore.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzVacuumTubeInstance", "activeLiftFrames"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzWaterLevelCorkFloorInstance", "corkFloor"), RewindFieldPolicy.CAPTURED),
            // Per-player cage ride state: latch/phase/rideAngle/cooldown/standingBit. Cross-frame.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzWireCageObjectInstance", "riders"), RewindFieldPolicy.CAPTURED),
            // effectiveVelTable is a derived reference to a static constant fragment-velocity
            // table, re-selected identically from subtype/config on recreateForRewind; it has
            // no per-frame state to capture and no int[][] codec, so capturing it would knock
            // CorkFloor onto the generic path and silently drop the CAPTURED rollingBreakPlayer.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CorkFloorObjectInstance", "effectiveVelTable"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CorkFloorObjectInstance", "rollingBreakPlayer"), RewindFieldPolicy.CAPTURED),
            // Immutable glow layout metadata is reconstructed from captured ObjectSpawn.subtype.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizIntroEmeraldGlowChild", "variant"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizIntroEmeraldGlowChild", "xOffset"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AizIntroEmeraldGlowChild", "yOffset"), RewindFieldPolicy.TRANSIENT),
            // Gumball live child links are rebuilt from the restored child graph in
            // afterRewindRestoreSettled(). Capturing them as object refs can crash
            // after the dispenser/springs have been removed from ObjectManager while
            // the machine still retains stale Java references.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.GumballMachineObjectInstance", "dispenser"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.GumballMachineObjectInstance", "springOriginalPositions"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.GumballMachineObjectInstance", "springs"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HczMinibossInstance", "rockets"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HczMinibossInstance", "rocketTouchChildren"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HczMinibossInstance", "vortexBubbles"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HczMinibossInstance$VortexBubbleChild", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HczMinibossInstance", "vortexControlledPlayers"), RewindFieldPolicy.CAPTURED),
            // HCZ traversal objects retain the actual native-slot owner across roster
            // reorder/replacement. Player-reference codecs serialize these as stable
            // PlayerRefId values; extension maps use the same identity table for keys.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZBreakableBarObjectInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZBreakableBarObjectInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZBreakableBarObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZConveyorBeltObjectInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZConveyorBeltObjectInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZConveyorBeltObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZHandLauncherObjectInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZHandLauncherObjectInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZHandLauncherObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZTwistingLoopObjectInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZTwistingLoopObjectInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZTwistingLoopObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossWaterColumn", "player1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossWaterColumn", "player2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossWaterColumn", "extensionGrabbed"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossBladeImpactExplosion", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.HczEndBossEggCapsuleButton", "parent"), RewindFieldPolicy.CAPTURED),
            // The preceding native CA turret graph restores the same exact SST
            // parent/sibling edges. Constructor-only links would orphan its shells.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance$BossChild", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance$LaserHeadChild", "segment"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance$MuzzleLaserChild", "head"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance$GunPodChild", "segment"), RewindFieldPolicy.CAPTURED),
            // LBZ Big Arm is a native multi-slot graph. These fields must use
            // ObjectRefId capture; geometric/nearest reconstruction is
            // ambiguous for the two arm segments and the later explosion set.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "armController"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "capsuleChild"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "escapeFlame"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "escapeFloor"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "defeatExplosionController"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "children"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "graphChildren"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "childOrder"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance", "childOrdinals"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$BossChild", "boss"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$ArmSegmentChild", "controller"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$ArmKinematicJointChild", "controller"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$GrabOwnerChild", "controller"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$GrabOwnerChild", "grabbedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$EscapeFloorChild", "explosions"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$EscapeFloorChild", "emitters"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$EscapeFloorExplosionChild", "floor"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$EscapeExplosionEmitterChild", "floor"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$EscapeExplosionEmitterChild", "explosionController"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance$BigArmExplosionControllerChild", "emitterParent"), RewindFieldPolicy.CAPTURED),
            // Fixed 2-slot rider array whose RiderState holds a live player reference plus the
            // cross-frame twist angle / horizontal-swing distance. A final array of a
            // reference-bearing plain state holder is not auto-captured by the scalar policy
            // (isSupportedValueType rejects it) and, because the class has other scalar fields,
            // it stays compact-eligible while silently dropping the whole rider array without
            // this explicit CAPTURED policy.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HCZSpinningColumnObjectInstance", "riders"), RewindFieldPolicy.CAPTURED),
            // Test/diagnostic handle only. Capture-cloud behavior is owned by its
            // independent SST; the parent never reads this link during gameplay,
            // and it may outlive the child's registered rewind identity.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczFreezerObjectInstance", "lastCaptureCloud"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczFreezerObjectInstance$CaptureCloud", "frozenBlock"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczFreezerObjectInstance$FrozenPlayerBlock", "capturedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczMinibossExplosionControllerChild", "parent"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczCrushingColumnObjectInstance$BottomDecoration", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczIceSpikesObjectInstance$SpikeHurtChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczSegmentColumnObjectInstance$Segment", "mappingFrame"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczSegmentColumnObjectInstance$Segment", "previous"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.IczSegmentColumnObjectInstance$Segment", "root"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Lbz2RobotnikShipInstance", "attachedKnuckles"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Lbz2RobotnikShipInstance", "carriedPlayer"), RewindFieldPolicy.CAPTURED),
            // Keep only registered children; their unload hooks remove retired identities.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Lbz2RobotnikShipInstance", "spawnedChildren"), RewindFieldPolicy.CAPTURED),
            // OpenGGF extension: launch progress belongs to player identity so roster changes
            // cannot transfer or discard another sidekick's native launcher sequence.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzPlayerLauncherInstance", "countersByPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzRideGrappleInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzRideGrappleInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzRideGrappleInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzTubeElevatorInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzTubeElevatorInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzTubeElevatorInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzCupElevatorInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzCupElevatorInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzCupElevatorInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzSpiralTubeInstance", "p1Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzSpiralTubeInstance", "p2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzSpiralTubeInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.bosses.LbzEndBossInstance", "deferredExplosionControllerChild"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzMinibossInstance", "defeatExplosionController"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzMinibossInstance", "knucklesFightParent"), RewindFieldPolicy.CAPTURED),
            // The MGZ zoom source is immutable ROM art loaded lazily for an instance-local
            // renderer. Pattern[] and renderer fields already use declared-type transient policy.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MgzDrillingRobotnikInstance", "airZoomCueSourceRaster"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MgzDrillingRobotnikInstance", "endBossDefeatExplosionController"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MgzMinibossInstance$DrillArmChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MgzMinibossInstance$KnucklesSpikePlatformChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZTopLauncherObjectInstance", "child"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZTopPlatformObjectInstance", "playerStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZDashTriggerObjectInstance", "noSpindashIntentFrames"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZPulleyObjectInstance", "grabbedPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZPulleyObjectInstance", "nativeP2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZPulleyObjectInstance", "extensionGrabStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZTwistingLoopObjectInstance", "nativeP2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MGZTwistingLoopObjectInstance", "extensionPlayerStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AutoSpinObjectInstance", "nativeP2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AutoSpinObjectInstance", "extensionPastTrigger"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AutomaticTunnelObjectInstance", "nativeP2Owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AutomaticTunnelObjectInstance", "extensionStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CnzCylinderInstance", "extensionRiderStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomParachuteObjectInstance", "grabbedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomParachuteObjectInstance", "nativeP2GrabbedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CutsceneKnucklesMhz1Instance", "parentButton"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.CutsceneKnucklesMhz1PeerInstance", "parent"), RewindFieldPolicy.CAPTURED),
            // FBZ constructor-derived final configuration is recreated exactly from
            // ObjectSpawn. Keep every disposition explicit here: a broad final-scalar
            // rule would hide genuinely mutable final state in future object classes.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzBentPipeObjectInstance", "frame"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzBentPipeObjectInstance", "sizeIndex"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzChainLinkObjectInstance", "horizontalMode"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzChainLinkObjectInstance", "rangePixels"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzCloudInstance", "selector"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzCloudInstance", "addressSlot"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzCloudInstance", "mappingFrame"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzDezPlayerLauncherObjectInstance", "anchorX"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzDisappearingPlatformObjectInstance", "animation"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzDisappearingPlatformObjectInstance", "mask"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzDisappearingPlatformObjectInstance", "offset"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzFloatingPlatformObjectInstance", "anchorX"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzFloatingPlatformObjectInstance", "movementMode"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzFloatingPlatformObjectInstance", "phase"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMagneticPlatformObjectInstance", "maximumRise"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMagneticSpikeBallObjectInstance", "kind"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMissileLauncherObjectInstance", "burst"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMissileLauncherObjectInstance", "companion"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMissileLauncherObjectInstance", "interval"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMissileLauncherObjectInstance", "phase"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzPistonObjectInstance", "cull"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzPistonObjectInstance", "travel"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzPlatformBlocksObjectInstance", "frame"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzPlatformBlocksObjectInstance", "travel"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzPlatformBlocksObjectInstance", "width"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzScrewDoorObjectInstance", "animation"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzScrewDoorObjectInstance", "height"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzScrewDoorObjectInstance", "horizontal"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzScrewDoorObjectInstance", "legacy"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzScrewDoorObjectInstance", "negative"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzScrewDoorObjectInstance", "trigger"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzScrewDoorObjectInstance", "width"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzSnakePlatformObjectInstance", "route"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzSpinningPoleObjectInstance", "height"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzWallMissileObjectInstance", "interval"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzWireCageObjectInstance", "rangePixels"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzWireCageObjectInstance", "verticalMode"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzWireCageStationaryObjectInstance", "travelAngle"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzWireCageStationaryObjectInstance", "travelExtent"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.BlasterBadnikInstance", "magneticCapable"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TechnoSqueekBadnikInstance", "verticalMotion"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.TechnoSqueekBadnikInstance", "attachment"), RewindFieldPolicy.TRANSIENT),
            // FBZ live family links use captured stable SST metadata to relink after
            // restore. These non-standard names need exact central dispositions; the
            // common parent/boss/arm names are covered by the structural-name policy.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMagneticPendulumChainObjectInstance", "endpoint"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMagneticPendulumEndpointObjectInstance", "chain"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMagneticPendulumObjectInstance", "endpoint"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMinibossArmChild", "next"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMinibossArmChild", "terminal"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMinibossChainLink", "previous"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzMinibossChainLink", "next"), RewindFieldPolicy.TRANSIENT),
            // FBZ2 subboss family references are reconstructed from captured family-slot and
            // native-role scalars after the restore graph settles (TestFbz2SubbossRewind).
            // Keep these exact because root/corner/upperLeft/upperRight are not globally
            // structural names outside this object family.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.AbstractFbz2SubbossChild", "root"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Fbz2SubbossInstance", "upperLeft"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Fbz2SubbossInstance", "upperRight"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Fbz2SubbossSolidSideChild", "corner"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzSpiderCraneCompanionObjectInstance", "owner"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.FbzSpiderCraneObjectInstance", "companion"), RewindFieldPolicy.TRANSIENT),
            // The chain recovers its structural owner from the captured construction family.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LrzSwingingSpikeBallObjectInstance$ChainDisplayGroup", "owner"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.badniks.BlasterProjectileObjectInstance", "owner"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Mhz1CutsceneButtonInstance", "spawnedKnuckles"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Mhz1CutsceneButtonInstance", "spawnedDoor"), RewindFieldPolicy.CAPTURED),
            // The queue service is session-owned and is reacquired from the captured
            // hardware-work ordinal after restore; Java service identity is not state.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Mhz1CutsceneButtonInstance", "knuxPeerArtQueue"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Mhz1CutsceneDoorInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Mhz1CutsceneKnucklesInstance$Mhz1CutscenePlayerTwoStopper", "owner"), RewindFieldPolicy.CAPTURED),
            // Obj_MHZTwistedVine/sub_3DCD0 and sub_3DE80 keep native P1/P2
            // standing bits until exit. Entry windows cannot reconstruct a
            // rider halfway through the curve; capture stable player identities.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzTwistedVineObjectInstance", "activePlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzStickyVineObjectInstance", "capturedPlayer"), RewindFieldPolicy.CAPTURED),
            // Obj_MHZMushroomCap keeps each character's last airborne y_vel at $30/$32(a0)
            // and its standing bits in status(a0) (MHZMushroomCap_BounceCharacter,
            // sonic3k.asm:82323-82357). Neither can be re-derived once a rider stands on the cap;
            // the restored cap otherwise re-records the landed y_vel and bounces at -$680.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomCapObjectInstance", "previousYVelocities"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomCapObjectInstance", "standingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomCapObjectInstance", "lastLaunchFrames"), RewindFieldPolicy.CAPTURED),
            // Obj_MHZCurledVine keeps the P1/P2 curl segment at $36/$37 beside the standing bits
            // (loc_3E8A2, sonic3k.asm:82844-82853); sub_3E9C6's continued ride contours without
            // loc_1E45A's landing -1 (sonic3k.asm:82982-83018).
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzCurledVineObjectInstance", "standingSegmentIndices"), RewindFieldPolicy.CAPTURED),
            // The catapult's riders mirror the standing bits that the next update's launch tests
            // (sub_3FA26/sub_3FA5A, sonic3k.asm:84352-84394), so they cross the snapshot boundary;
            // the dropping platform releases its standing riders when it moves.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomCatapultObjectInstance", "parentRiders"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomCatapultObjectInstance", "childRiders"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMushroomPlatformObjectInstance", "standingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMinibossFlameInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzMinibossEscapeShardInstance", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzSwingBarHorizontalObjectInstance", "hangStates"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzSwingBarHorizontalObjectInstance", "hangingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.MhzSwingBarVerticalObjectInstance", "playerStates"), RewindFieldPolicy.CAPTURED),
            // HPZ sanctuary children preserve their controller identity through
            // ObjectRefId capture and two-phase restore (manual for pedestals,
            // compact object-reference codec for falling crystals).
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZSuperEmeraldObjectInstance", "parentRef"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.HPZSanctuaryFallingCrystalObjectInstance", "parentRef"), RewindFieldPolicy.CAPTURED),
            // Pending-touch latch mirroring CnzBumperObjectInstance: the touch listener records the
            // colliding sprite here and the update loop consumes+clears it one frame later to apply
            // the bounce response outside the touch callback.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoBumperObjectInstance", "pendingPrimaryTouch"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoBumperObjectInstance", "pendingSidekickTouch"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoEnergyTrapObjectInstance", "capturedPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoEnergyTrapObjectInstance$EnergyTrapBeamChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoEnergyTrapObjectInstance$EnergyTrapColumnChild", "parent"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoFlipperObjectInstance", "lockedPlayer"), RewindFieldPolicy.CAPTURED),
            // Sibling of lockedPlayer: ROM Obj_PachinkoFlipper keeps one standing counter
            // byte per rider ($36(a0) for Player_1, $37(a0) for Player_2,
            // sonic3k.asm:96435-96443), so the engine carries one lock reference each.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoFlipperObjectInstance", "lockedSidekick"), RewindFieldPolicy.CAPTURED),
            // Native parent3 points to the actual container through item expiry/recreation.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.GumballItemObjectInstance", "parentRef"), RewindFieldPolicy.CAPTURED),
            // Same-SST reward contents are owned by Pachinko's private RewardState,
            // not an ObjectRef to a separately managed child. Other scalars remain compact.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoItemOrbObjectInstance", "rewardItem"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.PachinkoMagnetOrbObjectInstance", "playerStates"), RewindFieldPolicy.CAPTURED),
            // Results children capture parentSlot and relink this structural SST pointer in
            // afterRewindRestoreSettled. The forced and in-place graph paths are covered by
            // TestS3kResultsKosQueueAndChildren.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kResultsElementObjectInstance", "parentResults"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance", "playerRef"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kSlotBonusCageObjectInstance", "controller"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kSlotRingRewardObjectInstance", "controller"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.S3kSlotSpikeRewardObjectInstance", "controller"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SinkingMudObjectInstance", "trackedPlayers"), RewindFieldPolicy.TRANSIENT),
            // Obj_SinkingMud keeps each character's surface depth and standing bit in its own
            // RAM between frames (sonic3k.asm:68540-68701); a restore that drops them resets a
            // sinking player to the full $30 surface. killedThisFrame is cleared at the top of
            // every update before it is read, so it is re-derived.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SinkingMudObjectInstance", "rawSurfaceByPlayer"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SinkingMudObjectInstance", "standingNextUpdate"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SinkingMudObjectInstance", "killedThisFrame"), RewindFieldPolicy.TRANSIENT),
            // The LBZ falling platform releases the riders recorded by the solid pass when its
            // fall timer expires in a later update; the standing set crosses the snapshot boundary.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.LbzMovingPlatformObjectInstance", "standingPlayers"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kInvincibilityStarsObjectInstance", "player"), RewindFieldPolicy.TRANSIENT),
            // Super Tails Flickies are recreated as a live dynamic effect; preserve the
            // owning player while their target reservations remain stable ObjectRefIds.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.SuperTailsFlickyFlockObjectInstance", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kMonitorObjectInstance", "animationState"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kMonitorObjectInstance", "p1SolidContact"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kMonitorObjectInstance", "p2SolidContact"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kMonitorObjectInstance", "p2RecentlyClearedSolidContact"), RewindFieldPolicy.DEFERRED),
            // Per-frame horizontal-spring collision scratch. update() clears it before
            // recomputing proactive spring hits, so it must never cross a rewind boundary.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kSpringObjectInstance", "proactiveTriggeredThisUpdate"), RewindFieldPolicy.TRANSIENT),
            // The immutable transitionIntent carries an optional stable parent
            // ObjectRefId. Unmanaged parents intentionally encode no id.
            Map.entry(new FieldKey("com.openggf.game.sonic3k.objects.Sonic3kSSEntryFlashObjectInstance", "parentRing"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.AbstractBadnikInstance", "destructionConfig"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.AbstractMonitorObjectInstance", "effectTarget"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.AbstractObjectInstance", "dynamicSpawn"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.AbstractObjectInstance", "spawn"), RewindFieldPolicy.TRANSIENT),
            // Lifecycle metadata is represented by DynamicObjectEntry.constructionFamily,
            // not captured a second time as a compact/raw Java reference.
            Map.entry(new FieldKey("com.openggf.level.objects.AbstractObjectInstance", "rewindConstructionParent"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.AbstractObjectInstance", "rewindConstructionFamily"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.boss.AbstractBossChild", "dynamicSpawn"), RewindFieldPolicy.DEFERRED),
            Map.entry(new FieldKey("com.openggf.level.objects.boss.AbstractBossInstance", "dynamicSpawn"), RewindFieldPolicy.DEFERRED),
            // Future child identity depends on all prior constructions, including
            // retired highest ordinals and classes with no surviving children.
            Map.entry(new FieldKey("com.openggf.level.objects.boss.AbstractBossInstance", "childSpawnOrdinalCounters"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.level.objects.BreathingBubbleInstance", "owner"), RewindFieldPolicy.CAPTURED),
            Map.entry(new FieldKey("com.openggf.level.objects.InvincibilityStarsObjectInstance", "player"), RewindFieldPolicy.TRANSIENT),
            Map.entry(new FieldKey("com.openggf.level.objects.ShieldObjectInstance", "player"), RewindFieldPolicy.TRANSIENT)
    );

    /** Read-only view of the exact-field policy table for guard tests. */
    static Map<FieldKey, RewindFieldPolicy> exactFieldPoliciesForAudit() {
        return EXACT_FIELD_POLICIES;
    }

    /** Central dispositions and codec exceptions must not duplicate a local declaration. */
    static Set<FieldKey> centralFieldPolicyKeysForAudit() {
        Set<FieldKey> keys = new HashSet<>(EXACT_FIELD_POLICIES.keySet());
        keys.addAll(IN_PLACE_ARRAYS);
        keys.addAll(CONTEXT_COMPATIBLE_COLLECTORS);
        keys.addAll(OPTIONAL_OBJECT_REFERENCES);
        return Set.copyOf(keys);
    }

    static boolean restoresArrayInPlace(Field field) {
        return IN_PLACE_ARRAYS.contains(FieldKey.of(field));
    }

    static boolean isOptionalObjectReference(Field field) {
        return OPTIONAL_OBJECT_REFERENCES.contains(FieldKey.of(field));
    }

    static boolean isContextCompatibleCollectorReference(Field field) {
        return CONTEXT_COMPATIBLE_COLLECTORS.contains(FieldKey.of(field));
    }

    static RewindFieldPolicy policyFor(Field field) {
        if (field.isAnnotationPresent(RewindCapturedReference.class)) {
            int mods = field.getModifiers();
            if (Modifier.isStatic(mods) || Modifier.isTransient(mods) || field.isSynthetic()
                    || field.isAnnotationPresent(RewindTransient.class)) {
                return RewindFieldPolicy.TRANSIENT;
            }
            if (field.isAnnotationPresent(RewindDeferred.class)) {
                return RewindFieldPolicy.DEFERRED;
            }
            if (Modifier.isFinal(mods) || !ObjectInstance.class.isAssignableFrom(field.getType())) {
                throw new IllegalArgumentException("@RewindCapturedReference requires a mutable ObjectInstance field: "
                        + FieldKey.of(field));
            }
            return RewindFieldPolicy.CAPTURED;
        }
        RewindFieldPolicy exactPolicy = EXACT_FIELD_POLICIES.get(FieldKey.of(field));
        if (exactPolicy != null) {
            return exactPolicy;
        }
        if (ObjectInstance.class.isAssignableFrom(field.getType())
                && STRUCTURAL_OBJECT_FIELD_NAMES.contains(field.getName())) {
            return RewindFieldPolicy.TRANSIENT;
        }
        return null;
    }

    private DefaultObjectRewindPolicies() {
    }
}
