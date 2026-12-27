package com.openggf.editor.hud;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.sprite.SpriteStudioBehaviours.Choice;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.i18n.DraftTranslations;
import com.openggf.i18n.UiLocaleState;
import com.openggf.level.AbstractLevel;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.lwjgl.BufferUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Pictures of every Sprite Studio page for a person to look at, at the three window classes and in
 * a long and a right-to-left language. Run by name with {@code -Dtest=SpriteStudioSurvey}; pictures
 * go to {@code -Dopenggf.survey.dir} (default target/sprite-studio-survey). Draft wording for a
 * language comes from {@code <-Dopenggf.survey.drafts>/<language>.json}, other languages from
 * {@code -Dopenggf.survey.languages}. Fails when any interface
 * text had to be cut.
 */
class SpriteStudioSurvey {
    private static final List<String> LANGUAGES = List.of(System.getProperty("openggf.survey.languages", "en,de,ar,ja").split(","));
    private static final int[][] WINDOWS = {{320, 224}, {1280, 720}, {1920, 1080}};
    private final Path target = Path.of(System.getProperty("openggf.survey.dir", "target/sprite-studio-survey"));
    private final java.util.List<String> cut = new java.util.ArrayList<>();

    @Test
    void everyPageInEveryWindowAndLanguage() throws Exception {
        Files.createDirectories(target);
        var before = UiLocaleState.capture();
        String drafts = System.getProperty("openggf.survey.drafts", "");
        try (var context = PresentationOffscreenTestContext.openConfigured(1920, 1080, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var canvas = new EditorHudCanvas()) {
            canvas.init();
            for (String language : LANGUAGES) {
                before.restore();
                DraftTranslations.select(language, drafts.isEmpty() ? null : Path.of(drafts, language + ".json"));
                for (int[] window : WINDOWS) if (wanted(language + window[0])) pages(canvas, language, window[0], window[1]);
            }
            if (wanted("bars")) bars(canvas, before);
        } finally { before.restore(); }
        assertEquals(List.of(), cut, "interface text was cut");
    }

    /** The pages that redraw the game's own Sonic and monitors, with the pictures of a real game. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void looksInEveryWindowAndLanguage(GameId game) throws Exception {
        inGame(game, "looks", (canvas, prefix, window) -> {
            var document = SpriteStudioProjects.open(game);
            LevelObjectArt.inherit(document.level(), (AbstractLevel) GameServices.level().getCurrentLevel());
            var bench = new SpriteStudioBench(document, window[0], window[1]);
            bench.stockObjects = new EditorStockObjectPalette(GameServices.level().getGameModule().createObjectRegistry());
            looks(canvas, prefix, bench);
        });
    }

    /** The page that paints the ground, on the first level of each game. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void groundInEveryWindowAndLanguage(GameId game) throws Exception {
        inGame(game, "ground", (canvas, prefix, window) -> {
            var bench = new SpriteStudioBench(SpriteStudioProjects.copy(game, GameServices.level().getCurrentLevel()), window[0], window[1]);
            var player = GameServices.camera().getFocusedSprite();
            ground(canvas, prefix, bench, player.getCentreX() + 60, player.getCentreY() + 20);
        });
    }

    private interface Pages { void draw(EditorHudCanvas canvas, String prefix, int[] window) throws Exception; }

    private void inGame(GameId game, String kind, Pages pages) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + game + " ROM");
        Files.createDirectories(target);
        String drafts = System.getProperty("openggf.survey.drafts", "");
        if (!LANGUAGES.stream().flatMap(language -> java.util.Arrays.stream(WINDOWS).map(window -> prefix(kind, game, language, window))).anyMatch(SpriteStudioSurvey::wanted)) return;
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
        var before = UiLocaleState.capture();
        try (var session = new GameplayCaptureSession(settings)) {
            // Green Hill has loops, which a project cannot copy.
            session.boot(rom.toPath(), game == GameId.S1 ? 1 : 0, 0, settings);
            session.step(new Bk2FrameInput(0, 0, 0, false, ""));
            // The game has a small window of its own; the pages are drawn beside it.
            int page = glGenFramebuffers(), pixels = glGenRenderbuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, page);
            glBindRenderbuffer(GL_RENDERBUFFER, pixels);
            glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, 1920, 1080);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, pixels);
            try (var canvas = new EditorHudCanvas()) {
                canvas.init();
                for (String language : LANGUAGES) {
                    before.restore();
                    DraftTranslations.select(language, drafts.isEmpty() ? null : Path.of(drafts, language + ".json"));
                    for (int[] window : WINDOWS) {
                        String prefix = prefix(kind, game, language, window);
                        if (wanted(prefix)) pages.draw(canvas, prefix, window);
                    }
                }
            } finally {
                glBindFramebuffer(GL_FRAMEBUFFER, 0);
                glDeleteFramebuffers(page);
                glDeleteRenderbuffers(pixels);
            }
        } finally { before.restore(); }
        assertEquals(List.of(), cut, "interface text was cut");
    }

    /** Whether the pictures asked for include these; the choice is a regular expression. */
    private static boolean wanted(String pictures) { return pictures.matches(".*(" + System.getProperty("openggf.survey.only", "") + ").*"); }

    private static String prefix(String kind, GameId game, String language, int[] window) {
        return kind + "-" + game.name().toLowerCase(java.util.Locale.ROOT) + "-" + language + "-" + window[0] + "-";
    }

    private void ground(EditorHudCanvas canvas, String prefix, SpriteStudioBench bench, int x, int y) throws Exception {
        var ground = new com.openggf.editor.ground.GroundSession[1];
        shot(canvas, prefix + "picture", bench, b -> {
            b.workspace.paintGround(x, y, 0);
            b.ticks(2);
            ground[0] = b.workspace.ground();
            b.point(b.layout.width() / 2.0, b.layout.height() / 2.0);
            b.ticks(2);
        });
        shot(canvas, prefix + "painted", bench, b -> {
            int cx = b.hud.cellX, cy = b.hud.cellY;
            b.hud.view.zoom(2);
            ground[0].brush(3);
            b.stroke(GLFW_MOUSE_BUTTON_LEFT, cx - 12, cy, cx, cy - 6, cx + 14, cy + 4);
            b.ticks(2);
        });
        shot(canvas, prefix + "everywhere", bench, b -> {
            b.click("panel.everywhere");
            b.hud.view.fit();
            b.point(b.layout.width() / 2.0, b.layout.height() * .62);
            b.ticks(2);
        });
        shot(canvas, prefix + "marked", bench, b -> {
            b.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
            b.click("panel.here");
            b.click("tool.select");
            b.point(b.layout.width() / 2.0, b.layout.height() * .5);
            int cx = b.hud.cellX, cy = b.hud.cellY;
            b.stroke(GLFW_MOUSE_BUTTON_LEFT, cx - 20, cy - 12, cx + 20, cy + 16);
            b.ticks(2);
        });
        shot(canvas, prefix + "pasted", bench, b -> {
            b.click("edit.copy");
            b.point(b.layout.width() * .55, b.layout.height() * .35);
            b.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
            b.ticks(2);
        });
        shot(canvas, prefix + "shape", bench, b -> {
            b.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
            b.click("ground.shape");
            b.point(b.layout.width() / 2.0, b.layout.height() * .4);
            b.ticks(70);
        });
        shot(canvas, prefix + "piece", bench, b -> {
            b.stroke(GLFW_MOUSE_BUTTON_LEFT, b.hud.cellX, b.hud.cellY);
            b.click("piece.HALF_PIPE");
            b.point(b.layout.width() * .62, b.layout.height() * .4);
            b.ticks(60);
        });
        int[] moving = SpriteStudioProjects.movingPlace(bench.document);
        if (moving != null) {
            shot(canvas, prefix + "moving", bench, b -> {
                b.workspace.paintGround(moving[0], moving[1], 0);
                b.ticks(2);
                b.click("ground.picture");
                b.hud.view.fit();
                b.pointAt(moving[0] - b.workspace.ground().originX(), moving[1] - b.workspace.ground().originY());
                b.ticks(2);
            });
            shot(canvas, prefix + "moving-everywhere", bench, b -> {
                b.click("panel.everywhere");
                b.pointAt(moving[0] - b.workspace.ground().originX(), moving[1] - b.workspace.ground().originY());
                b.mouse(GLFW_MOUSE_BUTTON_LEFT, true);
                b.mouse(GLFW_MOUSE_BUTTON_LEFT, false);
                b.ticks(4);
            });
            bench.click("panel.here");
        }
        shot(canvas, prefix + "menu", bench, b -> b.click("top.menu"));
        shot(canvas, prefix + "help", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.key(GLFW_KEY_SLASH, GLFW_KEY_LEFT_SHIFT); });
        shot(canvas, prefix + "pad", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.pad(com.openggf.control.PhysicalGamepad.BUTTON_DPAD_RIGHT); });
        shot(canvas, prefix + "offer", new SpriteStudioBench(null, bench.layout.width() * bench.layout.uiScale(), bench.layout.height() * bench.layout.uiScale()), b -> { b.workspace.paintGround(x, y, 0); b.ticks(3); });
        bench.hud.close();
    }

    private void looks(EditorHudCanvas canvas, String prefix, SpriteStudioBench bench) throws Exception {
        shot(canvas, prefix + "list", bench, b -> { b.key(GLFW_KEY_L, GLFW_KEY_LEFT_CONTROL); b.ticks(b.workspace.lookables().size() + 2); });
        shot(canvas, prefix + "sonic", bench, b -> { b.click("subject.playable:sonic"); b.ticks(20); });
        shot(canvas, prefix + "draw", bench, b -> {
            b.click("gallery.draw");
            b.ticks(3);
            b.session().color(8);
            for (int y = 12; y < 14; y++) b.stroke(GLFW_MOUSE_BUTTON_LEFT, 14, y, 34, y);
        });
        shot(canvas, prefix + "restored", bench, b -> { b.key(GLFW_KEY_A, GLFW_KEY_LEFT_SHIFT); b.tick(); });
        shot(canvas, prefix + "colours", bench, b -> {
            b.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
            b.click("tab.colors");
            for (int color = 1; color < 8; color++) {
                int word = b.session().colors()[color], blue = word >> 9 & 7, red = word >> 1 & 7;
                if (blue > red + 1) b.session().editColor(color, blue << 5 | red << 1, "Green");
            }
            b.ticks(2);
        });
        shot(canvas, prefix + "menu", bench, b -> b.click("top.menu"));
        shot(canvas, prefix + "sonic-changed", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.hud.open(SpriteStudioHud.Page.GALLERY); b.ticks(20); });
        shot(canvas, prefix + "list-changed", bench, b -> { b.hud.open(SpriteStudioHud.Page.LOOKS); b.ticks(3); });
        bench.hud.close();
    }

    /** The level view's prompts, whose accented letters need capitals as good as the plain ones. */
    private void bars(EditorHudCanvas canvas, UiLocaleState before) throws Exception {
        canvas.begin(1280, 720, 2);
        canvas.rect(0, 0, 640, 360, 0x0A1020, 1);
        int y = 10;
        for (String language : List.of("en", "de", "pl", "fr", "es", "it", "ru", "ja", "ar", "tr", "capitals")) {
            before.restore();
            var prompts = new java.util.ArrayList<EditorHud.Prompt>();
            if (language.equals("capitals")) {
                for (String word : List.of("ÜBER UBER", "ÉTÉ ETE", "ŻÓŁĆ ZOLC", "AÇÃO ACAO", "СЪЁЙ СЪЕИ")) prompts.add(new EditorHud.Prompt(null, word.substring(0, word.indexOf(' ')), word));
            } else if (language.equals("tr")) {
                for (String word : List.of("İleri", "Işık", "Çiz", "Şekil", "Büyült", "ığüşöç İĞÜŞÖÇ")) prompts.add(new EditorHud.Prompt(null, "Esc", word));
            } else {
                com.openggf.i18n.UiMessages.selectLanguage(language);
                for (String key : List.of("place_19ykfb", "paint_19rpry", "pick_1hb9d", "library_ua1q57", "edit_block_14meqdz", "back_187if", "tools_1c7yd7"))
                    prompts.add(new EditorHud.Prompt(null, "Esc", com.openggf.i18n.UiMessages.text("editor.editor_hud." + key)));
            }
            EditorHudPainter.promptBar(canvas, new EditorHudLayout.Rect(0, y, 640, 14), prompts, false, null, 0);
            y += 30;
        }
        canvas.end();
        save("bars", 1280, 720);
    }

    private void pages(EditorHudCanvas canvas, String language, int width, int height) throws Exception {
        String prefix = language + "-" + width + "-";
        shot(canvas, prefix + "offer", new SpriteStudioBench(null, width, height), bench -> { });
        var bench = new SpriteStudioBench(SpriteStudioProjects.open(), width, height);
        shot(canvas, prefix + "new", bench, b -> b.ticks(80));
        for (CreationDefinition starter : SpriteStudioStarters.library().creations()) SpriteStudioStarters.create(bench.session(), starter);
        bench.session().open("snail");
        shot(canvas, prefix + "gallery", bench, b -> { b.hud.open(SpriteStudioHud.Page.GALLERY); b.ticks(40); });
        shot(canvas, prefix + "canvas", bench, b -> {
            b.hud.open(SpriteStudioHud.Page.STUDIO);
            b.session().color(4);
            b.tick();
            b.pointAt(9, 8);
            b.ticks(20);
        });
        shot(canvas, prefix + "canvas-tip", bench, b -> { var tool = b.hud.ui().find("tool.fill"); b.point(tool.rect.x() + 6, tool.rect.y() + 6); b.ticks(30); });
        shot(canvas, prefix + "animate", bench, b -> { b.click("tab.animate"); b.ticks(9); });
        shot(canvas, prefix + "colours", bench, b -> b.click("tab.colors"));
        shot(canvas, prefix + "palettes", bench, b -> { b.hud.open(SpriteStudioHud.Page.PALETTES); b.tick(); });
        shot(canvas, prefix + "behaviour", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.click("tab.behaviour"); b.ticks(45); });
        shot(canvas, prefix + "behaviour-lift", bench, b -> { b.session().open("lift"); b.ticks(30); });
        shot(canvas, prefix + "behaviour-talk", bench, b -> { b.session().open("robot"); b.ticks(80); });
        shot(canvas, prefix + "behaviour-spring", bench, b -> { b.session().open("frog"); b.ticks(20); });
        shot(canvas, prefix + "behaviour-switch", bench, b -> { b.session().open("crate"); b.hud.choose(Choice.SWITCH); b.ticks(1); b.hud.tick = 60; b.tick(); });
        shot(canvas, prefix + "behaviour-maker-empty", bench, b -> { b.hud.choose(Choice.MAKER); b.tick(); });
        shot(canvas, prefix + "behaviour-maker", bench, b -> { b.click("setting.1>"); b.click("setting.1>"); b.hud.tick = 230; b.tick(); });
        shot(canvas, prefix + "behaviour-boss", bench, b -> {
            b.session().open("ember");
            var boss = CreationBehaviour.Actions.NONE.set(CreationBehaviour.Option.BOSS, 1).set(CreationBehaviour.Option.ATTACK, 3);
            b.session().behaviour(b.session().creation().behaviour().withActions(boss));
            b.hud.moreSettings = true;
            b.tick();
            b.hud.tick = 145;
            b.hud.ui().scrollBy("settings", 90);
            b.ticks(2);
        });
        shot(canvas, prefix + "delete-used", bench, b -> { b.hud.moreSettings = false; b.session().open(b.session().library().find("crate").behaviour().actions().target()); b.tick(); b.hud.delete(); b.tick(); });
        shot(canvas, prefix + "sounds", bench, b -> {
            b.key(GLFW_KEY_ESCAPE);
            b.session().open("frog");
            b.hud.tab(SpriteStudioCommands.Tab.BEHAVIOUR);
            b.tick();
            b.hud.chooseSound(CreationBehaviour.Option.SOUND);
            b.hud.hear(com.openggf.level.objects.creation.CreationSound.SPLASH);
            b.tick();
        });
        shot(canvas, prefix + "size", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.session().open("robot"); b.hud.tab(SpriteStudioCommands.Tab.DRAW); b.hud.sizes(); b.hud.pages.sizeWidth = 48; b.hud.pages.sizeHeight = 24; b.tick(); });
        shot(canvas, prefix + "help", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.key(GLFW_KEY_SLASH, GLFW_KEY_LEFT_SHIFT); });
        shot(canvas, prefix + "menu", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.click("top.menu"); });
        shot(canvas, prefix + "hitbox", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.session().open("thornbloom"); b.session().tool(Tool.HITBOX); b.pointAt(4, 4); });
        shot(canvas, prefix + "floating", bench, b -> {
            b.session().open("gem");
            b.session().tool(Tool.SELECT);
            b.session().selectAll();
            b.session().copy();
            b.session().open("cloud");
            b.session().paste();
            b.session().mirror(com.openggf.editor.sprite.SpriteStudioSession.Mirror.HORIZONTAL);
            b.session().onion(true, true);
            b.tick();
        });
        shot(canvas, prefix + "pad", bench, b -> { b.session().open("frog"); b.session().tool(Tool.PENCIL); b.pad(com.openggf.control.PhysicalGamepad.BUTTON_DPAD_RIGHT); });
        shot(canvas, prefix + "wheel", bench, b -> b.pad(com.openggf.control.PhysicalGamepad.BUTTON_Y));
        shot(canvas, prefix + "pad-help", bench, b -> { b.pad(com.openggf.control.PhysicalGamepad.BUTTON_B); b.pad(com.openggf.control.PhysicalGamepad.BUTTON_BACK); });
        shot(canvas, prefix + "toast", bench, b -> { b.pad(com.openggf.control.PhysicalGamepad.BUTTON_B); b.hud.delete(); b.tick(); });
        shot(canvas, prefix + "rename", bench, b -> { b.hud.rename(); b.tick(); });
        bench.document.level().addObjectSpawn(new com.openggf.level.objects.ObjectSpawn(40, 64, 0, 0, 0, false, 64, 1, "openggf", "openggf:creation",
                new com.openggf.level.objects.authored.AuthoredObjectProperties.Creation(32, 24, "snail")));
        shot(canvas, prefix + "delete", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.session().open("snail"); b.tick(); b.hud.delete(); b.tick(); });
        shot(canvas, prefix + "import-picture", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.hud.open(drawing(false)); b.ticks(2); });
        shot(canvas, prefix + "import-sheet", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.hud.open(drawing(true)); b.ticks(2); });
        shot(canvas, prefix + "import-shared", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.hud.open(shared()); b.ticks(12); });
        shot(canvas, prefix + "save", bench, b -> { b.key(GLFW_KEY_ESCAPE); b.hud.save(com.openggf.editor.sprite.SpriteStudioFiles.Kind.SPRITE); b.tick(); });
        for (var made : new com.openggf.editor.project.EditorProjectWorkspace.Adoption[] {com.openggf.editor.project.EditorProjectWorkspace.Adoption.FRESH,
                com.openggf.editor.project.EditorProjectWorkspace.Adoption.TRIMMED}) {
            var fresh = new SpriteStudioBench(null, width, height);
            fresh.offered = SpriteStudioProjects.open();
            fresh.made = made;
            shot(canvas, prefix + "made-" + made.name().toLowerCase(java.util.Locale.ROOT), fresh, b -> { b.click("offer.project"); b.ticks(4); });
        }
        var two = new SpriteStudioBench(SpriteStudioProjects.open(), width, height);
        SpriteStudioStarters.create(two.session(), SpriteStudioStarters.library().find("crate"));
        for (int copies = 0; copies < 2; copies++) two.session().duplicate("Crate");
        shot(canvas, prefix + "shared-colours", two, b -> { b.hud.open(SpriteStudioHud.Page.STUDIO); b.click("tab.colors"); recolour(b); });
        for (int set = 1; two.session().canSeparate(); set++) {
            int word = set;
            two.session().changeSeparately("Set", () -> two.session().editColor(1, word << 5, "Set"));
            two.session().duplicate("Crate");
        }
        shot(canvas, prefix + "shared-colours-full", two, b -> { b.key(GLFW_KEY_ESCAPE); recolour(b); });
        shot(canvas, prefix + "closest-colours", two, b -> {
            b.key(GLFW_KEY_ESCAPE);
            int[] pink = new int[16];
            pink[1] = 0xEAE;
            byte[] art = new byte[64];
            java.util.Arrays.fill(art, (byte) 1);
            b.session().paste(new com.openggf.editor.sprite.SpriteStudioSession.Clip(4, 4, 8, 8, art, pink));
            b.tick();
        });
        two.hud.close();
        bench.hud.close();
    }

    /** Clicks a slider away from where it is. */
    private static void recolour(SpriteStudioBench bench) {
        bench.session().color(3);
        bench.tick();
        var bar = bench.hud.ui().find("panel.channel.1").rect;
        int level = com.openggf.editor.sprite.SpriteStudioPalettes.level(bench.session().colors()[3], 1);
        bench.point(bar.x() + bar.w() * ((level + 4) % 8 + .5) / 8, bar.y() + bar.h() / 2);
        bench.mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        bench.mouse(GLFW_MOUSE_BUTTON_LEFT, false);
    }

    /** A little balloon on white paper, enlarged four times, or three of them in a row. */
    private Path drawing(boolean sheet) {
        int each = 28, count = sheet ? 3 : 1, by = 4, w = each * count * by, h = each * by;
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int px = x / by, py = y / by, cx = px % each - 14, cy = py - 11 + px / each;
            boolean body = cx * cx + cy * cy <= 64, string = cx == 0 && cy > 8 && cy < 15;
            pixels[y * w + x] = body ? cx * cx + cy * cy > 46 ? 0xFF5A1030 : cx < -2 && cy < -2 ? 0xFFFFB0A0 : 0xFFE03050 : string ? 0xFF404050 : 0xFFFFFFFF;
        }
        try {
            Path file = target.resolve(sheet ? "Balloons.png" : "Red balloon.png");
            Files.write(file, com.openggf.platform.image.PngCodec.encode(new com.openggf.platform.image.PixelImage(w, h, pixels)));
            return file;
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    private Path shared() {
        var all = SpriteStudioStarters.library();
        try {
            Path file = target.resolve("shared" + com.openggf.editor.share.SpriteFile.EXTENSION);
            Files.deleteIfExists(file);
            com.openggf.editor.share.SpriteFile.write(file, new com.openggf.editor.share.SpriteFile("Mossy Mia", "Garden friends", new com.openggf.level.objects.creation.CreationLibrary(
                    all.palettes(), List.of(all.find("frog"), all.find("snail"), all.find("thornbloom"), all.find("gem"), all.find("lift")))));
            return file;
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    private void shot(EditorHudCanvas canvas, String name, SpriteStudioBench bench, Consumer<SpriteStudioBench> prepare) throws Exception {
        bench.hud.ui().strict = true;
        prepare.accept(bench);
        int width = bench.layout.width() * bench.layout.uiScale(), height = bench.layout.height() * bench.layout.uiScale();
        canvas.begin(width, height, bench.layout.uiScale());
        bench.hud.draw(canvas, bench.layout);
        canvas.end();
        for (String text : bench.hud.ui().cut) cut.add(name + ": " + text);
        save(name, width, height);
    }

    private void save(String name, int width, int height) throws Exception {
        var pixels = BufferUtils.createByteBuffer(width * height * 4);
        glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        var picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int at = ((height - 1 - y) * width + x) * 4;
            picture.setRGB(x, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255);
        }
        ImageIO.write(picture, "png", target.resolve(name + ".png").toFile());
    }
}
