package com.openggf.editor.project;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.welcome.ProjectHubIndex;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.coop.CoopStartChoice;
import com.openggf.game.coop.LocalParty;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.platform.StorageLocations;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Local editor files are never levels received from another player. Only the selected
 * revision enters the agreement. Decode those exact bytes once, before leaving the lobby. */
public final class CoopProjects implements LocalParty.Projects {
    private final Map<String, Path> files = new HashMap<>();

    @Override public List<CoopStartChoice> list(GameId game, StorageLocations storage) {
        files.clear();
        var choices = new ArrayList<CoopStartChoice>();
        try (var index = new ProjectHubIndex(storage.projects(), storage.saves().resolve("editor-hub"))) {
            for (var entry : index.listProjects()) {
                if (entry.gameId() != game || !entry.reachable()) continue;
                try {
                    if (Files.size(entry.path()) > EditorProjectStore.MAX_BYTES) continue;
                    String digest = EditorProjectStore.revision(entry.path());
                    if (digest != null && files.putIfAbsent(digest, entry.path()) == null)
                        choices.add(new CoopStartChoice(entry.name(), game, 0, 0, digest));
                } catch (IOException | SecurityException gone) {
                    // An unplugged drive should not take the other levels off the list.
                }
            }
        }
        return List.copyOf(choices);
    }

    public record Selection(EditorProjectDocument level, String digest, String reason) implements LocalParty.Project { }

    public static EditorProjectRuntimeModule prepare(LocalParty party, CoopSession session, GameModule module)
            throws IOException {
        if (!(party.project() instanceof Selection selected) || selected.level() == null
                || !selected.digest().equals(session.start().contentDigest()))
            throw new IOException("The starting level is unavailable");
        var start = selected.level().metadata();
        return EditorProjectRuntimeModule.prepare(module, selected.level(), start.startX(), start.startY());
    }

    @Override public Selection resolve(CoopSession session) {
        var start = session.start();
        var file = files.get(start.contentDigest());
        try {
            if (file == null || start.zone() != 0 || start.act() != 0) return changed();
            byte[] bytes = EditorProjectStore.readBounded(file);
            if (!EditorProjectStore.checksum(bytes).equals(start.contentDigest())) return changed();
            var level = new EditorProjectStore().decode(bytes);
            if (level.metadata().gameId() != session.game()) return changed();
            String reason = problem(level, session.seats().size());
            return reason == null ? new Selection(level, start.contentDigest(), null) : new Selection(null, null, reason);
        } catch (IOException | IllegalArgumentException | SecurityException invalid) {
            return new Selection(null, null, UiMessages.text("coop.project.unreadable"));
        }
    }

    private static Selection changed() {
        return new Selection(null, null, UiMessages.text("coop.project.changed"));
    }

    private static String problem(EditorProjectDocument document, int players) {
        var meta = document.metadata();
        if (meta.settings().team() != null) return UiMessages.text("coop.project.team");
        if (!document.media().isEmpty() || !(meta.music() instanceof FullLevelExporter.ExportMusic.Stock))
            return UiMessages.text("coop.project.media");
        if (document.level().getObjects().stream().anyMatch(o ->
                o.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger))
            return UiMessages.text("coop.project.scene");
        for (var finding : EditorLevelCheck.check(document).findings())
            if (finding.severity() == EditorLevelCheck.Severity.BLOCKER) return finding.title();
        // CoopLanding tries 24 pixels between bodies first. Require enough room
        // before the first input, including the rear player's standing radius.
        var level = document.level();
        for (int i = 0; i < players; i++) {
            int x = meta.startX() - 24 * i;
            if (x < Math.max(16, meta.minX() + 10)) return UiMessages.text("coop.project.room");
            for (int dx : new int[]{-8, 0, 8}) {
                for (int dy = -16; dy <= 16; dy++)
                    if (EditorProjectSpawnValidator.insideTerrain(level, x + dx, meta.startY() + dy))
                        return UiMessages.text("coop.project.room");
                int drop = 17;
                while (drop <= 224 && !EditorProjectSpawnValidator.insideTerrain(level, x + dx, meta.startY() + drop))
                    drop++;
                if (drop > 224) return UiMessages.text("coop.project.ground");
            }
        }
        return null;
    }
}
