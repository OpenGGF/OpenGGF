package com.openggf.editor.share;

import com.openggf.editor.project.EditorCampaignResources;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenu.Action;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationBehaviour.Enemy;
import com.openggf.editor.sprite.SpriteStudioBehaviours;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.level.objects.creation.CreationBehaviour.Option;
import com.openggf.platform.EngineThreads;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/** Project sound assignments live with the act. Sprite Studio's choices remain the defaults. */
final class SoundEffectMenu {
    private final ShareMenuFlow.Host host;
    private final Executor worker;
    private Pending pending;

    SoundEffectMenu(ShareMenuFlow.Host host) {
        this(host, task -> EngineThreads.start("editor-sound-file", task));
    }

    SoundEffectMenu(ShareMenuFlow.Host host, Executor worker) {
        this.host = host;
        this.worker = worker;
    }

    private record Row(String group, String cue, String label) { }
    private record Pending(EditorProjectDocument document, Row row, CompletableFuture<Recording> recording) { }

    void open() {
        host.finishPendingEdits();
        list(null);
    }

    private void list(String selection) {
        var doc = host.requireDocument();
        var menu = host.menu();
        var actions = new ArrayList<Action>();
        var headings = new LinkedHashMap<Integer, String>();
        var marked = new ArrayList<Integer>();
        String group = null;
        int selected = 0;
        for (Row row : rows(doc)) {
            if (!row.group().equals(group)) headings.put(actions.size(), group = row.group());
            String file = doc.media().soundEffects().get(row.cue());
            if (file != null) marked.add(actions.size());
            if (row.cue().equals(selection)) selected = actions.size();
            String note = file == null ? UiMessages.text("share.effects.usual") : Path.of(file).getFileName().toString();
            actions.add(new Action(row.label(), note, () -> options(row)));
        }
        menu.showActions(UiMessages.text("share.effects.title"), actions, selected);
        menu.setSubtitle(UiMessages.text("share.effects.subtitle"));
        headings.forEach(menu::setActionHeading);
        for (int index : marked) menu.setActionBadge(index, UiMessages.text("share.effects.custom"));
    }

    private static List<Row> rows(EditorProjectDocument doc) {
        var rows = new ArrayList<Row>();
        String player = UiMessages.text("share.effects.player");
        rows.add(new Row(player, "jump", UiMessages.text("share.effects.jump")));
        rows.add(new Row(player, "ring", UiMessages.text("share.effects.ring")));
        rows.add(new Row(player, "ring-spill", UiMessages.text("share.effects.spill")));
        rows.add(new Row(player, "rolling", UiMessages.text("share.effects.roll")));
        rows.add(new Row(player, "skid", UiMessages.text("share.effects.skid")));
        rows.add(new Row(player, "hurt", UiMessages.text("share.effects.hurt")));
        rows.add(new Row(player, "hurt-spike", UiMessages.text("share.effects.spike")));
        String level = UiMessages.text("share.effects.level");
        rows.add(new Row(level, "checkpoint", UiMessages.text("share.effects.checkpoint")));
        rows.add(new Row(level, "spring", UiMessages.text("share.effects.spring")));
        rows.add(new Row(level, "badnik-hit", UiMessages.text("share.effects.badnik")));
        for (var sprite : doc.creations().creations()) {
            var behaviour = sprite.behaviour();
            String group = sprite.name();
            if (behaviour instanceof Enemy enemy) {
                group = enemy.actions().has(Option.BOSS)
                        ? UiMessages.text("share.effects.boss", Map.of("name", sprite.name()))
                        : UiMessages.text("share.effects.enemy", Map.of("name", sprite.name()));
            }
            String key = "sprite/" + sprite.id() + "/";
            for (var moment : SpriteStudioBehaviours.moments(behaviour)) {
                if (moment == Option.BEATEN_SOUND && behaviour instanceof Enemy enemy && enemy.hits() > 1) {
                    rows.add(new Row(group, key + "hit", UiMessages.text("share.effects.hit")));
                }
                String cue = moment == Option.SOUND ? "action" : "defeat";
                rows.add(new Row(group, key + cue, SpriteStudioText.moment(behaviour, moment)));
            }
        }
        // Changing a sprite's behaviour must not strand a recording that the creator wants to remove.
        var unused = new java.util.LinkedHashSet<>(doc.media().soundEffects().keySet());
        for (var row : rows) unused.remove(row.cue());
        for (String cue : unused) rows.add(new Row(UiMessages.text("share.effects.unused"), cue, cue));
        return rows;
    }

    private void options(Row row) {
        var doc = host.requireDocument();
        var menu = host.menu();
        String file = doc.media().soundEffects().get(row.cue());
        var actions = new ArrayList<Action>();
        actions.add(new Action(UiMessages.text("share.effects.choose"), UiMessages.text("share.effects.hint"),
                () -> host.saveProjectFirst(() -> browse(row))));
        if (file != null) {
            actions.add(new Action(UiMessages.text("share.effects.listen"), file, () -> {
                options(row);
                audition(doc, file);
            }));
            actions.add(new Action(UiMessages.text("share.effects.restore"), UiMessages.text("share.effects.keep"), () -> {
                host.applyMusicAndMedia(doc, doc.metadata().music(), doc.media().withoutSoundEffect(row.cue()));
                list(row.cue());
            }));
        }
        menu.showActions(row.label(), actions);
        menu.setSubtitle(row.group());
        menu.onClose(host::stopMusicPreview);
        menu.onBack(() -> list(row.cue()));
    }

    private void browse(Row row) {
        options(row);
        var document = host.requireDocument();
        if (document.path() == null) {
            host.menu().setStatusLine(UiMessages.text("share.effects.save"), EditorProjectMenu.Tone.WARNING);
            return;
        }
        host.menu().openPathBrowser(document.assetDirectory().toString(),
                UiMessages.text("share.effects.choose"), UiMessages.text("share.effects.hint"),
                UiMessages.text("editor.desktop.files.music"), List.of("wav", "ogg"),
                file -> load(document, row, file));
    }

    private void load(EditorProjectDocument doc, Row row, Path path) {
        var menu = host.menu();
        menu.showActions(row.label(), List.of(new Action(UiMessages.text("import.ui.cancel"), () -> options(row))));
        menu.setSubtitle(UiMessages.text("share.effects.checking"));
        menu.onBack(() -> options(row));
        pending = new Pending(doc, row, CompletableFuture.supplyAsync(() -> {
            try {
                return Recording.read(path);
            } catch (IOException | IllegalArgumentException failure) {
                throw new CompletionException(failure);
            }
        }, worker));
        menu.onClose(() -> pending = null);
    }

    /** Only the still-open picker may attach a finished recording or write files. */
    void poll() {
        var job = pending;
        if (job == null || !job.recording().isDone()) return;
        pending = null;
        var doc = job.document();
        if (!host.menu().isOpen() || host.requireDocument() != doc) return;
        try {
            String path = job.recording().join().store(doc.assetDirectory());
            var media = doc.media().withSoundEffect(job.row().cue(), path);
            host.applyMusicAndMedia(doc, doc.metadata().music(), media);
            options(job.row());
            audition(doc, path);
        } catch (CompletionException invalid) {
            options(job.row());
            host.menu().setStatusLine(UiMessages.text("share.effects.invalid"), EditorProjectMenu.Tone.WARNING);
        } catch (IOException | IllegalArgumentException failure) {
            options(job.row());
            host.menu().setStatusLine(ShareUserMessages.toUserMessage(failure), EditorProjectMenu.Tone.WARNING);
        }
    }

    private void audition(EditorProjectDocument doc, String file) {
        try {
            Path recording = EditorCampaignResources.resolveMedia(doc.assetDirectory(), file, "audio");
            host.previewSoundEffect(recording,
                    error -> host.menu().setStatusLine(error, EditorProjectMenu.Tone.WARNING));
        } catch (IOException failure) {
            host.menu().setStatusLine(ShareUserMessages.toUserMessage(failure), EditorProjectMenu.Tone.WARNING);
        }
    }

    private record Recording(String stem, String extension, byte[] bytes) {
        static Recording read(Path source) throws IOException {
            var file = source.toAbsolutePath().normalize();
            String name = file.getFileName().toString();
            String lower = name.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".wav") && !lower.endsWith(".ogg")) throw new IOException("Expected WAV or Ogg");
            String extension = lower.substring(lower.length() - 4);
            byte[] bytes = MusicFile.readEffect(file, extension);
            return new Recording(LevelShareService.sanitiseLocalKey(name.substring(0, name.length() - 4)), extension, bytes);
        }

        String store(Path root) throws IOException {
            Path folder = root;
            for (String part : List.of("audio", "effects")) {
                folder = folder.resolve(part);
                if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(folder);
                if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid audio folder");
            }
            for (int i = 1; i <= 1000; i++) {
                String name = stem + (i == 1 ? "" : "-" + i) + extension;
                Path target = folder.resolve(name);
                if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
                } else if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) || Files.size(target) != bytes.length
                        || !Arrays.equals(bytes, EditorCampaignResources.read(folder, name, bytes.length, "audio"))) {
                    continue;
                }
                return "audio/effects/" + name;
            }
            throw new IOException("No unused sound file name");
        }
    }
}
