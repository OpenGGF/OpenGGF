package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelState;
import com.openggf.game.internal.HudLivesNumberProvider;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Pattern;
import com.openggf.level.Palette;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.mods.code.ModApiSignatureSurface;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TestHudRenderManager {

    @Test
    void hostedProfileOverridesWithoutLosingTheLatestZoneProfile() {
        HudFixture fixture = hudFixture(123, "0:10", 7, 3, false, false);
        HudProfile hosted = new HudProfile(List.of(new HudRow(true, HudLabel.TIME, HudMetric.TIME,
                16, 8, 56, 8, 4, HudWarningPolicy.NONE)));
        HudProfileAccess.setHostProfile(fixture.hud(), hosted);
        fixture.hud().draw(fixture.levelState(), null);
        assertTrue(fixture.draws().contains(new Draw(200, 56, 8)));
        assertFalse(fixture.draws().stream().anyMatch(draw -> draw.y() == 40));
        HudProfile zone = singleNumericRow(HudMetric.RINGS, 3);
        HudProfileAccess.install(fixture.hud(), zone);
        assertEquals(hosted, HudProfileAccess.current(fixture.hud()));
        HudProfileAccess.setHostProfile(fixture.hud(), null);
        assertEquals(zone, HudProfileAccess.current(fixture.hud()));
    }

    @Test
    void timeReadoutMeasurementTracksPackedSeparatorsAndHostHundredths() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 3, false, false);
        assertEquals(32, fixture.hud().presentationReadouts().get(1).valueWidth());
        HudProfileAccess.setHostTime(fixture.hud(), 60, true);
        assertEquals(56, fixture.hud().presentationReadouts().get(1).valueWidth(),
                "unmeasured art uses seven fixed cells");
        fixture.hud().separatorInkLeft = 2;
        fixture.hud().separatorInkRight = 4;
        assertEquals(52, fixture.hud().presentationReadouts().get(1).valueWidth());
        fixture.hud().separatorInkRight = 3;
        assertEquals(50, fixture.hud().presentationReadouts().get(1).valueWidth(),
                "measure the loaded art rather than assuming three ink pixels");
        HudProfileAccess.setHostTime(fixture.hud(), -1, false);
        fixture.hud().timeHundredths = true;
        assertEquals(50, fixture.hud().presentationReadouts().get(1).valueWidth());
        fixture.hud().timeHundredths = false;
        assertEquals(32, fixture.hud().presentationReadouts().get(1).valueWidth());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void ringDigitsReadThePublishedCounterRatherThanTheSilentGameplayWrite(boolean hosted) {
        HudFixture fixture = hudFixture(0, "0:00", 0, 3, false, false);
        if (hosted) HudProfileAccess.setHostLives(fixture.hud(), 3);
        else HudProfileAccess.install(fixture.hud(), singleNumericRow(HudMetric.RINGS, 3));
        var state = new com.openggf.game.LevelGamestate();
        com.openggf.game.LevelRingDisplay.publish(state);
        com.openggf.game.LevelRingDisplay.writeWithoutRefresh(state, 50);
        fixture.hud().draw(state, null);
        assertTrue(fixture.draws().contains(new Draw(200, 80, 40)), fixture.draws().toString());
        assertFalse(fixture.draws().contains(new Draw(210, 72, 40)), "must not draw the live tens digit5");
        fixture.draws().clear();
        state.addRings(-1);
        com.openggf.game.LevelRingDisplay.publish(state);
        fixture.hud().draw(state, null);
        assertTrue(fixture.draws().contains(new Draw(208, 72, 40)));
        assertTrue(fixture.draws().contains(new Draw(218, 80, 40)));
    }

    @Test
    void vblankCountersShowTheTimerIncrementBeforeTheRetainedSatWithoutUpdatingGameplay() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 3, false, false);
        when(fixture.levelState().getTimerFrames()).thenReturn(59L);
        HudProfileAccess.drawVBlankCounters(fixture.hud(), fixture.levelState(), null, true);
        assertTrue(fixture.draws().contains(new Draw(202, 80, 24)), "UpdateHUD must display 0:01 at the rollover VBlank");
        verify(fixture.levelState(), never()).update();
        fixture.draws().clear();
        fixture.hud().draw(fixture.levelState(), null);
        assertTrue(fixture.draws().contains(new Draw(200, 80, 24)), "VBlank projection must not leak into ordinary HUD drawing");
    }

    @Test
    void pausedVblankCountersAndStoppedLevelTimerDoNotProjectAnotherTick() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 3, false, false);
        when(fixture.levelState().getTimerFrames()).thenReturn(59L);
        HudProfileAccess.drawVBlankCounters(fixture.hud(), fixture.levelState(), null, false);
        assertTrue(fixture.draws().contains(new Draw(200, 80, 24)));
        fixture.draws().clear();
        when(fixture.levelState().isTimerPaused()).thenReturn(true);
        HudProfileAccess.drawVBlankCounters(fixture.hud(), fixture.levelState(), null, true);
        assertTrue(fixture.draws().contains(new Draw(200, 80, 24)));
    }

    @Test
    void annotatedRendererDoesNotPublishProfileMutationMethod() {
        assertThrows(NoSuchMethodException.class,
                () -> HudRenderManager.class.getMethod("setProfile", HudProfile.class));
        assertFalse(ModApiSignatureSurface.snapshotLines().stream()
                .anyMatch(line -> line.contains("HudProfileAccess")),
                "engine HUD bridge must remain outside the recursive Mod API surface");
    }

    @Test
    void hudRowsRejectUnsafeWidthsAndRequireTheSupportedTimeWidth() {
        assertThrows(IllegalArgumentException.class, () -> new HudRow(
                true, HudLabel.SCORE, HudMetric.SCORE,
                16, 8, 64, 8, 0, HudWarningPolicy.NONE));
        assertThrows(IllegalArgumentException.class, () -> new HudRow(
                true, HudLabel.SCORE, HudMetric.SCORE,
                16, 8, 64, 8, 10, HudWarningPolicy.NONE));
        assertThrows(IllegalArgumentException.class, () -> new HudRow(
                true, HudLabel.TIME, HudMetric.TIME,
                16, 24, 56, 24, 3, HudWarningPolicy.NONE));
    }

    @Test
    void oneDigitRingMetricSaturatesSeventeenToNine() {
        HudFixture fixture = hudFixture(0, "0:00", 17, 3, false, false);
        HudProfileAccess.install(fixture.hud(), singleNumericRow(HudMetric.RINGS, 1));

        fixture.hud().draw(fixture.levelState(), null);

        assertTrue(fixture.draws().contains(new Draw(218, 64, 40)));
        assertTrue(fixture.draws().contains(new Draw(219, 64, 48)));
    }

    @Test
    void sixDigitScoreMetricSaturatesIntegerOverflowToNines() {
        HudFixture fixture = hudFixture(Integer.MAX_VALUE, "0:00", 0, 3, false, false);
        HudProfileAccess.install(fixture.hud(), singleNumericRow(HudMetric.SCORE, 6));

        fixture.hud().draw(fixture.levelState(), null);

        assertEquals(List.of(64, 72, 80, 88, 96, 104), fixture.draws().stream()
                .filter(draw -> draw.patternId() == 218 && draw.y() == 40)
                .map(Draw::x).toList());
    }

    @Test
    void livesMetricHonorsWidthAndSaturatesOverflow() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 42, false, false);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of(
                new HudRow(true, HudLabel.LIVES, HudMetric.LIVES,
                        16, 200, 56, 208, 1, HudWarningPolicy.NONE))));

        fixture.hud().draw(fixture.levelState(), null);

        assertTrue(fixture.draws().contains(new Draw(229, 56, 208)));
        assertFalse(fixture.draws().contains(new Draw(224, 56, 208)));
    }

    @Test
    void lifeCountCanUseItsContainingHudPiecePaletteIndependentlyOfTheIcon() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 3, false, false);
        fixture.hud().setHudPalettes(1, 0);
        HudPaletteBridgeAccess.installLivesNumbers(fixture.hud(),
                new Sonic3kGameModule().getGameService(HudLivesNumberProvider.class));
        fixture.hud().draw(fixture.levelState(), null);
        verify(fixture.graphicsManager()).renderPatternWithId(eq(223),
                argThat(desc -> desc.getPaletteIndex() == 1), eq(56), eq(208));
        verify(fixture.graphicsManager()).renderPatternWithId(eq(0x28026),
                argThat(desc -> desc.getPaletteIndex() == 0), eq(16), eq(200));
    }

    @Test
    void onlyStockGameLivesUseTheRawTensTileFromTheRegisteredDebugBank() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 217, false, false);
        var hud = fixture.hud();
        HudPaletteBridgeAccess.installLivesNumbers(hud,
                new Sonic3kGameModule().getGameService(HudLivesNumberProvider.class));
        assertEquals(List.of(new Draw(227, 56, 208)), livesDraws(fixture),
                "no neighbouring cache entry may stand in for missing debug art");
        hud.setHexDigitsPatternIndex(700);
        var nativeDigits = List.of(new Draw(711, 48, 208), new Draw(227, 56, 208));
        assertEquals(nativeDigits, livesDraws(fixture));

        var capped = List.of(new Draw(229, 48, 208), new Draw(229, 56, 208));
        HudProfileAccess.install(hud, new HudProfile(HudProfile.stock().rows()));
        assertEquals(capped, livesDraws(fixture));
        HudProfileAccess.install(hud, HudProfile.stock());
        HudProfileAccess.setHostLives(hud, 217);
        assertEquals(capped, livesDraws(fixture));
        HudProfileAccess.setHostLives(hud, -1);
        HudProfileAccess.setHostProfile(hud, HudProfile.stock());
        assertEquals(capped, livesDraws(fixture));
        HudProfileAccess.setHostProfile(hud, null);
        assertEquals(nativeDigits, livesDraws(fixture));
    }

    @Test
    void sonic2KeepsItsExistingCounterEvenWithDebugArtLoaded() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 217, false, false);
        fixture.hud().setHexDigitsPatternIndex(700);
        HudPaletteBridgeAccess.installLivesNumbers(fixture.hud(),
                new Sonic2GameModule().getGameService(HudLivesNumberProvider.class));
        assertEquals(List.of(new Draw(229, 48, 208), new Draw(229, 56, 208)), livesDraws(fixture));
    }

    private static List<Draw> livesDraws(HudFixture fixture) {
        fixture.draws().clear();
        fixture.hud().draw(fixture.levelState(), null);
        return fixture.draws().stream().filter(draw -> draw.y() == 208).toList();
    }

    @Test
    void negativeNumericMetricsRenderAsZeroWithoutThrowing() {
        HudFixture fixture = hudFixture(-5, "0:00", -7, -2, false, false);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of(
                new HudRow(true, HudLabel.SCORE, HudMetric.SCORE,
                        16, 8, 64, 8, 1, HudWarningPolicy.NONE),
                new HudRow(true, HudLabel.RINGS, HudMetric.RINGS,
                        16, 40, 64, 40, 1, HudWarningPolicy.NONE),
                new HudRow(true, HudLabel.LIVES, HudMetric.LIVES,
                        16, 200, 56, 208, 1, HudWarningPolicy.NONE))));

        fixture.hud().draw(fixture.levelState(), null);

        assertTrue(fixture.draws().contains(new Draw(200, 64, 8)));
        assertTrue(fixture.draws().contains(new Draw(200, 64, 40)));
        assertTrue(fixture.draws().contains(new Draw(220, 56, 208)));
    }

    @Test
    void stockProfilePreservesTheExistingOrderedDrawCommands() {
        HudFixture fixture = hudFixture(123, "0:10", 7, 3, false, false);
        HudProfileAccess.install(fixture.hud(), HudProfile.stock());

        fixture.hud().draw(fixture.levelState(), null);

        assertEquals(List.of(
                new Draw(0x28020, 16, 8),
                new Draw(0x28022, 16, 24),
                new Draw(0x28024, 16, 40),
                new Draw(202, 88, 8), new Draw(203, 88, 16),
                new Draw(204, 96, 8), new Draw(205, 96, 16),
                new Draw(206, 104, 8), new Draw(207, 104, 16),
                new Draw(200, 56, 24), new Draw(201, 56, 32),
                new Draw(220, 64, 24), new Draw(221, 64, 32),
                new Draw(202, 72, 24), new Draw(203, 72, 32),
                new Draw(200, 80, 24), new Draw(201, 80, 32),
                new Draw(214, 80, 40), new Draw(215, 80, 48),
                new Draw(0x28026, 16, 200),
                new Draw(223, 56, 208)), fixture.draws());
    }

    @Test
    void scoreLabelCanDisplayRingMetricInRingsSlotWithoutStockRowsOrWarning() {
        HudFixture fixture = hudFixture(999, "4:44", 17, 3, true, true);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of(
                new HudRow(false, HudLabel.SCORE, HudMetric.SCORE,
                        16, 8, 64, 8, 6, HudWarningPolicy.NONE),
                new HudRow(false, HudLabel.TIME, HudMetric.TIME,
                        16, 24, 56, 24, 4, HudWarningPolicy.TIMER_FLASH),
                new HudRow(true, HudLabel.SCORE, HudMetric.RINGS,
                        16, 40, 64, 40, 3, HudWarningPolicy.NONE),
                new HudRow(false, HudLabel.LIVES, HudMetric.LIVES,
                        16, 200, 56, 208, 2, HudWarningPolicy.NONE))));

        fixture.hud().draw(fixture.levelState(), null);

        assertEquals(List.of(
                new Draw(0x28020, 16, 40),
                new Draw(202, 72, 40), new Draw(203, 72, 48),
                new Draw(214, 80, 40), new Draw(215, 80, 48)), fixture.draws());
        assertFalse(fixture.draws().stream().anyMatch(
                draw -> draw.patternId() == 0x28023 || draw.patternId() == 0x28025));
    }

    @Test
    void aRunsClockInHundredthsPacksTheColonAndPointByTheArtsMeasuredInk() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 3, false, false);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of(new HudRow(true, HudLabel.TIME,
                HudMetric.TIME, 16, 24, 56, 24, 4, HudWarningPolicy.NONE))));
        com.openggf.level.Pattern[] digits = new com.openggf.level.Pattern[22];
        for (int i = 0; i < digits.length; i++) digits[i] = new com.openggf.level.Pattern();
        digits[20].setPixel(3, 3, (byte) 1); // the upper dot must not leak into the point
        digits[20].setPixel(3, 7, (byte) 1);
        digits[21].setPixel(3, 0, (byte) 1);
        digits[21].setPixel(5, 1, (byte) 2);
        HudProfileAccess.installTimeSeparators(fixture.hud(), fixture.graphicsManager(), digits, 222);
        var point = org.mockito.ArgumentCaptor.forClass(Pattern.class);
        verify(fixture.graphicsManager()).cachePatternTexture(point.capture(), eq(222));
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int expected = y < 2 && x == 3 ? 1 : y == 2 && x == 5 ? 2 : 0;
                assertEquals(expected, point.getValue().getPixel(x, y));
            }
        }
        HudProfileAccess.setHostTime(fixture.hud(), 3 * 60 + 17, true);

        fixture.hud().draw(fixture.levelState(), null);

        List<Draw> time = fixture.draws().stream().filter(draw -> draw.patternId() >= 200
                && draw.patternId() <= 222).toList();
        assertEquals(List.of(
                new Draw(200, 56, 24), new Draw(201, 56, 32),   // 0
                new Draw(220, 63, 24), new Draw(221, 63, 32),   // : two pixels after the digit
                new Draw(200, 70, 24), new Draw(201, 70, 32),   // 0 one pixel after the colon
                new Draw(206, 78, 24), new Draw(207, 78, 32),   // 3
                new Draw(222, 85, 33),                         // . a single tile on the baseline
                new Draw(204, 92, 24), new Draw(205, 92, 32),   // 2
                new Draw(216, 100, 24), new Draw(217, 100, 32)), time,
                "0:03.28 for 197 frames, with the separators packed");
    }

    @Test
    void hundredthsWithoutInstalledPointLeaveItsCellEmpty() {
        HudFixture fixture = hudFixture(0, "0:00", 0, 3, false, false);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of(new HudRow(true, HudLabel.TIME,
                HudMetric.TIME, 16, 24, 56, 24, 4, HudWarningPolicy.NONE))));
        HudProfileAccess.setHostTime(fixture.hud(), 197, true);
        fixture.hud().draw(fixture.levelState(), null);

        assertTrue(fixture.draws().contains(new Draw(221, 64, 32)), "ordinary colon");
        assertTrue(fixture.draws().contains(new Draw(204, 96, 24)), "first hundredth");
        assertFalse(fixture.draws().stream().anyMatch(draw -> draw.x() == 88), "no partial lower tile");
    }

    @Test
    void wholeSecondsKeepTheGamesFixedCells() {
        HudFixture fixture = hudFixture(0, "1:05", 0, 3, false, false);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of(new HudRow(true, HudLabel.TIME,
                HudMetric.TIME, 16, 24, 56, 24, 4, HudWarningPolicy.NONE))));
        com.openggf.level.Pattern[] digits = new com.openggf.level.Pattern[22];
        for (int i = 0; i < digits.length; i++) digits[i] = new com.openggf.level.Pattern();
        digits[21].setPixel(3, 0, (byte) 1);
        HudProfileAccess.installTimeSeparators(fixture.hud(), fixture.graphicsManager(), digits, 222);

        fixture.hud().draw(fixture.levelState(), null);

        assertTrue(fixture.draws().contains(new Draw(220, 64, 24)), "the colon keeps its eight-pixel cell");
        assertTrue(fixture.draws().contains(new Draw(200, 72, 24)));
        assertTrue(fixture.draws().contains(new Draw(210, 80, 24)));
    }

    @Test
    void flappyProfileHidesStockScoreAndRendersRingScoreWithoutZeroFlash() {
        HudFixture fixture = hudFixture(999, "4:44", 17, 3, true, true);
        HudProfileAccess.install(fixture.hud(), flappyProfile());

        fixture.hud().draw(fixture.levelState(), null);

        verify(fixture.graphicsManager(), never()).renderPatternWithId(
                eq(0x28020), any(), eq(16), eq(8));
        verify(fixture.graphicsManager()).renderPatternWithId(
                eq(0x28020), any(), eq(16), eq(40));
        verify(fixture.graphicsManager()).renderPatternWithId(eq(202), any(), eq(72), eq(40));
        verify(fixture.graphicsManager()).renderPatternWithId(eq(203), any(), eq(72), eq(48));
        verify(fixture.graphicsManager()).renderPatternWithId(eq(214), any(), eq(80), eq(40));
        verify(fixture.graphicsManager()).renderPatternWithId(eq(215), any(), eq(80), eq(48));
        verify(fixture.graphicsManager(), never()).renderPatternWithId(
                eq(0x28025), any(), eq(16), eq(40));
    }

    @Test
    void warningPoliciesUseResolvedMetricAndTimerStateOnlyWhenConfigured() {
        HudFixture fixture = hudFixture(0, "9:59", 0, 3, true, true);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of(
                new HudRow(true, HudLabel.TIME, HudMetric.TIME,
                        16, 24, 56, 24, 4, HudWarningPolicy.TIMER_FLASH),
                new HudRow(true, HudLabel.RINGS, HudMetric.SCORE,
                        16, 40, 64, 40, 6, HudWarningPolicy.ZERO_FLASH),
                new HudRow(true, HudLabel.RINGS, HudMetric.RINGS,
                        16, 56, 64, 56, 3, HudWarningPolicy.NONE))));

        fixture.hud().draw(fixture.levelState(), null);

        assertTrue(fixture.draws().contains(new Draw(0x28023, 16, 24)),
                "TIMER_FLASH must use LevelState.shouldFlashTimer plus flash cycle");
        assertTrue(fixture.draws().contains(new Draw(0x28025, 16, 40)),
                "ZERO_FLASH must inspect the row's SCORE metric, not rings implicitly");
        assertTrue(fixture.draws().contains(new Draw(0x28024, 16, 56)),
                "NONE must stay on normal label art even for a zero metric");
    }

    @Test
    void debugHudKeepsStockLayoutWhenTheDestinationProfileHidesEveryRow() {
        HudFixture fixture = hudFixture(123, "0:10", 7, 3, false, false);
        HudProfileAccess.install(fixture.hud(), new HudProfile(List.of()));
        com.openggf.game.PlayableEntity player = mock(com.openggf.game.PlayableEntity.class);
        when(player.isDebugMode()).thenReturn(true);

        fixture.hud().draw(fixture.levelState(), player);

        assertTrue(fixture.draws().contains(new Draw(0x28021, 16, 8)));
        assertTrue(fixture.draws().contains(new Draw(0x28022, 16, 24)));
        assertTrue(fixture.draws().contains(new Draw(0x28024, 16, 40)));
        assertTrue(fixture.draws().contains(new Draw(0x28026, 16, 200)));
        assertFalse(fixture.draws().contains(new Draw(0x28020, 16, 8)));
    }

    @Test
    public void bonusStageLayoutShowsOnlyRingsOnTopRow() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(23);
        when(levelState.getFlashCycle()).thenReturn(false);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] {
                        new Pattern(), new Pattern(), new Pattern(),
                        new Pattern(), new Pattern(), new Pattern(), new Pattern()
                },
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 2, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 6, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 1, false, false, 0))));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);
        HudProfileAccess.install(hud, new HudProfile(List.of()));
        hud.setBonusStageHudLayout(true);

        hud.draw(levelState, null);

        verify(graphicsManager).renderPatternWithId(eq(0x28026), any(), eq(16), eq(8));
        verify(graphicsManager, never()).renderPatternWithId(eq(0x28022), any(), eq(16), eq(24));
        verify(graphicsManager, never()).renderPatternWithId(eq(0x28026), any(), eq(16), eq(40));
        verify(graphicsManager, never()).renderPatternWithId(intThat(id -> id >= 0x28020 && id < 0x28022),
                any(), anyInt(), anyInt());
    }

    @Test
    void mappingDrivenScoreTimeAndRingsLabelsRenderFromStaticFrames() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(7);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 1, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 2, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        hud.draw(levelState, null);

        verify(graphicsManager).renderPatternWithId(eq(0x28020), any(), eq(16), eq(8));
        verify(graphicsManager).renderPatternWithId(eq(0x28021), any(), eq(16), eq(24));
        verify(graphicsManager).renderPatternWithId(eq(0x28022), any(), eq(16), eq(40));
        verify(graphicsManager, never()).renderPatternWithId(eq(100), any(), eq(16), eq(8));
        verify(graphicsManager, never()).renderPatternWithId(eq(116), any(), eq(16), eq(24));
        verify(graphicsManager, never()).renderPatternWithId(eq(106), any(), eq(16), eq(40));
    }

    @Test
    void normalHudDrawUsesSinglePatternBatchAroundHudTiles() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(7);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(123);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 1, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 2, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        hud.draw(levelState, null);

        var order = inOrder(graphicsManager);
        order.verify(graphicsManager).beginPatternBatch();
        order.verify(graphicsManager, atLeastOnce()).renderPatternWithId(anyInt(), any(), anyInt(), anyInt());
        order.verify(graphicsManager).flushPatternBatch();
    }

    @Test
    void mappingDrivenLivesFramePreservesPiecePalettesWithoutPaletteUpload() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(10);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern(), new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0),
                        new SpriteMappingPiece(8, 0, 1, 1, 1, false, false, 1))));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        // HudRenderManager reuses one mutable PatternDesc across pieces (the
        // renderer consumes it synchronously), so record the palette index at
        // invocation time instead of verifying the captured reference later.
        List<int[]> staticPieceCalls = new java.util.ArrayList<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            int patternId = invocation.getArgument(0);
            com.openggf.level.PatternDesc desc = invocation.getArgument(1);
            staticPieceCalls.add(new int[] {
                    patternId, desc.getPaletteIndex(),
                    invocation.getArgument(2), invocation.getArgument(3) });
            return null;
        }).when(graphicsManager).renderPatternWithId(anyInt(), any(), anyInt(), anyInt());

        hud.draw(levelState, null);

        org.junit.jupiter.api.Assertions.assertTrue(staticPieceCalls.stream().anyMatch(
                call -> call[0] == 0x28020 && call[1] == 0 && call[2] == 16 && call[3] == 200),
                "expected lives piece 0x28020 rendered with palette 0 at (16,200)");
        org.junit.jupiter.api.Assertions.assertTrue(staticPieceCalls.stream().anyMatch(
                call -> call[0] == 0x28021 && call[1] == 1 && call[2] == 24 && call[3] == 200),
                "expected lives piece 0x28021 rendered with palette 1 at (24,200)");
        verify(graphicsManager, never()).cachePaletteTexture(any(), anyInt());
    }

    @Test
    void mappingDrivenLivesDigitsKeepPreRefactorHudAnchor() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(10);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 2, 2, 0, false, false, 0),
                        new SpriteMappingPiece(16, 0, 4, 2, 2, false, false, 1))));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        hud.draw(levelState, null);

        verify(graphicsManager).renderPatternWithId(eq(223), any(), eq(56), eq(208));
    }

    @Test
    void livesPaletteOverrideSupplierRefreshesBetweenDraws() throws Exception {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(10);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 2, 2, 0, false, false, 0),
                        new SpriteMappingPiece(16, 0, 4, 2, 2, false, false, 0))));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        Method setSupplier = HudRenderManager.class.getDeclaredMethod(
                "setLivesPaletteOverrideSupplier", java.util.function.Supplier.class);
        Palette first = new Palette();
        setColor(first, 12, 0, 146, 0);
        Palette second = new Palette();
        setColor(second, 12, 255, 73, 109);
        AtomicReference<Palette> current = new AtomicReference<>(first);
        java.util.function.Supplier<Palette> supplier = current::get;
        setSupplier.invoke(hud, supplier);

        hud.draw(levelState, null);
        current.set(second);
        hud.draw(levelState, null);

        verify(graphicsManager, times(1)).cachePaletteTexture(argThat(paletteMatches(0, 146, 0)), eq(0));
        verify(graphicsManager, times(1)).cachePaletteTexture(argThat(paletteMatches(255, 73, 109)), eq(0));
        verify(graphicsManager, times(4)).flushPatternBatch();
        verify(graphicsManager, times(4)).flush();
    }

    @Test
    void unchangedLivesPaletteOverrideDoesNotReuploadOrImmediateFlush() throws Exception {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(10);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 2, 2, 0, false, false, 0),
                        new SpriteMappingPiece(16, 0, 4, 2, 2, false, false, 0))));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        Method setSupplier = HudRenderManager.class.getDeclaredMethod(
                "setLivesPaletteOverrideSupplier", java.util.function.Supplier.class);
        Palette override = new Palette();
        setColor(override, 12, 255, 73, 109);
        java.util.function.Supplier<Palette> supplier = () -> override;
        setSupplier.invoke(hud, supplier);

        hud.draw(levelState, null);
        hud.draw(levelState, null);

        verify(graphicsManager, times(1)).cachePaletteTexture(argThat(paletteMatches(255, 73, 109)), eq(0));
        verify(graphicsManager, times(3)).flushPatternBatch();
        verify(graphicsManager, times(2)).flush();
    }

    @Test
    void nullLivesPaletteOverrideSupplierDoesNotUploadPaletteOrImmediateFlush() throws Exception {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(10);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 2, 2, 0, false, false, 0),
                        new SpriteMappingPiece(16, 0, 4, 2, 2, false, false, 0))));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        Method setSupplier = HudRenderManager.class.getDeclaredMethod(
                "setLivesPaletteOverrideSupplier", java.util.function.Supplier.class);
        java.util.function.Supplier<Palette> supplier = () -> null;
        setSupplier.invoke(hud, supplier);

        hud.draw(levelState, null);

        verify(graphicsManager, never()).cachePaletteTexture(any(), anyInt());
        verify(graphicsManager, never()).flush();
    }

    @Test
    void ownershipRoutedLivesPaletteDoesNotUseDirectUploadOrImmediateFlush() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(10);
        when(levelState.getFlashCycle()).thenReturn(false);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setLivesPaletteOverride(paletteWithColor(12, 0x0E00));
        HudPaletteBridgeAccess.routeLivesPaletteOverrideThroughOwnership(hud, true);

        hud.draw(levelState, null);

        verify(graphicsManager, never()).cachePaletteTexture(any(), anyInt());
        verify(graphicsManager, never()).flush();
    }

    @Test
    void stockDirectModeStillUploadsLivesPaletteOverride() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(10);
        when(levelState.getDisplayTime()).thenReturn("0:10");

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setHudPalettes(1, 3);
        hud.setLivesPaletteOverride(paletteWithColor(12, 0x0E00));

        hud.draw(levelState, null);

        verify(graphicsManager).cachePaletteTexture(any(Palette.class), eq(3));
    }

    @Test
    void mappingDrivenRingsFrameUsesFlashVariantInsteadOfHudString() {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(levelState.getRings()).thenReturn(0);
        when(levelState.getFlashCycle()).thenReturn(true);
        when(levelState.shouldFlashTimer()).thenReturn(false);
        when(levelState.getDisplayTime()).thenReturn("0:10");
        when(gameState.getScore()).thenReturn(0);
        when(gameState.getLives()).thenReturn(3);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern(), new Pattern() },
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 1, false, false, 0))),
                new SpriteMappingFrame(List.of()));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);

        hud.draw(levelState, null);

        verify(graphicsManager).renderPatternWithId(eq(0x28021), any(), eq(16), eq(40));
        verify(graphicsManager, never()).renderPatternWithId(eq(100), any(), eq(16), eq(40));
    }

    @Test
    void suppliedWarningClockOverridesPausedTimerAndTracksRewind() {
        HudFixture fixture = hudFixture(0, "9:10", 0, 3, false, false);
        when(fixture.levelState().getElapsedSeconds()).thenReturn(550);
        var clock = new java.util.concurrent.atomic.AtomicInteger(0);
        var policy = new com.openggf.game.sonic3k.Sonic3kGameModule()
                .getGameService(com.openggf.game.internal.HudWarningPolicyProvider.class);
        HudProfileAccess.installWarningPolicy(fixture.hud(), policy, clock::get);
        for (int frame : new int[]{0, 8, 0}) {
            clock.set(frame);
            fixture.draws().clear();
            fixture.hud().draw(fixture.levelState(), null);
            assertTrue(fixture.draws().contains(new Draw(frame == 8 ? 0x28024 : 0x28025, 16, 40)));
            assertTrue(fixture.draws().contains(new Draw(frame == 8 ? 0x28022 : 0x28023, 16, 24)));
        }
    }

    @Test
    void cachedSteadyStateHudMatchesUncachedAcrossScrollStateAndProfileChanges() {
        GraphicsManager graphicsManager = new GraphicsManager();
        graphicsManager.setHeadlessMode(true);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = new GameStateManager();
        gameState.addScore(150);
        var state = new com.openggf.game.LevelGamestate();
        state.addRings(5);
        com.openggf.game.LevelRingDisplay.publish(state);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] {
                        new Pattern(), new Pattern(), new Pattern(), new Pattern(),
                        new Pattern(), new Pattern(), new Pattern()
                },
                frame(0), frame(1), frame(2), frame(3), frame(4), frame(5), frame(6));

        HudRenderManager cachedHud = new HudRenderManager(graphicsManager, camera, gameState);
        HudRenderManager freshHud = new HudRenderManager(graphicsManager, camera, gameState);
        for (HudRenderManager h : List.of(cachedHud, freshHud)) {
            h.setDigitPatternIndex(200);
            h.setLivesNumbersPatternIndex(220);
            h.setStaticHudArt(0x28020, staticArt);
            h.setHudPalettes(1, 0);
        }

        // Scroll across 120 frames with ring, score, lives, flash, VBlank rollover, host-lives and profile transitions.
        for (int f = 0; f < 120; f++) {
            short camX = (short) (f * 7);
            short camY = (short) ((f % 16) * 3);
            when(camera.getXWithShake()).thenReturn(camX);
            when(camera.getYWithShake()).thenReturn(camY);

            if (f == 20) { state.addRings(1); com.openggf.game.LevelRingDisplay.publish(state); }
            if (f == 35) { state.setRings(0); com.openggf.game.LevelRingDisplay.publish(state); } // triggers flash cycle
            if (f == 55) { gameState.addScore(100); }
            if (f == 70) { gameState.addLife(); }
            if (f == 80) {
                HudProfileAccess.setHostLives(cachedHud, 2);
                HudProfileAccess.setHostLives(freshHud, 2);
            }
            if (f == 90) {
                HudProfileAccess.setHostLives(cachedHud, -1);
                HudProfileAccess.setHostLives(freshHud, -1);
                HudProfile custom = flappyProfile();
                HudProfileAccess.install(cachedHud, custom);
                HudProfileAccess.install(freshHud, custom);
            }
            if (f == 105) {
                HudProfileAccess.install(cachedHud, HudProfile.stock());
                HudProfileAccess.install(freshHud, HudProfile.stock());
            }

            freshHud.invalidateCache();
            var expected = com.openggf.level.render.SpritePresentationRenderer.prepare(
                    graphicsManager, camX, camY, () -> freshHud.draw(state, null));
            var actual = com.openggf.level.render.SpritePresentationRenderer.prepare(
                    graphicsManager, camX, camY, () -> cachedHud.draw(state, null));
            assertEquals(expected, actual, "HUD mismatch at frame " + f);

            if (f == 59) {
                freshHud.invalidateCache();
                var expectedVblank = com.openggf.level.render.SpritePresentationRenderer.prepare(
                        graphicsManager, camX, camY,
                        () -> HudProfileAccess.drawVBlankCounters(freshHud, state, null, true));
                var actualVblank = com.openggf.level.render.SpritePresentationRenderer.prepare(
                        graphicsManager, camX, camY,
                        () -> HudProfileAccess.drawVBlankCounters(cachedHud, state, null, true));
                assertEquals(expectedVblank, actualVblank, "VBlank counter rollover mismatch");
            }
            state.update();
        }
    }

    @Test
    void ungroupedSatHudKeepsOneEntryPerTileSoWorldSpritesStillHitNativeTableCap() {
        GraphicsManager graphicsManager = new GraphicsManager();
        graphicsManager.setHeadlessMode(true);
        Camera camera = mock(Camera.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        GameStateManager gameState = new GameStateManager();
        var state = new com.openggf.game.LevelGamestate();
        state.addRings(5);
        com.openggf.game.LevelRingDisplay.publish(state);

        // Time Attack style profile (TIME + RINGS only, ungrouped — no nativeSatLayout).
        // TIME label (4x2 = 8 tiles) + "0:01.00" (6 tall digits/colon = 12 tiles + point = 1 tile)
        // + RINGS label (5x2 = 10 tiles) + "5" (2 tiles) = 33 HUD tiles.
        // Plus 48 1x1 world sprites (patterns 1000..1047) = 81 SAT entries -> 80 admitted, pattern 1047 dropped.
        HudProfile timeAttack = new HudProfile(List.of(
                new HudRow(true, HudLabel.TIME, HudMetric.TIME, 16, 24, 56, 24, 4, HudWarningPolicy.NONE),
                new HudRow(true, HudLabel.RINGS, HudMetric.RINGS, 16, 40, 64, 40, 3, HudWarningPolicy.ZERO_FLASH)));
        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[20],
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 4, 2, 0, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 4, 2, 8, false, false, 0),
                        new SpriteMappingPiece(32, 0, 1, 2, 16, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);
        HudProfileAccess.install(hud, timeAttack);
        HudProfileAccess.setHostTime(hud, 60, true);
        hud.timePointPatternIndex = 222;

        // Verify both initial draw (cache miss) and second draw (cache hit) against SAT table cap.
        for (int pass = 0; pass < 2; pass++) {
            var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(graphicsManager, 0, 0, () -> {
                com.openggf.graphics.SpriteSatInternalAccess.beginCollection(graphicsManager,
                        com.openggf.graphics.SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224));
                hud.draw(state, null);
                com.openggf.graphics.SpritePresentation.layer(graphicsManager,
                        com.openggf.graphics.SpritePresentation.Layer.OBJECT);
                var sat = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
                for (int i = 0; i < 48; i++) {
                    sat.submitMappedPiece(120 + (i % 8) * 16, 64 + (i / 8) * 16, 1, 1,
                            1000 + i, (1000 + i) & 0x7FF, 0, false, false, false, false,
                            com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
                }
                graphicsManager.endSpriteSatCollectionAndReplay();
            });
            assertEquals(80, frame.tileCount(), "pass " + pass + " must cap ungrouped HUD + 48 sprites at 80 SAT entries");
            assertTrue(frame.tiles().stream().anyMatch(t -> t.patternId() == 1046),
                    "pass " + pass + " should still admit sprite 1046 (80th SAT entry)");
            assertFalse(frame.tiles().stream().anyMatch(t -> t.patternId() == 1047),
                    "pass " + pass + " must drop sprite 1047 (81st SAT entry)");
        }
    }

    @Test
    void oversizedStaticHudPieceDoesNotPublishIncompleteCache() {
        GraphicsManager graphicsManager = new GraphicsManager();
        graphicsManager.setHeadlessMode(true);
        Camera camera = mock(Camera.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        GameStateManager gameState = new GameStateManager();
        var state = new com.openggf.game.LevelGamestate();

        HudProfile scoreOnly = singleNumericRow(HudMetric.SCORE, 1);
        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[16],
                new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 16, 1, 0, false, false, 0))),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);
        HudProfileAccess.install(hud, scoreOnly);

        var first = com.openggf.level.render.SpritePresentationRenderer.prepare(
                graphicsManager, 0, 0, () -> hud.draw(state, null));
        var second = com.openggf.level.render.SpritePresentationRenderer.prepare(
                graphicsManager, 0, 0, () -> hud.draw(state, null));
        assertEquals(18, first.tileCount(), "16x1 score label + 1x2 score digit = 18 tiles");
        assertEquals(first, second, "second draw must still render all 18 tiles when recording was disabled");
    }

    @Test
    void mutatingSpriteMappingFramePiecesInvalidatesHudTileCache() {
        GraphicsManager graphicsManager = new GraphicsManager();
        graphicsManager.setHeadlessMode(true);
        Camera camera = mock(Camera.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        GameStateManager gameState = new GameStateManager();
        var state = new com.openggf.game.LevelGamestate();

        var scorePieces = new java.util.ArrayList<SpriteMappingPiece>();
        scorePieces.add(new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0));
        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] { new Pattern() },
                new SpriteMappingFrame(scorePieces),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()),
                new SpriteMappingFrame(List.of()));

        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);
        HudProfileAccess.install(hud, singleNumericRow(HudMetric.SCORE, 1));

        var first = com.openggf.level.render.SpritePresentationRenderer.prepare(
                graphicsManager, 0, 0, () -> hud.draw(state, null));
        var firstLabel = first.tiles().stream().filter(t -> t.patternId() == 0x28020).findFirst().orElseThrow();
        assertEquals(0, firstLabel.palette());

        // Mutate the backing piece list in place: same tileIndex, different palette.
        scorePieces.set(0, new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 2));

        var second = com.openggf.level.render.SpritePresentationRenderer.prepare(
                graphicsManager, 0, 0, () -> hud.draw(state, null));
        var secondLabel = second.tiles().stream().filter(t -> t.patternId() == 0x28020).findFirst().orElseThrow();
        assertEquals(2, secondLabel.palette(), "in-place piece palette change must not serve a stale cached tile");
    }

    @Test
    void sonic3kWarningProviderUsesLevelClockBitThreeAndMinuteNine() {
        var provider = new com.openggf.game.sonic3k.Sonic3kGameModule()
                .getGameService(com.openggf.game.internal.HudWarningPolicyProvider.class);
        for (int frame : new int[]{0, 7, 16, 0xFFFF0000}) assertTrue(provider.isFlashFrame(frame));
        for (int frame : new int[]{8, 15, 24, 0xFFFF}) assertFalse(provider.isFlashFrame(frame));
        assertFalse(provider.isTimerWarning(539, 0));
        assertTrue(provider.isTimerWarning(540, 0));
        assertTrue(provider.isTimerWarning(599, 0));
        assertFalse(provider.isTimerWarning(600, 0));
    }

    private static HudFixture hudFixture(int score, String time, int rings, int lives,
                                         boolean shouldFlashTimer, boolean flashCycle) {
        GraphicsManager graphicsManager = mock(GraphicsManager.class);
        Camera camera = mock(Camera.class);
        GameStateManager gameState = mock(GameStateManager.class);
        LevelState levelState = mock(LevelState.class);
        when(camera.getXWithShake()).thenReturn((short) 0);
        when(camera.getYWithShake()).thenReturn((short) 0);
        when(gameState.getScore()).thenReturn(score);
        when(gameState.getLives()).thenReturn(lives);
        when(levelState.getDisplayTime()).thenReturn(time);
        when(levelState.getRings()).thenReturn(rings);
        when(levelState.shouldFlashTimer()).thenReturn(shouldFlashTimer);
        when(levelState.getFlashCycle()).thenReturn(flashCycle);

        HudStaticArt staticArt = new HudStaticArt(
                new Pattern[] {
                        new Pattern(), new Pattern(), new Pattern(), new Pattern(),
                        new Pattern(), new Pattern(), new Pattern()
                },
                frame(0), frame(1), frame(2), frame(3), frame(4), frame(5), frame(6));
        HudRenderManager hud = new HudRenderManager(graphicsManager, camera, gameState);
        hud.setDigitPatternIndex(200);
        hud.setLivesNumbersPatternIndex(220);
        hud.setStaticHudArt(0x28020, staticArt);
        List<Draw> draws = new java.util.ArrayList<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            draws.add(new Draw(invocation.getArgument(0), invocation.getArgument(2),
                    invocation.getArgument(3)));
            return null;
        }).when(graphicsManager).renderPatternWithId(anyInt(), any(), anyInt(), anyInt());
        return new HudFixture(hud, levelState, graphicsManager, draws);
    }

    private static HudProfile flappyProfile() {
        return new HudProfile(List.of(
                new HudRow(false, HudLabel.SCORE, HudMetric.SCORE,
                        16, 8, 64, 8, 6, HudWarningPolicy.NONE),
                new HudRow(true, HudLabel.TIME, HudMetric.TIME,
                        16, 24, 56, 24, 4, HudWarningPolicy.TIMER_FLASH),
                new HudRow(true, HudLabel.SCORE, HudMetric.RINGS,
                        16, 40, 64, 40, 3, HudWarningPolicy.NONE),
                new HudRow(true, HudLabel.LIVES, HudMetric.LIVES,
                        16, 200, 56, 208, 2, HudWarningPolicy.NONE)));
    }

    private static HudProfile singleNumericRow(HudMetric metric, int maxDigits) {
        return new HudProfile(List.of(new HudRow(true, HudLabel.SCORE, metric,
                16, 40, 64, 40, maxDigits, HudWarningPolicy.NONE)));
    }

    private static SpriteMappingFrame frame(int patternId) {
        return new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 1, patternId, false, false, 0)));
    }

    private record Draw(int patternId, int x, int y) { }

    private record HudFixture(HudRenderManager hud, LevelState levelState,
                              GraphicsManager graphicsManager, List<Draw> draws) { }

    private static org.mockito.ArgumentMatcher<Palette> paletteMatches(int r, int g, int b) {
        return palette -> {
            if (palette == null) {
                return false;
            }
            Palette.Color color = palette.getColor(12);
            return (color.r & 0xFF) == r
                    && (color.g & 0xFF) == g
                    && (color.b & 0xFF) == b;
        };
    }

    private static void setColor(Palette palette, int index, int r, int g, int b) {
        Palette.Color color = palette.getColor(index);
        color.r = (byte) r;
        color.g = (byte) g;
        color.b = (byte) b;
    }

    private static Palette paletteWithColor(int index, int segaWord) {
        Palette palette = new Palette();
        palette.getColor(index).fromSegaFormat(
                new byte[]{(byte) (segaWord >>> 8), (byte) segaWord}, 0);
        return palette;
    }
}
