package com.openggf.editor.sprite;

import com.openggf.editor.sprite.SpriteStudioSession.Area;
import com.openggf.editor.sprite.SpriteStudioSession.Clip;
import com.openggf.editor.sprite.SpriteStudioSession.Mirror;
import com.openggf.editor.sprite.SpriteStudioSession.Refusal;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Frame;
import com.openggf.level.objects.creation.CreationDefinition.Hitbox;
import com.openggf.level.objects.creation.CreationDefinition.Loop;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.level.objects.creation.SwoopVolley;
import static com.openggf.level.objects.creation.CreationBehaviour.Option.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class TestSpriteStudioSession {
    private final List<CreationLibrary> published = new ArrayList<>();
    private final SpriteStudioSession studio = new SpriteStudioSession(CreationLibrary.EMPTY, published::add,
            line -> SpriteStudioPalettes.Preset.values()[line].words());

    private void blank(int width, int height) { studio.create("Block", width, height, 0, new CreationBehaviour.Solid(false)); }

    private void starter(String id) { SpriteStudioStarters.create(studio, SpriteStudioStarters.library().find(id)); }

    private void stroke(Tool tool, int... points) {
        studio.tool(tool);
        studio.press(points[0], points[1], false);
        for (int i = 2; i < points.length; i += 2) studio.drag(points[i], points[i + 1], false);
        studio.release();
    }

    /** The open picture as rows of hexadecimal colour numbers, with a dot for clear. */
    private String picture() {
        var text = new StringBuilder();
        for (int y = 0; y < studio.creation().height(); y++, text.append('\n'))
            for (int x = 0; x < studio.creation().width(); x++) {
                int color = studio.pixel(x, y);
                text.append(color == 0 ? "." : Integer.toHexString(color));
            }
        return text.toString();
    }

    @Test
    void flyingBossCanSwapBothVolleysAndReuseItsOwnArtWithoutLinkingToItself() {
        starter("snail");
        var fly = SpriteStudioBehaviours.choose(studio.creation().behaviour(), SpriteStudioBehaviours.Choice.FLY);
        studio.behaviour(fly.withActions(fly.actions().set(BOSS, 1).set(ATTACK, 4)));
        var settings = SpriteStudioBehaviours.settings(studio.creation(), studio.library(), false);
        var attack = settings.stream().filter(row -> row.control() == SpriteStudioBehaviours.Control.CHOICE).findFirst().orElseThrow();
        studio.behaviour(attack.step().apply(1));
        var swoop = studio.creation().behaviour();
        assertTrue(SwoopVolley.enabled(swoop));
        var rows = SpriteStudioBehaviours.settings(studio.creation(), studio.library(), false);
        var sides = rows.stream().filter(row -> row.control() == SpriteStudioBehaviours.Control.CHOICE).toList();
        assertEquals(3, sides.size());
        assertEquals(SwoopVolley.FLY, sides.get(1).step().apply(1).actions().get(LEFT_VOLLEY));
        assertEquals(SwoopVolley.REST, sides.get(2).step().apply(1).actions().get(RIGHT_VOLLEY));
        assertEquals(studio.creation().id(), rows.stream().filter(row -> row.control() == SpriteStudioBehaviours.Control.SPRITE)
                .findFirst().orElseThrow().sprite());
        assertEquals("", swoop.actions().target());
        assertTrue(studio.library().usersOf(studio.creation().id()).isEmpty());
        assertEquals(1, SpriteStudioBehaviours.choose(swoop, SpriteStudioBehaviours.Choice.HOP).actions().get(ATTACK));
        assertThrows(IllegalArgumentException.class, () -> swoop.withActions(swoop.actions().set(BOSS, 0)));
        assertThrows(IllegalArgumentException.class, () -> swoop.actions().set(RIGHT_VOLLEY, 4));
    }

    @Test
    void deletingASpriteThatOthersThrowOrLeaveBehindTakesItFromThem() {
        starter("gem");
        starter("crate");
        studio.behaviour(studio.creation().behaviour().withActions(new CreationBehaviour.Actions(Map.of(), "", "gem")));
        starter("snail");
        var walks = studio.creation().behaviour();
        var throwsGems = new CreationBehaviour.Actions(Map.of(CreationBehaviour.Option.ATTACK, 1), "gem", "");
        studio.behaviour(walks.withActions(throwsGems));
        studio.open("gem");
        studio.delete();
        assertNull(studio.library().find("gem"));
        assertEquals("", studio.library().find("snail").behaviour().actions().target());
        assertEquals("", studio.library().find("crate").behaviour().actions().result());
        studio.undo();
        assertEquals("gem", studio.library().find("snail").behaviour().actions().target(), "one undo brings it all back");
        assertEquals("gem", studio.library().find("crate").behaviour().actions().result());
    }

    @Test
    void oneStrokeIsOnePublishedEditAndOneUndoStep() {
        blank(16, 16);
        studio.color(5);
        studio.mirror(Mirror.HORIZONTAL);
        studio.press(0, 3, false);
        studio.drag(4, 3, false);
        assertEquals(1, published.size(), "a preview must not publish");
        studio.release();
        assertEquals(2, published.size());
        assertSame(studio.library(), published.getLast());
        assertEquals(5, studio.pixel(2, 3));
        assertEquals(5, studio.pixel(15, 3));
        studio.undo();
        assertEquals(0, studio.pixel(2, 3));
        studio.redo();
        assertEquals(5, studio.pixel(2, 3));
    }

    @Test
    void aRefusedPublishLeavesTheSessionUnchanged() {
        var refused = new SpriteStudioSession(CreationLibrary.EMPTY, library -> { throw new IllegalStateException("full"); });
        assertThrows(IllegalStateException.class,
                () -> refused.create("Block", 16, 16, 0, new CreationBehaviour.Solid(false)));
        assertSame(CreationLibrary.EMPTY, refused.library());
        assertFalse(refused.canUndo());
    }

    /** Every edit a creator can make: one press publishes once, one undo takes back all of it, one redo repeats it. */
    @Test
    void everyEditIsOneUndoStep() {
        starter("lift");
        starter("frog");
        int teal = SpriteStudioPalettes.word(0, 5, 5);
        Map<String, Consumer<SpriteStudioSession>> edits = new LinkedHashMap<>();
        edits.put("pencil", s -> stroke(Tool.PENCIL, 0, 0, 9, 4, 3, 7));
        edits.put("eraser", s -> stroke(Tool.ERASER, 10, 12, 20, 20));
        edits.put("fill", s -> stroke(Tool.FILL, 0, 0));
        edits.put("line", s -> stroke(Tool.LINE, 0, 0, 4, 4, 9, 2));
        edits.put("rectangle", s -> stroke(Tool.RECTANGLE, 1, 1, 7, 5));
        edits.put("ellipse", s -> stroke(Tool.ELLIPSE, 1, 1, 9, 6));
        edits.put("replace colour", s -> { s.color(13); stroke(Tool.REPLACE, 16, 20); });
        edits.put("move everything", s -> stroke(Tool.MOVE, 5, 5, 8, 9));
        edits.put("move a piece", s -> { stroke(Tool.SELECT, 8, 8, 20, 20); stroke(Tool.SELECT, 10, 10, 14, 6); s.deselect(); });
        edits.put("paste", s -> { s.copy(); s.paste(); s.nudge(3, 0); s.drop(); });
        edits.put("cut", s -> { stroke(Tool.SELECT, 8, 8, 20, 20); s.cut(); });
        edits.put("clear", s -> { s.deselect(); s.erase(); });
        edits.put("flip", s -> s.flip(false));
        edits.put("turn", SpriteStudioSession::rotate);
        edits.put("nudge", s -> s.nudge(0, 1));
        edits.put("canvas size", s -> s.resize(40, 24, 1, 1));
        edits.put("new frame", s -> s.addFrame(false));
        edits.put("copy frame", s -> s.addFrame(true));
        edits.put("imported frame", s -> s.insertFrame(new Frame(new byte[32 * 32])));
        edits.put("delete frame", SpriteStudioSession::deleteFrame);
        edits.put("move frame", s -> s.moveFrame(0, 2));
        edits.put("new animation", s -> { s.role(Role.DEFEAT); s.addAnimation(); });
        edits.put("remove animation", s -> { s.role(Role.ACTION); s.removeAnimation(); });
        edits.put("add step", SpriteStudioSession::addStep);
        edits.put("remove step", s -> s.removeStep(0));
        edits.put("move step", s -> s.moveStep(0, 1));
        edits.put("step time", s -> s.duration(0, 99));
        edits.put("every step's time", s -> s.speed(17));
        edits.put("loop", s -> s.loop(Loop.PING_PONG));
        edits.put("edit colour", s -> s.editColor(3, teal, "Mine"));
        edits.put("copy colour", s -> s.copyColor(3, 4, "Mine"));
        edits.put("swap colours", s -> s.swapColors(2, 9, "Mine"));
        edits.put("blend colours", s -> s.ramp(2, 6, "Mine"));
        edits.put("ready-made colours", s -> s.usePalette(new CreationPalette("Candy", SpriteStudioPalettes.Preset.CANDY.words()), true));
        edits.put("level colours", s -> s.usePalette(2, false));
        edits.put("own colours", s -> s.separatePalette("Mine"));
        edits.put("name colours", s -> { s.separatePalette("Mine"); s.undo(); s.renamePalette("Pond"); });
        edits.put("rename", s -> s.rename("Lily"));
        edits.put("behaviour", s -> s.behaviour(new CreationBehaviour.Hazard()));
        edits.put("touch area", s -> { s.hitbox(new Hitbox(4, 4, 20, 20)); s.undo(); stroke(Tool.HITBOX, 0, 0, 12, 9); });
        edits.put("fit touch area", SpriteStudioSession::fitHitbox);
        edits.put("duplicate", s -> s.duplicate("Lily 2"));
        edits.put("delete", SpriteStudioSession::delete);
        edits.put("new sprite", s -> blank(24, 24));

        edits.forEach((name, edit) -> {
            // Each starts from the same frog, so no edit depends on what an earlier one left.
            var fresh = SpriteStudioStarters.library().find("frog");
            published.clear();
            studio.tool(Tool.PENCIL);
            studio.color(6);
            studio.role(Role.IDLE);
            studio.frame(0);
            CreationLibrary before = studio.library();
            String open = studio.creation().id();
            edit.accept(studio);
            CreationLibrary after = studio.library();
            assertNotEquals(before, after, name + " did nothing");
            assertSame(after, published.getLast(), name + " was not published");
            assertFalse(studio.floating(), name);
            studio.undo();
            assertEquals(before, studio.library(), name + " was not one undo step");
            assertSame(studio.library(), published.getLast(), name + ": undo was not published");
            assertEquals(open, studio.creation().id(), name);
            assertEquals(fresh.frames().getFirst(), studio.picture(), name);
            studio.redo();
            assertEquals(after, studio.library(), name + " could not be redone");
            studio.undo();
        });
    }

    @Test
    void aSliderDragIsOneStepAndCancellingItRestoresEverything() {
        starter("gem");
        int steps = published.size();
        CreationLibrary before = studio.library();
        studio.beginChange();
        for (int level = 0; level < 8; level++) studio.editColor(3, SpriteStudioPalettes.word(level, 0, 0), "Mine");
        assertEquals(steps, published.size());
        assertEquals(SpriteStudioPalettes.word(7, 0, 0), studio.colors()[3], "the picture follows the slider");
        studio.endChange();
        assertEquals(steps + 1, published.size());
        studio.undo();
        assertEquals(before, studio.library());
        studio.beginChange();
        studio.editColor(3, SpriteStudioPalettes.word(7, 7, 7), "Mine");
        studio.cancelChange();
        assertSame(before.palettes(), studio.shown().palettes());
    }

    @Test
    void aPastedPieceFloatsUntilItIsPutDown() {
        blank(8, 8);
        studio.color(3);
        stroke(Tool.PENCIL, 0, 0, 1, 0);
        stroke(Tool.SELECT, 0, 0, 1, 1);
        studio.copy();
        int edits = published.size();
        assertTrue(studio.paste());
        assertTrue(studio.floating());
        studio.nudge(4, 5);
        assertEquals(new Area(4, 5, 2, 2), studio.carriedArea());
        assertEquals(3, studio.pixel(4, 5), "the piece shows where it is held");
        assertEquals(3, studio.pixel(0, 0), "and covers nothing for good");
        assertEquals(edits, published.size());
        studio.undo();
        assertFalse(studio.floating());
        assertEquals(edits, published.size(), "taking back a paste in hand is no edit");
        studio.paste();
        studio.nudge(7, 7);
        // Choosing another tool keeps the piece; what hangs over the edge is lost only then.
        studio.tool(Tool.PENCIL);
        assertFalse(studio.floating());
        assertEquals("33......\n........\n........\n........\n........\n........\n........\n.......3\n", picture());
        assertEquals(edits + 1, published.size());
    }

    @Test
    void aPieceTravelsBetweenSpritesInTheClosestColours() {
        int[] here = new int[16], there = new int[16];
        here[1] = SpriteStudioPalettes.word(7, 0, 0);
        here[2] = SpriteStudioPalettes.word(1, 4, 7);
        here[3] = SpriteStudioPalettes.word(7, 7, 7);
        there[5] = SpriteStudioPalettes.word(7, 7, 6);
        there[9] = SpriteStudioPalettes.word(6, 1, 0);
        there[14] = SpriteStudioPalettes.word(1, 3, 6);
        studio.create("From", 8, 8, List.of(new Frame(new byte[64])), new CreationPalette("Here", here), new CreationBehaviour.Hazard());
        for (int color = 1; color <= 3; color++) { studio.color(color); stroke(Tool.PENCIL, color, 0); }
        studio.copy();
        studio.create("To", 8, 8, List.of(new Frame(new byte[64])), new CreationPalette("There", there), new CreationBehaviour.Hazard());
        studio.paste();
        studio.drop();
        assertEquals(".9e5....", picture().split("\n")[0], "red, blue and white find their nearest, and clear stays clear");
    }

    @Test
    void anotherPaletteKeepsTheLookOrTheNumbers() {
        starter("gem");
        Frame before = studio.picture();
        int[] shuffled = studio.colors();
        for (int i = 1; i < 8; i++) { int held = shuffled[i]; shuffled[i] = shuffled[16 - i]; shuffled[16 - i] = held; }
        int[] look = look();
        studio.usePalette(new CreationPalette("Shuffled", shuffled), true);
        assertArrayEquals(look, look(), "every colour was there, so nothing may change on screen");
        assertNotEquals(before, studio.picture());
        studio.undo();
        studio.usePalette(new CreationPalette("Shuffled", shuffled), false);
        assertEquals(before, studio.picture());
        int[] turned = look();
        studio.swapColors(1, 2, "Mine");
        assertArrayEquals(turned, look(), "two colours changing places never shows");
    }

    /** The Genesis colour of every pixel, or -1 where the picture is clear. */
    private int[] look() {
        byte[] pixels = studio.picture().pixels();
        int[] colors = studio.colors(), look = new int[pixels.length];
        for (int i = 0; i < look.length; i++) look[i] = pixels[i] == 0 ? -1 : colors[pixels[i]];
        return look;
    }

    @Test
    void spritesShareColoursUntilOneTakesItsOwn() {
        starter("gem");
        String gem = studio.creation().id();
        studio.duplicate("Second");
        assertEquals(1, studio.library().palettes().size());
        assertEquals(2, studio.paletteUsers());
        assertTrue(studio.separatePalette("Its own"));
        studio.editColor(1, 0, "unused");
        int[] own = studio.colors();
        studio.open(gem);
        assertFalse(java.util.Arrays.equals(own, studio.colors()));
        // A project holds eight sets. Colours no sprite uses any more make room by themselves.
        for (int i = 0; i < 20; i++) {
            int[] words = studio.colors();
            words[1] = SpriteStudioPalettes.word(i % 8, i / 8, 7);
            assertTrue(studio.usePalette(new CreationPalette("Set " + i, words), false), "set " + i);
        }
        assertTrue(studio.library().palettes().size() <= CreationLibrary.MAX_PALETTES);
        assertArrayEquals(own, studio.colors(studio.library().creations().getLast().palette()), "the other sprite kept its colours");
    }

    @Test
    void resizingHoldsTheChosenSideInEveryFrameAndMovesTheTouchArea() {
        blank(16, 16);
        studio.color(7);
        stroke(Tool.PENCIL, 0, 0);
        stroke(Tool.PENCIL, 15, 15);
        studio.addFrame(true);
        studio.hitbox(new Hitbox(2, 3, 4, 5));
        record Case(int anchorX, int anchorY, int left, int top) { }
        for (var each : List.of(new Case(-1, -1, 0, 0), new Case(0, 0, 4, 8), new Case(1, 1, 8, 16), new Case(-1, 1, 0, 16))) {
            assertTrue(studio.resize(24, 32, each.anchorX(), each.anchorY()));
            for (int frame = 0; frame < 2; frame++) {
                studio.frame(frame);
                assertEquals(7, studio.pixel(each.left(), each.top()), each.toString());
                assertEquals(7, studio.pixel(each.left() + 15, each.top() + 15), each.toString());
            }
            assertEquals(new Hitbox(2 + each.left(), 3 + each.top(), 4, 5), studio.hitbox());
            studio.undo();
        }
        studio.resize(8, 8, 1, 1);
        assertEquals(7, studio.pixel(7, 7), "shrinking keeps the same side");
        assertEquals(0, studio.pixel(0, 0));
    }

    @Test
    void turningALongPieceKeepsAllOfItInHand() {
        blank(24, 8);
        studio.color(2);
        stroke(Tool.LINE, 0, 3, 23, 3);
        studio.rotate();
        assertTrue(studio.floating(), "24 tall does not fit 8, so it waits");
        assertEquals(new Area(8, -8, 8, 24), studio.carriedArea());
        for (int turn = 0; turn < 3; turn++) studio.rotate();
        studio.drop();
        assertEquals("2".repeat(24), picture().split("\n")[3], "four quarter turns lose nothing");
    }

    @Test
    void toolsDrawWhatTheyPromise() {
        blank(8, 8);
        studio.color(1);
        stroke(Tool.ELLIPSE, 1, 1, 6, 4);
        assertEquals("........\n..1111..\n.1....1.\n.1....1.\n..1111..\n........\n........\n........\n", picture());
        studio.color(2);
        stroke(Tool.FILL, 3, 2);
        assertEquals("........\n..1111..\n.122221.\n.122221.\n..1111..\n........\n........\n........\n", picture());
        studio.erase();
        studio.filled(true);
        studio.mirror(Mirror.BOTH);
        stroke(Tool.RECTANGLE, 0, 0, 1, 1);
        assertEquals("22....22\n22....22\n........\n........\n........\n........\n22....22\n22....22\n", picture());
        studio.mirror(Mirror.NONE);
        studio.brush(3);
        stroke(Tool.PENCIL, 4, 4);
        assertEquals(2, studio.pixel(3, 3));
        assertEquals(2, studio.pixel(5, 5));
        assertEquals(0, studio.pixel(6, 4));
        studio.brush(1);
        studio.tool(Tool.PENCIL);
        studio.press(4, 4, true);
        studio.release();
        assertEquals(0, studio.pixel(4, 4), "the right button erases");
        studio.tool(Tool.LINE);
        studio.press(0, 4, false, false);
        studio.drag(7, 5, false, true);
        studio.cancelStroke();
        assertEquals(0, studio.pixel(0, 4), "a stroke given up leaves no mark");
    }

    @Test
    void everyToolCanBeGivenUpWhileItsButtonIsHeld() {
        blank(16, 16);
        studio.color(3);
        studio.filled(true);
        stroke(Tool.RECTANGLE, 2, 2, 9, 9);
        studio.color(5);
        CreationDefinition before = studio.creation();
        for (Tool tool : Tool.values()) {
            // Marking something and then carrying it are two different things to give up.
            for (int time = 0; time < 2; time++) {
                studio.tool(tool);
                if (time == 1) stroke(Tool.SELECT, 3, 3, 6, 6);
                studio.tool(tool);
                studio.press(4, 4, false);
                studio.drag(12, 11, false);
                studio.cancel();
                studio.drag(14, 3, false);
                studio.release();
                assertFalse(studio.floating(), tool + " left a piece in hand");
                assertEquals(before, studio.creation(), tool + " left a mark");
                studio.deselect();
            }
        }
        studio.undo();
        assertEquals(0, studio.pixel(4, 4), "there is nothing in between to take back");
    }

    @Test
    void aNewSpriteHasColoursOfItsOwnWhileThereIsRoom() {
        for (int i = 0; i < CreationLibrary.MAX_PALETTES; i++) {
            SpriteStudioStarters.create(studio, SpriteStudioStarters.Kind.BLOCK, 16, 16);
            assertNull(studio.consumeRefusal());
            assertEquals(i + 1, studio.library().palettes().size());
            assertEquals(List.of(), studio.sharers());
        }
        String last = studio.creation().id();
        int[] others = studio.colors(studio.library().creations().getFirst().palette());
        assertTrue(studio.editColor(1, 0, "Black"));
        assertArrayEquals(others, studio.colors(studio.library().creations().getFirst().palette()), "one recoloured sprite is one recoloured sprite");

        // Nothing is free: it shares a set, says so, and can still be drawn.
        SpriteStudioStarters.create(studio, SpriteStudioStarters.Kind.SPRING, 16, 16);
        Refusal said = studio.consumeRefusal();
        assertEquals(Refusal.COLORS_SHARED, said);
        assertTrue(said.done());
        assertEquals(CreationLibrary.MAX_PALETTES, studio.library().palettes().size());
        assertFalse(studio.sharers().isEmpty());
        assertFalse(studio.canSeparate());

        int[] pink = new int[16];
        pink[1] = SpriteStudioPalettes.word(7, 2, 5);
        byte[] art = new byte[64];
        java.util.Arrays.fill(art, (byte) 1);
        studio.create("Picture", 8, 8, List.of(new Frame(art)), new CreationPalette("Pink", pink), new CreationBehaviour.Scenery(false));
        assertEquals(Refusal.COLORS_MATCHED, studio.consumeRefusal(), "its colours became the closest there are");
        assertNotEquals(0, studio.pixel(3, 3));

        // A set that nobody uses any more is free again.
        studio.open(last);
        studio.delete();
        SpriteStudioStarters.create(studio, SpriteStudioStarters.Kind.SPRING, 16, 16);
        assertNull(studio.consumeRefusal());
        assertEquals(List.of(), studio.sharers());
    }

    @Test
    void sharedColoursChangeForOneSpriteOrForAll() {
        starter("gem");
        String gem = studio.creation().id();
        int[] old = studio.colors();
        studio.duplicate("Second");
        String second = studio.creation().id();
        assertEquals(List.of(gem), studio.sharers().stream().map(CreationDefinition::id).toList());
        var before = studio.library();
        assertTrue(studio.canSeparate());
        studio.changeSeparately("Second colours", () -> studio.editColor(1, 0, "unused"));
        assertEquals(0, studio.colors()[1]);
        assertEquals("Second colours", studio.ownPalette().name());
        assertEquals(List.of(), studio.sharers());
        studio.open(gem);
        assertArrayEquals(old, studio.colors());
        studio.undo();
        assertEquals(before, studio.library(), "taking its own colours and changing one is one step");

        studio.open(second);
        studio.changeTogether();
        assertEquals(List.of(), studio.sharers(), "asked once");
        studio.editColor(1, 0, "unused");
        studio.open(gem);
        assertEquals(0, studio.colors()[1]);
        assertEquals(List.of(), studio.sharers());
        studio.duplicate("Third");
        assertEquals(2, studio.sharers().size(), "but nobody has spoken about the third one yet");
    }

    @Test
    void anAnimationKeepsItsLastStep() {
        blank(8, 8);
        studio.addFrame(false);
        assertTrue(studio.removeStep(0));
        assertFalse(studio.removeStep(0));
        assertEquals(Refusal.LAST_STEP, studio.consumeRefusal());
        assertEquals(1, studio.animation().steps().size());
    }

    @Test
    void framesKeepTheirPlaceInAnimations() {
        blank(8, 8);
        for (int i = 1; i <= 3; i++) {
            studio.color(i);
            stroke(Tool.PENCIL, 0, 0);
            if (i < 3) studio.addFrame(false);
        }
        assertEquals(3, studio.animation().steps().size(), "a new frame plays without being asked");
        studio.moveFrame(2, 0);
        assertEquals(List.of(3, 1, 2), playedColors(), "an animation in filmstrip order follows the filmstrip");
        studio.moveStep(0, 1);
        studio.moveFrame(0, 2);
        assertEquals(List.of(1, 3, 2), playedColors(), "an order the creator chose stays");
        studio.deleteFrame();
        assertEquals(List.of(1, 2), playedColors());
        studio.deleteFrame();
        assertFalse(studio.deleteFrame());
        assertEquals(Refusal.LAST_FRAME, studio.consumeRefusal());
        assertNull(studio.consumeRefusal());
    }

    /** The first pixel of each picture in the order the animation shows them. */
    private List<Integer> playedColors() {
        return studio.animation().steps().stream().map(step -> (int) studio.creation().frames().get(step.frame()).pixels()[0]).toList();
    }

    @Test
    void theTouchAreaFollowsTheDragAndFitsThePicture() {
        blank(16, 16);
        studio.color(4);
        stroke(Tool.PENCIL, 3, 5, 9, 5);
        studio.addFrame(false);
        stroke(Tool.PENCIL, 4, 11);
        studio.fitHitbox();
        assertEquals(new Hitbox(3, 5, 7, 7), studio.hitbox(), "around every frame's picture");
        stroke(Tool.HITBOX, 9, 8, 12, 8);
        assertEquals(new Hitbox(3, 5, 10, 7), studio.hitbox(), "an edge follows the pointer");
        stroke(Tool.HITBOX, 6, 8, 40, 8);
        assertEquals(new Hitbox(6, 5, 10, 7), studio.hitbox(), "the box stays on the canvas");
    }

    @Test
    void everyBehaviourStartsValidAndEverySettingChangesIt() {
        for (var choice : SpriteStudioBehaviours.Choice.values()) {
            CreationBehaviour start = SpriteStudioBehaviours.start(choice);
            assertEquals(choice, SpriteStudioBehaviours.of(start));
            var sprite = SpriteStudioStarters.library().find("snail");
            sprite = new CreationDefinition(sprite.id(), sprite.name(), sprite.width(), sprite.height(), sprite.palette(), sprite.frames(), sprite.animations(), sprite.hitbox(), start);
            for (var setting : SpriteStudioBehaviours.settings(sprite, SpriteStudioStarters.library().with(sprite), true)) {
                if (setting.control() == SpriteStudioBehaviours.Control.TEXT) continue;
                CreationBehaviour more = setting.step().apply(1), less = setting.step().apply(-1);
                assertTrue(!more.equals(start) || !less.equals(start), choice + ": " + setting.label() + " does nothing");
                assertEquals(choice, SpriteStudioBehaviours.of(more), "a setting must not turn it into something else");
            }
        }
    }

    @Test
    void aRoundPathAlwaysHasRoomToGoRound() {
        var library = SpriteStudioStarters.library();
        var lift = library.find("lift");
        lift = new CreationDefinition(lift.id(), lift.name(), lift.width(), lift.height(), lift.palette(), lift.frames(), lift.animations(), lift.hitbox(),
                new CreationBehaviour.Platform(64, 0, 120, true, false));
        for (var setting : SpriteStudioBehaviours.settings(lift, library.with(lift), false))
            if (setting.step().apply(1) instanceof CreationBehaviour.Platform next && next.actions().has(CreationBehaviour.Option.PATH)) {
                assertEquals(64, next.travelX());
                assertEquals(64, next.travelY(), "a circle is as high as it is wide");
                return;
            }
        fail("a lift has a path to choose");
    }

    @Test
    void spritesCannotSendEachOtherOut() {
        blank(16, 16);
        String cloud = studio.creation().id();
        blank(8, 8);
        String drop = studio.creation().id();
        studio.open(cloud);
        assertEquals(List.of(studio.library().find(drop)), SpriteStudioBehaviours.partners(studio.creation(), studio.library()));
        studio.behaviour(new CreationBehaviour.Scenery(false, new CreationBehaviour.Actions(java.util.Map.of(CreationBehaviour.Option.DEVICE, 2), drop, "")));
        assertTrue(SpriteStudioBehaviours.partners(studio.library().find(drop), studio.library()).isEmpty(), "that would never end");
    }

    @Test
    void aPictureFromOutsideBecomesASprite() {
        byte[] art = new byte[16 * 16];
        art[17] = 1;
        int[] colors = new int[16];
        colors[1] = SpriteStudioPalettes.word(7, 3, 0);
        CreationDefinition made = studio.create("Imported", 16, 16, List.of(new Frame(art)), new CreationPalette("Imported", colors),
                new CreationBehaviour.Scenery(false));
        assertSame(made, studio.creation());
        assertEquals(colors[1], studio.colors()[1]);
        studio.paste(new Clip(0, 0, 40, 4, new byte[160], colors));
        assertEquals(new Area(-12, 6, 40, 4), studio.carriedArea(), "a wide picture is centred and nothing of it is thrown away");
    }
}
