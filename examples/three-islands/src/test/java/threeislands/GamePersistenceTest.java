package threeislands;

import static org.junit.jupiter.api.Assertions.*;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.*;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import threeislands.core.Progress;
import threeislands.core.SaveCodec;

/** Exercises the real game's save boundary without requiring ROM art. */
class GamePersistenceTest {
    @Test
    void corruptPrimaryRecoverySurvivesFailedPrimaryWrite() throws Exception {
        Storage storage = new Storage();
        String recovery = SaveCodec.encode(new Progress(73));
        storage.files.put(Game.SAVE, "damaged");
        storage.files.put(Game.BACKUP, recovery);
        Game game = game(storage);
        game.progress = game.readSave().orElseThrow();
        game.progress.addRings(10);
        storage.fail = Game.SAVE;
        game.save();
        assertEquals(recovery, storage.files.get(Game.BACKUP));
        assertEquals("damaged", storage.files.get(Game.SAVE));
        storage.fail = null;
        game.save();
        assertEquals(game.progress.rings(), SaveCodec.decode(storage.files.get(Game.SAVE)).rings());
    }

    @Test
    void failedBackupPreventsPrimaryReplacement() throws Exception {
        Storage storage = new Storage();
        String original = SaveCodec.encode(new Progress(19));
        storage.files.put(Game.SAVE, original);
        Game game = game(storage);
        game.progress = game.readSave().orElseThrow();
        game.progress.addRings(9);
        storage.fail = Game.BACKUP;
        game.save();
        assertEquals(original, storage.files.get(Game.SAVE));
        storage.fail = null;
        game.save();
        assertEquals(original, storage.files.get(Game.BACKUP));
        assertEquals(game.progress.rings(), SaveCodec.decode(storage.files.get(Game.SAVE)).rings());
    }

    @Test
    void rejectedPrimarySurvivesSaveAndDoesNotLoadOlderBackup() throws Exception {
        Storage storage = new Storage();
        String future = "three-islands-save 999\nrings=123\n";
        storage.files.put(Game.SAVE, future);
        storage.files.put(Game.BACKUP, SaveCodec.encode(new Progress(18)));
        Game game = game(storage);
        assertTrue(game.readSave().isEmpty());
        game.save();
        assertEquals(future, storage.files.get(Game.SAVE));
    }

    @Test
    void retryCannotAuthorizeReplacementDuringAnUnreadableCheckpoint() throws Exception {
        Storage storage = new Storage();
        String original = SaveCodec.encode(new Progress(73));
        storage.files.put(Game.SAVE, original);
        Game game = game(storage);
        game.progress = game.readSave().orElseThrow();
        var live = game.progress;
        game.swap(new threeislands.screen.GameOverScreen(game));
        storage.unreadable = true;
        for (int i = 0; i < 29; i++) game.update();
        storage.confirm = true;
        game.update();
        assertEquals(Game.SaveStatus.UNREADABLE, game.saveStatus());
        assertSame(live, game.progress);
        assertFalse(game.transitioning());
        assertFalse(game.save());
        storage.unreadable = false;
        assertTrue(game.readSave().isPresent());
        assertEquals(original, storage.files.get(Game.SAVE));
    }

    private static Game game(Storage storage) throws Exception {
        SceneArt art = (SceneArt) Proxy.newProxyInstance(SceneArt.class.getClassLoader(),
                new Class<?>[] {SceneArt.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "availableGames" -> List.of();
                    case "rom" -> null;
                    default -> throw new AssertionError(method.getName());
                });
        ModMessages messages = new ModMessages() {
            public String text(String id) { return id.equals("field.monitor_empty") ? "Translated ".repeat(40) : id; }
            public String text(String id, Map<String, ?> args) { return id; }
            public String languageTag() { return "en"; }
        };
        SceneContext context = (SceneContext) Proxy.newProxyInstance(SceneContext.class.getClassLoader(),
                new Class<?>[] {SceneContext.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "art" -> art;
                    case "storage" -> storage;
                    case "messages" -> messages;
                    case "mouse" -> SceneMouse.none();
                    case "input" -> LogicalInputSnapshot.neutral();
                    case "width" -> 400;
                    case "height" -> 224;
                    case "ownerModId" -> "three-islands";
                    case "audio" -> Proxy.newProxyInstance(SceneAudio.class.getClassLoader(),
                            new Class<?>[] {SceneAudio.class}, (receiver, call, parameters) -> null);
                    case "buttonPressed" -> storage.confirm;
                    case "keyPressed", "keyDown", "buttonDown", "buttonRepeated" -> false;
                    default -> throw new AssertionError(method.getName());
                });
        return new Game(context, GamePersistenceTest.class.getResourceAsStream("/text/font.txt").readAllBytes(),
                new byte[0]);
    }

    private static final class Storage implements SceneStorage {
        final Map<String, String> files = new HashMap<>();
        String fail;
        boolean unreadable, confirm;
        public Optional<String> read(String name) {
            return unreadable ? Optional.empty() : Optional.ofNullable(files.get(name));
        }
        public boolean write(String name, String text) {
            if (name.equals(fail)) return false;
            files.put(name, text);
            return true;
        }
        public boolean delete(String name) { return files.remove(name) != null; }
        public List<String> list() { return files.keySet().stream().sorted().toList(); }
        public Optional<byte[]> readBytes(String name) { return Optional.empty(); }
        public boolean writeBytes(String name, byte[] bytes) { throw new AssertionError(); }
    }

    @Test void aTurkishLocaleDoesNotChangeTheHeroInThePortrait() throws Exception {
        Game game = game(new Storage());
        game.progress = new Progress(1);
        var story = new threeislands.screen.StoryScreen(game, List.of(), null, () -> {});
        var draw = story.getClass().getDeclaredMethod("portrait", Game.class, SceneCanvas.class,
                String.class, int.class, int.class);
        draw.setAccessible(true);
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"));
            draw.invoke(story, game, null, "Sonic", 20, 20);
            draw.invoke(story, game, null, "Tails", 20, 20);
        } finally {
            Locale.setDefault(old);
        }
    }

    @Test void anEmptyChestStaysOnScreenForTheWholeTranslatedMessage() throws Exception {
        Game game = game(new Storage());
        game.progress = new Progress(1);
        var zone = threeislands.core.Zone.STAR_LIGHT;
        int[] pixels = new int[32 * 32];
        java.util.Arrays.setAll(pixels, i -> 0xFF304050 + i % 3);
        var terrain = new com.openggf.mods.scene.SceneImage(32, 32, pixels);
        var kit = (SceneLevelKit) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SceneLevelKit.class}, (p, m, args) -> switch (m.getName()) {
                    case "palette", "playableArea" -> new int[]{0, 0, 800, 600};
                    case "rows", "blockSize" -> 32;
                    case "blockCount" -> 2;
                    case "blockImage" -> terrain;
                    case "backdrop" -> null;
                    default -> throw new AssertionError(m);
                });
        var stage = new threeislands.field.Stage(zone, kit, null, null);
        var field = new threeislands.field.Field(zone, null, threeislands.field.Dungeon.of(zone));
        var screen = new threeislands.screen.FieldScreen(game, stage, field);
        var chest = field.spots.stream().filter(s -> s.kind == threeislands.field.Field.Kind.CHEST)
                .findFirst().orElseThrow();
        chest.done = true;
        var touch = screen.getClass().getDeclaredMethod("touch", Game.class, chest.getClass());
        touch.setAccessible(true);
        touch.invoke(screen, game, chest);
        var ticks = screen.getClass().getDeclaredField("toastTicks");
        ticks.setAccessible(true);
        assertEquals(threeislands.view.Ui.textHoldTicks(game.messages.text("field.monitor_empty")), ticks.getInt(screen));
    }
}
