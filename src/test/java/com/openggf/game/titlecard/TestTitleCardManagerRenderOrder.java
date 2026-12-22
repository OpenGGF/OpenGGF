package com.openggf.game.titlecard;

import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.sonic1.titlecard.Sonic1TitleCardManager;
import com.openggf.game.sonic1.titlecard.Sonic1TitleCardMappings;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardMappings;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated
class TestTitleCardManagerRenderOrder {
    private final TestTitleCardSpriteRenderer.RecordingGraphics graphics =
            new TestTitleCardSpriteRenderer.RecordingGraphics();
    private EngineContext previous;

    @BeforeEach
    void bindGraphicsWithoutBootingGameplayOrAudio() {
        previous = EngineServices.current();
        var context = mock(EngineContext.class);
        when(context.graphics()).thenReturn(graphics);
        when(context.configuration()).thenReturn(previous.configuration());
        graphics.initHeadless();
        graphics.setProjectionWidth(320);
        EngineServices.configure(context);
    }

    @AfterEach
    void restoreServices() {
        EngineServices.configure(previous);
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 424})
    void sonic1DrawsElementsAndMappingPiecesInReverseOrder(int width) throws Exception {
        graphics.setProjectionWidth(width);
        int offset = (width - 320) / 2;
        var manager = new Sonic1TitleCardManager();
        stageArt(manager, "patterns");
        set(manager, "elements", List.of(
                element(Sonic1TitleCardMappings.FRAME_ACT_1, 100, 60),
                element(Sonic1TitleCardMappings.FRAME_ACT_2, 200, 80)));
        manager.draw();
        assertPatternOrder(PatternAtlasRange.MENU_AND_DATA_SELECT.base(),
                0x5A, 0x5B, 0x5C, 0x5D, 0x5E, 0x5F, 0x53, 0x54, 0x55, 0x56,
                0x57, 0x58, 0x59, 0x53, 0x54, 0x55, 0x56);
        assertEquals(208 + offset, graphics.submissions.getFirst().x());
        assertEquals(68, graphics.submissions.getFirst().y());
        assertEquals(112 + offset, graphics.submissions.get(10).x());
        assertEquals(48, graphics.submissions.get(10).y());
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 400, 424, 800})
    void sonic2DrawsThePublishedNativeSlotsInReverseSubmissionOrder(int width) throws Exception {
        graphics.setProjectionWidth(width);
        int offset = (width - 320) / 2;
        var manager = new TitleCardManager();
        stageArt(manager, "combinedPatterns");
        manager.beginOmittedPresentationLeave(0, 0);
        manager.update(); // VInt publishes the prepared native sprite page.
        set(manager, "presentationOmitted", false);
        var before = com.openggf.game.sonic2.titlecard.TitleCardNativeDisplayAccess.read(manager);
        manager.draw();
        assertEquals(before, com.openggf.game.sonic2.titlecard.TitleCardNativeDisplayAccess.read(manager));
        // Omitted arrival retains DrawLevelTitleCard's plane writes. The red
        // cell fill ($580+$58) precedes sprites, as in the native full-card image.
        assertEquals(PatternAtlasRange.TITLE_CARDS.base() + 0x58,
                graphics.submissions.getFirst().patternId());
        for (int y = 0; y < 224; y += 8) {
            int row = y;
            for (int x = 0; x < width; x++) {
                int column = x;
                assertTrue(graphics.submissions.stream().anyMatch(p -> p.y() == row && p.x() <= column && column < p.x() + 8),
                        () -> "level shows through at " + column + "," + row);
            }
        }
        // Reverse native sprite submission: left stripes first, zone name last/front.
        var firstStripe = graphics.submissions.stream().filter(p ->
                p.patternId() == PatternAtlasRange.TITLE_CARDS.base() + 0x54).findFirst().orElseThrow();
        assertEquals(112 + offset, firstStripe.x());
        assertEquals(0, firstStripe.y());
        assertTrue(graphics.submissions.stream().anyMatch(p -> p.y() == 56));
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 528, 800})
    void sonic2PiecesSlideInFromTheRightEdgeOfAnyWidth(int width) throws Exception {
        graphics.setProjectionWidth(width);
        for (int frame : new int[]{TitleCardMappings.FRAME_EHZ, TitleCardMappings.FRAME_STH}) {
            var leading = TitleCardMappings.getFrame(frame)[0];
            int pattern = PatternAtlasRange.TITLE_CARDS.base() + leading.tileIndex() - 0x580;
            int top = frame == TitleCardMappings.FRAME_EHZ ? 0xB8 - 128 : 0x120 - 128;
            var manager = new TitleCardManager();
            stageArt(manager, "combinedPatterns");
            manager.beginCompetitionArrival(0, 0);
            var edges = new java.util.ArrayList<Integer>();
            for (int step = 0; step < 80 && edges.size() < 2; step++) {
                manager.stepCompetitionArrival();
                graphics.submissions.clear();
                manager.draw();
                graphics.submissions.stream().filter(p -> p.patternId() == pattern && p.y() == top)
                        .mapToInt(TestTitleCardSpriteRenderer.Submission::x).min().ifPresent(edges::add);
            }
            assertEquals(2, edges.size());
            int shownAtOnce = width - edges.get(0);
            int perFrame = edges.get(0) - edges.get(1);
            assertTrue(shownAtOnce <= perFrame,
                    () -> "frame " + frame + " pops in " + shownAtOnce + " pixels, moving " + perFrame);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 424})
    void sonic3kDrawsPublishedElementOrderWithReverseMappingPiecesAndHiddenActOmitted(int width) throws Exception {
        graphics.setProjectionWidth(width);
        int offset = (width - 320) / 2;
        var manager = new Sonic3kTitleCardManager();
        stageArt(manager, "combinedPatterns");
        set(manager, "elemX", new int[]{100, 200, 240, 280});
        set(manager, "elemY", new int[]{60, 80, 90, 100});
        set(manager, "elemFrame", new int[]{Sonic3kTitleCardMappings.FRAME_ACT,
                Sonic3kTitleCardMappings.FRAME_ZONE, Sonic3kTitleCardMappings.FRAME_BLANK,
                Sonic3kTitleCardMappings.FRAME_ACT});
        set(manager, "actNumberVisible", false);
        manager.prepareTitleCardPresentation();
        manager.publishTitleCardPresentation();
        set(manager, "elemX", new int[4]);
        manager.draw();
        assertPatternOrder(PatternAtlasRange.MENU_AND_DATA_SELECT.base(),
                0x3D, 0x3E, 0x3F, 0x40, 0x41, 0x42, 0x43, 0x44,
                0x45, 0x46, 0x47, 0x48, 0x49, 0x4A, 0x4B, 0x4C,
                0x37, 0x38, 0x39, 0x3A, 0x3B, 0x3C,
                0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x21,
                0x22, 0x23, 0x24, 0x25, 0x26, 0x27,
                0x28, 0x29, 0x2A, 0x2B, 0x2C, 0x2D, 0x2E, 0x2F, 0x30,
                0x31, 0x32, 0x33, 0x34, 0x35, 0x36);
        assertEquals(89 + offset, graphics.submissions.getFirst().x());
        assertEquals(60, graphics.submissions.getFirst().y());
        assertEquals(220 + offset, graphics.submissions.get(22).x());
        assertEquals(80, graphics.submissions.get(22).y());
    }

    private static TitleCardElement element(int frame, int x, int y) {
        var element = new TitleCardElement(frame, x, x, y, 0, 64);
        element.updateSlideIn();
        return element;
    }

    private static void stageArt(Object manager, String patterns) throws Exception {
        set(manager, patterns, new Pattern[256]);
        set(manager, "artLoaded", true);
        set(manager, "artCached", true);
    }

    private void assertPatternOrder(int base, int... offsets) {
        assertEquals(Arrays.stream(offsets).map(offset -> base + offset).boxed().toList(),
                graphics.submissions.stream().map(TestTitleCardSpriteRenderer.Submission::patternId).toList());
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
