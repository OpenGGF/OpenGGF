package com.openggf.editor.welcome;

import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.share.LevelShareCheck;
import com.openggf.game.GameModule;
import com.openggf.game.MusicReference;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

/**
 * Adds the sharing checks to the one level check. Leaves out a problem the level check already found,
 * and points to the place in the level where a problem has one.
 */
public final class ShareLevelCheckBridge {
    private ShareLevelCheckBridge() { }

    public static EditorLevelCheck.Contributor contributor() {
        return ShareLevelCheckBridge::contribute;
    }

    /** Convenience unified check combining playability and share checks into one ordered report. */
    public static EditorLevelCheck.Report unifiedCheck(EditorProjectDocument document, GameModule module) {
        return EditorLevelCheck.check(document, module, List.of(contributor()));
    }

    private static void contribute(
            EditorProjectDocument document,
            Path assetRoot,
            GameModule module,
            List<EditorLevelCheck.Finding> findings) {
        if (module == null) return;
        LevelShareCheck.Report shareReport = LevelShareCheck.check(document, module);
        if (shareReport.issues().isEmpty()) return;

        boolean hasStartIssue = findings.stream().anyMatch(f ->
                f.code() == EditorLevelCheck.Code.START_OUT_OF_BOUNDS
                        || f.code() == EditorLevelCheck.Code.START_IN_SOLID);
        boolean hasKeyIssue = findings.stream().anyMatch(f ->
                f.code() == EditorLevelCheck.Code.UNAVAILABLE_OBJECT_KEY);

        for (LevelShareCheck.Issue issue : shareReport.issues()) {
            if (hasStartIssue && issue.code() == LevelShareCheck.IssueCode.INVALID_SPAWN) continue;
            if (hasKeyIssue && issue.code() == LevelShareCheck.IssueCode.EXTERNAL_OBJECT) continue;

            boolean blocker = issue.severity() == LevelShareCheck.Severity.ERROR;
            int[] loc = location(document, module, issue.code());
            findings.add(new EditorLevelCheck.Finding(
                    blocker ? EditorLevelCheck.Code.SHARE_BLOCKER : EditorLevelCheck.Code.SHARE_WARNING,
                    blocker ? EditorLevelCheck.Severity.BLOCKER : EditorLevelCheck.Severity.WARNING,
                    issue.summary(),
                    issue.nextStep(),
                    loc != null ? loc[0] : null,
                    loc != null ? loc[1] : null,
                    true));
        }
    }

    private static int[] location(EditorProjectDocument document, GameModule module, LevelShareCheck.IssueCode code) {
        return switch (code) {
            case INVALID_SPAWN, EMPTY_LEVEL ->
                    new int[]{document.metadata().startX(), document.metadata().startY()};
            case EXTERNAL_OBJECT -> {
                var hostKeys = HostObjectKeyRegistry.trusted(module.createObjectRegistry());
                yield find(document, spawn -> spawn.objectKey() != null
                        && (hostKeys == null || !hostKeys.hasHostObjectKey(spawn.objectKey())));
            }
            case NON_BLOCKING_STAGEPLAY -> find(document, spawn ->
                    spawn.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger trigger && !trigger.blocking());
            case STAGEPLAY_UNSAVED -> find(document, spawn ->
                    spawn.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger);
            case MUSIC_ZONE_MISSING -> find(document, spawn ->
                    spawn.authoredProperties() instanceof AuthoredObjectProperties.MusicZone zone
                            && zone.music() instanceof MusicReference.Namespaced named
                            && (!EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(named.owner())
                                    || document.media().findTrack(named.localName()) == null));
            default -> null;
        };
    }

    private static int[] find(EditorProjectDocument document, Predicate<ObjectSpawn> wanted) {
        for (ObjectSpawn spawn : document.level().getObjects())
            if (wanted.test(spawn)) return new int[]{spawn.x(), spawn.y()};
        return null;
    }
}
