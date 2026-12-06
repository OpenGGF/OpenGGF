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

/** The announcer speaks unless the player turns the Announcer voice setting off. */
class AnnouncerVoiceTest {
    private final List<String> said = new ArrayList<>();
    private long tick;
    private final VoiceChannel channel = new VoiceChannel(id -> 40, id -> said.add(tick + ":" + id));

    private void runTo(long end) {
        while (tick < end) channel.tick(++tick);
    }

    @Test void theAnnouncerSpeaksByDefault() {
        Settings settings = new Settings();
        assertTrue(settings.announcerVoice);
        channel.setAllowed(settings::allows);
        channel.say("ann-choose-fighter");
        runTo(10);
        assertEquals(List.of("0:ann-choose-fighter"), said);
    }

    @Test void switchedOffNoAnnouncerLinePlaysByAnyRoute() {
        Settings settings = new Settings();
        settings.announcerVoice = false;
        channel.setAllowed(settings::allows);
        channel.say("ann-title");
        channel.sayLatest("p1", "ann-name-sonic");
        channel.cue("ann-three");
        channel.say("ann-winner-is");
        runTo(200);
        assertEquals(List.of(), said);
        assertEquals(List.of(), channel.waiting(), "nothing queued");
        assertEquals(0, channel.quietAt(), "a suppressed line holds the channel for no time");
    }

    @Test void switchedOffTheFighterVoicesStillPlayAtOnceWhenOn() {
        Settings settings = new Settings();
        settings.announcerVoice = false;
        settings.fighterVoices = true;
        channel.setAllowed(settings::allows);
        // The results screen's order: the announcer's lines, then the winner's own line.
        channel.say("ann-winner-is");
        channel.say("ann-name-tails");
        channel.say("voice-tails-win");
        runTo(100);
        assertEquals(List.of("0:voice-tails-win"), said, "no wait for the missing announcer lines");
    }

    @Test void theSettingIsSavedInTheModsStorage() {
        MemoryStorage storage = new MemoryStorage();
        Settings off = new Settings();
        off.announcerVoice = false;
        off.save(storage);
        assertEquals("fighterVoices=false\nannouncerVoice=false\n", storage.files.get(Settings.FILE));
        Settings loaded = new Settings();
        loaded.load(storage);
        assertFalse(loaded.announcerVoice);
        assertFalse(loaded.allows("ann-go"));

        // A settings file from before the setting existed keeps the announcer on.
        storage.files.put(Settings.FILE, "fighterVoices=true\n");
        Settings older = new Settings();
        older.load(storage);
        assertTrue(older.announcerVoice);
        assertTrue(older.fighterVoices);
    }

    private static final class MemoryStorage implements SceneStorage {
        final Map<String, String> files = new HashMap<>();
        @Override public Optional<String> read(String name) { return Optional.ofNullable(files.get(name)); }
        @Override public boolean write(String name, String text) { files.put(name, text); return true; }
        @Override public Optional<byte[]> readBytes(String name) { return Optional.empty(); }
        @Override public boolean writeBytes(String name, byte[] bytes) { return false; }
        @Override public boolean delete(String name) { return files.remove(name) != null; }
        @Override public List<String> list() { return List.copyOf(files.keySet()); }
    }
}
