package typinghog.save;

import com.openggf.mods.ModStorage;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import typinghog.hub.model.Profile;
import typinghog.hub.model.ResultMerge;

/** A hub visit keeps its write destination and retires only inputs included in a successful save. */
public final class ProfileStore {
    private final ModStorage storage;
    private final Profile profile;
    private final Map<String, String> imported = new LinkedHashMap<>();
    private String destination = Profile.FILE;

    public ProfileStore(ModStorage storage) {
        this.storage = storage;
        var primary = storage.read(Profile.FILE);
        var files = storage.list();
        var recoveries = files.stream().filter(name -> name.matches("profile-recovered-[0-9]+\\.txt")).toList();
        if (primary.isPresent()) {
            profile = Profile.decode(primary.get());
            for (var name : recoveries) storage.read(name).ifPresent(text -> {
                var recovered = Profile.decode(text);
                // The tolerant decoder skips damaged lines. Never retire a partial import.
                if (!recovered.encode().equals(text)) return;
                if (begin(name, text) && !text.equals(primary.get())) profile.mergeProgress(recovered);
            });
        } else {
            boolean listed = files.contains(Profile.FILE);
            if (listed && !storage.readBytes(Profile.FILE).map(ProfileStore::damaged).orElse(false)) {
                destination = null;
                profile = Profile.decode(null);
                // Keep launch seeds distinct while several acts wait on a locked file.
                for (var name : files) if (name.matches("waiting-result-[0-9]+\\.txt")) profile.nextLaunch();
                return;
            }
            String text = null;
            for (var name : recoveries) {
                var candidate = storage.read(name);
                if (candidate.isPresent() && Profile.decode(candidate.get()).encode().equals(candidate.get())) {
                    text = candidate.get();
                    destination = name;
                    break;
                }
            }
            if (text == null && listed) {
                int n = 1;
                do destination = "profile-recovered-" + n++ + ".txt"; while (files.contains(destination));
            }
            profile = Profile.decode(text);
        }
        for (var name : files) {
            if (name.matches("waiting-result-[0-9]+\\.txt")) storage.read(name).ifPresent(text -> replay(name, text));
        }
    }

    // Over the text limit but within the binary limit is confirmed damage.
    // Beyond the binary limit we cannot distinguish a file lock, so defer the result.
    private static boolean damaged(byte[] bytes) {
        if (bytes.length > ModStorage.MAX_TEXT_BYTES) return true;
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
            return false;
        } catch (CharacterCodingException invalid) {
            return true;
        }
    }

    private boolean begin(String name, String text) {
        imported.put(name, text);
        return profile.beginImport(name, UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8)).toString());
    }

    private void replay(String name, String text) {
        var parts = text.split("\n\n", 2);
        if (parts.length != 2) return;
        try {
            var result = ActResult.decode(parts[0]);
            var intent = parts[1].isEmpty() ? null : LaunchIntent.decode(parts[1]);
            if (!text.equals(result.encode() + "\n" + (intent == null ? "" : intent.encode()))) return;
            if (!begin(name, text) || intent != null && profile.alreadyMerged(intent.seed())) return;
            ResultMerge.merge(profile, result, intent);
            if (intent != null) profile.markMerged(intent.seed());
        } catch (IllegalArgumentException damaged) {
            // Leave malformed handoffs intact.
        }
    }

    public Profile profile() { return profile; }
    public boolean writable() { return destination != null; }
    public boolean hasImports() { return !imported.isEmpty(); }

    public boolean defer(String text) {
        var files = storage.list();
        int n = 1;
        while (files.contains("waiting-result-" + n + ".txt")) {
            if (storage.read("waiting-result-" + n + ".txt").filter(text::equals).isPresent()) return true;
            n++;
        }
        return storage.write("waiting-result-" + n + ".txt", text);
    }

    public boolean save(Profile current) {
        if (!writable()) return false;
        for (var source : imported.entrySet()) {
            if (storage.read(source.getKey()).filter(source.getValue()::equals).isEmpty()) return false;
        }
        if (!storage.write(destination, current.encode())) return false;
        if (current != profile) return true; // Debug sample profiles contain no imported progress.
        imported.forEach((name, text) -> {
            if (storage.read(name).filter(text::equals).isPresent()) storage.delete(name);
        });
        imported.clear();
        return true;
    }
}
