package com.openggf.tools;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestGameplayCaptureToolArgs {
    @Test
    void interactivePresentationCaptureIsExplicitAndRetainsCanonicalDefault() {
        String[] base = {"--game", "s3k", "--zone", "aiz", "--act", "1", "--out-dir", "out"};
        assertFalse(GameplayCaptureTool.Arguments.parse(base).interactivePacing());
        var flags = new java.util.ArrayList<>(java.util.List.of(base));
        flags.add("--interactive-pacing");
        flags.add("--title-screen");
        assertTrue(GameplayCaptureTool.Arguments.parse(flags.toArray(String[]::new)).interactivePacing());
    }


    @Test
    void heroesSwitchPressesParseByFrameAndDirection() {
        var args = GameplayCaptureTool.Arguments.parse(new String[] {"--game", "s3k", "--zone", "aiz", "--act", "1",
                "--out-dir", "out", "--switch", "120:fwd", "--switch", "0x100:back"});
        assertEquals(java.util.Map.of(120, 1, 0x100, -1), args.teamSwitches());
        assertTrue(GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "aiz", "--act", "1", "--out-dir", "out"}).teamSwitches().isEmpty());
        for (String bad : new String[] {"120", "120:up", "120:fwd,121:back"}) {
            assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(new String[] {
                    "--zone", "aiz", "--act", "1", "--out-dir", "out", "--switch", bad}), bad);
        }
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "aiz", "--act", "1", "--out-dir", "out", "--switch", "5:fwd", "--switch", "5:back"}));
    }

    @Test
    void dataSelectSetupNeedsTheTitleScreen() {
        String[] base = {"--game", "s3k", "--zone", "aiz", "--act", "1", "--out-dir", "out",
                "--save-slots", "saves.json", "--extra-teams", "sonic,knuckles;knuckles,tails"};
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(base));
        var flags = new java.util.ArrayList<>(java.util.List.of(base));
        flags.add("--title-screen");
        var args = GameplayCaptureTool.Arguments.parse(flags.toArray(String[]::new));
        assertEquals(Path.of("saves.json"), args.saveSlots());
        assertEquals("sonic,knuckles;knuckles,tails", args.extraTeams());
        assertNull(GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "aiz", "--act", "1", "--out-dir", "out"}).saveSlots());
    }

    @Test
    void seededSaveSlotsUseTheProductionEnvelopeOnlyUnderAnExplicitRoot(@org.junit.jupiter.api.io.TempDir Path temp)
            throws Exception {
        Path seeds = temp.resolve("saves.json");
        java.nio.file.Files.writeString(seeds, """
                {"2": {"zone": 3, "act": 1, "mainCharacter": "knuckles", "sidekicks": ["tails"],
                       "lives": 6, "continues": 2, "chaosEmeralds": [0, 1], "clear": false}}
                """);
        String previous = System.getProperty(com.openggf.game.save.SavePaths.ROOT_PROPERTY);
        try {
            System.clearProperty(com.openggf.game.save.SavePaths.ROOT_PROPERTY);
            assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.seedSaveSlots(seeds, "s3k"));
            Path root = temp.resolve("saves");
            System.setProperty(com.openggf.game.save.SavePaths.ROOT_PROPERTY, root.toString());
            GameplayCaptureTool.seedSaveSlots(seeds, "s3k");
            var summary = new com.openggf.game.save.SaveManager(root).readSlotSummary("s3k", 2);
            assertEquals(com.openggf.game.save.SaveSlotState.VALID, summary.state());
            assertEquals("knuckles", summary.payload().get("mainCharacter"));
            assertEquals(java.util.List.of("tails"), summary.payload().get("sidekicks"));
        } finally {
            if (previous == null) System.clearProperty(com.openggf.game.save.SavePaths.ROOT_PROPERTY);
            else System.setProperty(com.openggf.game.save.SavePaths.ROOT_PROPERTY, previous);
        }
    }

    @Test
    void parsesHexPositionsOneBasedActsAndStills() {
        GameplayCaptureTool.Arguments args = GameplayCaptureTool.Arguments.parse(new String[] {
                "--game", "s3k", "--zone", "fbz", "--act", "2", "--x", "0x1CF0", "--y", "$76C",
                "--width", "400", "--donor", "s1", "--sidekick", "none", "--input", "in.txt",
                "--settle", "30", "--every", "2", "--stills", "10,0x20", "--no-video",
                "--out-dir", "out"});
        assertEquals(1, args.act());
        assertEquals(0x1CF0, args.startX());
        assertEquals(0x76C, args.startY());
        assertEquals(400, args.width());
        assertEquals("NORMAL", args.dormantStyle());
        assertEquals("s1", args.donor());
        assertEquals("", args.sidekickCharacter());
        assertEquals(Path.of("in.txt"), args.input());
        assertEquals(30, args.settle());
        assertEquals(2, args.every());
        assertEquals(Set.of(10, 32), args.stills());
        assertFalse(args.video());
        assertNull(args.frames());
        assertTrue(args.stopOnDeath());
        assertEquals(Path.of("out"), args.outDir());
    }

    @Test
    void rewindHoldsTheKeyOnlyInsideItsDeclaredWindow() {
        String[] base = {"--zone", "ghz", "--act", "1", "--out-dir", "out"};
        GameplayCaptureTool.Arguments bare = GameplayCaptureTool.Arguments.parse(base);
        assertFalse(bare.rewindHeldAt(0));
        var flags = new java.util.ArrayList<>(java.util.List.of(base));
        flags.addAll(java.util.List.of("--rewind", "640:0x5A"));
        GameplayCaptureTool.Arguments held = GameplayCaptureTool.Arguments.parse(flags.toArray(String[]::new));
        assertEquals(640, held.rewindFrom());
        assertEquals(90, held.rewindFrames());
        assertFalse(held.rewindHeldAt(639));
        assertTrue(held.rewindHeldAt(640));
        assertTrue(held.rewindHeldAt(729));
        assertFalse(held.rewindHeldAt(730));
        for (String bad : new String[] {"640", "640:0", "-1:10", "a:b"}) {
            var wrong = new java.util.ArrayList<>(java.util.List.of(base));
            wrong.addAll(java.util.List.of("--rewind", bad));
            assertThrows(IllegalArgumentException.class,
                    () -> GameplayCaptureTool.Arguments.parse(wrong.toArray(String[]::new)), bad);
        }
        flags.add("--interactive-pacing");
        assertThrows(IllegalArgumentException.class,
                () -> GameplayCaptureTool.Arguments.parse(flags.toArray(String[]::new)));
    }

    @Test
    void severalRewindWindowsCarryTheirOwnSpeedsAndTheFirstKeepsTheLegacyFields() {
        String[] base = {"--zone", "ehz", "--act", "1", "--out-dir", "out"};
        var args = GameplayCaptureTool.Arguments.parse(with(base,
                "--rewind", "900:60:double", "--rewind", "100:30", "--rewind", "400:45:HALF"));
        var plan = args.rewindPlan();
        assertEquals(3, plan.windows().size());
        assertEquals(100, args.rewindFrom(), "the earliest window keeps the single-window fields");
        assertEquals(30, args.rewindFrames());
        assertEquals(GameplayCaptureRewindPlan.Speed.NORMAL, plan.heldAt(100));
        assertNull(plan.heldAt(130));
        assertEquals(GameplayCaptureRewindPlan.Speed.HALF, plan.heldAt(444));
        assertNull(plan.heldAt(445));
        assertEquals(GameplayCaptureRewindPlan.Speed.DOUBLE, plan.heldAt(959));
        assertTrue(args.rewindHeldAt(900));
        assertTrue(plan.active());
        assertNull(plan.scope(), "unset budget values keep the configuration's");
        for (String[] bad : new String[][] {{"--rewind", "10:5:fast"}, {"--rewind", "10:5:half:x"},
                {"--rewind", "10:20", "--rewind", "29:5"}}) {
            assertThrows(IllegalArgumentException.class,
                    () -> GameplayCaptureTool.Arguments.parse(with(base, bad)), String.join(" ", bad));
        }
        assertDoesNotThrow(() -> GameplayCaptureTool.Arguments.parse(with(base,
                "--rewind", "10:20", "--rewind", "30:5")), "adjacent windows release for no frame");
    }

    @Test
    void rewindBudgetFlagsPinTheCapturesOwnSettings() {
        String[] base = {"--zone", "ehz", "--act", "1", "--out-dir", "out"};
        assertFalse(GameplayCaptureTool.Arguments.parse(base).rewindPlan().active());
        var plan = GameplayCaptureTool.Arguments.parse(with(base, "--rewind-scope", "Checkpoint",
                "--rewind-seconds", "6", "--rewind-refill-on-life-loss", "false",
                "--rewind-bonus-stages", "true", "--rewind-special-stages", "off")).rewindPlan();
        assertTrue(plan.active(), "budget settings alone record history, so a refill can be filmed");
        assertEquals("checkpoint", plan.scope());
        assertEquals("6", plan.seconds());
        assertEquals(Boolean.FALSE, plan.refillOnLifeLoss());
        assertEquals(Boolean.TRUE, plan.bonusStages());
        assertEquals(Boolean.FALSE, plan.specialStages());
        assertEquals("unlimited", GameplayCaptureTool.Arguments.parse(
                with(base, "--rewind-seconds", "UNLIMITED")).rewindPlan().seconds());
        assertEquals("never", GameplayCaptureTool.Arguments.parse(with(base, "--rewind-scope", "never"))
                .rewindPlan().scope());
        for (String[] bad : new String[][] {{"--rewind-scope", "level"}, {"--rewind-seconds", "0"},
                {"--rewind-seconds", "ten"}, {"--rewind-refill-on-life-loss", "maybe"},
                {"--rewind-scope", "act", "--interactive-pacing"}}) {
            assertThrows(IllegalArgumentException.class,
                    () -> GameplayCaptureTool.Arguments.parse(with(base, bad)), String.join(" ", bad));
        }
    }

    @Test
    void noMusicKeepsSoundEffectsAndRequiresAnAudioCapture() {
        String[] base = {"--zone", "ehz", "--act", "1", "--out-dir", "out", "--audio"};
        assertFalse(GameplayCaptureTool.Arguments.parse(base).noMusic());
        var flags = new java.util.ArrayList<>(java.util.List.of(base));
        flags.add("--no-music");
        assertTrue(GameplayCaptureTool.Arguments.parse(flags.toArray(String[]::new)).noMusic());
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ehz", "--act", "1", "--out-dir", "out", "--no-music"}));
    }

    @Test
    void timerIsUnsetUntilDeclaredAndRejectsNegativeOrTitleFirstUse() {
        String[] base = {"--zone", "htz", "--act", "1", "--out-dir", "out"};
        assertNull(GameplayCaptureTool.Arguments.parse(base).timerFrames());
        var flags = new java.util.ArrayList<>(java.util.List.of(base));
        flags.addAll(java.util.List.of("--timer", "0x1010"));
        assertEquals(0x1010, GameplayCaptureTool.Arguments.parse(flags.toArray(String[]::new)).timerFrames());
        var negative = new java.util.ArrayList<>(java.util.List.of(base));
        negative.addAll(java.util.List.of("--timer", "-1"));
        assertThrows(IllegalArgumentException.class,
                () -> GameplayCaptureTool.Arguments.parse(negative.toArray(String[]::new)));
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ehz", "--act", "1", "--out-dir", "out", "--title-screen", "--timer", "60"}));
    }

    @Test
    void ringsIsUnsetUntilAskedForAndThenCarriesTheDeclaredCount() {
        GameplayCaptureTool.Arguments bare = GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ssz", "--act", "1", "--out-dir", "out"});
        assertNull(bare.rings());
        GameplayCaptureTool.Arguments seeded = GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ssz", "--act", "1", "--out-dir", "out", "--rings", "355"});
        assertEquals(355, seeded.rings());
    }

    @Test
    void endOfLevelIsOffByDefaultAndAcceptsNoValue() {
        assertFalse(GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "mhz", "--act", "1", "--out-dir", "out"}).endOfLevel());
        var declared = GameplayCaptureTool.Arguments.parse(new String[] {
                "--end-of-level", "--zone", "mhz", "--act", "1", "--out-dir", "out",
                "--star-post", "--rings", "17", "--reverse-gravity"});
        assertTrue(declared.endOfLevel());
        assertTrue(declared.starPost());
        assertEquals(17, declared.rings());
        assertTrue(declared.reverseGravity());
    }

    @Test
    void phasedPicturesAreOptInAndInterpolationNeedsMoreThanOnePicture() {
        String[] base = {"--zone", "cnz", "--act", "1", "--out-dir", "out"};
        var bare = GameplayCaptureTool.Arguments.parse(base);
        assertEquals(1, bare.picturesPerFrame());
        assertFalse(bare.interpolation());
        var repeated = GameplayCaptureTool.Arguments.parse(with(base, "--pictures-per-frame", "4"));
        assertEquals(4, repeated.picturesPerFrame());
        assertFalse(repeated.interpolation(), "more pictures alone repeat the exact picture");
        var blended = GameplayCaptureTool.Arguments.parse(with(base, "--pictures-per-frame", "4", "--interpolation"));
        assertEquals(4, blended.picturesPerFrame());
        assertTrue(blended.interpolation());
        for (String[] bad : new String[][] {
                {"--interpolation"}, {"--pictures-per-frame", "1", "--interpolation"},
                {"--pictures-per-frame", "0"}, {"--pictures-per-frame", "17"},
                {"--pictures-per-frame", "2", "--interactive-pacing"},
                {"--pictures-per-frame", "2", "--interpolation", "--rewind", "10:5"}}) {
            assertThrows(IllegalArgumentException.class,
                    () -> GameplayCaptureTool.Arguments.parse(with(base, bad)), String.join(" ", bad));
        }
        assertEquals(2, GameplayCaptureTool.Arguments.parse(
                with(base, "--pictures-per-frame", "2", "--rewind", "10:5")).picturesPerFrame(),
                "repeated exact pictures keep the rewind capture");
    }

    @Test
    void interactivePacingCanInterpolateOnePicturePerService() {
        var options = GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ehz", "--act", "1", "--out-dir", "out",
                "--interactive-pacing", "--interpolation"});
        assertTrue(options.interactivePacing());
        assertTrue(options.interpolation());
        assertEquals(1, options.picturesPerFrame());
    }

    @Test
    void picturePhasesDivideTheLogicFrameEvenlyAndNeverReachTheNextOne() {
        for (int count = 2; count <= GameplayCaptureTool.MAX_PICTURES_PER_FRAME; count++) {
            for (int phase = 0; phase < count; phase++) {
                var selection = GameplayCaptureTool.picturePhase(phase, count);
                var between = org.junit.jupiter.api.Assertions.assertInstanceOf(
                        com.openggf.level.PictureSelection.Between.class, selection);
                assertEquals((double) phase / count, between.alpha());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.picturePhase(4, 4));
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.picturePhase(-1, 4));
    }

    private static String[] with(String[] base, String... extra) {
        var flags = new java.util.ArrayList<>(java.util.List.of(base));
        flags.addAll(java.util.List.of(extra));
        return flags.toArray(String[]::new);
    }

    @Test
    void noHudIsOffByDefaultAndAcceptsNoValue() {
        assertFalse(GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ghz", "--act", "1", "--out-dir", "out"}).noHud());
        var hidden = GameplayCaptureTool.Arguments.parse(new String[] {
                "--no-hud", "--zone", "ghz", "--act", "1", "--out-dir", "out", "--width", "528"});
        assertTrue(hidden.noHud());
        assertEquals(528, hidden.width());
    }

    @Test
    void previousFullArgumentsConstructorRetainsEveryOperandAndDefaultsEndOfLevelOff() {
        var expected = GameplayCaptureTool.Arguments.parse(new String[] {
                "--game", "s3k", "--rom", "host.gen", "--zone", "mhz", "--act", "1",
                "--x", "0x1200", "--y", "0x700", "--width", "400", "--main", "tails",
                "--sidekick", "sonic", "--donor", "s1", "--donor-rom", "donor.gen", "--input", "in.bk2",
                "--settle", "3", "--input-start", "4", "--frames", "8", "--stills", "2,4",
                "--stop-on-death", "false", "--death-grace", "5", "--no-video", "--scale", "2",
                "--out-dir", "out", "--emeralds", "1230123", "--title-card", "--vint-run-count", "41",
                "--camera-x-sub", "42", "--star-post", "--rings", "17", "--reverse-gravity",
                "--mod", "patch.jar", "--audio", "--interactive-pacing", "--native-pcm"});
        var legacy = new GameplayCaptureTool.Arguments(expected.game(), expected.rom(), expected.zone(), expected.act(),
                expected.startX(), expected.startY(), expected.width(), expected.mainCharacter(), expected.sidekickCharacter(),
                expected.donor(), expected.donorRom(), expected.input(), expected.settle(), expected.inputStart(),
                expected.frames(), expected.captureFrom(), expected.every(), expected.stills(), expected.stopOnDeath(),
                expected.deathGrace(), expected.video(), expected.scale(), expected.fps(), expected.outDir(),
                expected.emeralds(), expected.titleCard(), expected.completeSpecialStage(), expected.vIntRunCount(),
                expected.cameraXSub(), expected.starPost(), expected.rings(), expected.reverseGravity(), expected.mod(),
                expected.titleScreen(), expected.audio(), expected.interactivePacing(), expected.nativePcm());
        assertEquals(expected, legacy);
        assertFalse(legacy.endOfLevel());
    }

    @Test
    void previousFullSettingsConstructorDefaultsEndOfLevelOffAndRetainsSetup() {
        var legacy = new GameplayCaptureSession.Settings(400, "tails", "sonic", "s1",
                Path.of("donor.gen"), 0x1200, 0x700, "1230123", true, true, 41, 42, true, 17, true);
        var explicit = new GameplayCaptureSession.Settings(400, "tails", "sonic", "s1",
                Path.of("donor.gen"), 0x1200, 0x700, "1230123", true, true, 41, 42, true, 17, true, false);
        assertEquals(explicit, legacy);
        assertFalse(legacy.endOfLevel());
        var declared = new GameplayCaptureSession.Settings(320, "sonic", "", "off",
                null, 0x1200, 0x700, null, false, false, null, null, true, 17, false, true);
        assertTrue(declared.endOfLevel());
        assertTrue(declared.starPost());
        assertEquals(17, declared.rings());
        assertFalse(declared.reverseGravity());
    }

    @Test
    void modJarIsOptional() {
        assertNull(GameplayCaptureTool.Arguments.parse(new String[] {
                "--game", "s2", "--zone", "0", "--act", "1", "--out-dir", "out"}).mod());
        assertEquals(Path.of("target/mod.jar"), GameplayCaptureTool.Arguments.parse(new String[] {
                "--game", "s2", "--zone", "0", "--act", "1", "--out-dir", "out", "--mod", "target/mod.jar"}).mod());
    }

    @Test
    void checkpointRingsAndReverseGravityRemainIndependentAfterCampaignMerge() {
        var args = GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "dez", "--act", "2", "--out-dir", "out",
                "--star-post", "--rings", "17", "--reverse-gravity"});
        assertTrue(args.starPost());
        assertTrue(args.reverseGravity());
        assertEquals(17, args.rings());
        var oldSettings = new GameplayCaptureSession.Settings(320, "sonic", "", "off",
                null, 0x140, 0x3AC, null, false, false, null, null, true, 17);
        assertTrue(oldSettings.starPost(), "existing positioned-capture constructor retains its meaning");
        assertFalse(oldSettings.reverseGravity());
        var combined = new GameplayCaptureSession.Settings(320, "sonic", "", "off",
                null, 0x140, 0x3AC, null, false, false, null, null, true, 17, true);
        assertTrue(combined.starPost());
        assertTrue(combined.reverseGravity());
        assertEquals(17, combined.rings());
    }

    @Test
    void titleFirstRejectsPreAssemblySeedsAndAudioRequiresMatchingFrameWindow() {
        var flags=new String[]{"--game","s2","--zone","ehz","--act","1","--out-dir","out","--title-screen","--audio"};
        var args=GameplayCaptureTool.Arguments.parse(flags);assertTrue(args.titleScreen());assertTrue(args.audio());
        for(String[] extra:new String[][]{{"--x","100"},{"--y","100"},{"--star-post"},{"--vint-run-count","12"},
                {"--camera-x-sub","2"},{"--rings","1"},{"--emeralds","1111111"},{"--reverse-gravity"},{"--end-of-level"},
                {"--every","2"},{"--capture-from","1"},{"--fps","50"}}) {
            var combined=new java.util.ArrayList<String>(java.util.List.of(flags));combined.addAll(java.util.List.of(extra));
            assertThrows(IllegalArgumentException.class,()->GameplayCaptureTool.Arguments.parse(combined.toArray(String[]::new)),java.util.Arrays.toString(extra));
        }
        assertThrows(IllegalArgumentException.class,()->GameplayCaptureTool.Arguments.parse(new String[]{
                "--game","s2","--zone","ehz","--act","2","--out-dir","out","--title-screen"}));
        // Boot activates the donor before the title, so a donated Data Select is reachable title-first.
        var donated=GameplayCaptureTool.Arguments.parse(new String[]{"--game","s2","--zone","ehz","--act","1",
                "--out-dir","out","--title-screen","--donor","s3k"});
        assertTrue(donated.titleScreen());assertEquals("s3k",donated.donor());
    }

    @Test
    void requiresZoneActAndOutputDirectory() {
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(
                new String[] {"--zone", "aiz", "--out-dir", "o"}));
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(
                new String[] {"--zone", "aiz", "--act", "1"}));
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(
                new String[] {"--zone", "aiz", "--act", "0", "--out-dir", "o"}));
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(
                new String[] {"--zone", "aiz", "--act", "1", "--out-dir", "o", "--bogus", "1"}));
    }

    @Test
    void zoneIdsResolveByNameOrNumberPerGame() {
        assertEquals(4, GameplayCaptureTool.ZoneIds.resolve("s3k", "fbz"));
        assertEquals(0, GameplayCaptureTool.ZoneIds.resolve("s3k", "AIZ"));
        assertEquals(0x0B, GameplayCaptureTool.ZoneIds.resolve("s3k", "0x0B"));
        assertEquals(7, GameplayCaptureTool.ZoneIds.resolve("s3k", "7"));
        assertEquals(0, GameplayCaptureTool.ZoneIds.resolve("s1", "ghz"));
        // Sonic 1 names index the boot's zone registry (play order), not the ROM zone ids.
        var s1Zones = new com.openggf.game.sonic1.Sonic1ZoneRegistry();
        java.util.Map<String, String> s1Names = java.util.Map.of("ghz", "GREEN HILL", "mz", "MARBLE",
                "syz", "SPRING YARD", "lz", "LABYRINTH", "slz", "STAR LIGHT", "sbz", "SCRAP BRAIN");
        s1Names.forEach((name, title) ->
                assertEquals(title, s1Zones.getZoneName(GameplayCaptureTool.ZoneIds.resolve("s1", name)), name));
        assertEquals(0, GameplayCaptureTool.ZoneIds.resolve("s2", "ehz"));
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.ZoneIds.resolve("s3k", "nowhere"));
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.ZoneIds.resolve("s4", "ghz"));
    }

    @Test
    void mutatorRequestsAreRepeatableNeedTheirModAndCheckSyntaxEarly() {
        String[] base = {"--game", "s2", "--zone", "ehz", "--act", "1", "--out-dir", "out", "--mod", "lab.jar",
                "--mutator", "start-rings:rings=85", "--mutator", "start-time:seconds=270",
                "--mutator", "hungry-for-rings"};
        var args = GameplayCaptureTool.Arguments.parse(base);
        assertEquals(java.util.List.of("start-rings:rings=85", "start-time:seconds=270", "hungry-for-rings"),
                args.mutators());
        assertTrue(GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ehz", "--act", "1", "--out-dir", "out"}).mutators().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ehz", "--act", "1", "--out-dir", "out", "--mutator", "start-rings"}), "needs --mod");
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ehz", "--act", "1", "--out-dir", "out", "--mod", "lab.jar",
                "--mutator", "start-rings:rings"}), "option without a value");
        assertThrows(IllegalArgumentException.class, () -> GameplayCaptureTool.Arguments.parse(new String[] {
                "--zone", "ehz", "--act", "1", "--out-dir", "out", "--mod", "lab.jar",
                "--mutator", "start-rings", "--mutator", "start-rings"}), "one request per mutator");
    }
}
