package com.openggf.game.soniccd.zones.wwz;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.objects.common.CdGlobalAnimations;
import com.openggf.game.soniccd.player.SonicCdPhysicsProvider;
import com.openggf.level.Level;
import com.openggf.level.animation.StageRingAnimationFrameProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Wacky Workbench's Good Future spark gate on the USA disc: {@code PlayerCheckSparks} (src/objects/r6/player.asm:389-445)
 * reads {@code stage_anim_frames+2} only in a Good Future, and only R61C/R62C's {@code AnimateStageGfx} toggle it
 * (stage_gfx_animate_1c.asm:20-33). The stage's tile owner must be the registered pattern manager for the player to read
 * it, keep the ring clock, and rewind its slots and uploaded art.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TestWwzSparkClockDisc {
    private static final byte[] SPARK_TABLES = {2, 0x43, 2, 0x44, 2, 0x45, 2, (byte) 0x87, 2, (byte) 0x88, 2, (byte) 0x89};
    private static final Set<Integer> GOOD_FUTURE_SPARKS = Set.of(0x243, 0x244, 0x245);
    /** VRAM $8E00 (stage_gfx_animate_3c.asm:19-21). */
    private static final int BOSS_REGION_TILE = 0x470;

    private CdDiscDataSource disc;

    @BeforeAll
    void openDisc() throws IOException {
        disc = CdDiscDataSource.open(CdTestMedia.usaCue());
    }

    @AfterAll
    void closeDisc() throws IOException {
        if (disc != null) disc.close();
    }

    /** Every shipped stage program carries the same gate; only the blinking stages write its byte. */
    @Test
    void shippedProgramsGateGoodFutureSparksOnTheBlinkByte() throws IOException {
        var loader = new CdStageLoader(disc);
        for (CdStagePayload payload : wwz()) {
            byte[] b = loader.readStage(payload).slice(0, loader.readStage(payload).size());
            int tables = only(b, SPARK_TABLES, payload + " spark tables");
            assertEquals(0x4E75, u16(b, tables - 2), payload + ": rts before the tables");
            // .CheckAnimation: tst.b stage_anim_frames+2 ; beq.s .End ; .CheckCol: move.w oX(a0),d3
            int gate = -1;
            for (int at = tables - 2; at > tables - 0x80 && gate < 0; at -= 2) {
                if (u16(b, at) == 0x4A38 && (b[at + 4] & 0xFF) == 0x67 && u16(b, at + 6) == 0x3628) gate = at;
            }
            assertTrue(gate > 0, payload + ": spark animation gate");
            int frames2 = u16(b, gate + 2);
            int checkCol = gate + 6;
            // .NotAct3 (abs.l operands): cmpi.b #2,timeZone ; bne.s .CheckCol ; tst.b goodFuture ; beq.s .CheckCol
            assertEquals(0x4A39, u16(b, gate - 8), payload.name());
            int goodFuture = u32(b, gate - 6);
            assertEquals(0x67, b[gate - 2] & 0xFF, payload.name());
            assertEquals(checkCol, gate + b[gate - 1], payload + ": bad future skips the gate");
            assertEquals(0x0C39, u16(b, gate - 18), payload.name());
            assertEquals(2, u16(b, gate - 16), payload.name());
            assertEquals(0x66, b[gate - 10] & 0xFF, payload.name());
            assertEquals(checkCol, gate - 8 + b[gate - 9], payload + ": present/past skip the gate");
            // Act 3 arena: tst.b goodFuture ; bne.s .CheckAnim
            boolean act3Path = false;
            for (int at = gate - 10; at > gate - 0x40; at -= 2) {
                if (u16(b, at) == 0x4A39 && u32(b, at + 2) == goodFuture && (b[at + 6] & 0xFF) == 0x66
                        && at + 8 + b[at + 7] == gate) act3Path = true;
            }
            assertTrue(act3Path, payload + ": act 3 Good Future reaches the gate");
            // eori.b #1,stage_anim_frames+2 (stage_gfx_animate_1c.asm:27)
            byte[] toggle = {0x0A, 0x38, 0, 1, (byte) (frames2 >> 8), (byte) frames2};
            boolean blinks = payload == CdStagePayload.R61C || payload == CdStagePayload.R62C;
            assertEquals(blinks ? 1 : 0, count(b, toggle), payload + ": blink toggle of $" + Integer.toHexString(frames2));
        }
    }

    @Test
    void goodFutureSparksHurtOnlyWhileTheBlinkIsOnAndRewindKeepsTheArt() throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R61C),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R61C));
            var levels = GameServices.level();
            var level = assertInstanceOf(CdLevel.class, levels.getCurrentLevel());
            var tiles = assertInstanceOf(WwzAnimatedTiles.class, levels.getAnimatedPatternManager(),
                    "the zone tiles are the registered manager");
            var sonic = GameServices.camera().getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked, "Stage did not give the player control");

            // Ring clock intact: the same UpdateGlobalAnims frame the wrapper served, through all four frames.
            var reference = new CdGlobalAnimations();
            Set<Integer> ringFrames = new HashSet<>();
            for (int i = 0; i < 40; i++) {
                assertEquals(reference.stageRingAnimationFrame(),
                        ((StageRingAnimationFrameProvider) tiles).stageRingAnimationFrame(), "ring frame");
                ringFrames.add(tiles.stageRingAnimationFrame());
                runner.stepIdleFrames(1);
            }
            assertEquals(Set.of(0, 1, 2, 3), ringFrames);

            RewindRegistry registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CompositeSnapshot start = registry.capture();
            assertInstanceOf(PatternAnimatorSnapshot.class, start.get("pattern-animator"));

            WwzPlayerProfile profile = (WwzPlayerProfile) ((SonicCdPhysicsProvider) GameServices.module()
                    .getPhysicsProvider()).stage().profile(level);
            List<int[]> sparks = sparkCells(profile, level, sonic.getCentreX());
            assertFalse(sparks.isEmpty(), "no Good Future spark block in R61C");

            // The blink phase per idle frame from the start snapshot; samples sit mid-phase, away from its edges.
            List<Integer> blink = new ArrayList<>();
            for (int i = 0; i < 260; i++) { blink.add(tiles.frame(2)); runner.stepIdleFrames(1); }
            int waitOff = midPhase(blink, false), waitOn = midPhase(blink, true);
            int[] hurtOff = null, hurtOn = null;
            for (int[] cell : sparks) {
                if (hurtOff == null) hurtOff = trial(registry, start, runner, tiles, profile, level, sonic, cell, waitOff, false);
                if (hurtOn == null) hurtOn = trial(registry, start, runner, tiles, profile, level, sonic, cell, waitOn, true);
                if (hurtOff != null && hurtOn != null) break;
            }
            assertNotNull(hurtOff, "no inactive-phase sample on a spark");
            assertNotNull(hurtOn, "no active-phase sample on a spark");
            assertEquals(0, hurtOff[0], "inactive sparks must not hurt");
            assertEquals(10, hurtOff[1], "inactive sparks keep the rings");
            assertEquals(1, hurtOn[0], "active sparks hurt");
            assertEquals(0, hurtOn[1], "active sparks scatter the rings");

            // Repeated rewind: captured in each blink phase, the slots, ring clock and blink art come back exactly.
            registry.restore(start);
            for (boolean phase : new boolean[] {true, false}) {
                for (int i = 0; i < 300 && (tiles.frame(2) != 0) != phase; i++) runner.stepIdleFrames(1);
                assertEquals(phase, tiles.frame(2) != 0);
                CompositeSnapshot snap = registry.capture();
                String art = art(level, 1);
                if (!phase) assertEquals(zeros(level, 1), art, "the cleared spark tiles");
                List<String> first = play(runner, tiles, level, 160);
                assertTrue(first.stream().anyMatch(s -> !s.endsWith(art)), "the run never changed the spark art");
                for (int round = 0; round < 2; round++) {
                    registry.restore(snap);
                    assertEquals(art, art(level, 1), "art on restore " + round);
                    assertEquals(first, play(runner, tiles, level, 160), "replay " + round);
                }
            }
        }
    }

    /** BOSSGATE: restore re-uploads the cleared and boss-region art and never writes {@code boss_flags}. */
    @Test
    void bossGateRestoreDoesNotReplayBossWrites() throws Exception {
        var loader = new CdStageLoader(disc);
        CdStageImage image = loader.readStage(CdStagePayload.R63C);
        CdLevel level = loader.load(CdStagePayload.R63C, image,
                SonicCdZoneRegistry.zoneIndex(CdStagePayload.R63C), false);
        int[] flags = {0x40};
        List<Integer> writes = new ArrayList<>();
        var tiles = new WwzAnimatedTiles(CdStagePayload.R63C, level, image, () -> flags[0],
                value -> { writes.add(value); flags[0] = value; });
        tiles.update();
        assertEquals(List.of(0x80), writes, "bclr #6 / bset #7");
        assertEquals(zeros(level, 0), art(level, 0), "the VRAM fill");
        String bossBefore = region(level, BOSS_REGION_TILE, tileCount(level, 0));
        PatternAnimatorSnapshot cleared = tiles.capture();
        for (int i = 0; i < 64 && region(level, BOSS_REGION_TILE, tileCount(level, 0)).equals(bossBefore); i++) {
            tiles.update();
        }
        String boss = region(level, BOSS_REGION_TILE, tileCount(level, 0));
        assertNotEquals(bossBefore, boss, "the first animator reached the boss region");
        PatternAnimatorSnapshot inBoss = tiles.capture();
        for (int i = 0; i < 64 && region(level, BOSS_REGION_TILE, tileCount(level, 0)).equals(boss); i++) {
            tiles.update();
        }
        flags[0] = 0;                               // a later boss state must not leak into restore
        byte[] ink = new byte[32];
        Arrays.fill(ink, (byte) 0x11);
        level.getPattern(firstTile(level, 0)).fromSegaFormat(ink);  // stale VRAM the restore must replace
        tiles.restore(cleared);
        assertEquals(bossBefore, region(level, BOSS_REGION_TILE, tileCount(level, 0)),
                "rewinding past the first boss upload must also rewind the destination");
        assertEquals(zeros(level, 0), art(level, 0));
        tiles.restore(inBoss);
        assertEquals(boss, region(level, BOSS_REGION_TILE, tileCount(level, 0)));
        assertEquals(zeros(level, 0), art(level, 0));
        assertEquals(List.of(0x80), writes, "restore wrote boss_flags");
        assertEquals(0, flags[0]);
        assertEquals(0, tiles.frame(2), "R63C has two animators: stage_anim_frames+2 stays cleared");
    }

    /** One spark sample: {hurt, rings} with Sonic on {@code cell} in the wanted blink phase, or null. */
    private static int[] trial(RewindRegistry registry, CompositeSnapshot start, HeadlessTestRunner runner,
                               WwzAnimatedTiles tiles, WwzPlayerProfile profile, CdLevel level,
                               AbstractPlayableSprite sonic, int[] cell, int wait, boolean active) {
        {
            registry.restore(start);
            runner.stepIdleFrames(wait);
            assertEquals(active, tiles.frame(2) != 0, "rewind replays the blink phase");
            sonic.setCentreX((short) cell[0]);
            sonic.setCentreY((short) cell[1]);
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            sonic.setInvulnerableFrames(0);
            sonic.setRingCount(10);
            assertFalse(sonic.isHurt());
            assertEquals(0, sonic.getInvincibleFrames());
            int before = tiles.frame(2);
            runner.stepIdleFrames(1);
            assertEquals(before, tiles.frame(2), "mid-phase sample crossed a blink edge");
            if (!sonic.isHurt() && !GOOD_FUTURE_SPARKS.contains(
                    profile.blockAt(level, sonic.getCentreX(), sonic.getCentreY()))) {
                return null;                                            // the terrain moved Sonic off the spark
            }
            return new int[] {sonic.isHurt() ? 1 : 0, sonic.getRingCount()};
        }
    }

    private static int midPhase(List<Integer> phase, boolean active) {
        for (int i = 4; i + 4 < phase.size(); i++) {
            boolean stable = true;
            for (int j = i - 4; j <= i + 4; j++) stable &= (phase.get(j) != 0) == active;
            if (stable) return i;
        }
        fail("no stable " + (active ? "active" : "inactive") + " blink phase in " + phase);
        return -1;
    }

    private static List<int[]> sparkCells(WwzPlayerProfile profile, CdLevel level, int nearX) {
        List<int[]> cells = new ArrayList<>();
        int width = level.getMap().getWidth() * 256, height = level.getMap().getHeight() * 256;
        for (int y = 8; y < height; y += 16) {
            for (int x = 8; x < width; x += 16) {
                if (x >= 0x980 && x < 0xA20) continue;
                if (GOOD_FUTURE_SPARKS.contains(profile.blockAt(level, x, y))) cells.add(new int[] {x, y});
            }
        }
        cells.sort((a, b) -> Integer.compare(Math.abs(a[0] - nearX), Math.abs(b[0] - nearX)));
        return cells.subList(0, Math.min(cells.size(), 12));
    }

    private static List<String> play(HeadlessTestRunner runner, WwzAnimatedTiles tiles, CdLevel level, int frames) {
        List<String> samples = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            runner.stepIdleFrames(1);
            samples.add(GameServices.level().getFrameCounter() + " " + tiles.frame(0) + "," + tiles.frame(1) + ","
                    + tiles.frame(2) + " ring " + tiles.stageRingAnimationFrame() + " " + art(level, 1));
        }
        return samples;
    }

    private static WwzCatalogue.Row window(CdLevel level, int animator) {
        return WwzCatalogue.rows(level.objectImage()).stream()
                .filter(row -> row.kind().equals("anim_simple") || row.kind().equals("anim_script"))
                .skip(animator).findFirst().orElseThrow();
    }

    private static int firstTile(CdLevel level, int animator) {
        return window(level, animator).c() / 32;
    }

    private static int tileCount(CdLevel level, int animator) {
        return (window(level, animator).b() + 1) * 4 / 32;
    }

    private static String art(CdLevel level, int animator) {
        return region(level, firstTile(level, animator), tileCount(level, animator));
    }

    private static String zeros(CdLevel level, int animator) {
        return "0".repeat(tileCount(level, animator) * 64);
    }

    private static String region(Level level, int first, int count) {
        StringBuilder sb = new StringBuilder();
        for (int t = first; t < first + count; t++) {
            var pattern = level.getPattern(t);
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) sb.append(Integer.toHexString(pattern.getPixel(x, y) & 15));
        }
        return sb.toString();
    }

    private static List<CdStagePayload> wwz() {
        return Arrays.stream(CdStagePayload.values()).filter(p -> p.name().startsWith("R6")).toList();
    }

    private static int u16(byte[] b, int at) {
        return ((b[at] & 0xFF) << 8) | (b[at + 1] & 0xFF);
    }

    private static int u32(byte[] b, int at) {
        return (u16(b, at) << 16) | u16(b, at + 2);
    }

    private static int only(byte[] b, byte[] needle, String what) {
        int found = -1, n = 0;
        for (int i = 0; i + needle.length <= b.length; i++) {
            if (Arrays.equals(b, i, i + needle.length, needle, 0, needle.length)) { found = i; n++; }
        }
        assertEquals(1, n, what);
        return found;
    }

    private static int count(byte[] b, byte[] needle) {
        int n = 0;
        for (int i = 0; i + needle.length <= b.length; i += 2) {
            if (Arrays.equals(b, i, i + needle.length, needle, 0, needle.length)) n++;
        }
        return n;
    }
}
