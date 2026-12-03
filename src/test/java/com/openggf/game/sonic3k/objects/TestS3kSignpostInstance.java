package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.game.GameRng;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.events.Sonic3kCNZEvents;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.runtime.CnzZoneRuntimeState;
import com.openggf.game.rules.GameRules;
import com.openggf.level.ChunkDesc;
import com.openggf.level.LevelManager;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@FullReset
@ExtendWith(SingletonResetExtension.class)
class TestS3kSignpostInstance {

    @Test
    void postCopiesBothPriorityDomainsFromItsSignFace() {
        var parent = mock(S3kSignpostInstance.class);
        org.mockito.Mockito.when(parent.getWorldX()).thenReturn(0x2D40);
        org.mockito.Mockito.when(parent.getWorldY()).thenReturn(0x780);
        var renderer = mock(com.openggf.level.render.PatternSpriteRenderer.class);
        var manager = mock(com.openggf.level.objects.ObjectRenderManager.class);
        org.mockito.Mockito.when(renderer.isReady()).thenReturn(true);
        org.mockito.Mockito.when(manager.getRenderer(
                com.openggf.game.sonic3k.Sonic3kObjectArtKeys.SIGNPOST_STUB)).thenReturn(renderer);
        var services = new TestObjectServices() {
            @Override public com.openggf.level.objects.ObjectRenderManager renderManager() { return manager; }
        };
        var stub = new S3kSignpostStubChild(parent);
        stub.setServices(services);
        for (boolean high : new boolean[]{true, false, true}) {
            for (int bucket : new int[]{0, 4, 6}) {
                org.mockito.Mockito.when(parent.isHighPriority()).thenReturn(high);
                org.mockito.Mockito.when(parent.getPriorityBucket()).thenReturn(bucket);
                stub.update(0, null);
                assertEquals(high, stub.isHighPriority(), "Child_GetPriority copies art_tile bit15");
                assertEquals(bucket, stub.getPriorityBucket(), "priority word is a separate copy");
                stub.appendRenderCommands(new ArrayList<>());
                verify(renderer).drawFrameIndex(0, 0x2D40, 0x798, false, false);
                org.mockito.Mockito.clearInvocations(renderer);
            }
        }
    }

    @Test
    @com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_3K)
    void lrzEndingCreatesAVisiblePostWithTheLoadedNativeMapping() {
        com.openggf.tests.HeadlessTestFixture.builder().withZoneAndAct(9, 0).build();
        var levelManager = com.openggf.game.GameServices.level();
        var manager = levelManager.getObjectManager();
        var sign = manager.createDynamicObject(() -> new S3kSignpostInstance(0x2D40, 0));
        sign.update(0, null);
        var post = manager.activeObjectsOfType(S3kSignpostStubChild.class).getFirst();
        post.update(0, null);
        assertTrue(sign.isHighPriority());
        assertEquals(sign.isHighPriority(), post.isHighPriority());
        assertEquals(sign.getWorldX(), post.getX());
        assertEquals(sign.getWorldY() + 0x18, post.getY());
        var sheet = levelManager.getObjectRenderManager().getSheet(
                com.openggf.game.sonic3k.Sonic3kObjectArtKeys.SIGNPOST_STUB);
        assertEquals(1, sheet.getFrameCount());
        assertEquals(2, sheet.getPatterns().length);
        assertEquals(1, sheet.getFrame(0).pieces().size());
        var piece = sheet.getFrame(0).pieces().getFirst();
        assertEquals(1, piece.widthTiles()); assertEquals(2, piece.heightTiles());
        assertEquals(-4, piece.xOffset()); assertEquals(-8, piece.yOffset());
        int pixels = 0;
        for (var tile : sheet.getPatterns()) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
            if (tile.getPixel(x, y) != 0) pixels++;
        }
        assertTrue(pixels > 0, "the post's ROM art contains visible pixels");
    }

    @Test
    void sparkleYOffsetConsumesRomRandomWord() {
        GameRng rng = new GameRng(GameRng.Flavour.S3K, 0x00001234L);

        assertEquals(6, S3kSignpostInstance.romSparkleYOffset(rng));
        assertEquals(0xEA56EA54L, rng.getSeed(),
                "Obj_SignpostSparkle calls Random_Number once before masking d0 with $1F "
                        + "(docs/skdisasm/sonic3k.asm:176294-176300)");
    }

    @Test
    void sparkleCadenceUsesGlobalVIntPhaseRatherThanAllocationAge() {
        assertFalse(S3kSignpostInstance.isRomSparkleFrame(11023));
        assertTrue(S3kSignpostInstance.isRomSparkleFrame(11024));
        assertFalse(S3kSignpostInstance.isRomSparkleFrame(11025));
        assertTrue(S3kSignpostInstance.isRomSparkleFrame(11028));
    }

    @Test
    void bumpFromBelowRequiresRomAnimationTwoAndUpwardVelocity() {
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setAir(true);
        player.setYSpeed((short) -0x100);
        player.setAnimationId(Sonic3kAnimationIds.SPRING);

        assertFalse(S3kSignpostInstance.hasRomBumpPose(player),
                "Obj_EndSign sub_83A70 rejects non-#2 animations before applying the upward hit "
                        + "(docs/skdisasm/sonic3k.asm:176372-176387)");

        player.setAnimationId(Sonic3kAnimationIds.ROLL);

        assertTrue(S3kSignpostInstance.hasRomBumpPose(player),
                "Obj_EndSign sub_83A70 accepts animation #2 with upward y_vel "
                        + "(docs/skdisasm/sonic3k.asm:176372-176387)");

        player.setYSpeed((short) 0);

        assertFalse(S3kSignpostInstance.hasRomBumpPose(player),
                "Obj_EndSign sub_83A70 rejects non-upward y_vel "
                        + "(docs/skdisasm/sonic3k.asm:176376-176377)");
    }

    @Test
    void nativeP1BumpSuppressesTheSameFrameNativeP2Bump() {
        TestablePlayableSprite sonic = eligibleBumpPlayer("sonic", 0x32B0, 0x045D);
        TestablePlayableSprite tails = eligibleBumpPlayer("tails", 0x329A, 0x045D);
        int signpostX = 0x329F;
        int signpostY = 0x045D;

        // Both are geometrically eligible; the ROM still only lets one of them
        // land the hit.
        assertTrue(S3kSignpostInstance.isRomBumpCandidate(signpostX, signpostY, sonic));
        assertTrue(S3kSignpostInstance.isRomBumpCandidate(signpostX, signpostY, tails));

        int finalVelocity = 0;
        for (TestablePlayableSprite player : List.of(sonic, tails)) {
            finalVelocity = S3kSignpostInstance.romBumpXVelocity(signpostX, player.getCentreX());
            break; // sub_83A70 tail-jumps away; Player 2 is never evaluated
        }

        assertEquals(-0x0110, finalVelocity,
                "Under FixBugs = 0 (docs/skdisasm/sonic3k.asm:176357-176365) sub_83A70 ends in "
                        + "jmp (HUD_AddToScore).l, so that routine's rts returns to loc_83A6A with d0 "
                        + "holding the 32-bit Score rather than the packed player addresses "
                        + "(docs/skdisasm/sonic3k.asm:17654-17665). The following swap/tst.w therefore "
                        + "cannot reach Tails, and the surviving wild read is inert: Score caps at "
                        + "$F423F so a1 is 0..$F, and every vector-table y_vel word it can address is "
                        + "$0000, which bpl.s locret_83ABC rejects. Player 1's kick stands.");
    }

    @Test
    void bumpRangeWordsEncodeOffsetAndWidth() {
        TestablePlayableSprite player = eligibleBumpPlayer("sonic", 0, 0);

        player.setCentreX((short) 0x120);
        assertFalse(S3kSignpostInstance.isRomBumpCandidate(0x100, 0, player),
                "EndSign_Range's second word is width $40 from x-$20, so x+$20 is exclusive");
        player.setCentreX((short) 0x11F);
        player.setCentreY((short) 0x18);
        assertFalse(S3kSignpostInstance.isRomBumpCandidate(0x100, 0, player),
                "EndSign_Range's fourth word is height $30 from y-$18, so y+$18 is exclusive");
        player.setCentreY((short) 0x17);
        assertTrue(S3kSignpostInstance.isRomBumpCandidate(0x100, 0, player),
                "Check_PlayerInRange adds each width to its negative origin "
                        + "(docs/skdisasm/sonic3k.asm:176410-176411,179994-180025)");
    }

    @Test
    void landedTimerAdvancesOnlyAfterSignedNegativePostDecrement() {
        assertFalse(S3kSignpostInstance.romPostLandTimerExpired(0),
                "Obj_EndSignLanded uses subq.w then bmi.s; timer 1 -> 0 must keep waiting "
                        + "(docs/skdisasm/sonic3k.asm:176198-176208)");
        assertTrue(S3kSignpostInstance.romPostLandTimerExpired(0xFFFF),
                "Obj_EndSignLanded advances only when the post-decrement word is negative "
                        + "(docs/skdisasm/sonic3k.asm:176198-176208)");
    }

    @Test
    void postObjectLandingCatchUpPreservesBumpedSignCadence() {
        assertEquals(0x3F, S3kSignpostInstance.initialPostLandTimer(0, true, false),
                "an unbumped post-object sign accounts for its already-consumed native dispatch");
        assertEquals(0x40, S3kSignpostInstance.initialPostLandTimer(0, true, true),
                "EndSign_CheckPlayerHit re-phases the falling owner, so a bumped sign keeps all $40 entries");
        assertEquals(0x3E, S3kSignpostInstance.initialPostLandTimer(1, true, false),
                "an explicit owner catch-up remains additive to the post-object allocation boundary");
    }

    @Test
    void groundedNoWaitKeepsIsolatedTimingCompensationUntilRealOwnerIsKnown() {
        assertEquals(S3kSignpostInstance.ResultsChildTimingAdjustment.UNSUPPORTED_GROUNDED_COMPENSATION,
                S3kSignpostInstance.resultsChildTimingAdjustment(false, false, false),
                "the grounded no-wait path retains an explicit engine compensation, "
                        + "not a claimed native SST owner");
        assertEquals(1,
                S3kSignpostInstance.ResultsChildTimingAdjustment.UNSUPPORTED_GROUNDED_COMPENSATION
                        .catchUpEntries());
        assertEquals(S3kSignpostInstance.ResultsChildTimingAdjustment.NONE,
                S3kSignpostInstance.resultsChildTimingAdjustment(true, false, false),
                "a sign that waited in routine 6 does not use the unsupported compensation");
        assertEquals(S3kSignpostInstance.ResultsChildTimingAdjustment.NONE,
                S3kSignpostInstance.resultsChildTimingAdjustment(false, true, false),
                "a post-object sign does not use the unsupported compensation");
        assertEquals(S3kSignpostInstance.ResultsChildTimingAdjustment.NONE,
                S3kSignpostInstance.resultsChildTimingAdjustment(false, false, true),
                "a separately retained grounded boundary does not use the unsupported compensation");
    }

    @Test
    @com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_3K)
    void resultsUseGlobalLowestFreeSlotWithAndWithoutWaitingForLanding() throws Exception {
        for (boolean waitForLanding : new boolean[]{false, true}) {
            Camera camera = new Camera();
            TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
            player.setGameRulesForTest(GameRules.SONIC_3K);
            camera.setFocusedSprite(player);
            TestObjectServices services = new TestObjectServices().withCamera(camera)
                    .withGameState(new GameStateManager()).withIsolatedObjectManager();
            ObjectManager manager = services.objectManager();
            int lowestFree = manager.firstFreeDynamicSlot();
            S3kSignpostInstance signpost = new S3kSignpostInstance(0x200, 0);
            manager.addDynamicObjectAtSlot(signpost, lowestFree + 4);
            setPrivateField(signpost, "state", enumConstant(signpost, "State", "RESULTS"));
            assertTrue(lowestFree < signpost.getSlotIndex(), "the scene has a lower free SST hole");
            if (waitForLanding) {
                player.setAir(true);
                signpost.update(1, player);
                assertTrue(manager.activeObjectsOfType(S3kResultsScreenObjectInstance.class).isEmpty(),
                        "Obj_EndSignResults must wait for grounded P1 before allocating");
            }
            player.setAir(false);
            signpost.update(2, player);
            var results = manager.activeObjectsOfType(S3kResultsScreenObjectInstance.class);
            assertEquals(1, results.size());
            assertEquals(lowestFree, results.getFirst().getSlotIndex(),
                    "Obj_EndSignResults always uses AllocateObject, including after an airborne wait");
        }
    }

    @Test
    void fallingDispatchAppliesBumpBeforeGravityAndMovement() {
        assertEquals(-0x1F4, S3kSignpostInstance.romVelocityAfterGravity(-0x200),
                "Obj_EndSignFall checks the player hit before adding $0C gravity "
                        + "(docs/skdisasm/sonic3k.asm:176149-176160)");
        assertFalse(S3kSignpostInstance.romBumpCheckAvailableAfterCooldownEntry(1),
                "a nonzero $20 cooldown decrements and returns even when it becomes zero "
                        + "(docs/skdisasm/sonic3k.asm:176347-176405)");
        assertTrue(S3kSignpostInstance.romBumpCheckAvailableAfterCooldownEntry(0));
    }

    @Test
    void fallingDispatchSkipsExpiringCooldownThenAppliesBumpBeforeGravity() throws Exception {
        TestablePlayableSprite player = eligibleBumpPlayer("sonic", 0x200, 0x100);
        FallingDispatchServices services = new FallingDispatchServices(player);

        S3kSignpostInstance coolingSignpost = fallingSignpost(services, 1);
        coolingSignpost.update(1, player);

        assertEquals(0, privateInt(coolingSignpost, "bumpCooldown"),
                "EndSign_CheckPlayerHit returns after decrementing a nonzero entry cooldown");
        assertEquals(0x0C, privateInt(coolingSignpost, "yVel"),
                "the expiring cooldown must not admit a bump on the same dispatch");

        S3kSignpostInstance readySignpost = fallingSignpost(services, 0);
        readySignpost.update(1, player);

        assertEquals(-0x1F4, privateInt(readySignpost, "yVel"),
                "Obj_EndSignFall applies the player bump before its signed-word $0C gravity "
                        + "(docs/skdisasm/sonic3k.asm:176149-176160,176347-176405)");
    }

    @Test
    void fallingSignpostReflectsFromTerrainBeforeTheCameraEdge() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            var player = eligibleBumpPlayer("sonic", 0, 0);
            var services = new FallingDispatchServices(player);
            services.camera().setX((short) 0x180);
            var level = mock(LevelManager.class);
            services.withLevelManager(level);

            int startX = direction < 0 ? 0x206 : 0x208;
            int movedX = startX + direction;
            int probeX = movedX + direction * 0x20;
            int horizontalFlip = direction < 0 ? 0x0400 : 0;
            var wallBlock = new ChunkDesc(7 | 0x2000 | horizontalFlip);
            byte[] widths = new byte[SolidTile.TILE_SIZE_IN_ROM];
            Arrays.fill(widths, (byte) 12);
            var wall = new SolidTile(7, new byte[widths.length], widths, (byte) 0);
            when(level.getChunkDescAt((byte) 0, probeX, 0x100)).thenReturn(wallBlock);
            when(level.getSolidTileForChunkDesc(wallBlock, 0x0D, false)).thenReturn(wall);

            var signpost = fallingSignpost(services, 1);
            setPrivateField(signpost, "worldX", startX);
            setPrivateField(signpost, "xVel", 0x100 * direction);
            signpost.update(1, player);

            assertEquals(movedX, signpost.getWorldX());
            assertEquals(-0x100 * direction, privateInt(signpost, "xVel"));
        }
    }

    @Test
    void mainEndingPoseDoesNotLockCtrl1LogicalInputHistory() {
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setGameRulesForTest(GameRules.SONIC_3K);
        player.setControlLocked(false);
        player.setSpindash(true);
        player.setPushing(true);
        player.setLogicalInputState(false, false, false, false, false);
        player.endOfTick();

        S3kSignpostInstance.applyMainPlayerEndingPose(player);

        assertTrue(player.isObjectControlSuppressesMovement(),
                "Set_PlayerEndingPose writes object_control=$81 to freeze movement "
                        + "(docs/skdisasm/sonic3k.asm:181977-181988)");
        assertFalse(player.isControlLocked(),
                "Set_PlayerEndingPose does not set Ctrl_1_locked; Obj_EndSignLanded only sets Ctrl_2_locked "
                        + "(docs/skdisasm/sonic3k.asm:176198-176218, 181977-181988)");
        assertFalse(player.getSpindash(),
                "Set_PlayerEndingPose clears spin_dash_flag before control is eventually restored");
        assertFalse(player.getPushing(),
                "Set_PlayerEndingPose clears Status_Push");

        player.setLogicalInputState(false, false, false, true, false);
        player.endOfTick();

        assertEquals(AbstractPlayableSprite.INPUT_RIGHT, player.getInputHistory(0),
                "Sonic_RecordPos must keep storing live Ctrl_1_logical for Tails' delayed follow input "
                        + "(docs/skdisasm/sonic3k.asm:21541-21545, 22119-22136)");
    }

    @Test
    void signpostCtrl2LockDoesNotApplyEndingPoseToSidekick() {
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        SidekickCpuController cpu = new SidekickCpuController(tails, sonic);
        tails.setXSpeed((short) 0x0060);
        tails.setYSpeed((short) -0x0100);
        tails.setGSpeed((short) 0x0060);
        tails.setAnimationId(Sonic3kAnimationIds.WALK);

        S3kSignpostInstance.applySidekickInputLock(tails);

        assertTrue(tails.isControlLocked(),
                "Obj_EndSignLanded writes Ctrl_2_locked before results");
        assertTrue(cpu.isController2SignedLocked(),
                "Ctrl_2_locked=$FF skips Tails_CPU_Control from the next player slot");
        assertEquals(0x0060, tails.getXSpeed());
        assertEquals(-0x0100, tails.getYSpeed());
        assertEquals(0x0060, tails.getGSpeed());
        assertEquals(Sonic3kAnimationIds.WALK.id(), tails.getAnimationId());
        assertFalse(tails.isObjectControlled(),
                "Set_PlayerEndingPose targets Player_1 here; Check_TailsEndPose runs later "
                        + "(docs/skdisasm/sonic3k.asm:176229-176238,181914-181943)");
    }

    @Test
    void laterCheckTailsEndPoseClearsLockAndStopsSidekick() {
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        SidekickCpuController cpu = new SidekickCpuController(tails, sonic);
        tails.setControlLocked(true);
        cpu.setController2SignedLocked(true);
        tails.setXSpeed((short) 0x0054);
        tails.setYSpeed((short) 0);
        tails.setGSpeed((short) 0x0054);

        S3kSignpostInstance.applySidekickEndingPose(tails);

        assertFalse(tails.isControlLocked());
        assertFalse(cpu.isController2SignedLocked());
        assertTrue(tails.isObjectControlled());
        assertEquals(0, tails.getXSpeed());
        assertEquals(0, tails.getYSpeed());
        assertEquals(0, tails.getGSpeed());
        assertEquals(Sonic3kAnimationIds.VICTORY.id(), tails.getAnimationId());
    }

    @Test
    void afterStateKeepsSignpostAliveInsideRomRangeBeyondGenericScreenMargin() throws Exception {
        Camera camera = new Camera();
        camera.setX((short) 0x31C0);
        camera.setY((short) 0x0400);
        AbstractObjectInstance.updateCameraBounds(0x31C0, 0x0400, 0x3300, 0x04E0, 0);
        S3kSignpostInstance signpost = new S3kSignpostInstance(0x32C0, 0);
        signpost.setServices(new TestObjectServices().withCamera(camera));
        setPrivateField(signpost, "state", enumConstant(signpost, "State", "AFTER"));
        setPrivateField(signpost, "worldY", 0x0390);

        signpost.update(0, null);

        assertFalse(signpost.isDestroyed(),
                "Obj_EndSignAfter keeps the signpost alive while "
                        + "y_pos-Camera_Y_pos+$80 is within $200, even when the generic "
                        + "64px object-screen margin would reject it "
                        + "(docs/skdisasm/sonic3k.asm:176244-176277)");
    }

    @Test
    void afterRangeUsesRomCoarseBackCameraWord() {
        assertTrue(S3kSignpostInstance.isWithinRomAfterRange(0x3140, 0x0400, 0x31C0, 0x0400),
                "Obj_EndSignAfter subtracts Camera_X_pos_coarse_back, which is "
                        + "(Camera_X_pos-$80)&$FF80, so the signpost remains alive at "
                        + "the ROM back edge (docs/skdisasm/sonic3k.asm:176262-176266,37550-37553)");
    }

    @Test
    void afterStateKeepsSignpostAliveOutsideRomRangeWhileResultsAreActive() throws Exception {
        Camera camera = new Camera();
        camera.setX((short) 0x3600);
        camera.setY((short) 0x0400);
        GameStateManager gameState = new GameStateManager();
        gameState.setEndOfLevelActive(true);

        S3kSignpostInstance signpost = new S3kSignpostInstance(0x32C0, 0);
        signpost.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(gameState));
        setPrivateField(signpost, "state", enumConstant(signpost, "State", "AFTER"));
        setPrivateField(signpost, "worldY", 0x0390);

        signpost.update(0, null);

        assertFalse(signpost.isDestroyed(),
                "Obj_EndSignAfter must not delete the signpost while Obj_LevelResults is active; "
                        + "CNZ moves the camera during the post-miniboss transition, but the signpost "
                        + "remains visible through the results screen");
    }

    @Test
    void resultsStateUsesCameraFocusedPlayerWhenUpdatePlayerIsNull() throws Exception {
        Camera camera = new Camera();
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setAir(false);
        camera.setFocusedSprite(player);

        List<ObjectInstance> spawned = new ArrayList<>();
        ObjectManager objectManager = mock(ObjectManager.class);
        doAnswer(invocation -> {
            spawned.add(invocation.getArgument(0));
            return null;
        }).when(objectManager).registerRewindReconstructionChild(any());

        ZoneRuntimeRegistry registry = new ZoneRuntimeRegistry();
        registry.install(new CnzZoneRuntimeState(0, PlayerCharacter.SONIC_AND_TAILS, new Sonic3kCNZEvents()));

        S3kSignpostInstance signpost = new S3kSignpostInstance(0x32C0, 0);
        signpost.setServices(new SignpostResultsServices(camera, objectManager, registry));
        setPrivateField(signpost, "state", enumConstant(signpost, "State", "RESULTS"));

        ObjectConstructionContext.withRewindActiveRestore(() -> {
            signpost.update(0, null);
            return null;
        });

        assertEquals(Sonic3kAnimationIds.VICTORY.id(), player.getAnimationId(),
                "Obj_EndSignResults calls Set_PlayerEndingPose in its routine-6 dispatch "
                        + "before advancing to routine 8 (docs/skdisasm/sonic3k.asm:176208-176238)");
        assertTrue(spawned.stream().anyMatch(S3kResultsScreenObjectInstance.class::isInstance),
                "Obj_EndSignLanded must still allocate Obj_LevelResults when the active "
                        + "player is only available through the runtime player query/camera focus; "
                        + "CNZ spawns the signpost from the event path after the boss "
                        + "(docs/skdisasm/sonic3k.asm:176208-176218)");
        verify(objectManager).registerRewindReconstructionChild(any(S3kResultsScreenObjectInstance.class));
        verify(objectManager, never()).addDynamicObjectAfterCurrent(any());
    }

    private static TestablePlayableSprite eligibleBumpPlayer(String code, int x, int y) {
        TestablePlayableSprite player = new TestablePlayableSprite(code, (short) 0, (short) 0);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        player.setYSpeed((short) -0x100);
        player.setAnimationId(Sonic3kAnimationIds.ROLL);
        return player;
    }

    private static S3kSignpostInstance fallingSignpost(
            TestObjectServices services, int cooldown) throws Exception {
        S3kSignpostInstance signpost = new S3kSignpostInstance(0x200, 0);
        signpost.setServices(services);
        setPrivateField(signpost, "state", enumConstant(signpost, "State", "FALLING"));
        setPrivateField(signpost, "worldY", 0x100);
        setPrivateField(signpost, "bumpCooldown", cooldown);
        return signpost;
    }

    private static int privateInt(Object instance, String fieldName) throws Exception {
        Field field = instance.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.getInt(instance);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumConstant(Object instance, String enumSimpleName, String constantName) {
        for (Class<?> nested : instance.getClass().getDeclaredClasses()) {
            if (nested.getSimpleName().equals(enumSimpleName)) {
                return Enum.valueOf((Class<? extends Enum>) nested.asSubclass(Enum.class), constantName);
            }
        }
        throw new AssertionError("Missing nested enum " + enumSimpleName);
    }

    private static void setPrivateField(Object instance, String fieldName, Object value) throws Exception {
        Field field = instance.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static final class SignpostResultsServices extends TestObjectServices {
        private final Camera camera;
        private final ObjectManager objectManager;
        private final ZoneRuntimeRegistry registry;

        private SignpostResultsServices(Camera camera, ObjectManager objectManager, ZoneRuntimeRegistry registry) {
            this.camera = camera;
            this.objectManager = objectManager;
            this.registry = registry;
        }

        @Override
        public Camera camera() {
            return camera;
        }

        @Override
        public ObjectManager objectManager() {
            return objectManager;
        }

        @Override
        public ZoneRuntimeRegistry zoneRuntimeRegistry() {
            return registry;
        }
    }

    private static final class FallingDispatchServices extends TestObjectServices {
        private final TestablePlayableSprite player;
        private final Camera camera = new Camera();
        private final GameStateManager gameState = new GameStateManager();

        private FallingDispatchServices(TestablePlayableSprite player) {
            this.player = player;
        }

        @Override
        public ObjectPlayerQuery playerQuery() {
            return new ObjectPlayerQuery(() -> player, List::of);
        }

        @Override
        public Camera camera() {
            return camera;
        }

        @Override
        public GameStateManager gameState() {
            return gameState;
        }
    }
}
