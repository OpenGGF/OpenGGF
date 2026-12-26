package sonicbros.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.mods.scene.SceneStorage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Fighter voices are off unless the player turns them on; the announcer always speaks. */
class FighterVoicesTest {
    private final List<String> said = new ArrayList<>();
    private long tick;
    private final VoiceChannel channel = new VoiceChannel(id -> 10, id -> said.add(tick + ":" + id));

    private void runTo(long end) {
        while (tick < end) channel.tick(++tick);
    }

    @Test void byDefaultFighterLinesAreDroppedAndTheAnnouncerStillSpeaks() {
        Settings settings = new Settings();
        assertFalse(settings.fighterVoices);
        channel.setAllowed(settings::allows);
        channel.say("ann-winner-is");
        channel.say("voice-tails-win");
        channel.sayLatest("pick", "ann-name-tails", "voice-tails-win");
        channel.cue("voice-sonic-win");
        channel.say("ann-name-sonic");
        runTo(100);
        assertEquals(List.of("0:ann-winner-is", "10:ann-name-sonic"), said);
    }

    @Test void turningThemOnLetsFighterLinesPlay() {
        Settings settings = new Settings();
        channel.setAllowed(settings::allows);
        settings.fighterVoices = true;
        channel.say("ann-name-tails");
        channel.say("voice-tails-win");
        runTo(100);
        assertEquals(List.of("0:ann-name-tails", "10:voice-tails-win"), said);
    }

    @Test void theSettingIsSavedInTheModsStorage() {
        MemoryStorage storage = new MemoryStorage();
        Settings off = new Settings();
        off.load(storage);
        assertFalse(off.fighterVoices, "no settings file: off");
        Settings on = new Settings();
        on.fighterVoices = true;
        on.save(storage);
        assertEquals("fighterVoices=true\nannouncerVoice=true\n", storage.files.get(Settings.FILE));
        Settings loaded = new Settings();
        loaded.load(storage);
        assertTrue(loaded.fighterVoices);
        assertTrue(loaded.allows("voice-knuckles-win"));
    }

    @Test void unreadableLifetimeFilesSurviveExitAndRulesScreen() {
        MemoryStorage storage = new MemoryStorage();
        storage.files.put(Records.FILE, "matches=50\n");
        storage.files.put(Settings.FILE, "fighterVoices=true\n");
        var original = Map.copyOf(storage.files);
        var records = new Records();
        var settings = new Settings();
        storage.unreadable = true;
        records.load(storage);
        settings.load(storage);
        storage.unreadable = false;
        records.add("matches", 1);
        records.save(storage);
        settings.save(storage);
        assertEquals(original, storage.files);
        records.load(storage);
        records.add("matches", 1);
        records.save(storage);
        assertEquals("matches=51\n", storage.files.get(Records.FILE));
    }

    private static final class MemoryStorage implements SceneStorage {
        boolean unreadable;
        final Map<String, String> files = new HashMap<>();
        @Override public Optional<String> read(String name) { return unreadable ? Optional.empty() : Optional.ofNullable(files.get(name)); }
        @Override public boolean write(String name, String text) { files.put(name, text); return true; }
        @Override public Optional<byte[]> readBytes(String name) { return Optional.empty(); }
        @Override public boolean writeBytes(String name, byte[] bytes) { return false; }
        @Override public boolean delete(String name) { return files.remove(name) != null; }
        @Override public List<String> list() { return List.copyOf(files.keySet()); }
    }
}
