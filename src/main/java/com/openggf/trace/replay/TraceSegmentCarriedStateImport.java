package com.openggf.trace.replay;

import com.openggf.game.GameServices;
import com.openggf.game.GameStateManager;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.ShieldType;
import com.openggf.game.sonic3k.AizVineAngleProvider;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.specialstage.S3kRunEmeraldLedger;
import com.openggf.game.sonic3k.specialstage.S3kSpecialStageSelection;
import com.openggf.level.LevelContinuationCarry;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingManager;
import com.openggf.level.rings.RingManagerInternalAccess;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.HexBytes;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.trace.LevelEntryPlacementSource;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.TraceRunManifest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * The single, named mechanism that imports a run segment's carried run state
 * into the engine at segment entry.
 *
 * <h2>Rule</h2>
 * State may be carried from the previous segment into a new one; state is
 * never invented mid-run (user ruling, 2026-11-03). {@link #resolve} turns
 * recorder observations into a {@link TraceSegmentCarriedState};
 * {@link #importAtSegmentEntry} writes it once, before the first recorded row
 * is driven, into the same engine owners the ROM's own restore writes
 * ({@code Load_Starpost_Settings} loc_2D2C2, sonic3k.asm:61835-61856, and the
 * {@code SpawnLevelMainSprites} power-up restore loc_69E0, sonic3k.asm:8311-8355).
 * After entry the engine computes everything; no row is consulted again.
 *
 * <h2>Sources (all recorder-observed, none hand-authored)</h2>
 * <ul>
 *   <li>Rings and Chaos Emerald count: the run manifest's transition records,
 *       sampled at the mode change that leads into this segment.</li>
 *   <li>{@code Collected_emeralds_array}: folded through the ROM's own update
 *       rules over the manifest's earlier special stages (recorded
 *       {@code special_stage_index}, recorded outcome) -- see
 *       {@link S3kRunEmeraldLedger}.</li>
 *   <li>{@code Collected_special_ring_array}: the giant ring each earlier
 *       giant-ring-ended segment of this zone visit was recorded touching.</li>
 *   <li>Player 1's shield and both players' path bits: this segment's own
 *       recorded entry row. The ROM restores them during the level load
 *       ({@code Saved2_solid_bits}, {@code Saved_status_secondary}); no
 *       transition record samples the saved words themselves.</li>
 * </ul>
 * Variables a recording cannot establish are listed in
 * {@link TraceSegmentCarriedState#unresolved()} instead of being guessed.
 *
 * <p>Only cold standalone entries call this: run-chain continuations carry
 * their state in the live engine and never come here.
 */
public final class TraceSegmentCarriedStateImport {

    private static final String NO_CD_CARRY = "Sonic CD standalone carried state has no approved fields";

    // status_secondary bits: Status_FireShield 4, Status_LtngShield 5,
    // Status_BublShield 6 (loc_69E0 masks exactly these three).
    private static final int FIRE_SHIELD = 1 << 4;
    private static final int LIGHTNING_SHIELD = 1 << 5;
    private static final int BUBBLE_SHIELD = 1 << 6;
    private static final int SAVED_SHIELD_MASK = FIRE_SHIELD | LIGHTNING_SHIELD | BUBBLE_SHIELD;
    /** Fixed Player 1 label in S2 and older S3K recordings. */
    static final String PLAYER_1_SLOT_LABEL = "sonic";

    private TraceSegmentCarriedStateImport() {
    }

    /**
     * Resolves and imports the carried run state for a cold standalone segment
     * entry. Called once, from the declared-position entry path, before the
     * camera, level events and first driven row.
     *
     * @return the carried-state observations considered by the import
     */
    public static TraceSegmentCarriedState importAtSegmentEntry(
            TraceData trace, AbstractPlayableSprite player) {
        return importAtSegmentEntry(trace, player, false);
    }

    static TraceSegmentCarriedState importAtSegmentEntry(TraceData trace,
            AbstractPlayableSprite player, boolean restoredPrimaryBubble) {
        Objects.requireNonNull(trace, "trace");
        if ("scd".equals(trace.metadata().game())) {
            return TraceSegmentCarriedState.none(NO_CD_CARRY);
        }
        TraceSegmentCarriedState carried = resolve(trace);
        if ("s2".equals(trace.metadata().game())) {
            applyS2EmeraldCount(carried);
            applyRetainedCheckpointRings(carried);
            if (isStageExitReturn(trace)) {
                // Obj79_LoadData (s2.asm:44788) reloads Saved_Solid_bits, and
                // Obj02_Init (s2.asm:38929) copies them to the sidekick.
                applyRecordedSolidBits(trace, player);
            }
            return carried;
        }
        applySavedApparentAct(trace.metadata(), carried.entryRestore());
        applyRecordedSolidBits(trace, player);
        applyRecordedCameraXFraction(trace);
        applyRunState(carried, player, restoredPrimaryBubble);
        return carried;
    }

    /**
     * Level (sonic3k.asm:7571-7580) restores the apparent identity before
     * CheckLevelForWater (sonic3k.asm:9787-9795). A fresh load has already
     * initialized water for direct entry. Re-evaluate it before the camera,
     * events and the saved mean water level are installed.
     */
    private static void applySavedApparentAct(TraceMetadata meta,
            TraceSegmentCarriedState.LevelEntryRestore restore) {
        var level = GameServices.levelOrNull();
        if (restore == null || level == null) {
            return;
        }
        Integer apparent = savedApparentAct(meta, level.getRomZoneId(), level.getRomActId());
        if (apparent == null || apparent == level.getApparentAct()) {
            return;
        }
        level.setApparentAct(apparent);
        try {
            level.initWater();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not initialize water for the saved apparent act", e);
        }
    }

    static Integer savedApparentAct(TraceMetadata meta, int zone, int act) {
        var ram = meta.levelEntryRam();
        Integer post = meta.lastStarPostHit();
        if (!"s3k".equals(meta.game()) || ram == null || !isNonzeroByte(post) || zone < 0 || zone > 0xFF
                || !Objects.equals(meta.zoneId(), zone) || meta.act() != act + 1
                || (meta.romZoneId() != null && meta.romZoneId() != zone)
                || act < 0 || act > 1) {
            return null;
        }
        Integer flag = ram.get("special_bonus_entry_flag");
        if (flag == null || flag < 0 || flag > 0xFF) {
            return null;
        }
        boolean special = flag != 0;
        String bank = special ? "saved2_" : "saved_";
        var source = special ? LevelEntryPlacementSource.SPECIAL_STAGE_RESTORE
                : LevelEntryPlacementSource.STARPOST_RESTORE;
        // loc_9D02 (sonic3k.asm:12708-12712) sets bit 7 after a special stage.
        Integer apparent = ram.get(bank + "apparent_zone_and_act");
        if (meta.levelEntryPlacementSource() != source
                || special != ((post & 0x80) != 0)
                || !Objects.equals(ram.get(bank + "last_star_post_hit"), post & 0x7F)
                || !Objects.equals(ram.get(bank + "zone_and_act"), (zone << 8) | act)
                || apparent == null || (apparent >>> 8) != zone || (apparent & 0xFF) > act) {
            return null;
        }
        return apparent & 0xFF;
    }

    /** At a native-placement standalone entry, only import the S2-family run counter. */
    static TraceSegmentCarriedState importS2EmeraldsAtNativeSegmentEntry(TraceData trace) {
        if (!"s2".equals(trace.metadata().game())) {
            return null;
        }
        var carried = resolve(trace);
        applyS2EmeraldCount(carried);
        return carried;
    }

    private static boolean isStageExitReturn(TraceData trace) {
        return trace.sourceDirectory().flatMap(dir -> locateRun(dir, trace.metadata()))
                .map(run -> inboundTransition(run.manifest(), run.segmentIndex()))
                .map(inbound -> "stage_exit".equals(inbound.entryKind()))
                .orElse(false);
    }

    private static void applyS2EmeraldCount(TraceSegmentCarriedState carried) {
        var gameState = GameServices.gameStateOrNull();
        if (gameState != null && carried.chaosEmeraldCount() != null) {
            // loc_36172 (s2.asm:72583-72593) increments Emerald_count separately
            // from Got_Emeralds_array. Sonic_CheckGoSuper (s2.asm:37456-37462)
            // reads that retained count. The manifest samples only the count.
            NativeGameStateOps.restoreEmeraldCount(gameState, carried.chaosEmeraldCount());
        }
    }

    /**
     * Obj79_LoadData loads Saved_Ring_count. KiS2 keeps it, and stock S2 clears
     * Ring_count on the next instruction (kis2disasm/s2.asm:47978-47985). The
     * game's own checkpoint rule decides, so stock returns import nothing.
     */
    private static void applyRetainedCheckpointRings(TraceSegmentCarriedState carried) {
        var level = GameServices.levelOrNull();
        if (carried.ringCount() != null && level != null && level.getLevelGamestate() != null
                && GameServices.module().getPolicies().rules().ring().checkpointRestoresSavedRings()) {
            level.getLevelGamestate().setRings(carried.ringCount());
        }
    }

    /**
     * Cold start-table entry without a previous level or recorded load
     * prefix. Physics and checkpoint camera coordinates are integer words.
     * Only the PreLevel long still has the inherited fraction. A run can
     * also contribute emerald progress and the rings a bonus stage keeps.
     */
    static TraceSegmentCarriedState importAtNativeS3kStart(TraceData trace) {
        applyRecordedCameraXFraction(trace);
        var located = trace.sourceDirectory().flatMap(dir -> locateRun(dir, trace.metadata()));
        if (located.isEmpty()) {
            return TraceSegmentCarriedState.none("no run manifest names this segment");
        }
        RunContext run = located.get();
        int target = run.segmentIndex();
        if ("bonus_stage".equals(run.manifest().segments().get(target).kind())) {
            applyBonusStageRings(resolve(trace));
        }
        Integer count = latestChaosEmeraldCount(run.manifest(), target);
        var ledger = S3kRunEmeraldLedger.fold(run.manifest(), run.runDir(), target);
        boolean derived = ledger.consistent() && (count == null || count == ledger.chaosEmeraldCount());
        var unavailable = new ArrayList<String>();
        if (!derived) {
            unavailable.add("Collected_emeralds_array: " + (ledger.consistent()
                    ? "preceding outcomes disagree with the manifest count" : ledger.note()));
        }
        var carried = new TraceSegmentCarriedState(
                run.manifest().runId() + " segment " + target + " (" + run.manifest().segments().get(target).dir() + ")",
                null, count, derived ? ledger.states() : null, derived ? ledger.superEmeraldCount() : null,
                List.of(), List.of(), List.of(), List.of(), null, null, null, null, null, null, null, null, null, null, List.of(), unavailable);
        if (derived) {
            applyEmeraldState(carried);
        } else if (count != null && GameServices.gameStateOrNull() != null) {
            NativeGameStateOps.restoreEmeraldCount(GameServices.gameState(), count);
        }
        return carried;
    }

    /**
     * loc_2D4CA (sonic3k.asm:61959-61971) saves the level's Ring_count as it
     * opens a bonus stage. Each stage reloads it: loc_6A8A (sonic3k.asm:8375-8382)
     * for Pachinko, loc_4BA32 (sonic3k.asm:98781-98786) for Slots and, for Gumball
     * Obj_GumballMachine (sonic3k.asm:127467-127469).
     */
    private static void applyBonusStageRings(TraceSegmentCarriedState carried) {
        var level = GameServices.levelOrNull();
        if (carried.ringCount() != null && level != null && level.getLevelGamestate() != null) {
            level.getLevelGamestate().setRings(carried.ringCount());
        }
    }

    /**
     * The standalone continuation bank requires the observed flag from the prior
     * exit at loc_63C14 (sonic3k.asm:131250-131259) or loc_7F310
     * (sonic3k.asm:169871-169879). ScreenEvents consumes the bank at
     * loc_59B1C (sonic3k.asm:119410-119424) or loc_5A49A (sonic3k.asm:120364-120378).
     *
     * <p>The same exits save Player 1's status_secondary to
     * Saved2_status_secondary, and loc_69E0 (sonic3k.asm:8311-8355) gives the
     * elemental shield it holds. An unrecorded word gives none.
     */
    static boolean importS3kBankAtStandaloneLevelEntry(TraceMetadata metadata, AbstractPlayableSprite player) {
        var ram = metadata.levelEntryRam();
        var level = GameServices.levelOrNull();
        if (!"s3k".equals(metadata.game()) || ram == null || level == null) {
            return false;
        }
        ShieldType primary = primaryShieldForLoad(level.getRomZoneId(), level.getRomActId(),
                metadata.lastStarPostHit(), ram);
        // Only loc_6A4E's Bubble arm is carried from the primary bank. A surviving
        // Fire or Lightning primary still wins at loc_69E0, so Saved2 is not read.
        boolean primaryBubble = primary == ShieldType.BUBBLE;
        int flag = ram.getOrDefault("act3_flag", 0);
        if (flag > 0 && flag <= 0xFF) {
            Integer rings = ram.get("act3_ring_count");
            boolean hasRings = rings != null && rings >= 0 && rings <= 0xFFFF;
            long timerFrames = hasRings ? continuationTimerFrames(ram.get("act3_timer")) : -1;
            ShieldType shield = primary != null ? (primaryBubble ? ShieldType.BUBBLE : null)
                    : savedShield(ram.getOrDefault("saved2_status_secondary", 0));
            if (hasRings || shield != null) {
                // Older captures can still establish just the rings or shield.
                // A clock needs a complete bank. The destination event consumes it.
                LevelContinuationCarry.installLoadedBank(level, hasRings ? rings : 0,
                        Math.max(0, timerFrames), shield, player);
            }
            return primaryBubble && player != null;
        }
        ShieldType shield = carriedShieldForLoad(level.getRomZoneId(), level.getRomActId(),
                metadata.lastStarPostHit(), ram);
        if (shield != null && player != null) {
            player.giveShield(shield);
        }
        return shield != null && player != null;
    }

    /**
     * The shield loc_69E0 restores, except Lightning on a load that keeps
     * predecessor ring state. loc_6A28 (sonic3k.asm:8337-8345) restores
     * Lightning, which attracts rings. No segment can import Ring_status_table,
     * so Lightning is carried only where the destination starts with no
     * predecessor ring state. Pachinko keeps its rings in Ring_status_table_2,
     * which loc_EB30 clears on every load (sonic3k.asm:18610-18623).
     * Gumball_Rings holds only the terminator (sonic3k.asm:203769-203770).
     */
    static ShieldType carriedShieldForLoad(int zone, int act, Integer lastStarPostHit,
                                           Map<String, Integer> ram) {
        ShieldType primary = primaryShieldForLoad(zone, act, lastStarPostHit, ram);
        ShieldType shield = primary != null ? primary : saved2ShieldForLoad(zone, act, lastStarPostHit, ram);
        boolean freshRingState =
                zone == Sonic3kZoneIds.ZONE_GLOWING_SPHERE || zone == Sonic3kZoneIds.ZONE_GUMBALL;
        return shield == ShieldType.LIGHTNING && !freshRingState ? null : shield;
    }

    /**
     * loc_69E0 reads Saved2 only when the surviving primary byte has no
     * elemental shield (sonic3k.asm:8311-8322). With Last_star_post_hit zero,
     * loc_63B4 clears Saved2 at loc_63FC unless the load is $1600, $1700, $1701
     * or a bonus stage below $16 (sonic3k.asm:7826-7849).
     */
    static ShieldType saved2ShieldForLoad(int zone, int act, Integer lastStarPostHit,
                                          Map<String, Integer> ram) {
        if (!reachesPowerupRestore(zone, act)) {
            return null;
        }
        Integer saved2 = ram.get("saved2_status_secondary");
        if (saved2 == null || saved2 < 0 || saved2 > 0xFF) {
            return null;
        }
        int zoneAndAct = (zone << 8) | act;
        boolean cleared = !primarySavedShieldSurvivesLevelLoad(lastStarPostHit, ram)
                && zoneAndAct != 0x1600 && zoneAndAct != 0x1700 && zoneAndAct != 0x1701
                && (zone >= Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ || zone < Sonic3kZoneIds.ZONE_GUMBALL);
        return cleared ? null : savedShield(saved2);
    }

    /** The zone gate in SpawnLevelMainSprites_SpawnPowerup (sonic3k.asm:8299-8310). */
    private static boolean reachesPowerupRestore(int zone, int act) {
        boolean bonusPowerupLoad =
                zone == Sonic3kZoneIds.ZONE_GUMBALL || zone == Sonic3kZoneIds.ZONE_GLOWING_SPHERE;
        return zone >= 0 && !(zone == Sonic3kZoneIds.ZONE_INTRO_ENDING && act == 1)
                && !(zone >= Sonic3kZoneIds.ZONE_ALZ && zone < Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ
                && !bonusPowerupLoad);
    }

    /**
     * SpawnLevelMainSprites_SpawnPowerup (sonic3k.asm:8299-8310) skips the
     * ending, competition and Slot Machine. At loc_69E0 (8311-8322) the
     * primary bank takes priority. loc_6A4E (8348-8355) is the Bubble branch.
     */
    static boolean restoresPrimaryBubble(int zone, int act, Integer lastStarPostHit,
                                         Map<String, Integer> ram) {
        return primaryShieldForLoad(zone, act, lastStarPostHit, ram) == ShieldType.BUBBLE;
    }

    /** The elemental shield loc_69E0 reads from a primary bank that survives the load, or null. */
    static ShieldType primaryShieldForLoad(int zone, int act, Integer lastStarPostHit,
                                           Map<String, Integer> ram) {
        if (!reachesPowerupRestore(zone, act)) {
            return null;
        }
        Integer primary = ram.get("saved_status_secondary");
        if (primary == null || primary < 0 || primary > 0xFF
                || !primarySavedShieldSurvivesLevelLoad(lastStarPostHit, ram)) {
            return null;
        }
        return savedShield(primary);
    }

    /**
     * loc_63B4 clears the primary byte when Last_star_post_hit is zero
     * (sonic3k.asm:7826-7835). Get_LevelSizeStart's loc_1BE46 checks the
     * recorded byte before Load_Starpost_Settings. The primary restore
     * replaces it with Saved_last_star_post_hit, and the Saved2 restore
     * keeps the live byte (sonic3k.asm:38187-38193, 61800-61805, 61835-61845).
     */
    private static boolean primarySavedShieldSurvivesLevelLoad(
            Integer lastStarPostHit, Map<String, Integer> ram) {
        Integer bonusFlag = ram.get("special_bonus_entry_flag");
        return isNonzeroByte(lastStarPostHit)
                && bonusFlag != null && bonusFlag >= 0 && bonusFlag <= 0xFF
                && (bonusFlag != 0 || isNonzeroByte(ram.get("saved_last_star_post_hit")));
    }

    private static boolean isNonzeroByte(Integer value) {
        return value != null && value > 0 && value <= 0xFF;
    }

    /** loc_6A02 (sonic3k.asm:8326-8355) tests fire, then lightning, then bubble. */
    private static ShieldType savedShield(int status) {
        return (status & FIRE_SHIELD) != 0 ? ShieldType.FIRE
                : (status & LIGHTNING_SHIELD) != 0 ? ShieldType.LIGHTNING
                : (status & BUBBLE_SHIELD) != 0 ? ShieldType.BUBBLE : null;
    }

    /**
     * The {@code Camera_X_pos} low word the load inherited ({@code level_entry_ram}
     * {@code camera_x_pos}, sampled at the first PreLevel frame). No level load clears
     * it. Both the Tails Ice Cap branch (loc_1BEC6, sonic3k.asm:38228-38242)
     * and the general path (loc_1BF8C, sonic3k.asm:38298-38300) write a word.
     * Doomsday adds to the long (loc_82964, sonic3k.asm:175103-175108). The boot's
     * camera started from zero, as after {@code Title_Screen}, so any adds its own load
     * already made are kept on top. Absent: the zero start stands.
     */
    private static void applyRecordedCameraXFraction(TraceData trace) {
        var ram = trace.metadata().levelEntryRam();
        Integer recorded = ram == null ? null : ram.get("camera_x_pos");
        var camera = GameServices.cameraOrNull();
        if (recorded == null || camera == null || !"s3k".equals(trace.metadata().game())) {
            return;
        }
        com.openggf.camera.CameraSubpixelAccess.setXFraction(camera,
                com.openggf.camera.CameraSubpixelAccess.xFraction(camera) + (recorded & 0xFFFF));
    }

    /**
     * Imports a special-stage segment's carried emerald state and returns the
     * stage the ROM's {@code sub_85B0} selects from it.
     */
    public static SpecialStageEntry importAtSpecialStageEntry(
            TraceSegmentCarriedState carried) {
        Objects.requireNonNull(carried, "carried");
        if (carried.specialStageCursor() == null
                || carried.superEmeraldStageSet() == null
                || carried.emeraldStates() == null) {
            throw new IllegalStateException(
                    "special-stage segment has no recorded selection state: "
                            + carried.unresolved());
        }
        applyEmeraldState(carried);
        int stage = S3kSpecialStageSelection.selectStage(
                carried.specialStageCursor(),
                carried.superEmeraldStageSet(),
                carried.emeraldStates(),
                carried.chaosEmeraldCount() == null ? 0 : carried.chaosEmeraldCount(),
                carried.superEmeraldCount() == null ? 0 : carried.superEmeraldCount());
        return new SpecialStageEntry(stage, carried.superEmeraldStageSet());
    }

    /** The stage {@code sub_85B0} loads and whether it is the Super Emerald set. */
    public record SpecialStageEntry(int stageIndex, boolean superEmeraldSet) {
    }

    // ------------------------------------------------------------------ resolve

    /** Resolves the carried state of a trace loaded from disk. */
    public static TraceSegmentCarriedState resolve(TraceData trace) {
        Optional<Path> dir = trace.sourceDirectory();
        if (dir.isEmpty()) {
            return TraceSegmentCarriedState.none("in-memory trace: no run context");
        }
        TraceSegmentCarriedState base = resolve(dir.get(), trace.metadata());
        if (!"s3k".equals(trace.metadata().game())) {
            return base;
        }
        return withPlayer1Shield(base, recordedEntryShield(trace));
    }

    /**
     * Resolves the run-level part of a segment's carried state from its run
     * manifest. Pure: reads committed fixtures only.
     */
    public static TraceSegmentCarriedState resolve(Path traceDir, TraceMetadata meta) {
        Objects.requireNonNull(traceDir, "traceDir");
        Objects.requireNonNull(meta, "meta");
        if ("scd".equals(meta.game())) {
            return TraceSegmentCarriedState.none(NO_CD_CARRY);
        }
        Optional<RunContext> located = locateRun(traceDir, meta);
        if (located.isEmpty()) {
            return new TraceSegmentCarriedState(
                    null, null, null, null, null, List.of(), List.of(), List.of(), List.of(), null, null, null,
                    null, meta.lastStarPostHit(), null, null, null, null, null, List.of(),
                    List.of("no run manifest names this segment"));
        }
        RunContext run = located.get();
        List<String> unresolved = new ArrayList<>();
        List<TraceRunManifest.Segment> segments = run.manifest().segments();
        int target = run.segmentIndex();
        TraceRunManifest.Segment segment = segments.get(target);
        TraceRunManifest.Transition inbound = inboundTransition(run.manifest(), target);

        Integer rings = null;
        if (inbound != null) {
            if ("stage_exit".equals(inbound.entryKind())
                    && ("s3k".equals(run.manifest().game()) || "s2".equals(run.manifest().game()))) {
                rings = inbound.ringsAfter();
            } else if ("s2".equals(run.manifest().game()) && "level".equals(segment.kind())
                    && "death_restart".equals(inbound.entryKind())
                    && Objects.equals(segment.zoneId(), meta.zoneId())
                    && Objects.equals(segment.act(), meta.act())) {
                // Obj79_LoadData reads the saved count, not the rings lost at death.
                // The cartridge's ring rule still gates the actual write.
                Integer post = TraceReplayBootstrap.s2CheckpointEntryId(meta);
                Integer after = inbound.ringsAfter();
                // CollectRing and the monitor award cap the counter at 999
                // (kis2disasm/s2.asm:25637-25646, 26487-26495).
                if (post != null && post.equals(meta.lastStarPostHit()) && post.equals(inbound.lastStarPostHit())
                        && after != null && after >= 0 && after <= 999) {
                    rings = after;
                }
            } else if ("s3k".equals(run.manifest().game())
                    && "bonus_stage".equals(segment.kind())) {
                // Load_Starpost_Settings (sonic3k.asm:61784-61851)
                // preserves the level's Ring_count into a bonus stage.
                rings = inbound.ringsBefore();
            }
        }

        Integer chaos = latestChaosEmeraldCount(run.manifest(), target);
        S3kRunEmeraldLedger.Result ledger = "s3k".equals(run.manifest().game())
                ? S3kRunEmeraldLedger.fold(run.manifest(), run.runDir(), target)
                : null;
        List<Integer> emeraldStates = null;
        Integer superCount = null;
        Integer cursor = null;
        Boolean superSet = null;
        if (ledger != null && ledger.consistent()) {
            if (chaos != null && chaos != ledger.chaosEmeraldCount()) {
                unresolved.add("Collected_emeralds_array: ledger chaos count "
                        + ledger.chaosEmeraldCount() + " disagrees with manifest " + chaos);
            } else {
                emeraldStates = ledger.states();
                superCount = ledger.superEmeraldCount();
                if (chaos == null && ledger.chaosEmeraldCount() == 0) {
                    emeraldStates = null;
                    superCount = null;
                }
            }
            if ("special_stage".equals(segment.kind())) {
                cursor = segment.specialStageIndex();
                superSet = ledger.targetSuperEmeraldSet();
                emeraldStates = ledger.states();
                superCount = ledger.superEmeraldCount();
            }
        } else if (ledger != null) {
            unresolved.add("Collected_emeralds_array: " + ledger.note());
        }

        List<TraceSegmentCarriedState.ConsumedGiantRing> giantRings =
                "level".equals(segment.kind()) && "s3k".equals(run.manifest().game())
                        ? consumedGiantRingsThisZoneVisit(run, target, unresolved)
                        : List.of();
        KeptObjects keptObjects =
                "level".equals(segment.kind()) && "s3k".equals(run.manifest().game())
                        ? objectsInKeptRespawnTable(run, target, meta, unresolved)
                        : KeptObjects.NONE;
        List<TraceSegmentCarriedState.ConsumedLayoutRing> consumedLayoutRings =
                "level".equals(segment.kind()) && "s3k".equals(run.manifest().game())
                        ? consumedRingsInKeptRingStatusTable(run, target, meta, unresolved)
                        : List.of();
        Integer aizVineAngle =
                ("level".equals(segment.kind()) || "bonus_stage".equals(segment.kind()))
                        && "s3k".equals(run.manifest().game())
                        ? derivedAizVineAngleWord(run, target, unresolved)
                        : null;

        // level_entry_ram: the recorder's PreLevel sample of the saved blocks and
        // carried counters. Recorded values replace the derived ones; any
        // difference is reported, because one of the two is then wrong.
        java.util.Map<String, Integer> ram = meta.levelEntryRam();
        List<String> disagreements = new ArrayList<>();
        TraceSegmentCarriedState.LevelEntryRestore restore = null;
        Integer lives = null;
        Integer ringArray = null;
        Integer recordedCursor = null;
        if (ram != null && "s3k".equals(run.manifest().game())) {
            lives = ram.get("life_count");
            ringArray = ram.get("collected_special_ring_array");
            recordedCursor = ram.get("current_special_stage");
            List<Integer> recordedEmeralds = recordedEmeraldStates(ram);
            if (recordedEmeralds != null) {
                if (emeraldStates != null && !emeraldStates.equals(recordedEmeralds)) {
                    disagreements.add("Collected_emeralds_array: derived " + emeraldStates
                            + " recorded " + recordedEmeralds);
                }
                emeraldStates = recordedEmeralds;
                Integer recordedChaos = ram.get("chaos_emerald_count");
                Integer recordedSuper = ram.get("super_emerald_count");
                if (recordedChaos != null && chaos != null && !recordedChaos.equals(chaos)) {
                    disagreements.add("Chaos_emerald_count: manifest " + chaos
                            + " recorded " + recordedChaos);
                }
                if (recordedSuper != null && superCount != null && !recordedSuper.equals(superCount)) {
                    disagreements.add("Super_emerald_count: derived " + superCount
                            + " recorded " + recordedSuper);
                }
                if (recordedChaos != null) {
                    chaos = recordedChaos;
                }
                if (recordedSuper != null) {
                    superCount = recordedSuper;
                }
            }
            Integer starPost = meta.lastStarPostHit();
            if ("level".equals(segment.kind()) && starPost != null && starPost != 0) {
                restore = recordedRestore(ram, starPost);
                if (restore != null) {
                    if (rings != null && rings != restore.ringCount()) {
                        disagreements.add("Ring_count: manifest " + rings + " restored "
                                + restore.ringCount() + " (" + restore.block() + ")");
                    }
                    rings = restore.ringCount();
                }
            } else if ("bonus_stage".equals(segment.kind()) && ram.get("ring_count") != null) {
                // A bonus stage keeps the live Ring_count across its reload.
                int live = ram.get("ring_count");
                if (rings != null && rings != live) {
                    disagreements.add("Ring_count: manifest " + rings + " recorded " + live);
                }
                rings = live;
            }
            unresolved.removeIf(note -> note.startsWith("Collected_special_ring_array"));
        } else {
            unresolved.add("level_entry_ram not recorded: Saved_*/Saved2_* restore blocks,"
                    + " Life_count and the carried counters are absent");
        }

        String provenance = run.manifest().runId() + " segment " + target
                + " (" + segment.dir() + ")";
        return new TraceSegmentCarriedState(
                provenance, rings, chaos, emeraldStates, superCount,
                ringArray != null ? List.of() : giantRings,
                keptObjects.broken(), keptObjects.destroyed(), consumedLayoutRings, aizVineAngle,
                null, cursor, superSet, meta.lastStarPostHit(), restore, lives,
                ringArray, recordedCursor,
                "s3k".equals(run.manifest().game()) && "level".equals(segment.kind())
                        ? recordedNativeContinuation(ram, unresolved) : null,
                disagreements, unresolved);
    }

    /**
     * loc_63C14 (sonic3k.asm:131250-131259) and loc_7F310
     * (sonic3k.asm:169871-169879) save byte Act3_flag, word Act3_ring_count
     * and long Act3_timer. The flag is tested by loc_62B6 (sonic3k.asm:7762-7767)
     * and cleared by loc_62FE (sonic3k.asm:7782-7783). The first PreLevel
     * sample precedes that clear and the first-screen-event consumers:
     * loc_59B1C (sonic3k.asm:119410-119424), loc_5A49A (sonic3k.asm:120364-120378).
     * No destination identity, live counter or recorder provenance can stand
     * in for this independent bank. Zero flag is an ordinary load, even with
     * a stale nonzero bank; incomplete observations stay unknown.
     */
    static TraceSegmentCarriedState.NativeContinuation recordedNativeContinuation(
            java.util.Map<String, Integer> ram, List<String> unresolved) {
        Integer flag = ram == null ? null : ram.get("act3_flag");
        if (flag != null && flag == 0) return null;
        Integer rings = ram == null ? null : ram.get("act3_ring_count");
        Integer timer = ram == null ? null : ram.get("act3_timer");
        if (flag == null || rings == null || timer == null) {
            unresolved.add("Act3 continuation: flag/ring/timer bank not fully recorded");
            return null;
        }
        long frames = continuationTimerFrames(timer);
        if (flag < 0 || flag > 0xFF || rings < 0 || rings > 0xFFFF || frames < 0) {
            unresolved.add("Act3 continuation: invalid byte/word/timer observation");
            return null;
        }
        return new TraceSegmentCarriedState.NativeContinuation(rings, frames);
    }

    private static long continuationTimerFrames(Integer timer) {
        // loc_DD64 (sonic3k.asm:17742-17760) stops at 9:59:59.
        // loc_59B30 and loc_5A4AE copy the whole longword, without the
        // Saved restore's second decrement or frame=59 rewrite.
        if (timer == null || (timer >>> 16) > 9
                || ((timer >>> 8) & 0xFF) >= 60 || (timer & 0xFF) >= 60) {
            return -1;
        }
        return ((long) (timer >>> 16) * 60 + ((timer >>> 8) & 0xFF)) * 60 + (timer & 0xFF);
    }

    private static List<Integer> recordedEmeraldStates(java.util.Map<String, Integer> ram) {
        List<Integer> states = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Integer state = ram.get("collected_emerald_" + i);
            if (state == null) {
                return null;
            }
            states.add(state);
        }
        return List.copyOf(states);
    }

    /**
     * {@code Load_Starpost_Settings} (sonic3k.asm:61800-61856) from the recorded
     * blocks. {@code Special_bonus_entry_flag} selects {@code Saved2_*}
     * (loc_2D2C2); otherwise {@code Saved_*}, whose rings and extra-life flags
     * are cleared unless {@code Respawn_table_keep} is set. Either way the
     * timer is reloaded with {@code Timer_frame = 59} and {@code Timer_second}
     * stepped back one. The star-post checkpoint is the {@code Saved_*} block.
     */
    private static TraceSegmentCarriedState.LevelEntryRestore recordedRestore(
            java.util.Map<String, Integer> ram, int lastStarPostHit) {
        Integer flag = ram.get("special_bonus_entry_flag");
        if (flag == null) {
            return null;
        }
        String block = flag != 0 ? "saved2" : "saved";
        Integer[] w = {ram.get(block + "_ring_count"), ram.get(block + "_extra_life_flags"),
                ram.get(block + "_timer"), ram.get(block + "_camera_max_y_pos"),
                ram.get(block + "_dynamic_resize_routine"), ram.get(block + "_mean_water_level"),
                ram.get(block + "_water_full_screen_flag"), ram.get(block + "_solid_bits")};
        for (Integer word : w) {
            if (word == null) {
                return null;
            }
        }
        boolean ringsKept = flag != 0 || ram.getOrDefault("respawn_table_keep", 0) != 0;
        TraceSegmentCarriedState.Checkpoint checkpoint = recordedCheckpoint(ram, lastStarPostHit);
        return new TraceSegmentCarriedState.LevelEntryRestore(
                flag != 0 ? "Saved2" : "Saved",
                ringsKept ? w[0] : 0, ringsKept ? w[1] : 0,
                restoredTimerFrames(w[2]), w[3], w[4], w[5], w[6] != 0,
                (w[7] >> 8) & 0xFF, w[7] & 0xFF, checkpoint);
    }

    private static TraceSegmentCarriedState.Checkpoint recordedCheckpoint(
            java.util.Map<String, Integer> ram, int lastStarPostHit) {
        String[] keys = {"saved_x_pos", "saved_y_pos", "saved_camera_x_pos", "saved_camera_y_pos",
                "saved_ring_count", "saved_extra_life_flags", "saved_timer",
                "saved_camera_max_y_pos", "saved_dynamic_resize_routine", "saved_solid_bits"};
        int[] v = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            Integer word = ram.get(keys[i]);
            if (word == null) {
                return null;
            }
            v[i] = word;
        }
        return new TraceSegmentCarriedState.Checkpoint(lastStarPostHit & 0x7F,
                v[0], v[1], v[2], v[3], v[4], v[5], timerFrames(v[6]), v[7], v[8],
                (v[9] >> 8) & 0xFF, v[9] & 0xFF);
    }

    /** {@code Timer} longword (minute word, second, frame) as engine frames. */
    private static long timerFrames(int timer) {
        int minute = (timer >> 16) & 0xFF;
        int second = (timer >> 8) & 0xFF;
        int frame = timer & 0xFF;
        return ((long) minute * 60 + second) * 60 + frame;
    }

    /** The restore forces {@code Timer_frame = 59} and steps the second back one. */
    private static long restoredTimerFrames(int timer) {
        int minute = (timer >> 16) & 0xFF;
        int second = (timer >> 8) & 0xFF;
        return Math.max(0L, ((long) minute * 60 + second) * 60 - 1);
    }

    private record RunContext(TraceRunManifest manifest, Path runDir, int segmentIndex) {
    }

    /**
     * A run segment is named by its own metadata ({@code run_id},
     * {@code segment_index}). The manifest sits beside the segment directory
     * for a run checkout, or under {@code runs/<run_id>/} for a standalone copy;
     * either way the manifest segment must agree on the BK2 offset and length.
     */
    private static Optional<RunContext> locateRun(Path traceDir, TraceMetadata meta) {
        Integer index = meta.segmentIndex();
        if (index == null || index < 0) {
            return Optional.empty();
        }
        List<Path> candidates = new ArrayList<>();
        Path parent = traceDir.toAbsolutePath().getParent();
        if (parent != null) {
            candidates.add(parent);
            if (meta.runId() != null && !meta.runId().isBlank()) {
                candidates.add(parent.resolve("runs").resolve(meta.runId()));
            }
        }
        for (Path runDir : candidates) {
            Path manifestPath = runDir.resolve("run_manifest.json");
            if (!Files.isRegularFile(manifestPath)) {
                continue;
            }
            TraceRunManifest manifest;
            try {
                manifest = TraceRunManifest.load(manifestPath);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (meta.runId() != null && !meta.runId().equals(manifest.runId())) {
                continue;
            }
            if (index >= manifest.segments().size()) {
                continue;
            }
            TraceRunManifest.Segment segment = manifest.segments().get(index);
            if (segment.bk2FrameOffset() != meta.bk2FrameOffset()
                    || (meta.traceFrameCount() > 0
                            && segment.traceFrameCount() != meta.traceFrameCount())) {
                continue;
            }
            return Optional.of(new RunContext(manifest, runDir, index));
        }
        return Optional.empty();
    }

    static TraceRunManifest.Transition inboundTransition(TraceRunManifest manifest, int target) {
        for (TraceRunManifest.Transition t : manifest.transitions()) {
            if (t.toSegment() == target) {
                return t;
            }
        }
        return null;
    }

    /**
     * {@code Chaos_emerald_count} at the latest recorded transition into or
     * before this segment. Level play cannot change it, so the most recent
     * boundary sample is the carried value.
     */
    private static Integer latestChaosEmeraldCount(TraceRunManifest manifest, int target) {
        Integer latest = null;
        int latestTo = -1;
        for (TraceRunManifest.Transition t : manifest.transitions()) {
            if (t.toSegment() > target || t.toSegment() < latestTo) {
                continue;
            }
            Integer value = t.emeraldsAfter() != null ? t.emeraldsAfter() : t.emeraldsBefore();
            if (value != null) {
                latest = value;
                latestTo = t.toSegment();
            }
        }
        return latest;
    }

    /**
     * Giant rings consumed earlier in this zone visit. The array survives
     * everything except a full {@code SaveGame} ({@code loc_C4CC}), which the
     * act-2 results run before the next zone (loc_2DCB6, sonic3k.asm:62716-62718).
     * Walking back from the target, the visit therefore spans special and
     * bonus stages, the Hidden Palace excursions a giant ring opens (a level
     * of another zone the run left through a special stage), and the level
     * segments of the target's zone; a level of another zone that the run
     * left by advancing to the next level ends it.
     */
    private static List<TraceSegmentCarriedState.ConsumedGiantRing> consumedGiantRingsThisZoneVisit(
            RunContext run, int target, List<String> unresolved) {
        List<TraceRunManifest.Segment> segments = run.manifest().segments();
        Integer zone = segments.get(target).zoneId();
        List<TraceSegmentCarriedState.ConsumedGiantRing> rings = new ArrayList<>();
        for (int i = target - 1; i >= 0; i--) {
            TraceRunManifest.Segment s = segments.get(i);
            if (!"level".equals(s.kind())) {
                continue;
            }
            if (!Objects.equals(s.zoneId(), zone)) {
                TraceRunManifest.Segment next = segments.get(i + 1);
                if ("level".equals(next.kind())) {
                    break;
                }
                continue;
            }
            rings.addAll(recordedGiantRingTouches(run.runDir().resolve(s.dir()), s.dir()));
        }
        unresolved.add("Collected_special_ring_array: rings spent for 50 rings with seven"
                + " emeralds (loc_61794) leave no flash, so no recording establishes them");
        return rings;
    }

    private record KeptObjects(List<TraceSegmentCarriedState.BrokenMonitor> broken,
                               List<TraceSegmentCarriedState.DestroyedPlacement> destroyed) {
        static final KeptObjects NONE = new KeptObjects(List.of(), List.of());
    }

    /**
     * Earlier object changes whose {@code Object_respawn_table} this
     * load keeps. The table is cleared by the object manager's first
     * {@code Load_Sprites} pass (loc_1B6CA, sonic3k.asm:37469-37478) unless
     * {@code Respawn_table_keep} survives the level init, which clears it
     * before that pass (loc_63B4 to loc_6400, sonic3k.asm:7826-7851, run ahead
     * of {@code Load_Sprites} at 7882). Walking back from the target, every
     * earlier level segment of the same zone and act whose load kept the table
     * contributes its breaks, and the first one whose load cleared it is the
     * last contributor. Special and bonus stages in between leave the flag set
     * on their way back (sonic3k.asm:61970, 128465, 128475). A level of
     * another layout ends the walk, except the shrine ($1701), whose
     * special-stage entry retains the same table (loc_63B4).
     */
    private static KeptObjects objectsInKeptRespawnTable(
            RunContext run, int target, TraceMetadata meta, List<String> unresolved) {
        List<TraceRunManifest.Segment> segments = run.manifest().segments();
        TraceRunManifest.Segment destination = segments.get(target);
        Boolean kept = respawnTableKeptAtLoad(destination, meta);
        if (kept == null) {
            unresolved.add("Object_respawn_table: entry Respawn_table_keep not recorded");
            return KeptObjects.NONE;
        }
        if (!kept) {
            return KeptObjects.NONE;
        }
        var phases = recordedLevelActPhases(run.runDir().resolve(destination.dir()), destination);
        if (phases.isEmpty()) {
            unresolved.add("Object_respawn_table: destination layout not recorded");
            return KeptObjects.NONE;
        }
        LevelActPhase layout = phases.getFirst();
        List<TraceSegmentCarriedState.BrokenMonitor> broken = new ArrayList<>();
        List<TraceSegmentCarriedState.DestroyedPlacement> destroyed = new ArrayList<>();
        boolean reachedClearingLoad = false;
        for (int i = target - 1; i >= 0; i--) {
            TraceRunManifest.Segment s = segments.get(i);
            if (!"level".equals(s.kind())) {
                continue;
            }
            Path dir = run.runDir().resolve(s.dir());
            var previous = recordedLevelActPhases(dir, s);
            if (previous.isEmpty()) break;
            LevelActPhase last = previous.getLast();
            if (last.zone() == layout.zone() && last.act() == layout.act()) {
                var events = scanRecordedAux(dir, s.dir());
                events.brokenMonitors().stream().filter(event -> event.breakFrame() > last.frame())
                        .forEach(broken::add);
                events.destroyedPlacements().stream().filter(event -> event.placementFrame() >= last.frame())
                        .forEach(destroyed::add);
            } else if (last.zone() != 0x17 || last.act() != 1) {
                break;
            }
            // An in-segment seamless reload resets the placement cursors
            // and clears Respawn_table_keep (loc_4FD62, sonic3k.asm:104776-104784).
            if (last.frame() > 0) {
                reachedClearingLoad = true;
                break;
            }
            Boolean predecessorKept = respawnTableKeptAtLoad(s, segmentMetadata(dir));
            if (predecessorKept == null) {
                unresolved.add("Object_respawn_table: Respawn_table_keep not recorded at "
                        + s.dir() + "; breaks before it are unknown");
                break;
            }
            if (!predecessorKept) {
                reachedClearingLoad = true;
                break;
            }
        }
        if (!reachedClearingLoad && unresolved.stream()
                .noneMatch(note -> note.startsWith("Object_respawn_table"))) {
            unresolved.add("Object_respawn_table: no recorded load that cleared the table"
                    + " precedes this one; earlier breaks are unknown");
        }
        unresolved.add("Object_respawn_table: bit 7 is unresolved outside verified placement history");
        return new KeptObjects(List.copyOf(broken), List.copyOf(destroyed));
    }

    /**
     * Layout rings consumed earlier while the {@code Ring_status_table} this load
     * keeps was live. {@code Load_Rings}' first routine calls {@code sub_EB1A},
     * which wipes the table unless {@code Respawn_table_keep} is set
     * (loc_E8BE, sonic3k.asm:18268-18270; sub_EB1A, 18599-18609). The level
     * init decides the flag before {@code Load_Rings} runs (loc_63B4 to
     * loc_6400, sonic3k.asm:7826-7851, ahead of 7883).
     *
     * <p>The walk follows the table's life back from the destination through the
     * level segments before it, using each one's recorded level-mode
     * {@code zone_act_state} timeline (the manifest names only where a segment
     * starts):
     * <ul>
     * <li>A segment that ends in the destination's zone and act contributes the
     * {@code ring_consumed} events of that final phase. If the phase began
     * mid-segment, a seamless act reload began it, and every such reload clears
     * {@code Rings_manager_routine} and {@code Respawn_table_keep} together, so
     * the next {@code Load_Rings} wiped the table there (loc_4FD62,
     * sonic3k.asm:104776-104784; the same pair at 105804-105806 and the other
     * act-transition events): the walk ends. Otherwise the segment's own load
     * decides, as for the monitors.</li>
     * <li>A segment that ends in another layout held the same kept table in
     * between (for example the Hidden Palace shrine, $1701, which keeps it). With
     * no ring consumed there it is transparent and its own load decides; a
     * consumed ring there indexes another layout's words, so the walk stops with
     * the rest unresolved.</li>
     * </ul>
     */
    private static List<TraceSegmentCarriedState.ConsumedLayoutRing>
            consumedRingsInKeptRingStatusTable(RunContext run, int target, TraceMetadata meta,
                                               List<String> unresolved) {
        List<TraceRunManifest.Segment> segments = run.manifest().segments();
        TraceRunManifest.Segment destination = segments.get(target);
        Boolean kept = respawnTableKeptAtLoad(destination, meta);
        if (kept == null) {
            unresolved.add("Ring_status_table: entry Respawn_table_keep not recorded");
            return List.of();
        }
        if (!kept) {
            return List.of();
        }
        List<LevelActPhase> destinationPhases =
                recordedLevelActPhases(run.runDir().resolve(destination.dir()), destination);
        if (destinationPhases.isEmpty()) {
            unresolved.add("Ring_status_table: destination zone and act not recorded");
            return List.of();
        }
        LevelActPhase layout = destinationPhases.get(0);
        List<TraceSegmentCarriedState.ConsumedLayoutRing> consumed = new ArrayList<>();
        boolean reachedClearingLoad = false;
        boolean complete = true;
        for (int i = target - 1; i >= 0; i--) {
            TraceRunManifest.Segment s = segments.get(i);
            if (!"level".equals(s.kind())) {
                continue;
            }
            Path dir = run.runDir().resolve(s.dir());
            TraceMetadata predecessor = segmentMetadata(dir);
            List<LevelActPhase> phases = recordedLevelActPhases(dir, s);
            if (phases.isEmpty()) {
                unresolved.add("Ring_status_table: zone and act of " + s.dir()
                        + " not recorded; rings consumed before it are unknown");
                complete = false;
                break;
            }
            LevelActPhase last = phases.get(phases.size() - 1);
            boolean sameLayout = last.zone() == layout.zone() && last.act() == layout.act();
            if (predecessor == null || !predecessor.hasPerFrameRingConsumed()) {
                unresolved.add("Ring_status_table: " + s.dir()
                        + " has no recorded ring_consumed events; rings consumed there are unknown");
                complete = false;
                if (!sameLayout) {
                    break;
                }
            } else {
                List<TraceSegmentCarriedState.ConsumedLayoutRing> events =
                        recordedRingConsumptions(dir, s.dir());
                List<TraceSegmentCarriedState.ConsumedLayoutRing> inPhase = new ArrayList<>();
                for (TraceSegmentCarriedState.ConsumedLayoutRing ring : events) {
                    if (last.frame() == 0 || ring.frame() > last.frame()) {
                        inPhase.add(ring);
                    } else if (ring.frame() == last.frame()) {
                        unresolved.add("Ring_status_table: " + s.dir() + " consumed a ring on the"
                                + " row of its act switch (f" + ring.frame() + "); it is not carried");
                    }
                }
                if (!sameLayout && !inPhase.isEmpty()) {
                    unresolved.add("Ring_status_table: " + s.dir() + " consumed rings of another"
                            + " layout in the kept table; rings consumed before it are unknown");
                    complete = false;
                    break;
                }
                consumed.addAll(inPhase);
            }
            if (last.frame() > 0) {
                // A seamless act reload began the final phase and wiped the table.
                reachedClearingLoad = true;
                break;
            }
            Boolean predecessorKept = respawnTableKeptAtLoad(s, predecessor);
            if (predecessorKept == null) {
                unresolved.add("Ring_status_table: Respawn_table_keep not recorded at "
                        + s.dir() + "; rings consumed before it are unknown");
                complete = false;
                break;
            }
            if (!predecessorKept) {
                reachedClearingLoad = true;
                break;
            }
        }
        if (!reachedClearingLoad && complete) {
            unresolved.add("Ring_status_table: no recorded load that cleared the table"
                    + " precedes this one; earlier consumed rings are unknown");
        }
        if (!consumed.isEmpty() || reachedClearingLoad) {
            // The recorder's first row of each segment is its diff baseline.
            unresolved.add("Ring_status_table: a ring consumed on a predecessor's first"
                    + " recorded row has no ring_consumed event");
        }
        return List.copyOf(consumed);
    }

    /** A level-mode zone and act (0-based) a segment held from {@code frame} on. */
    record LevelActPhase(int frame, int zone, int act) {
    }

    /** {@code Game_mode} $0C: {@code GameMode_Level} (sonic3k.asm:450). */
    private static final int GAME_MODE_LEVEL = 0x0C;

    /**
     * The recorded level-mode {@code zone_act_state} changes of a segment, in
     * order. Without any, the manifest's own zone and act from frame 0.
     */
    static List<LevelActPhase> recordedLevelActPhases(Path segmentDir,
                                                      TraceRunManifest.Segment segment) {
        String name = segment == null ? "" : segment.dir();
        List<LevelActPhase> phases = scanRecordedAux(segmentDir, name).phases();
        if (phases.isEmpty() && segment != null && segment.zoneId() != null && segment.act() != null) {
            return List.of(new LevelActPhase(0, segment.zoneId(), Math.max(0, segment.act() - 1)));
        }
        return phases;
    }

    private static void recordLevelActPhase(List<LevelActPhase> phases, String line) {
        int zone = parseHex(stringValue(line, "actual_zone_id"));
        int act = parseHex(stringValue(line, "actual_act"));
        int mode = parseHex(stringValue(line, "game_mode"));
        int frame = leadingFrame(line);
        if (zone < 0 || act < 0 || mode != GAME_MODE_LEVEL || frame < 0) {
            return;
        }
        LevelActPhase previous = phases.isEmpty() ? null : phases.getLast();
        if (previous == null || previous.zone() != zone || previous.act() != act) {
            phases.add(new LevelActPhase(phases.isEmpty() ? 0 : frame, zone, act));
        }
    }

    /**
     * The {@code ring_consumed} aux events of one segment: the
     * {@code Ring_status_table} index, the layout ring's position and the kind
     * ({@code touch}, loc_EAC6, sonic3k.asm:18549; {@code attract}, 18588).
     */
    static List<TraceSegmentCarriedState.ConsumedLayoutRing> recordedRingConsumptions(
            Path segmentDir, String dirName) {
        return scanRecordedAux(segmentDir, dirName).rings();
    }

    private static void recordRingConsumption(List<TraceSegmentCarriedState.ConsumedLayoutRing> rings,
                                              String dirName, String line) {
        int index = parseHex(stringValue(line, "index"));
        int x = parseHex(stringValue(line, "x"));
        int y = parseHex(stringValue(line, "y"));
        String kind = stringValue(line, "kind");
        if (index >= 0 && x >= 0 && y >= 0 && kind != null) {
            rings.add(new TraceSegmentCarriedState.ConsumedLayoutRing(
                    dirName, index, x, y, leadingFrame(line), kind));
        }
    }

    /** {@code ChangeRingFrame}: {@code addi.w #$180,(AIZ_vine_angle).w} (sonic3k.asm:9729). */
    static final int AIZ_VINE_ANGLE_STEP = 0x180;
    /** Title_Screen's demo wait, {@code 15*60} frames (sonic3k.asm:5552). */
    private static final int TITLE_DEMO_WAIT_FRAMES = 15 * 60;

    /**
     * {@code AIZ_vine_angle} as the segment's first LevelLoop iteration reads it.
     * Power-on clears all RAM (Init_ClearRAM, sonic3k.asm:161-163; the cold-boot
     * CrossResetRAM clear, 405-410). Level and the special stage clear
     * Oscillating_table only up to the word (sonic3k.asm:7654, 10642), so it
     * free-runs for the session. Its only writer is ChangeRingFrame's +$180
     * (9729), called once per LevelLoop iteration (7942). The same iteration
     * increments {@code Level_frame_counter} (7921), which Level clears at every
     * load (7570). The count is read from the predecessor segments' recorded
     * counter, which skips lag frames as the loop does.
     * <ul>
     * <li>An in-loop reload (death, next zone, bonus stage) leaves through
     * {@code Restart_level_flag} (7926), after the increment and before
     * ChangeRingFrame, and fades before the clear (7556), so its rows show the
     * epoch's maximum. The epoch contributes maximum - 1. This edge is taken from
     * the listing only; no recorded vine witnesses it.</li>
     * <li>A level that leaves for a special stage runs one more full iteration in
     * the frame the recorder gives to neither segment: it starts the special-stage
     * segment on the first {@code Game_mode} $34 sample. The epoch contributes
     * maximum + 1.</li>
     * </ul>
     * The run must start at power-on, with its first level row before the title's
     * demo wait could expire (5552, 5654-5660), because attract demos also run
     * LevelLoop. {@code null} with an unresolved note otherwise.
     */
    private static Integer derivedAizVineAngleWord(
            RunContext run, int target, List<String> unresolved) {
        List<TraceRunManifest.Segment> segments = run.manifest().segments();
        long iterations = 0;
        boolean firstLevelRow = true;
        for (int i = 0; i <= target; i++) {
            TraceRunManifest.Segment s = segments.get(i);
            if ("special_stage".equals(s.kind())) {
                continue;
            }
            if (!"level".equals(s.kind()) && !"bonus_stage".equals(s.kind())) {
                unresolved.add("AIZ_vine_angle: segment " + s.dir() + " kind " + s.kind()
                        + " has no LevelLoop count");
                return null;
            }
            LevelLoopCounter counter = recordedLevelLoopCounter(run.runDir().resolve(s.dir()));
            if (counter == null) {
                unresolved.add("AIZ_vine_angle: " + s.dir()
                        + " records no gameplay_frame_counter");
                return null;
            }
            if (firstLevelRow && counter.firstVblankCounter() >= TITLE_DEMO_WAIT_FRAMES) {
                unresolved.add("AIZ_vine_angle: the run's first level row follows "
                        + counter.firstVblankCounter() + " V-ints; an attract demo may have run");
                return null;
            }
            firstLevelRow = false;
            if (counter.wrapped()) {
                unresolved.add("AIZ_vine_angle: " + s.dir() + " drops Level_frame_counter from $FFFF;"
                        + " a 16-bit wrap and a reload are indistinguishable there");
                return null;
            }
            if (counter.first() != 1) {
                unresolved.add("AIZ_vine_angle: " + s.dir() + " starts at Level_frame_counter "
                        + counter.first() + ", not its load's first iteration");
                return null;
            }
            if (i == target) {
                return (int) ((iterations * AIZ_VINE_ANGLE_STEP) & 0xFFFF);
            }
            iterations += counter.closedEpochIterations();
            int open = counter.openEpochMax();
            String next = segments.get(i + 1).kind();
            if ("special_stage".equals(next) && open > 0) {
                iterations += open + 1L;
            } else if (open != 0) {
                unresolved.add("AIZ_vine_angle: " + s.dir() + " ends inside LevelLoop (counter "
                        + open + ") before a " + next + " segment");
                return null;
            }
        }
        return null;
    }

    /**
     * One segment's recorded {@code Level_frame_counter} column: the first value,
     * ChangeRingFrame calls in the epochs that a reload closed inside the
     * segment (maximum - 1 each), and the maximum of the epoch still open at its
     * last row. {@code Level_frame_counter} is a word ({@code addq.w},
     * sonic3k.asm:7921), so after $FFFF iterations it wraps to 0, which a reload
     * also shows; {@code wrapped} flags any drop from $FFFF so the caller reports
     * the count as unresolved instead of closing an epoch on it.
     */
    record LevelLoopCounter(int first, int firstVblankCounter, long closedEpochIterations,
            int openEpochMax, boolean wrapped) { }

    static LevelLoopCounter recordedLevelLoopCounter(Path segmentDir) {
        Path physics = TraceFiles.resolve(segmentDir, "physics.csv");
        return physics == null ? null : LEVEL_COUNTERS.read(physics, "",
                digest -> readLevelLoopCounter(physics, digest));
    }

    private static LevelLoopCounter readLevelLoopCounter(Path physics, MessageDigest digest) {
        try (BufferedReader reader = TraceFiles.openReader(physics, digest)) {
            String header = reader.readLine();
            if (header == null) {
                return null;
            }
            List<String> columns = List.of(header.split(","));
            int counterColumn = columns.indexOf("gameplay_frame_counter");
            int vblankColumn = columns.indexOf("vblank_counter");
            if (counterColumn < 0 || vblankColumn < 0) {
                return null;
            }
            Integer first = null;
            int firstVblank = 0;
            int previous = 0;
            int epochMax = 0;
            long closed = 0;
            boolean wrapped = false;
            String line;
            while ((line = reader.readLine()) != null) {
                int value = hexColumn(line, counterColumn);
                if (first == null) {
                    first = value;
                    firstVblank = hexColumn(line, vblankColumn);
                } else if (value < previous) {
                    wrapped |= previous == 0xFFFF;
                    closed += Math.max(0, epochMax - 1);
                    epochMax = 0;
                }
                epochMax = Math.max(epochMax, value);
                previous = value;
            }
            return first == null ? null
                    : new LevelLoopCounter(first, firstVblank, closed, epochMax, wrapped);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // The counter walk needs only one field per row after the first. As in
    // the recorder, fields are unquoted and separated by a single comma.
    private static int hexColumn(String row, int column) {
        int start = 0;
        for (int i = 0; i < column; i++) {
            start = row.indexOf(',', start) + 1;
            if (start == 0) {
                throw new IllegalArgumentException("Missing physics column " + column);
            }
        }
        int end = row.indexOf(',', start);
        if (end < 0) {
            end = row.length();
        }
        while (start < end && row.charAt(start) <= ' ') {
            start++;
        }
        while (end > start && row.charAt(end - 1) <= ' ') {
            end--;
        }
        return Integer.parseInt(row, start, end, 16);
    }

    /**
     * Whether a level load keeps {@code Object_respawn_table}: the recorded
     * entry {@code Respawn_table_keep}, then the level init's own branch
     * (loc_63B4, sonic3k.asm:7826-7851). A nonzero {@code Last_star_post_hit}
     * skips the clear; with zero it is cleared except for $1701 and the bonus
     * zones $13-$15. {@code null} when the flag was not recorded.
     */
    static Boolean respawnTableKeptAtLoad(TraceRunManifest.Segment segment, TraceMetadata meta) {
        java.util.Map<String, Integer> ram = meta == null ? null : meta.levelEntryRam();
        Integer keep = ram == null ? null : ram.get("respawn_table_keep");
        if (keep == null || segment.zoneId() == null || segment.act() == null) {
            return null;
        }
        if (keep == 0) {
            return false;
        }
        Integer starPost = meta.lastStarPostHit();
        if (starPost != null && starPost != 0) {
            return true;
        }
        int zone = segment.zoneId();
        int zoneAndAct = (zone << 8) | Math.max(0, segment.act() - 1);
        if (zoneAndAct == 0x1600 || zoneAndAct == 0x1700) {
            return false;
        }
        if (zoneAndAct == 0x1701) {
            return true;
        }
        return zone < 0x16 && zone >= 0x13;
    }

    private static TraceMetadata segmentMetadata(Path segmentDir) {
        Path file = segmentDir.resolve("metadata.json");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return TraceMetadata.load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Resolving a whole run visits the same predecessors many times. Keep only
    // their immutable observations, never payloads, inferred state or manifest
    // defaults. Edits and recaptures can preserve both length and timestamp.
    private static final ScanCache<LevelLoopCounter> LEVEL_COUNTERS = new ScanCache<>();
    private static final ScanCache<AuxScan> AUX_SCANS = new ScanCache<>();

    private static final class ScanCache<T> {
        private record Key(String digest, String segment) {}

        private final Map<Key, T> summaries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Key, T> eldest) {
                return size() > 512;
            }
        };

        T read(Path file, String segment, Function<MessageDigest, T> scan) {
            // Plain, in-progress captures are never retained. For installed
            // gzip fixtures, hashing the compressed bytes avoids expanding them.
            if (!file.getFileName().toString().endsWith(".gz")) {
                return scan.apply(null);
            }
            Key key;
            try {
                key = new Key(TraceFiles.sha256(file), segment);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            synchronized (summaries) {
                T cached = summaries.get(key);
                if (cached != null) {
                    return cached;
                }
            }
            // A capture may be replaced between the lookup and opening the
            // reader. Only publish a result under the bytes actually scanned.
            MessageDigest digest;
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
            T result = scan.apply(digest);
            if (result != null && key.digest().equals(HexBytes.format(digest.digest()))) {
                synchronized (summaries) {
                    summaries.put(key, result);
                }
            }
            return result;
        }
    }

    private record AuxScan(
            List<TraceSegmentCarriedState.BrokenMonitor> brokenMonitors,
            List<TraceSegmentCarriedState.DestroyedPlacement> destroyedPlacements,
            List<TraceSegmentCarriedState.ConsumedGiantRing> giantRingTouches,
            List<LevelActPhase> phases,
            List<TraceSegmentCarriedState.ConsumedLayoutRing> rings) {
        static final AuxScan EMPTY = new AuxScan(List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static AuxScan scanRecordedAux(Path segmentDir, String dirName) {
        Path aux = TraceFiles.resolve(segmentDir, "aux_state.jsonl");
        return aux == null ? AuxScan.EMPTY : AUX_SCANS.read(aux, dirName,
                digest -> readAux(aux, dirName, digest));
    }

    /**
     * Monitor breaks the recorder observed in a segment. {@code Obj_Monitor}
     * dispatches on {@code routine}: Init $00, Main $02, Break $04
     * ({@code Monitor_Index}, sonic3k.asm:40493-40498). A slot that held routine
     * $02 and then holds $04 at the same position is a monitor that took the
     * break, which sets its respawn bit 0 (sonic3k.asm:40710); a monitor that
     * loads broken stays at routine $02 (sonic3k.asm:40510-40518). The
     * recorder samples slots near the player, and a break needs player
     * contact. This scan does not filter by object type: any slot stepping
     * from $02 to $04 in place is collected. The monitor filter is applied at
     * import, where each break is confirmed against the loaded level's monitor
     * placements (same position).
     */
    private static AuxScan readAux(Path aux, String dirName, MessageDigest digest) {
        List<LevelActPhase> phases = new ArrayList<>();
        List<TraceSegmentCarriedState.ConsumedLayoutRing> rings = new ArrayList<>();
        java.util.Map<String, TraceSegmentCarriedState.BrokenMonitor> breaks =
                new java.util.LinkedHashMap<>();
        java.util.Map<Integer, String> mainAt = new java.util.HashMap<>();
        var destructions = new PlacementDestructions(dirName);
        java.util.Map<String, TraceSegmentCarriedState.ConsumedGiantRing> touches =
                new java.util.LinkedHashMap<>();
        java.util.Map<String, Set<Integer>> slotsThisFrame = new java.util.HashMap<>();
        int currentFrame = Integer.MIN_VALUE;
        try (BufferedReader reader = TraceFiles.openReader(aux, digest)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("\"zone_act_state\"")) {
                    recordLevelActPhase(phases, line);
                }
                if (line.contains("\"ring_consumed\"")) {
                    recordRingConsumption(rings, dirName, line);
                }
                if (line.contains("\"object_appeared\"") || line.contains("\"object_removed\"")) {
                    destructions.observe(line);
                    continue;
                }
                if (!line.contains("\"object_state\"")) {
                    continue;
                }
                int slot = parseHex(stringValue(line, "slot"));
                int x = parseHex(stringValue(line, "x"));
                int y = parseHex(stringValue(line, "y"));
                if (slot < 0 || x < 0 || y < 0) {
                    continue;
                }
                int frame = leadingFrame(line);
                if (frame != currentFrame) {
                    slotsThisFrame.clear();
                    currentFrame = frame;
                }
                int routine = parseHex(stringValue(line, "routine"));
                if (routine >= 0) {
                    String position = x + ":" + y;
                    if (routine == 0x04 && position.equals(mainAt.get(slot))) {
                        breaks.putIfAbsent(position, new TraceSegmentCarriedState.BrokenMonitor(
                                dirName, x, y, frame));
                    }
                    if (routine == 0x02) {
                        mainAt.put(slot, position);
                    } else {
                        mainAt.remove(slot);
                    }
                }
                int subtype = parseHex(stringValue(line, "subtype"));
                if (subtype >= 0) {
                    String keyStr = x + ":" + y + ":" + subtype;
                    Set<Integer> slots = slotsThisFrame.computeIfAbsent(keyStr, k -> new LinkedHashSet<>());
                    if (slots.add(slot) && slots.size() == 2) {
                        touches.putIfAbsent(keyStr, new TraceSegmentCarriedState.ConsumedGiantRing(
                                dirName, x, y, subtype, frame));
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new AuxScan(List.copyOf(breaks.values()), List.copyOf(destructions.destroyed),
                List.copyOf(touches.values()), List.copyOf(phases), List.copyOf(rings));
    }

    /**
     * The full slot-change stream includes destruction outside the nearby
     * object_state window. Obj_WaitOffscreen retains the placement and
     * restores its caller at loc_85B02 (sonic3k.asm:180362-180395).
     * Touch_EnemyNormal (sonic3k.asm:20981-21010) and HyperTouch_DestroyEnemy
     * (sonic3k.asm:21395-21424) replace that caller in place with Obj_Explosion
     * (sonic3k.asm:42202-42248). The first dispatch can already show loc_1E66E.
     * Breakable terrain turns its own layout slot into the first moving
     * fragment. Clear_SpriteRingMem (sonic3k.asm:37988-37999) releases
     * bit 7 for every live owner with a respawn address. The fragment
     * or explosion in the original slot must retire before that sweep.
     */
    private static final class PlacementDestructions {
        private record Occupant(int code, int x, int y, int placementFrame, int observedFrame) {}
        private record Remnant(int code, int frame, TraceSegmentCarriedState.DestroyedPlacement placement) {}
        private final String segment;
        private final Map<Integer, Occupant> slots = new java.util.HashMap<>();
        private final Map<Integer, Remnant> remnants = new java.util.HashMap<>();
        private final List<TraceSegmentCarriedState.DestroyedPlacement> destroyed = new ArrayList<>();

        PlacementDestructions(String segment) { this.segment = segment; }

        void observe(String line) {
            int slot = parseHex(stringValue(line, "slot"));
            if (slot < 0) return;
            Occupant previous = slots.remove(slot);
            int frame = leadingFrame(line);
            int code = parseHex(stringValue(line, "object_type"));
            Remnant remnant = remnants.remove(slot);
            if (line.contains("\"object_removed\"")) {
                if (remnant != null && code == remnant.code() && frame > remnant.frame()) {
                    destroyed.add(remnant.placement());
                }
                // loc_91526 (sonic3k.asm:198555-198575) has only one exit.
                // loc_91570 (sonic3k.asm:198577-198587) deletes without
                // releasing the layout bit. Other vacancies prove nothing.
                if (previous != null && previous.code() == 0x91526 && code == previous.code()
                        && frame > previous.observedFrame()) {
                    destroyed.add(destruction(previous, Sonic3kObjectIds.SSZ_EGG_ROBO, frame));
                }
                return;
            }
            int x = parseHex(stringValue(line, "x"));
            int y = parseHex(stringValue(line, "y"));
            if (frame < 0 || x < 0 || x > 0xFFFF || y < 0 || y > 0xFFFF) return;
            if (remnant != null && remnant.code() == 0x1E5E0 && code == 0x1E66E && frame > remnant.frame()) {
                remnants.put(slot, new Remnant(code, frame, remnant.placement()));
                return;
            }
            if (code == 0x85AD2 || code == 0x1FD08 || code == 0x21568 || code == 0x2A502) {
                slots.put(slot, new Occupant(code, x, y, frame, frame));
                return;
            }
            // The full slot scan has one final owner per frame. A repeated
            // or out-of-order row cannot prove a second replacement.
            if (previous == null || frame <= previous.observedFrame()) return;
            if (previous.code() == 0x85AD2) {
                if ((badnikId(code) >= 0 || code == 0x9151E) && previous.x() == x && previous.y() == y) {
                    slots.put(slot, new Occupant(code, x, y, previous.placementFrame(), frame));
                }
                return;
            }
            // Obj_EggRobo (sonic3k.asm:198550-198556) resumes in the
            // placement slot. loc_91874 (sonic3k.asm:198842-198860) moves
            // the fly-by on its first dispatch. Keep the layout origin.
            if (previous.code() == 0x9151E && (code == 0x91526 || code == 0x9159A)) {
                slots.put(slot, new Occupant(code, previous.x(), previous.y(), previous.placementFrame(), frame));
                return;
            }
            int id = destroyedObjectId(previous.code(), code);
            if (id >= 0) remnants.put(slot, new Remnant(code, frame, destruction(previous, id, frame)));
        }

        private TraceSegmentCarriedState.DestroyedPlacement destruction(Occupant previous, int id, int frame) {
            return new TraceSegmentCarriedState.DestroyedPlacement(segment,
                    id, previous.x(), previous.y(), previous.placementFrame(), frame);
        }

        private static int destroyedObjectId(int before, int after) {
            // AIZLRZEMZRock_SpawnPushDebris (sonic3k.asm:44305-44321) replaces
            // PushBreakMain with LRZDebrisMain in Lava Reef or, via DebrisInit,
            // DebrisMain elsewhere. AIZLRZEMZRock_SpawnLRZDebrisPieces
            // (sonic3k.asm:44632-44650) reuses the placement slot for piece zero.
            if (before == 0x1FD08 && (after == 0x1FC24 || after == 0x1FC66)) return Sonic3kObjectIds.AIZLRZ_ROCK;
            // loc_21568 (sonic3k.asm:45696-45715) installs loc_21692
            // before creating the other pieces (sonic3k.asm:45793-45809).
            if (before == 0x21568 && after == 0x21692) return Sonic3kObjectIds.BREAKABLE_WALL;
            // loc_2A502 (sonic3k.asm:58536-58552) reaches loc_2A5D8
            // (sonic3k.asm:58623-58638) on a cork break. The original slot
            // also moves before the first fragment observation.
            if (before == 0x2A502 && after == 0x2A5F8) return Sonic3kObjectIds.CORK_FLOOR;
            if (after != 0x1E5E0 && after != 0x1E66E) return -1;
            // loc_9159A (sonic3k.asm:198588-198608) is the attackable fighter.
            return before == 0x9159A ? Sonic3kObjectIds.SSZ_EGG_ROBO : badnikId(before);
        }

        // The continuation after jsr Obj_WaitOffscreen, not the loader
        // entry point. Obj_Cluckoid (sonic3k.asm:194155-194163),
        // Obj_Spikebonker (sonic3k.asm:199000-199007) and
        // Obj_Spiker (sonic3k.asm:185470-185478) all use this path.
        private static int badnikId(int code) {
            return switch (code) {
                case 0x88B9C -> Sonic3kObjectIds.SPIKER;
                case 0x8E184 -> Sonic3kObjectIds.CLUCKOID;
                case 0x919F2 -> Sonic3kObjectIds.SPARKLE; // SKL table, Spikebonker
                default -> -1;
            };
        }
    }

    static List<TraceSegmentCarriedState.DestroyedPlacement> recordedPlacementDestructions(Path dir, String name) {
        return scanRecordedAux(dir, name).destroyedPlacements();
    }

    static List<TraceSegmentCarriedState.BrokenMonitor> recordedMonitorBreaks(
            Path segmentDir, String dirName) {
        return scanRecordedAux(segmentDir, dirName).brokenMonitors();
    }

    /**
     * Giant-ring touches the recorder observed anywhere in a segment. A touch
     * leaves a signature nothing else at a giant-ring position has:
     * {@code SSEntryFlash_Init} copies the ring's position into
     * {@code Obj_SSEntryFlash}, allocated in another SST slot, so two slots hold
     * the ring's position and subtype on the same frame until the flash deletes
     * the ring at its fourth frame ({@code SSEntryFlash_Main}). The flash's
     * subtype is the bit {@code loc_618D0} sets (sonic3k.asm:128477-128481). An
     * idle ring, or one deleted off screen ({@code loc_61928} to
     * {@code loc_6196A}), is only ever one slot. At import each touch is
     * confirmed against the loaded level's giant-ring placements (same position
     * and subtype). Measured over every committed S3K run segment, the
     * signature at a giant-ring position occurs exactly once per segment that
     * entered a special stage or the shrine through a giant ring, and nowhere else.
     */
    static List<TraceSegmentCarriedState.ConsumedGiantRing> recordedGiantRingTouches(
            Path segmentDir, String dirName) {
        return scanRecordedAux(segmentDir, dirName).giantRingTouches();
    }

    /** A top-level scalar of one aux JSON line, unquoted, or {@code null}. */
    private static String stringValue(String line, String field) {
        String key = "\"" + field + "\":";
        int at = line.indexOf(key);
        if (at < 0) {
            return null;
        }
        int i = at + key.length();
        while (i < line.length() && line.charAt(i) == ' ') {
            i++;
        }
        boolean quoted = i < line.length() && line.charAt(i) == '"';
        int start = quoted ? i + 1 : i;
        int end = start;
        while (end < line.length()) {
            char c = line.charAt(end);
            if (quoted ? c == '"' : (c == ',' || c == '}' || c == ' ')) {
                break;
            }
            end++;
        }
        return line.substring(start, end);
    }

    /** The {@code "frame"} value an aux line opens with, without a full parse. */
    private static int leadingFrame(String line) {
        int key = line.indexOf("\"frame\":");
        if (key < 0) {
            return Integer.MIN_VALUE;
        }
        int i = key + 8;
        while (i < line.length() && line.charAt(i) == ' ') {
            i++;
        }
        int sign = 1;
        if (i < line.length() && line.charAt(i) == '-') {
            sign = -1;
            i++;
        }
        int value = 0;
        boolean any = false;
        while (i < line.length() && Character.isDigit(line.charAt(i))) {
            value = value * 10 + (line.charAt(i) - '0');
            i++;
            any = true;
        }
        return any ? sign * value : Integer.MIN_VALUE;
    }

    private static int parseHex(String text) {
        if (text == null || text.isBlank()) {
            return -1;
        }
        try {
            String t = text.trim();
            return t.startsWith("0x") || t.startsWith("0X")
                    ? Integer.parseInt(t.substring(2), 16)
                    : Integer.parseInt(t);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Player 1's recorded entry shield bits. Both S3K layouts emit Player 1
     * first. Older captures label that slot "sonic". New captures follow
     * Player_mode (SpawnLevelMainSprites, sonic3k.asm:8389-8426) and name
     * a solo Tails or Knuckles directly. The second slot can never supply
     * Player 1's shield. See s3k-aux-events.md section 3.10.
     */
    static Integer recordedEntryShield(TraceData trace) {
        if (trace.frameCount() == 0) {
            return null;
        }
        for (TraceEvent event : trace.getEventsForFrame(0)) {
            if (event instanceof TraceEvent.InteractState state) {
                var team = trace.recordedCharacters();
                boolean soloMain = team.size() == 1 && team.getFirst().equalsIgnoreCase(state.character())
                        && ("tails".equalsIgnoreCase(state.character()) || "knuckles".equalsIgnoreCase(state.character()));
                return PLAYER_1_SLOT_LABEL.equalsIgnoreCase(state.character()) || soloMain
                        ? state.statusSecondary() & SAVED_SHIELD_MASK : null;
            }
        }
        return null;
    }

    private static TraceSegmentCarriedState withPlayer1Shield(
            TraceSegmentCarriedState base, Integer shield) {
        return new TraceSegmentCarriedState(
                base.provenance(), base.ringCount(), base.chaosEmeraldCount(),
                base.emeraldStates(), base.superEmeraldCount(), base.consumedGiantRings(),
                base.brokenMonitors(), base.destroyedPlacements(), base.consumedLayoutRings(), base.aizVineAngleWord(),
                shield, base.specialStageCursor(), base.superEmeraldStageSet(),
                base.lastStarPostHit(), base.entryRestore(), base.lifeCount(),
                base.collectedSpecialRingArray(), base.recordedSpecialStageCursor(),
                base.nativeContinuation(), base.disagreements(), base.unresolved());
    }

    // -------------------------------------------------------------------- apply

    /**
     * Path bits ({@code top_solid_bit}/{@code lrb_solid_bit}) Player 1 and each
     * sidekick hold at entry. ROM: Load_Starpost_Settings restores
     * {@code Saved_solid_bits}/{@code Saved2_solid_bits} onto Player 1
     * (sonic3k.asm:61815, :61847); S2 {@code Obj79_LoadData} restores the pair
     * across a star post and special-stage return (s2.asm:44827), and the
     * fresh-start default applies only when {@code Last_star_pole_hit} is zero
     * (s2.asm:36192-36199). No boundary record samples the saved word, so the
     * value is this segment's own recorded entry row ({@code state_snapshot},
     * row 0). Only the ROM's two legal pairs ($C/$D, $E/$F; s2.constants.asm:70-71)
     * are accepted; anything else leaves the engine default.
     */
    private static void applyRecordedSolidBits(TraceData trace, AbstractPlayableSprite player) {
        if (trace.frameCount() == 0) {
            return;
        }
        // S2AuxEventEngine.AddStateSnapshot labels the RAM slots, including
        // Player_1 ("sonic") on the lock-on cartridge with Knuckles alone.
        boolean s2Slots = "s2".equals(trace.metadata().game());
        applyRecordedSolidBits(trace, player, s2Slots ? PLAYER_1_SLOT_LABEL : trace.metadata().mainCharacter());
        var sprites = GameServices.spritesOrNull();
        if (sprites == null) {
            return;
        }
        for (AbstractPlayableSprite sidekick : sprites.getRegisteredSidekicks()) {
            applyRecordedSolidBits(trace, sidekick, s2Slots ? "tails" : sprites.getSidekickCharacterName(sidekick));
            if (s2Slots) break; // Only Player_2 has a second native snapshot.
        }
    }

    private static void applyRecordedSolidBits(TraceData trace,
                                               AbstractPlayableSprite playable,
                                               String characterLabel) {
        if (playable == null || characterLabel == null || characterLabel.isBlank()) {
            return;
        }
        TraceEvent.StateSnapshot snapshot = null;
        for (TraceEvent event : trace.getEventsForFrame(0)) {
            if (event instanceof TraceEvent.StateSnapshot candidate
                    && characterLabel.equalsIgnoreCase(
                            String.valueOf(candidate.fields().get("character")))
                    && candidate.fields().containsKey("top_solid_bit")) {
                snapshot = candidate;
                break;
            }
        }
        if (snapshot == null) {
            return;
        }
        int top = unsignedByteField(snapshot, "top_solid_bit");
        int lrb = unsignedByteField(snapshot, "lrb_solid_bit");
        boolean primary = top == 0x0C && lrb == 0x0D;
        boolean secondary = top == 0x0E && lrb == 0x0F;
        if (!primary && !secondary) {
            return;
        }
        playable.setTopSolidBit((byte) top);
        playable.setLrbSolidBit((byte) lrb);
    }

    private static int unsignedByteField(TraceEvent.StateSnapshot snapshot, String field) {
        Object raw = snapshot.fields().get(field);
        if (raw instanceof Number number) {
            return number.intValue() & 0xFF;
        }
        return raw == null ? -1 : parseHex(raw.toString()) & 0xFF;
    }

    private static void applyRunState(TraceSegmentCarriedState carried,
                                      AbstractPlayableSprite player, boolean restoredPrimaryBubble) {
        var level = GameServices.levelOrNull();
        if (carried.ringCount() != null && level != null) {
            level.getLevelGamestate().setRings(carried.ringCount());
        }
        TraceSegmentCarriedState.LevelEntryRestore restore = carried.entryRestore();
        if (restore != null && level != null) {
            level.getLevelGamestate().setRingExtraLifeFlags(restore.extraLifeFlags());
            level.getLevelGamestate().setTimerFrames(restore.timerFrames());
            if (player != null && isLegalPathPair(restore.topSolidBit(), restore.lrbSolidBit())) {
                player.setTopSolidBit((byte) restore.topSolidBit());
                player.setLrbSolidBit((byte) restore.lrbSolidBit());
            }
        }
        GameStateManager gameState = GameServices.gameStateOrNull();
        if (gameState != null && carried.lifeCount() != null) {
            NativeGameStateOps.restoreLives(gameState, carried.lifeCount());
        }
        applyEmeraldState(carried);
        if (gameState != null && carried.collectedSpecialRingArray() != null) {
            NativeGameStateOps.restoreSpecialStageSaveProgress(gameState,
                    carried.collectedSpecialRingArray(),
                    carried.recordedSpecialStageCursor() != null
                            ? carried.recordedSpecialStageCursor()
                            : gameState.getCurrentSpecialStageIndex());
        } else {
            applyConsumedGiantRings(carried);
        }
        if (restore != null && restore.checkpoint() != null) {
            applyRecordedCheckpoint(restore.checkpoint());
        } else {
            applyLastStarPostHit(carried);
        }
        Integer shield = carried.player1ShieldStatus();
        if (!restoredPrimaryBubble && player != null && shield != null && shield != 0) {
            player.giveShield(savedShield(shield));
        }
    }

    private static boolean isLegalPathPair(int top, int lrb) {
        return (top == 0x0C && lrb == 0x0D) || (top == 0x0E && lrb == 0x0F);
    }

    /**
     * The star-post checkpoint as {@code Last_star_post_hit} and the recorded
     * {@code Saved_*} block hold it at this load. The index is the engine's
     * {@code Last_star_post_hit} (read by {@code tst.b} gates such as
     * SSZ ScreenInit), the activation mark is the loc_2D008 comparison, and the
     * saved block is what a death reload restores through
     * {@code Load_Starpost_Settings} (sonic3k.asm:61800-61834).
     */
    private static void applyRecordedCheckpoint(TraceSegmentCarriedState.Checkpoint saved) {
        var level = GameServices.levelOrNull();
        var checkpoint = level == null ? null : level.getCheckpointState();
        if (checkpoint == null || saved.index() == 0) {
            return;
        }
        checkpoint.restoreFromSaved(saved.x(), saved.y(), saved.cameraX(), saved.cameraY(),
                saved.index());
        checkpoint.restoreStarPostActivationMark(
                Math.max(checkpoint.getStarPostActivationMark(), saved.index()));
        if (checkpoint instanceof com.openggf.game.CheckpointState cs) {
            cs.saveRingState(saved.rings(), saved.extraLifeFlags());
            cs.saveActTimer(saved.timerFrames());
            cs.saveS3kRuntimeState(saved.cameraMaxY(), saved.dynamicResizeRoutine());
            if (isLegalPathPair(saved.topSolidBit(), saved.lrbSolidBit())) {
                cs.saveSolidBits((byte) saved.topSolidBit(), (byte) saved.lrbSolidBit());
            }
        }
    }

    /**
     * The selected Load_Starpost_Settings block owns the initial camera bound
     * (loc_2D2C2, sonic3k.asm:61835-61850).
     * A Saved2 return must not snap against Saved_*'s distinct death-checkpoint
     * bound, which the same entry import retains for a later respawn.
     */
    public static void initializeCameraAtEntry(TraceSegmentCarriedState carried,
            com.openggf.level.LevelManager level,
            com.openggf.game.session.LevelEntryProvenance provenance) {
        var restore = carried == null ? null : carried.entryRestore();
        com.openggf.level.LevelEntryInitialization.initializeCamera(level, provenance,
                restore == null ? null : restore.cameraMaxY());
    }

    /**
     * The part of the entry restore that lands after the level-size and event
     * initialisation it overrides. In the ROM {@code Load_Starpost_Settings}
     * runs after {@code Get_LevelSizeStart} has set the bounds, and replaces
     * {@code Camera_max_Y_pos}, {@code Camera_target_max_Y_pos},
     * {@code Dynamic_resize_routine} and, when the level has water,
     * {@code Mean_water_level} and {@code Water_full_screen_flag}
     * (sonic3k.asm:61822-61833, 61848-61856). The engine's equivalents are set
     * by its camera and level-event initialisation, so the declared-position
     * entry calls this once, after both and before the first row.
     */
    public static void importAfterLevelInit(TraceSegmentCarriedState carried) {
        if (carried == null) {
            return;
        }
        // After the entry camera snap, which re-seats placement from the load's
        // kept table, and before the first object pass builds any monitor.
        applyBrokenMonitors(carried);
        applyDestroyedPlacements(carried);
        applyConsumedLayoutRings(carried);
        applyAizVineAngle(carried);
        if (carried.entryRestore() == null) {
            return;
        }
        TraceSegmentCarriedState.LevelEntryRestore restore = carried.entryRestore();
        var camera = GameServices.cameraOrNull();
        if (camera != null) {
            camera.setMaxY((short) restore.cameraMaxY());
            camera.setMaxYTarget((short) restore.cameraMaxY());
        }
        var events = GameServices.module().getLevelEventProvider();
        if (events instanceof com.openggf.game.AbstractLevelEventManager eventManager) {
            eventManager.restoreEventRoutineState(restore.dynamicResizeRoutine(), 0);
        }
        var level = GameServices.levelOrNull();
        var water = GameServices.waterOrNull();
        if (water != null && level != null) {
            int zone = level.getFeatureZoneId();
            int act = level.getFeatureActId();
            if (water.hasWater(zone, act)) {
                // Load_Starpost_Settings (sonic3k.asm:61800-61856) restores the mean,
                // not Target_water_level or Water_speed. Keep the loaded movement state.
                water.setWaterLevelDirect(zone, act, restore.meanWaterLevel());
                water.setFullScreenFlag(zone, act, restore.waterFullScreen());
            }
        }
    }

    /**
     * {@code Last_star_post_hit} survives the reload that starts the segment
     * (a star-post bonus exit restores it from {@code Saved_last_star_post_hit},
     * loc_4A024, sonic3k.asm:96716-96726; a special-stage return sets bit 7,
     * loc_9D02, sonic3k.asm:12708-12712). Each star post's init compares its own
     * subtype with it and starts already hit when the byte is not lower
     * (loc_2CFC0 to loc_2D008, sonic3k.asm:61613-61633). The engine models that
     * comparison through the checkpoint's activation mark, so the recorded byte,
     * masked to the subtype's seven bits, becomes that mark. A zero byte (a
     * start-table entry) sets nothing.
     */
    private static void applyLastStarPostHit(TraceSegmentCarriedState carried) {
        Integer recorded = carried.lastStarPostHit();
        if (recorded == null || (recorded & 0x7F) == 0) {
            return;
        }
        var level = GameServices.levelOrNull();
        var checkpoint = level == null ? null : level.getCheckpointState();
        if (checkpoint == null) {
            return;
        }
        checkpoint.restoreStarPostActivationMark(
                Math.max(checkpoint.getStarPostActivationMark(), recorded & 0x7F));
    }

    private static void applyEmeraldState(TraceSegmentCarriedState carried) {
        GameStateManager gameState = GameServices.gameStateOrNull();
        if (gameState == null || carried.emeraldStates() == null) {
            return;
        }
        boolean placed = carried.emeraldStates().stream()
                .anyMatch(s -> s >= S3kSpecialStageSelection.EMERALD_IN_SHRINE);
        gameState.restoreS3kEmeraldProgress(carried.emeraldStates(), placed);
    }

    /**
     * Sets the kept respawn bit 0 of each derived broken monitor on its loaded
     * placement, so {@code Obj_MonitorInit} builds it as a broken shell
     * (sonic3k.asm:40510-40518). Breaks at a position that is not a monitor
     * placement are ignored.
     */
    private static void applyBrokenMonitors(TraceSegmentCarriedState carried) {
        var level = GameServices.levelOrNull();
        ObjectManager objectManager = level == null ? null : level.getObjectManager();
        if (carried.brokenMonitors().isEmpty() || level == null
                || level.getCurrentLevel() == null || objectManager == null) {
            return;
        }
        for (TraceSegmentCarriedState.BrokenMonitor monitor : carried.brokenMonitors()) {
            for (ObjectSpawn spawn : level.getCurrentLevel().getObjects()) {
                if (spawn.objectId() == Sonic3kObjectIds.MONITOR
                        && spawn.x() == monitor.x() && spawn.y() == monitor.y()) {
                    objectManager.markRemembered(spawn);
                    break;
                }
            }
        }
    }

    private static void applyDestroyedPlacements(TraceSegmentCarriedState carried) {
        var level = GameServices.levelOrNull();
        if (carried.destroyedPlacements().isEmpty() || level == null || level.getCurrentLevel() == null
                || level.getObjectManager() == null) {
            return;
        }
        S3kZoneSet table = S3kZoneSet.forZone(level.getRomZoneId());
        // The placement must be unique. Bit 7 uses the ordinary permanent
        // destruction path. Bit 0 would build a remembered shell instead.
        for (var placement : carried.destroyedPlacements()) {
            S3kZoneSet owner = switch (placement.objectId()) {
                case Sonic3kObjectIds.CLUCKOID, Sonic3kObjectIds.SPARKLE,
                        Sonic3kObjectIds.SSZ_EGG_ROBO -> S3kZoneSet.SKL;
                // Both Sprite_Listing3 and Sprite_ListingK (sonic3k.asm:200435-200436)
                // point ID $05 at Obj_AIZLRZEMZRock.
                case Sonic3kObjectIds.AIZLRZ_ROCK -> table;
                case Sonic3kObjectIds.BREAKABLE_WALL,
                        Sonic3kObjectIds.CORK_FLOOR, Sonic3kObjectIds.SPIKER -> S3kZoneSet.S3KL;
                default -> null;
            };
            if (owner != table) continue;
            ObjectSpawn match = null;
            for (ObjectSpawn spawn : level.getCurrentLevel().getObjects()) {
                if (spawn.objectId() != placement.objectId() || spawn.x() != placement.x() || spawn.y() != placement.y()) continue;
                if (match != null) {
                    match = null;
                    break;
                }
                match = spawn;
            }
            if (match != null) ObjectLifetimeOps.removeSpawnFromActive(level.getObjectManager(), match);
        }
    }

    /**
     * Marks each derived consumed layout ring collected on the fresh ring
     * manager, as the kept {@code Ring_status_table} word leaves it: nonzero, so
     * {@code Test_Ring_Collisions} skips it (Test_Ring_Collisions_NextRing,
     * sonic3k.asm:18514-18516) and the
     * draw never shows it. A position that is not a loaded layout ring is
     * ignored.
     */
    private static void applyConsumedLayoutRings(TraceSegmentCarriedState carried) {
        var level = GameServices.levelOrNull();
        RingManager rings = level == null ? null : level.getRingManager();
        if (carried.consumedLayoutRings().isEmpty() || rings == null) {
            return;
        }
        java.util.BitSet kept = new java.util.BitSet();
        for (TraceSegmentCarriedState.ConsumedLayoutRing ring : carried.consumedLayoutRings()) {
            RingSpawn spawn = rings.resolveCanonicalSpawn(ring.x(), ring.y());
            if (spawn != null) {
                int index = RingManagerInternalAccess.spawnIndexForRewind(rings, spawn);
                if (index >= 0) {
                    kept.set(index);
                }
            }
        }
        rings.restoreRingStatusTable(kept.toLongArray());
    }

    /**
     * Seeds the session-lived {@code AIZ_vine_angle} word before the segment's
     * first LevelLoop iteration. Its vine anchors read the word in
     * AIZGiantRideVine_Anchor (sonic3k.asm:46888) before the same iteration's
     * LevelLoop call to the step (sonic3k.asm:7942).
     */
    private static void applyAizVineAngle(TraceSegmentCarriedState carried) {
        var level = GameServices.levelOrNull();
        if (carried.aizVineAngleWord() != null && level != null
                && level.getAnimatedPatternManager() instanceof AizVineAngleProvider vine) {
            vine.restoreAizVineAngleWord(carried.aizVineAngleWord());
        }
    }

    private static void applyConsumedGiantRings(TraceSegmentCarriedState carried) {
        GameStateManager gameState = GameServices.gameStateOrNull();
        var level = GameServices.levelOrNull();
        if (gameState == null || level == null || level.getCurrentLevel() == null) {
            return;
        }
        for (TraceSegmentCarriedState.ConsumedGiantRing ring : carried.consumedGiantRings()) {
            boolean onGiantRingPlacement = false;
            for (ObjectSpawn spawn : level.getCurrentLevel().getObjects()) {
                if (spawn.objectId() == Sonic3kObjectIds.SS_ENTRY_RING
                        && spawn.x() == ring.x() && spawn.y() == ring.y()
                        && (spawn.subtype() & 0xFF) == ring.subtype()) {
                    onGiantRingPlacement = true;
                    break;
                }
            }
            if (!onGiantRingPlacement) {
                continue;
            }
            // Obj_SSEntryRing tests bit subtype (btst d0,d1 on a longword, so
            // mod 32) before it builds itself (sonic3k.asm:128271-128275).
            gameState.markSpecialRingCollected(ring.subtype() & 0x1F);
        }
    }
}
