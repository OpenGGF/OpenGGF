package com.openggf.editor.welcome;

import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.share.LevelShareCheck;
import com.openggf.game.GameModule;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;

import java.nio.file.Path;
import java.util.List;

/**
 * Small bridge that plugs {@link LevelShareCheck} into {@link EditorLevelCheck.Contributor} without
 * modifying the share lane's classes. Deduplicates overlapping start/key findings and attaches
 * world jump coordinates whenever a share issue maps to a concrete spot in the level.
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
            String summary = issue.summary();
            // Avoid double-reporting start clearance or external-object errors already caught with exact locations.
            if (hasStartIssue && summary.toLowerCase(java.util.Locale.ROOT).contains("start")) continue;
            if (hasKeyIssue && summary.contains("belongs to an external mod")) continue;

            boolean blocker = issue.severity() == LevelShareCheck.Severity.ERROR;
            int[] loc = inferLocation(document, module, summary);
            findings.add(new EditorLevelCheck.Finding(
                    blocker ? EditorLevelCheck.Code.SHARE_BLOCKER : EditorLevelCheck.Code.SHARE_WARNING,
                    blocker ? EditorLevelCheck.Severity.BLOCKER : EditorLevelCheck.Severity.WARNING,
                    summary,
                    issue.nextStep(),
                    loc != null ? loc[0] : null,
                    loc != null ? loc[1] : null,
                    true));
        }
    }

    private static int[] inferLocation(EditorProjectDocument document, GameModule module, String summary) {
        String lower = summary.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("start") || lower.contains("spawn")) {
            return new int[]{document.metadata().startX(), document.metadata().startY()};
        }
        if (lower.contains("external mod")) {
            var hostKeys = HostObjectKeyRegistry.trusted(module.createObjectRegistry());
            for (ObjectSpawn spawn : document.level().getObjects()) {
                if (spawn.objectKey() != null && (hostKeys == null || !hostKeys.hasHostObjectKey(spawn.objectKey()))) {
                    return new int[]{spawn.x(), spawn.y()};
                }
            }
        }
        if (lower.contains("stageplay")) {
            for (ObjectSpawn spawn : document.level().getObjects()) {
                if (spawn.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger) {
                    return new int[]{spawn.x(), spawn.y()};
                }
            }
        }
        if (lower.contains("music zone")) {
            for (ObjectSpawn spawn : document.level().getObjects()) {
                if (spawn.authoredProperties() instanceof AuthoredObjectProperties.MusicZone) {
                    return new int[]{spawn.x(), spawn.y()};
                }
            }
        }
        if (lower.contains("no objects or rings")) {
            return new int[]{document.metadata().startX(), document.metadata().startY()};
        }
        return null;
    }
}
