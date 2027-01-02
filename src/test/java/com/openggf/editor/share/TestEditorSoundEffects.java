package com.openggf.editor.share;

import com.openggf.EditorProjectMusicPlayer;
import com.openggf.StockMusicDomains;
import com.openggf.audio.AudioManager;
import com.openggf.audio.CreationSoundPort;
import com.openggf.audio.GameSound;
import com.openggf.audio.NullAudioBackend;
import com.openggf.editor.FileDialogs;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;

import static com.openggf.editor.share.TestLevelShareAndBundle.createProject;
import static com.openggf.editor.share.TestLevelShareAndBundle.tinyPcmWav;
import static org.junit.jupiter.api.Assertions.*;

@org.junit.jupiter.api.parallel.Isolated
class TestEditorSoundEffects {
    @TempDir Path root;
    private final EditorProjectStore store = new EditorProjectStore();

    private Path project(String name, int samples) throws IOException {
        var folder = Files.createDirectories(root.resolve(name));
        Files.write(folder.resolve("hit.wav"), tinyPcmWav(22050, samples));
        var media = EditorProjectMedia.EMPTY.withSoundEffect("jump", "hit.wav")
                .withSoundEffect("sprite/bee/defeat", "hit.wav")
                .withSoundEffect("sprite/king/hit", "hit.wav");
        var document = createProject(name, GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81), media, List.of());
        var file = folder.resolve("stage.ogfproject");
        store.save(file, document);
        return file;
    }

    @Test
    void effectsWorkWithoutMusicAndWarmPlaytestDoesNotReopenTheFile() throws Exception {
        var doc = store.open(project("Hill", 2205));
        var media = doc.media();
        assertEquals(3, media.soundEffects().size());
        assertEquals(media, media.withTrack(new EditorProjectMedia.CustomTrack("song", "song.ogg", true))
                .withArtOverride("ring", "test.ggfs").withoutTrack("song").withoutArtOverride("ring"));
        assertEquals(2, media.withoutSoundEffect("jump").soundEffects().size());
        assertThrows(IllegalArgumentException.class, () -> media.withSoundEffect("jump", "../hit.wav"));
        assertThrows(IllegalArgumentException.class, () -> media.withSoundEffect("act-1/jump", "hit.wav"));
        try (var view = EditorProjectMusicPlayer.prepareForProject(doc, "s2", 44100)) {
            var port = view.streamedMusicPort();
            var clip = port.stockSfx(GameSound.JUMP).orElseThrow();
            assertTrue(port.hasSfx(clip));
            assertTrue(port.stockSfx(GameSound.RING).isEmpty());
            assertEquals(clip, CreationSoundPort.find(port, "bee", CreationSoundPort.Moment.DEFEAT));
            assertEquals(clip, CreationSoundPort.find(port, "king", CreationSoundPort.Moment.HIT));
            assertNull(CreationSoundPort.find(port, "bee", CreationSoundPort.Moment.HIT));
            assertNull(CreationSoundPort.find(port, "other", CreationSoundPort.Moment.DEFEAT));
        }
        var jobs = new ArrayDeque<Runnable>();
        var player = new EditorProjectMusicPlayer(EditorProjectMusicPlayer.DEFAULT_MAX_CACHE_BYTES, jobs::add);
        var audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        try {
            assertTrue(player.beginPlaytest(audio, doc, "s2").pendingAsync());
            jobs.removeFirst().run();
            player.poll(audio, message -> fail(message));
            assertEquals(1, player.cachedEntries(), "one clip can serve several cues");
            player.stopPlaytest(audio);
            assertTrue(player.beginPlaytest(audio, doc, "s2").customReadyNow());
            assertTrue(jobs.isEmpty());
        } finally {
            player.stopPlaytest(audio);
            audio.resetState();
        }
    }

    @Test
    void twoActsCanShareNamesWithoutSharingRecordingsOrLeakingIntoTheStockGame() throws Exception {
        var first = project("Hill", 2205);
        var second = project("Bay", 3307);
        var jar = root.resolve("pair.jar");
        var service = new LevelShareService();
        service.shareBundle(List.of(first, second),
                new LevelShareService.ShareRequest("Sounds", "Ada", "Two acts", true, jar),
                GameModuleRegistry.createStockModule(GameId.S2));

        var mods = root.resolve("mods");
        var installed = service.installToMods(jar, mods);
        var limits = ModInputLimits.production();
        var catalog = new ModCatalogValidator(mods, limits, StockMusicDomains::containsSupported)
                .validate(new DefaultModRepositoryScanner().scan(mods));
        var effective = new EffectiveCatalogBuilder().build(catalog.entries(), new ModStateStore(mods).load().state()).effective();
        assertEquals(1, effective.orderedEnabled().size());
        assertEquals(2, catalog.sfxRegistry().sfx().size());
        var prepare = new ModAudioPreparer(mods, limits, new ModRuntimeFindingStore(), failed -> fail(failed.toString()));
        var audio = prepare.prepare(effective, catalog.registry(), catalog.sfxRegistry(), 22050);
        try (var prepared = PreparedModMusic.build(effective, catalog.registry(), catalog.sfxRegistry(), audio, 22050, null)) {
            assertNull(prepared.effectOverride("s2", null, 1, "jump"));
            assertNull(prepared.effectOverride("s2", "different", 1, "jump"));
            assertNull(prepared.effectOverride("s2", installed.modId(), 3, "jump"));
            for (int number : List.of(1, 2)) {
                var clip = prepared.effectOverride("s2", installed.modId(), number, "jump");
                assertEquals(number == 1 ? 2205 : 3307, prepared.resolveSfx(clip).orElseThrow().pcm().frameCount());
                assertEquals(clip, prepared.effectOverride("s2", installed.modId(), number, "sprite/bee/defeat"));
            }
        }
        var remix = service.openRemix(jar, root.resolve("remix"));
        var acts = remix.document().metadata().campaign().resolve(remix.document().path());
        for (int i = 0; i < 2; i++) {
            var doc = store.open(acts.get(i));
            var path = doc.media().soundEffects().get("sprite/king/hit");
            assertArrayEquals(Files.readAllBytes((i == 0 ? first : second).resolveSibling("hit.wav")),
                    Files.readAllBytes(doc.assetDirectory().resolve(path)));
        }
    }

    @Test
    void pickerAuditionsCopiesWithoutOverwritingCancelsAndRestoresTheOriginalChoice() throws Exception {
        var doc = store.open(project("Test", 1400));
        var music = doc.metadata().music();
        var menu = new EditorProjectMenu();
        var jobs = new ArrayDeque<Runnable>();
        var files = new ArrayDeque<FileDialogs.Answer>();
        var heard = new ArrayDeque<Path>();
        menu.useFileDialogs(() -> new FileDialogs() {
            @Override public boolean open(Request request, Answer answer) {
                assertEquals(List.of("wav", "ogg"), request.endings());
                return files.add(answer);
            }
            @Override public boolean waiting() { return !files.isEmpty(); }
            @Override public void leave() { files.clear(); }
            @Override public boolean tick(com.openggf.control.InputHandler input) { return false; }
        });
        var picker = new SoundEffectMenu(new ShareMenuFlow.Host() {
            @Override public EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return doc; }
            @Override public com.openggf.game.GameModule currentModule() { return GameModuleRegistry.createStockModule(GameId.S2); }
            @Override public Path exportsDirectory() { return root; }
            @Override public Path modsDirectory() { return root; }
            @Override public SharePreferences preferences() { return new SharePreferences(root.resolve("preferences.json")); }
            @Override public void finishPendingEdits() { }
            @Override public void saveDocument(EditorProjectDocument d) { }
            @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic choice,
                                                      EditorProjectMedia media) {
                assertSame(doc, d);
                assertEquals(music, choice);
                doc.setMedia(media);
            }
            @Override public void status(String message) { }
            @Override public void previewSoundEffect(Path file, java.util.function.Consumer<String> onError) {
                heard.add(file);
            }
        }, jobs::add);
        Path file = Files.write(root.resolve("Click.wav"), tinyPcmWav(22050, 1200));
        var original = doc.media();
        picker.open();
        menu.runAction(0);
        menu.runAction(0);
        files.removeFirst().chosen(file, false);
        menu.close();
        jobs.removeFirst().run();
        picker.poll();
        assertEquals(original, doc.media());
        assertFalse(Files.exists(doc.assetDirectory().resolve("audio")));
        var existing = Files.createDirectories(doc.assetDirectory().resolve("audio/effects")).resolve("click.wav");
        Files.writeString(existing, "keep me");
        picker.open();
        menu.runAction(0);
        menu.runAction(0);
        files.removeFirst().chosen(file, false);
        jobs.removeFirst().run();
        picker.poll();
        assertEquals("keep me", Files.readString(existing));
        var attached = doc.assetDirectory().resolve(doc.media().soundEffects().get("jump"));
        assertEquals(attached, heard.removeFirst());
        assertArrayEquals(Files.readAllBytes(file), Files.readAllBytes(attached));
        menu.runAction(1);
        assertEquals(attached, heard.removeFirst());
        menu.runAction(2);
        assertFalse(doc.media().soundEffects().containsKey("jump"));
        assertTrue(Files.isRegularFile(attached));
        assertEquals(original.withoutSoundEffect("jump"), doc.media());
    }

    @Test
    void listenUsesTheEffectsChannelAndWarmsThePlaytestForOggToo() throws Exception {
        var folder = Files.createDirectories(root.resolve("echo"));
        var clip = Files.copy(Path.of("src/test/resources/mods/audio-fixtures/generated-silence-8000-mono.ogg"),
                folder.resolve("echo.ogg"));
        var doc = store.open(project("echo", 100));
        doc.setMedia(EditorProjectMedia.EMPTY.withSoundEffect("jump", "echo.ogg"));
        var jobs = new ArrayDeque<Runnable>();
        var player = new EditorProjectMusicPlayer(EditorProjectMusicPlayer.DEFAULT_MAX_CACHE_BYTES, jobs::add);
        var audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        try {
            audio.beginCommandTimelineFrame(7);
            assertFalse(player.requestSoundPreview(audio, clip, "s2", message -> fail(message)));
            jobs.removeFirst().run();
            player.poll(audio, message -> fail(message));
            var effect = assertInstanceOf(com.openggf.audio.rewind.AudioCommand.PlayNamespacedSfx.class,
                    audio.commandTimeline().entries().getLast().command());
            assertEquals("project", effect.sfx().owner());
            assertTrue(player.requestSoundPreview(audio, clip, "s2", message -> fail(message)));
            player.stopPreview(audio);
            assertTrue(player.beginPlaytest(audio, doc, "s2").customReadyNow());
            assertTrue(jobs.isEmpty());
            assertEquals(1, player.cachedEntries());
        } finally {
            player.stopPlaytest(audio);
            audio.resetState();
        }
    }

    @Test
    void prewarmingCannotBypassTheCombinedBudgetOrTheOneShotTimeLimit() throws Exception {
        // Keep source decoding below the budget too, including temporary copies.
        var doc = store.open(project("Limit", 100));
        Files.write(doc.assetDirectory().resolve("hit.wav"), tinyPcmWav(8000, 800));
        Files.write(doc.assetDirectory().resolve("other.wav"), tinyPcmWav(8000, 801));
        doc.setMedia(doc.media().withSoundEffect("skid", "other.wav"));
        var audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        // Capacity for 150 ms of 16-bit mono at the actual output rate. Each clip lasts 100 ms.
        var small = ModInputLimits.production().withMaxAudioCacheBytes(audio.outputSampleRate() * 3L / 10);
        var player = new EditorProjectMusicPlayer(200000, Runnable::run, small);
        try {
            player.prewarmProject(doc, audio.outputSampleRate());
            assertEquals(1, player.cachedEntries());
            assertTrue(player.cachedBytes() <= small.maxAudioCacheBytes());
            var errors = new java.util.ArrayList<String>();
            assertTrue(player.beginPlaytest(audio, doc, "s2").pendingAsync());
            player.poll(audio, errors::add);
            assertEquals(1, errors.size());
            player.stopPlaytest(audio);

            var longTrack = Files.write(root.resolve("song.wav"), tinyPcmWav(22050, 22050 * 31));
            var normal = new EditorProjectMusicPlayer(EditorProjectMusicPlayer.DEFAULT_MAX_CACHE_BYTES, Runnable::run);
            normal.requestPreview(audio, longTrack, false, 0, java.util.OptionalLong.empty(), false,
                    "s2", message -> fail(message), null);
            normal.poll(audio, message -> fail(message));
            normal.stopPreview(audio);
            assertFalse(normal.requestSoundPreview(audio, longTrack, "s2", errors::add));
            normal.poll(audio, message -> fail(message));
            assertEquals(2, errors.size(), "a cached music track must still pass the effect decoder");
            normal.stopPreview(audio);
        } finally {
            player.stopPlaytest(audio);
            audio.resetState();
        }
    }

    @Test
    void aMusicLengthRecordingCannotEnterTheOneShotCacheOrBeShared() throws Exception {
        var doc = store.open(project("Long", 22050 * 31));
        assertThrows(IOException.class, () -> EditorProjectMusicPlayer.prepareForProject(doc, "s2", 44100));
        var report = LevelShareCheck.check(doc, GameModuleRegistry.createStockModule(GameId.S2));
        assertTrue(report.errors().stream().anyMatch(i -> i.code() == LevelShareCheck.IssueCode.AUDIO_INVALID));
    }
}
