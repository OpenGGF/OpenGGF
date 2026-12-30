package com.openggf.editor.hud;

import com.openggf.editor.hud.SpriteStudioCommands.Tab;
import com.openggf.editor.hud.SpriteStudioHud.Page;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.sprite.SpriteStudioBehaviours;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GamePoses;
import com.openggf.game.RomDataSource;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition.Loop;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationSound;
import com.openggf.level.objects.creation.CreationSounds;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.*;

/** Makes sprites in a real project with real mouse, key and pad events. */
class TestSpriteStudioHud {
    private static final int LEFT = GLFW_MOUSE_BUTTON_LEFT, RIGHT = GLFW_MOUSE_BUTTON_RIGHT;

    private final SpriteStudioBench bench = new SpriteStudioBench(SpriteStudioProjects.open(), 1280, 720);

    private CreationLibrary saved() { return bench.document.creations(); }

    private void withSprites(String... starters) {
        for (String id : starters) SpriteStudioStarters.create(bench.session(), SpriteStudioStarters.library().find(id));
        bench.hud.open(Page.STUDIO);
        bench.tick();
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void choosingAStarterEditingComparingRestoringAndSharingAnEnemy(@TempDir Path folder) throws Exception {
        var rom = new com.openggf.data.Rom();
        try {
            assertTrue(rom.open(RomTestUtils.ensureSonic1RomAvailable().getPath()));
            var source = GamePoses.open(GameModuleRegistry.createStockModule(GameId.S1), new RomDataSource(rom, "local"));
            var author = new SpriteStudioBench(SpriteStudioProjects.open(GameId.S1), 1280, 720, key -> null, source);
            assertNull(bench.hud.ui().find("game.special-bird-fish"));
            author.click("game.special-bird-fish");
            assertEquals(Page.STUDIO, author.hud.page);
            assertEquals(6, author.session().creation().frames().size());
            author.session().color(author.session().pixel(30, 30) == 5 ? 6 : 5);
            author.stroke(LEFT, 30, 30);
            assertTrue(author.session().changedPose(false));
            author.input.handleKeyEvent(GLFW_KEY_A, GLFW_PRESS);
            author.tick();
            assertTrue(author.hud.original());
            author.input.handleKeyEvent(GLFW_KEY_A, GLFW_RELEASE);
            author.tick();
            assertFalse(author.hud.original());
            author.key(GLFW_KEY_A, GLFW_KEY_LEFT_SHIFT);
            assertFalse(author.session().changedPose(true));
            author.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
            assertTrue(author.session().changedPose(true));
            author.click("tab.colors");
            assertNull(author.hud.ui().find("panel.swap"));
            author.click("panel.palettes");
            assertNull(author.hud.ui().find("palette.keep"));
            author.key(GLFW_KEY_ESCAPE);

            var file = com.openggf.editor.sprite.SpriteStudioFiles.save(author.session(),
                    com.openggf.editor.sprite.SpriteStudioFiles.Kind.SPRITE, folder.resolve("wings"));
            assertTrue(bench.workspace.drop(List.of(file)));
            bench.tick();
            assertTrue(bench.hud.toast().contains("Sonic 1"), bench.hud.toast());
            assertTrue(saved().isEmpty(), "the other game's project stays untouched");
            var small = new SpriteStudioBench(SpriteStudioProjects.open(GameId.S1), 320, 224, key -> null, source);
            small.click("game.chopper");
            assertEquals(2, small.session().creation().frames().size());
            small.key(GLFW_KEY_ENTER, GLFW_KEY_LEFT_CONTROL);
            assertEquals("chopper", small.brush);
        } finally {
            rom.close();
        }
    }

    @Test
    void theMouseAloneMakesAnAnimatedSpringAndPlacesIt() {
        assertEquals(Page.NEW, bench.hud.page, "an empty project starts with choosing a sprite");
        bench.click("kind.SPRING");
        bench.click("new.width>");
        bench.click("new.start");
        assertEquals(Page.STUDIO, bench.hud.page);
        assertEquals(1, saved().creations().size());
        assertEquals(40, saved().creations().getFirst().width());

        bench.click("panel.color.5");
        bench.stroke(LEFT, 3, 3, 12, 3);
        assertEquals(5, bench.session().pixel(8, 3), "a quick drag leaves no gaps");
        assertEquals(5, saved().creations().getFirst().frames().getFirst().pixels()[3 * bench.session().creation().width() + 8], "and is in the project at once");
        bench.stroke(RIGHT, 8, 3);
        assertEquals(0, bench.session().pixel(8, 3));
        bench.click("tool.fill");
        bench.click("panel.color.9");
        bench.stroke(LEFT, 0, 15);
        assertEquals(9, bench.session().pixel(39, 14));
        bench.click("edit.undo");
        assertEquals(0, bench.session().pixel(39, 14));

        bench.click("frame.duplicate");
        bench.click("frame.add");
        assertEquals(3, bench.session().animation().steps().size(), "new frames play by themselves");
        bench.click("tab.animate");
        int before = bench.session().animation().steps().getLast().duration();
        bench.click("step.2");
        bench.click("panel.time>");
        assertTrue(bench.session().animation().steps().getLast().duration() > before);
        bench.click("panel.loop>");
        assertNotEquals(Loop.LOOP, bench.session().animation().loop());
        bench.click("panel.role.ACTION");
        bench.click("panel.animation_add");
        assertTrue(bench.session().hasAnimation(Role.ACTION));

        bench.click("tab.behaviour");
        bench.click("choice.TALKER");
        assertInstanceOf(CreationBehaviour.Talker.class, bench.session().creation().behaviour());
        bench.click("choice.SPRING");
        bench.click("setting.1>");
        var spring = assertInstanceOf(CreationBehaviour.Spring.class, saved().creations().getFirst().behaviour());
        assertTrue(spring.power() > ((CreationBehaviour.Spring) com.openggf.editor.sprite.SpriteStudioBehaviours.start(
                com.openggf.editor.sprite.SpriteStudioBehaviours.Choice.SPRING)).power());

        bench.click("top.place");
        assertFalse(bench.workspace.active());
        assertEquals(saved().creations().getFirst().id(), bench.brush, "the sprite is ready to put in the level");
    }

    @Test
    void theKeyboardAloneDrawsAndPlaces() {
        bench.key(GLFW_KEY_RIGHT);
        bench.key(GLFW_KEY_ENTER);
        assertEquals(Page.STUDIO, bench.hud.page);
        assertEquals(1, saved().creations().size());
        bench.key(GLFW_KEY_N);
        assertEquals(1, bench.session().frame());
        bench.key(GLFW_KEY_7);
        int x = bench.hud.cellX, y = bench.hud.cellY;
        bench.input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
        bench.tick();
        for (int i = 0; i < 4; i++) bench.key(GLFW_KEY_RIGHT);
        bench.input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
        bench.tick();
        for (int i = 0; i <= 4; i++) assertEquals(7, bench.session().pixel(x + i, y));
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(0, bench.session().pixel(x, y), "holding Enter was one stroke");
        bench.key(GLFW_KEY_Y, GLFW_KEY_LEFT_CONTROL);
        assertEquals(7, bench.session().pixel(x + 4, y));
        bench.key(GLFW_KEY_COMMA);
        assertEquals(0, bench.session().frame());

        bench.key(GLFW_KEY_4, GLFW_KEY_LEFT_SHIFT);
        assertEquals(Tab.BEHAVIOUR, bench.hud.tab);
        var was = bench.session().creation().behaviour();
        bench.key(GLFW_KEY_DOWN);
        bench.key(GLFW_KEY_ENTER);
        assertNotEquals(was, bench.session().creation().behaviour());
        bench.key(GLFW_KEY_ENTER, GLFW_KEY_LEFT_CONTROL);
        assertEquals(saved().creations().getFirst().id(), bench.brush);
    }

    @Test
    void theGamepadAloneDrawsAnimatesAndPlaces() {
        bench.pad(BUTTON_A);
        assertEquals(Page.STUDIO, bench.hud.page);
        int color = bench.session().color();
        bench.pad(BUTTON_RIGHT_BUMPER);
        assertEquals(color + 1, bench.session().color());
        bench.session().frame(0);
        bench.session().erase();
        int x = bench.hud.cellX, y = bench.hud.cellY;
        bench.buttons[BUTTON_A] = true;
        bench.tick();
        for (int i = 0; i < 3; i++) bench.pad(BUTTON_DPAD_DOWN);
        bench.buttons[BUTTON_A] = false;
        bench.tick();
        for (int i = 0; i <= 3; i++) assertEquals(color + 1, bench.session().pixel(x, y + i));
        bench.pad(BUTTON_X);
        assertEquals(0, bench.session().pixel(x, y), "X takes the whole stroke back");
        bench.pad(BUTTON_RIGHT_THUMB);
        assertEquals(color + 1, bench.session().pixel(x, y));

        // Push the stick while holding Y and let go: the tool under the stick.
        bench.buttons[BUTTON_Y] = true;
        bench.tick();
        assertEquals(Page.WHEEL, bench.hud.page);
        bench.axes[AXIS_LEFT_X] = 1;
        bench.tick();
        bench.buttons[BUTTON_Y] = false;
        bench.tick();
        bench.axes[AXIS_LEFT_X] = 0;
        bench.tick();
        assertEquals(Page.STUDIO, bench.hud.page);
        assertNotEquals(Tool.PENCIL, bench.session().tool());

        bench.pad(BUTTON_LEFT_THUMB);
        bench.pad(BUTTON_RIGHT_BUMPER);
        assertEquals(Tab.ANIMATE, bench.hud.tab);
        bench.pad(BUTTON_DPAD_DOWN);
        bench.pad(BUTTON_A);
        assertNotEquals(Role.IDLE, bench.session().role());
        bench.pad(BUTTON_B);
        bench.pad(BUTTON_B);
        assertEquals(Tab.DRAW, bench.hud.tab);
        bench.pad(BUTTON_START);
        assertEquals(Page.MENU, bench.hud.page);
        bench.pad(BUTTON_A);
        assertEquals(saved().creations().getFirst().id(), bench.brush, "Place in level is the first thing in the menu");
    }

    @Test
    void escapeTakesOneStepBackAndLosesNothing() {
        withSprites("crate", "gem");
        bench.stroke(LEFT, 0, 0);
        bench.key(GLFW_KEY_A, GLFW_KEY_LEFT_CONTROL);
        bench.key(GLFW_KEY_C, GLFW_KEY_LEFT_CONTROL);
        bench.key(GLFW_KEY_N);
        bench.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
        assertTrue(bench.session().floating());
        bench.click("tab.animate");
        assertFalse(bench.session().floating(), "leaving the canvas puts the piece down");
        bench.click("tab.draw");
        bench.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
        bench.key(GLFW_KEY_ESCAPE);
        assertFalse(bench.session().floating());
        assertEquals(bench.session().creation().frames().get(0), bench.session().creation().frames().get(1), "Escape kept the pasted picture");
        bench.key(GLFW_KEY_ESCAPE);
        assertNull(bench.session().carriedArea());
        assertEquals(Page.STUDIO, bench.hud.page);
        bench.key(GLFW_KEY_SLASH, GLFW_KEY_LEFT_SHIFT);
        assertEquals(Page.HELP, bench.hud.page);
        bench.key(GLFW_KEY_ESCAPE);
        assertEquals(Page.STUDIO, bench.hud.page);
        bench.key(GLFW_KEY_ESCAPE);
        assertEquals(Page.GALLERY, bench.hud.page);
        assertTrue(bench.workspace.active());
        bench.key(GLFW_KEY_ESCAPE);
        assertFalse(bench.workspace.active(), "the studio closes last");
        assertEquals(2, saved().creations().size());
        bench.workspace.activate();
        bench.tick();
        assertEquals(Page.GALLERY, bench.hud.page, "with several sprites the gallery comes first");
    }

    @Test
    void withoutAProjectTheStudioMakesOneAndCarriesOnWithTheFirstSprite() {
        var empty = new SpriteStudioBench(null, 1280, 720);
        assertEquals(Page.OFFER, empty.hud.page);
        empty.key(GLFW_KEY_ENTER);
        assertTrue(empty.askedForProject);
        assertFalse(empty.workspace.active(), "nothing could be made here, so the host shows its own menu");
        empty.offered = SpriteStudioProjects.open();
        empty.workspace.activate();
        empty.tick();
        empty.click("offer.project");
        assertTrue(empty.workspace.active());
        assertEquals(Page.NEW, empty.hud.page);
        assertSame(empty.offered.creations(), empty.session().library());
    }

    /** Puts the open sprite in the level through the level's own history, as placing it there does. */
    private void stand(int... places) {
        var sprite = bench.session().creation();
        for (int x : places) bench.document.level().addObjectSpawn(new ObjectSpawn(x, 64, 0, 0, 0, false, 64, x, "openggf", "openggf:creation",
                new AuthoredObjectProperties.Creation(sprite.width(), sprite.height(), sprite.id())));
        bench.document.setCreations(saved());
        bench.tick();
    }

    @Test
    void deletingASpriteThatStandsInTheLevelAsksFirstAndUndoBringsAllOfItBack() {
        withSprites("crate", "snail");
        bench.stroke(LEFT, 0, 0, 5, 0);
        String id = bench.session().creation().id();
        stand(40, 90, 140);
        var before = saved();

        bench.key(GLFW_KEY_DELETE, GLFW_KEY_LEFT_CONTROL);
        assertEquals(Page.CONFIRM, bench.hud.page);
        assertTrue(bench.hud.question.text().contains("3"), bench.hud.question.text());
        bench.key(GLFW_KEY_ENTER);
        assertEquals(Page.STUDIO, bench.hud.page, "Enter chooses the safe answer");
        assertEquals(before, saved());
        assertEquals(3, bench.document.placedCreations(id));

        bench.key(GLFW_KEY_DELETE, GLFW_KEY_LEFT_CONTROL);
        bench.click("confirm.yes");
        assertNull(saved().find(id));
        assertEquals(0, bench.document.placedCreations(id));
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(before, saved());
        assertEquals(3, bench.document.placedCreations(id), "and they stand where they stood");
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(0, bench.session().pixel(0, 0), "drawing from before the deletion can still be taken back");
    }

    @Test
    void aMakerSendsOutAnotherSpriteAndDeletingThatOneNamesTheMaker() {
        withSprites("snail", "cloud");
        String snail = saved().creations().getFirst().id(), cloud = bench.session().creation().id();
        bench.click("tab.behaviour");
        bench.click("choice.MAKER");
        assertNull(SpriteStudioScene.sent(bench.hud.ui(), bench.session(), bench.session().creation()), "nothing comes out before a sprite is chosen");
        assertNull(bench.hud.ui().find("panel.hitbox"), "a maker never touches the player");
        bench.click("setting.1>");
        assertEquals(snail, saved().find(cloud).behaviour().actions().target());

        bench.session().open(snail);
        bench.key(GLFW_KEY_DELETE, GLFW_KEY_LEFT_CONTROL);
        assertEquals(Page.CONFIRM, bench.hud.page);
        assertTrue(bench.hud.question.text().contains(saved().find(cloud).name()), bench.hud.question.text());
        bench.click("confirm.yes");
        assertNull(saved().find(snail));
        assertEquals("", saved().find(cloud).behaviour().actions().target());
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(snail, saved().find(cloud).behaviour().actions().target());
    }

    @Test
    void rewordingATalkerKeepsItsOtherSettings() {
        withSprites("crate");
        var actions = CreationBehaviour.Actions.NONE.set(CreationBehaviour.Option.COLOR, 2);
        bench.session().behaviour(new CreationBehaviour.Talker("Hi", true).withActions(actions));
        bench.hud.editMessage();
        bench.tick();
        bench.type(" there");
        bench.key(GLFW_KEY_ENTER);
        assertEquals(new CreationBehaviour.Talker("Hi there", true, actions), saved().creations().getFirst().behaviour());
    }

    @Test
    void rarerSettingsHideBehindOneButtonUnlessTheyAreInUse() {
        withSprites("crate");
        bench.click("tab.behaviour");
        assertNull(bench.hud.ui().find("setting.1"));
        bench.click("panel.more");
        bench.click("setting.1>");
        assertEquals(1, saved().creations().getFirst().behaviour().actions().get(CreationBehaviour.Option.GATE));
        bench.hud.moreSettings = false;
        bench.tick();
        assertNotNull(bench.hud.ui().find("setting.1"), "a block that is only there sometimes says so");
        assertNull(bench.hud.ui().find("panel.more"));
    }

    @Test
    void aSoundIsHeardBeforeItIsTaken() {
        withSprites("frog");
        bench.click("tab.behaviour");
        var sounds = bench.hud.ui().widgets.stream().filter(widget -> widget.id.equals("setting.2")).toList();
        assertEquals(1, sounds.size(), "a spring has a direction, a power and a sound");
        bench.click("setting.2");
        assertEquals(Page.SOUND, bench.hud.page);
        var before = saved();
        var tones = new ArrayList<com.openggf.game.MenuFeedback.Cue>();
        com.openggf.game.MenuFeedback.withSink(tones::add, () -> bench.click("sound.SPLASH"));
        bench.click("sound.USUAL");
        bench.click("sound.BUMPER");
        assertEquals(List.of("Splash", "The usual sound", "Bumper"), bench.heard);
        assertEquals(List.of(), tones, "the menu does not sound over it");
        assertEquals(before, saved());
        bench.key(GLFW_KEY_ESCAPE);
        assertEquals(before, saved(), "listening changes nothing");

        // The same with a pad: one row down from the first pair, listen, and down to the button.
        bench.hud.ui().focus = "setting.2";
        bench.pad(BUTTON_A);
        assertEquals("sound.USUAL", bench.hud.ui().focus);
        bench.pad(BUTTON_DPAD_DOWN);
        bench.pad(BUTTON_A);
        for (int i = 0; i < 20 && !"sound.take".equals(bench.hud.ui().focus); i++) bench.pad(BUTTON_DPAD_DOWN);
        bench.pad(BUTTON_A);
        assertEquals(Page.STUDIO, bench.hud.page);
        assertEquals(List.of("Jump"), bench.heard.subList(3, 4));
        assertEquals(CreationSound.JUMP, CreationSounds.chosen(saved().creations().getFirst().behaviour(), CreationBehaviour.Option.SOUND));
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(before, saved(), "one step");
    }

    /** A sprite that is quiet by nature says so, instead of offering a usual sound nobody can hear. */
    @Test
    void aQuietSpriteOffersNoSoundOnce() {
        var talker = new CreationBehaviour.Talker("Hi", false);
        var names = SpriteStudioBehaviours.sounds(talker, CreationBehaviour.Option.SOUND).stream()
                .map(sound -> SpriteStudioText.sound(talker, CreationBehaviour.Option.SOUND, sound)).toList();
        assertEquals("No sound", names.getFirst());
        assertEquals(names.size(), new HashSet<>(names).size(), names.toString());
    }

    @Test
    void undoNeverTakesAPlacedSpriteAwayWithoutAsking() {
        withSprites("crate");
        String id = bench.session().creation().id();
        stand(40);
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(Page.CONFIRM, bench.hud.page, "one step back is before the crate was made");
        bench.click("confirm.no");
        assertEquals(1, bench.document.placedCreations(id));
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        bench.click("confirm.yes");
        assertTrue(saved().creations().isEmpty());
        assertEquals(0, bench.document.placedCreations(id));
        bench.key(GLFW_KEY_Y, GLFW_KEY_LEFT_CONTROL);
        assertEquals(1, bench.document.placedCreations(id));
    }

    @Test
    void spritesThatArriveFromOutsideAreOneMoreUndoStep() throws Exception {
        withSprites("crate");
        bench.stroke(LEFT, 0, 0);
        var drawn = saved();
        bench.document.setCreations(com.openggf.editor.share.SpriteFile.mergeInto(drawn, SpriteStudioStarters.library()).library());
        bench.tick();
        assertNotEquals(drawn, bench.session().library(), "the studio shows them at once");
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(drawn, saved());
        assertTrue(bench.session().canUndo(), "the drawing from before is still in the history");
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertNotEquals(drawn, saved());
    }

    @Test
    void aDroppedPictureIsShownFirstAndBecomesASprite(@TempDir Path folder) throws Exception {
        withSprites("crate");
        int[] pixels = new int[24 * 16];
        Arrays.fill(pixels, 0xFFFFFFFF);
        for (int y = 4; y < 14; y++) for (int x = 5; x < 20; x++) pixels[y * 24 + x] = 0xFFCC2200;
        Path file = folder.resolve("Red_Hat.png");
        Files.write(file, PngCodec.encode(new PixelImage(24, 16, pixels)));
        assertTrue(bench.workspace.drop(List.of(file)));
        bench.tick();
        assertEquals(Page.IMPORT, bench.hud.page);
        assertEquals(1, saved().creations().size(), "looking at it changes nothing");
        bench.click("import.add");
        assertEquals(Page.STUDIO, bench.hud.page);
        var hat = bench.session().creation();
        assertEquals("Red Hat", hat.name());
        assertEquals(List.of(16, 16), List.of(hat.width(), hat.height()), "the white around it is cleared and trimmed");
        assertEquals(2, saved().creations().size());
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(1, saved().creations().size());

        Files.writeString(folder.resolve("broken.png"), "not a picture");
        assertTrue(bench.workspace.drop(List.of(folder.resolve("broken.png"))));
        bench.tick();
        assertEquals(Page.STUDIO, bench.hud.page);
        assertFalse(bench.hud.toast().isEmpty(), "a file that is no picture is refused in words");
        assertFalse(bench.workspace.drop(List.of(folder.resolve("song.ogg"))), "other files are not for the studio");
    }

    @Test
    void draggingAFrameAlongTheStripIsOneUndoStep() {
        withSprites("snail");
        var before = saved();
        var picture = bench.session().creation().frames().getFirst();
        var from = bench.hud.ui().find("film.0").rect;
        var to = bench.hud.ui().find("film.3").rect;
        bench.point(from.x() + from.w() / 2, from.y() + 8);
        bench.mouse(LEFT, true);
        for (int i = 1; i <= 6; i++) bench.point(from.x() + from.w() / 2 + (to.x() - from.x()) * i / 6, from.y() + 8);
        bench.mouse(LEFT, false);
        assertEquals(3, bench.session().frame());
        assertSame(picture, saved().creations().getFirst().frames().get(3));
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(before, saved());
    }

    @Test
    void aColourSliderDragIsOneUndoStep() {
        withSprites("snail");
        var before = saved();
        bench.click("panel.color.4");
        bench.click("tab.colors");
        var bar = bench.hud.ui().find("panel.channel.2").rect;
        bench.point(bar.x() + 2, bar.y() + bar.h() - 4);
        bench.mouse(LEFT, true);
        for (int i = 1; i < 8; i++) bench.point(bar.x() + bar.w() * i / 8, bar.y() + bar.h() - 4);
        assertEquals(before, saved(), "the project hears about it once, at the end");
        bench.mouse(LEFT, false);
        assertNotEquals(before, saved());
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(before, saved());
    }

    @Test
    void renamingTakesTypedTextAndDeletingCanBeTakenBack() {
        withSprites("crate", "gem");
        bench.key(GLFW_KEY_R, GLFW_KEY_LEFT_CONTROL);
        for (int i = 0; i < 20; i++) bench.key(GLFW_KEY_BACKSPACE);
        bench.key(GLFW_KEY_ENTER);
        assertFalse(bench.session().creation().name().isBlank(), "a sprite always has a name");
        bench.type("Big gem");
        bench.key(GLFW_KEY_ENTER);
        assertEquals("Big gem", bench.session().creation().name());
        assertEquals(Tool.PENCIL, bench.session().tool(), "typing must not reach the tools");

        bench.key(GLFW_KEY_DELETE, GLFW_KEY_LEFT_CONTROL);
        assertEquals(1, saved().creations().size());
        assertEquals(Page.GALLERY, bench.hud.page);
        assertTrue(bench.hud.toast().contains("Big gem"));
        bench.pad(BUTTON_X);
        assertEquals(2, saved().creations().size());
        assertEquals("Big gem", bench.session().creation().name());
    }

    @Test
    void theWheelZoomsAroundThePointer() {
        withSprites("frog");
        bench.pointAt(6, 7);
        double size = bench.hud.view.x(1) - bench.hud.view.x(0);
        bench.wheel(2);
        assertTrue(bench.hud.view.x(1) - bench.hud.view.x(0) > size);
        bench.tick();
        assertEquals(6, bench.hud.cellX);
        assertEquals(7, bench.hud.cellY);
        double x = bench.hud.view.x(0);
        bench.mouse(GLFW_MOUSE_BUTTON_MIDDLE, true);
        bench.point(300, 200);
        bench.point(330, 200);
        bench.mouse(GLFW_MOUSE_BUTTON_MIDDLE, false);
        assertNotEquals(x, bench.hud.view.x(0));
        assertFalse(bench.session().canRedo());
    }

    @Test
    void everyToolAnswersToTheKeyItShowsAndNoTwoCommandsShareOne() {
        withSprites("snail");
        var taken = new HashSet<List<Integer>>();
        for (var command : bench.hud.commands()) {
            assertTrue(taken.add(List.of(command.code(), command.mods())), command.id() + " shares its key " + command.key());
            assertFalse(command.key().matches("F\\d+"), "F keys belong to the engine");
            if (!command.id().startsWith("tool.")) continue;
            bench.key(command.code());
            assertTrue(command.on().getAsBoolean(), command.key() + " chooses " + command.id());
            assertEquals(command.key(), bench.hud.ui().find(command.id()).key, "the tooltip shows the same key");
        }
    }

    @Test
    void sayingTheSameThingAgainKeepsEveryOtherSetting() {
        withSprites("robot");
        var talker = assertInstanceOf(CreationBehaviour.Talker.class, bench.session().creation().behaviour());
        var set = new CreationBehaviour.Talker(talker.message(), true).withActions(CreationBehaviour.Actions.NONE.set(CreationBehaviour.Option.GATE, 2));
        bench.session().behaviour(set);
        bench.click("tab.behaviour");
        bench.hud.editMessage();
        bench.tick();
        bench.key(GLFW_KEY_ENTER);
        assertEquals(set, bench.session().creation().behaviour());
        bench.hud.editMessage();
        bench.tick();
        bench.type("!");
        bench.key(GLFW_KEY_ENTER);
        assertEquals(new CreationBehaviour.Talker(talker.message() + "!", true).withActions(set.actions()), bench.session().creation().behaviour());
    }

    @Test
    void escapeOrEastGivesUpWhatAHeldButtonIsDoing() {
        withSprites("crate");
        var before = saved();
        for (Tool tool : List.of(Tool.PENCIL, Tool.FILL, Tool.RECTANGLE, Tool.MOVE, Tool.HITBOX)) {
            bench.hud.tool(tool);
            bench.session().color(2);
            bench.pointAt(2, 2);
            bench.mouse(LEFT, true);
            bench.pointAt(9, 5);
            bench.key(GLFW_KEY_ESCAPE);
            bench.pointAt(12, 12);
            bench.mouse(LEFT, false);
            assertEquals(before, saved(), "the mouse with " + tool);
            assertFalse(bench.session().floating());

            bench.input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
            bench.tick();
            bench.key(GLFW_KEY_RIGHT);
            bench.key(GLFW_KEY_ESCAPE);
            bench.key(GLFW_KEY_RIGHT);
            bench.input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
            bench.tick();
            assertEquals(before, saved(), "Enter with " + tool);

            bench.buttons[BUTTON_A] = true;
            bench.tick();
            bench.pad(BUTTON_DPAD_RIGHT);
            bench.pad(BUTTON_B);
            bench.pad(BUTTON_DPAD_RIGHT);
            bench.buttons[BUTTON_A] = false;
            bench.tick();
            assertEquals(before, saved(), "the pad with " + tool);
            assertEquals(Page.STUDIO, bench.hud.page, "it only gave up the stroke");
            bench.session().deselect();
        }
        bench.click("tab.colors");
        bench.click("panel.color.4");
        var bar = bench.hud.ui().find("panel.channel.2").rect;
        bench.point(bar.x() + 2, bar.y() + bar.h() - 4);
        bench.mouse(LEFT, true);
        bench.point(bar.x() + bar.w() / 2, bar.y() + bar.h() - 4);
        assertNotEquals(before, bench.session().shown());
        bench.key(GLFW_KEY_ESCAPE);
        bench.point(bar.x() + bar.w() - 2, bar.y() + bar.h() - 4);
        bench.mouse(LEFT, false);
        assertEquals(before, saved());
        assertEquals(before, bench.session().shown());
        assertEquals(Tab.COLORS, bench.hud.tab);
    }

    @Test
    void shortcutsLeaveAPictureAloneThatIsOutOfSight() {
        withSprites("snail");
        bench.key(GLFW_KEY_C, GLFW_KEY_LEFT_CONTROL);
        bench.click("tab.behaviour");
        var before = saved();
        var tool = bench.session().tool();
        int color = bench.session().color(), frame = bench.session().frame(), tried = 0;
        for (var command : bench.hud.commands()) {
            if (command.group() == SpriteStudioCommands.Group.SPRITE || command.group() == SpriteStudioCommands.Group.VIEW
                    || command.id().equals("edit.undo") || command.id().equals("edit.redo")) continue;
            bench.hud.say("");
            var held = new ArrayList<Integer>();
            if ((command.mods() & SpriteStudioCommands.CTRL) != 0) held.add(GLFW_KEY_LEFT_CONTROL);
            if ((command.mods() & SpriteStudioCommands.SHIFT) != 0) held.add(GLFW_KEY_LEFT_SHIFT);
            bench.key(command.code(), held.stream().mapToInt(Integer::intValue).toArray());
            assertEquals(UiMessages.text("editor.sprite_studio.toast.no_picture"), bench.hud.toast(), command.id());
            tried++;
        }
        assertTrue(tried > 25);
        bench.key(GLFW_KEY_7);
        bench.axes[AXIS_RIGHT_TRIGGER] = 1;
        bench.tick();
        bench.axes[AXIS_RIGHT_TRIGGER] = -1;
        bench.tick();
        assertEquals(before, saved());
        assertEquals(before, bench.session().shown());
        assertEquals(tool, bench.session().tool());
        assertEquals(color, bench.session().color());
        assertEquals(frame, bench.session().frame());
        assertEquals(Tab.BEHAVIOUR, bench.hud.tab);
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertNotEquals(before, saved(), "undo still works everywhere");
    }

    @Test
    void sharedColoursAskOnceWhichSpritesAreMeant() {
        withSprites("crate");
        String first = bench.session().creation().id();
        bench.session().duplicate("Second");
        bench.click("tab.colors");
        bench.click("panel.color.4");
        var before = saved();
        int[] old = bench.session().colors();

        // Even when the drag begins on the level the colour has already.
        var bar = bench.hud.ui().find("panel.channel.1").rect;
        int level = com.openggf.editor.sprite.SpriteStudioPalettes.level(old[4], 1);
        bench.point(bar.x() + bar.w() * (level + .5) / 8, bar.y() + bar.h() / 2);
        bench.mouse(LEFT, true);
        assertEquals(Page.STUDIO, bench.hud.page);
        bench.point(bar.x() + bar.w() * ((level + 3) % 8 + .5) / 8, bar.y() + bar.h() / 2);
        bench.point(bar.x() + bar.w() * ((level + 4) % 8 + .5) / 8, bar.y() + bar.h() / 2);
        bench.mouse(LEFT, false);
        assertEquals(Page.CONFIRM, bench.hud.page);
        assertEquals("confirm.no", bench.hud.ui().focus, "only this sprite is the answer that is ready");
        bench.key(GLFW_KEY_ESCAPE);
        assertEquals(before, saved(), "leaving the question changes nothing");
        bench.click("panel.channel.1");
        bench.key(GLFW_KEY_ENTER);
        assertEquals(Page.STUDIO, bench.hud.page);
        assertFalse(Arrays.equals(old, bench.session().colors()));
        assertEquals(2, saved().palettes().size());
        assertNotEquals(saved().find(first).palette(), bench.session().creation().palette());
        assertEquals(List.of(), bench.session().sharers());
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(before, saved(), "the answer and the colour are one step");

        bench.click("panel.channel.1");
        bench.click("confirm.yes");
        assertEquals(1, saved().palettes().size());
        int[] both = bench.session().colors();
        assertFalse(Arrays.equals(old, both));
        var red = bench.hud.ui().find("panel.channel.0").rect;
        level = com.openggf.editor.sprite.SpriteStudioPalettes.level(both[4], 0);
        bench.point(red.x() + red.w() * ((level + 3) % 8 + .5) / 8, red.y() + red.h() / 2);
        bench.mouse(LEFT, true);
        bench.mouse(LEFT, false);
        assertEquals(Page.STUDIO, bench.hud.page, "it asks once");
        assertFalse(Arrays.equals(both, bench.session().colors()));
    }

    @Test
    void theOnlyStepOfAnAnimationStaysAndSaysSo() {
        withSprites("crate");
        bench.click("tab.animate");
        while (bench.session().animation().steps().size() > 1) bench.click("step.remove");
        var before = saved();
        bench.click("step.remove");
        assertEquals(before, saved());
        assertEquals(UiMessages.text("editor.sprite_studio.refusal.last_step"), bench.hud.toast());
    }

    /** Whatever else has to go in a small window, the way back is always there to read. */
    @Test
    void everyPageOfASmallWindowShowsTheWayBack() {
        var small = new SpriteStudioBench(null, 320, 224);
        check(small, "offer");
        small = new SpriteStudioBench(SpriteStudioProjects.open(), 320, 224);
        for (String id : List.of("snail", "robot")) SpriteStudioStarters.create(small.session(), SpriteStudioStarters.library().find(id));
        for (Tab tab : Tab.values()) {
            small.hud.open(Page.STUDIO);
            small.hud.tab(tab);
            check(small, "tab " + tab);
        }
        for (Page page : List.of(Page.GALLERY, Page.NEW, Page.SIZE, Page.PALETTES, Page.HELP, Page.MENU, Page.WHEEL, Page.SOUND)) {
            small.hud.moment = CreationBehaviour.Option.BEATEN_SOUND;
            small.hud.heard = CreationSound.USUAL;
            small.hud.open(Page.STUDIO);
            small.hud.tab(Tab.DRAW);
            small.hud.open(page);
            check(small, "page " + page);
        }
        small.hud.open(Page.STUDIO);
        small.hud.delete();
        check(small, "after deleting");
    }

    private static void check(SpriteStudioBench small, String where) {
        for (int device : new int[] {0, 1}) {
            Page page = small.hud.page;
            if (device == 0) small.key(GLFW_KEY_LEFT_ALT);
            else {
                small.axes[AXIS_LEFT_X] = 1;
                small.tick();
                small.axes[AXIS_LEFT_X] = 0;
                small.tick();
            }
            assertEquals(page, small.hud.page);
            assertEquals(device == 1, small.hud.controller(), where);
            var prompts = small.hud.prompts(320);
            assertTrue(prompts.stream().anyMatch(prompt -> prompt.glyph() == EditorHud.Glyph.EAST && (prompt.key().equals("Esc") || prompt.key().equals("Enter"))),
                    where + " shows " + prompts);
            assertTrue(EditorHudPainter.promptFit(prompts, small.hud.controller(), 320).total() <= 320 - 12, where + " has room for " + prompts);
        }
    }

    @Test
    void shortcutsAreWhereTheirLettersArePrinted() {
        String us = "ABCDEFGHIJKLMNOPQRSTUVWXYZ,.-=[]/;'\\`";
        var french = keyboard(us, "qbcdefghijkl,noparstuvzxyw;:)=^$!mù*²");
        var german = keyboard(us, "abcdefghijklmnopqrstuvwxzy,.ß´ü+-öä#^");
        for (var keyboard : List.of(french, german)) {
            var there = new SpriteStudioBench(SpriteStudioProjects.open(), 1280, 720, keyboard::get);
            SpriteStudioStarters.create(there.session(), SpriteStudioStarters.library().find("snail"));
            there.hud.open(Page.STUDIO);
            there.tick();
            var taken = new HashSet<List<Integer>>();
            for (var command : there.hud.commands()) {
                assertTrue(taken.add(List.of(command.code(), command.mods())), command.id() + " shares its key " + command.key());
                String shown = command.key().substring(command.key().lastIndexOf('+') + 1);
                String types = keyboard.get(command.code());
                if (shown.length() == 1 && types != null) assertTrue(types.equalsIgnoreCase(shown) || shown.equals("?"),
                        command.id() + " shows " + command.key() + " but is where " + types + " is printed");
            }
        }
        // Q and A, W and Z, and M beside L.
        var paris = new SpriteStudioBench(SpriteStudioProjects.open(), 1280, 720, french::get);
        SpriteStudioStarters.create(paris.session(), SpriteStudioStarters.library().find("snail"));
        paris.hud.open(Page.STUDIO);
        paris.key(GLFW_KEY_SEMICOLON);
        assertEquals(Tool.SELECT, paris.session().tool());
        int color = paris.session().color();
        paris.key(GLFW_KEY_Z);
        assertEquals(color + 1, paris.session().color(), "the key with W on it");
        paris.key(GLFW_KEY_A);
        assertEquals(color, paris.session().color(), "the key with Q on it");
        paris.key(GLFW_KEY_Q, GLFW_KEY_LEFT_CONTROL);
        assertNotNull(paris.session().carriedArea(), "Ctrl and the key with A on it");
        assertEquals("^", paris.hud.command("option.brush_less").key(), "a bracket needs AltGr there, so its key says what is on it");

        // Undo and redo change places on a German keyboard.
        var berlin = new SpriteStudioBench(SpriteStudioProjects.open(), 1280, 720, german::get);
        SpriteStudioStarters.create(berlin.session(), SpriteStudioStarters.library().find("snail"));
        berlin.hud.open(Page.STUDIO);
        berlin.tick();
        berlin.session().rename("Schnecke");
        berlin.key(GLFW_KEY_Y, GLFW_KEY_LEFT_CONTROL);
        assertNotEquals("Schnecke", berlin.session().creation().name());
        berlin.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals("Schnecke", berlin.session().creation().name());
    }

    private static Map<Integer, String> keyboard(String us, String types) {
        var keys = new HashMap<Integer, String>();
        // Letters and signs have the number of the character a US keyboard has there.
        for (int i = 0; i < us.length(); i++) keys.put((int) us.charAt(i), types.substring(i, i + 1));
        return keys;
    }

    @Test
    void anotherLevelSizeKeepsTheHistoryAndAnotherProjectStartsAfresh() {
        withSprites("gem", "snail");
        String snail = bench.session().creation().name();
        bench.session().rename("Slow");
        bench.document = SpriteStudioProjects.resized(bench.document, 6, 4);
        assertTrue(bench.session().canUndo());
        bench.workspace.undo();
        assertEquals(snail, saved().creations().getLast().name(), "the step reaches the project as it is now");
        bench.workspace.redo();
        assertEquals("Slow", saved().creations().getLast().name());
        bench.document = SpriteStudioProjects.open();
        assertFalse(bench.session().canUndo());
        assertTrue(saved().creations().isEmpty());
    }

    @Test
    void listsFollowTheLanguage() {
        try {
            UiMessages.selectLanguage("de");
            withSprites("gem");
            String gem = bench.session().creation().id();
            for (int i = 0; i < 5; i++) {
                withSprites("snail");
                bench.session().behaviour(bench.session().creation().behaviour().withActions(new CreationBehaviour.Actions(
                        Map.of(CreationBehaviour.Option.ATTACK, 1), gem, "")));
                bench.session().rename("S" + i);
            }
            bench.workspace.open(gem);
            bench.hud.delete();
            assertTrue(bench.hud.question.text().contains("S0, S1, S2 und "), bench.hud.question.text());
        } finally { UiMessages.selectLanguage("en"); }
    }
}
