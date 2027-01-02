package com.openggf.editor.project;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.share.LevelShareService;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.game.*;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextLanguage;
import com.openggf.level.LevelCreations;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.creation.*;
import com.openggf.level.objects.creation.CreationBehaviour.*;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.nio.file.Files;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.ModLevelSettings.Rule;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static com.openggf.level.objects.creation.CreationBehaviour.Option.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
class TestCreationRuntime {
    @TempDir Path directory;
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);

    @Test @RequiresRom(SonicGame.SONIC_1)
    void sharedEnemiesResolveBeforeObjectsAreCreatedFromThePlayersGame() throws Exception {
        var rom = RomTestUtils.ensureSonic1RomAvailable();
        var game = GameId.S1;
        var host = GameModuleRegistry.createStockModule(game);
        var source = new TestEditorProjects.Fixture(game);
        source.getChunk(1).setSolidTileAltIndex(source.getChunk(1).getSolidTileIndex());
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00);
        var project = EditorProjectDocument.blank(TestEditorProjects.metadata(game, source), source, 6, 4);
        var author = new com.openggf.data.Rom();
        var studio = new SpriteStudioSession(CreationLibrary.EMPTY, project::setCreations, line -> new int[16]);
        try {
            assertTrue(author.open(rom.getPath()));
            var pictures = GamePoses.open(host, new RomDataSource(author, "author"));
            var editor = new LevelEditorController();
            editor.attachLevel(project.level());
            editor.configureSpawnEditing(host.createObjectRegistry(), host.getObjectPlacementEncoding());
            int x = 144;
            for (var sheet : pictures.sheets()) {
                var enemy = studio.startFromGame(sheet.id(), pictures, sheet.id());
                studio.frame(1);
                studio.color(studio.pixel(2, 2) == 7 ? 6 : 7);
                studio.press(2, 2, false);
                studio.release();
                editor.selectCreationBrush(enemy.id());
                editor.setWorldCursor(new EditorCursorState(x, 136));
                editor.placeObjectSpawnAtCursor();
                x += 80;
            }
        } finally {
            author.close();
        }
        assertEquals(2, project.level().getObjects().size());
        var jar = directory.resolve("poses.jar");
        var result = new LevelShareService().shareLevel(project, new LevelShareService.ShareRequest(
                "Poses", "Tester", "", false, jar), host);
        try (var play = new GameplayCaptureSession(SETTINGS)) {
            play.applyMod(jar);
            play.boot(rom.toPath(), 0, 0, SETTINGS);
            var manager = GameServices.level();
            var zones = manager.getGameModule().getZoneRegistry();
            int zone = zones.resolveZoneKey(ZoneKey.mod(result.info().modId(), result.localKey())).orElseThrow();
            manager.loadZoneAndAct(zone, 0, LevelLoadMode.PREVIEW_CAPTURE);
            var library = LevelCreations.library(manager.getCurrentLevel());
            assertEquals(studio.library(), library);
            for (var sprite : library.creations()) {
                var expected = studio.library().find(sprite.id()).frames();
                assertEquals(1, expected.get(1).reference().changes().size());
                for (int i = 0; i < expected.size(); i++) {
                    var frame = sprite.frames().get(i);
                    assertTrue(frame.ready());
                    assertArrayEquals(expected.get(i).pixels(), frame.pixels());
                }
            }
            assertEquals(2, manager.getObjectManager().activeObjectsOfType(CreationInstance.class).size());
        }
    }

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void projectToPlayableCampaign(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new AssertionError();
        };
        assumeTrue(rom != null, "Configured host ROM required");
        var host = GameModuleRegistry.createStockModule(game);
        var source = new TestEditorProjects.Fixture(game);
        source.getChunk(1).setSolidTileAltIndex(source.getChunk(1).getSolidTileIndex());
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00);
        var project = EditorProjectDocument.blank(TestEditorProjects.metadata(game, source), source, 6, 4);
        var library = library();
        project.setCreations(library);
        var controller = new LevelEditorController();
        controller.attachLevel(project.level());
        controller.configureSpawnEditing(host.createObjectRegistry(), host.getObjectPlacementEncoding());
        int n = 0;
        for (var sprite : library.creations()) {
            controller.selectCreationBrush(sprite.id());
            controller.setWorldCursor(new EditorCursorState(32 + 36*n++, 136));
            controller.placeObjectSpawnAtCursor();
        }
        controller.eyedropSpawnAtCursor();
        assertNotNull(controller.selectedObjectSpawn());
        controller.moveSelectedSpawn(304, 136);
        controller.undo();
        controller.deleteSpawnAtCursor();
        controller.undo();
        var store = new EditorProjectStore();
        var file = directory.resolve("sprites.ogfproject");
        store.save(file, project);
        var reopened = store.open(file);
        assertEquals(library, reopened.creations());
        assertEquals(project.level().getObjects(), reopened.level().getObjects());
        assertEquals(8, reopened.level().getObjects().size());
        var second = reopened.duplicate(reopened.metadata());
        var alternate = library.withPalettes(List.of(library.palettes().getFirst().with(3, 0xe00)));
        alternate = encounter(alternate);
        second.setCreations(alternate);
        var other = directory.resolve("second.ogfproject");
        store.save(other, second);
        var jar = directory.resolve("sprites.jar");
        new EditorCampaignExportService().export(List.of(file, other),
                new EditorCampaignExportService.Request(jar, "sprite-test", "Sprites", "1.0.0", "Test", "sprites"), host);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            session.boot(rom.toPath(), game == GameId.S3K ? 2 : 0, 0, SETTINGS);
            for (int i=0; i<96; i++) session.step(IDLE);
            assertTrue(session.usesNullAudioBackend());
            var baseline = session.render();
            String output = System.getProperty("creation.pictures");
            var manager = GameServices.level();
            var module = manager.getGameModule();
            var zones = module.getZoneRegistry();
            int zone = zones.resolveZoneKey(ZoneKey.mod("sprite-test", "sprites")).orElseThrow();
            var data = zones.modZoneRuntimeContribution(zones.getLevelDataForZone(zone).getFirst().levelIndex()).levelData();
            var secondAct = zones.modZoneRuntimeContribution(zones.getLevelDataForZone(zone).getLast().levelIndex());
            assertEquals(alternate, com.openggf.game.modzone.ModZoneCreations.library(secondAct.levelData()));
            var live = assertInstanceOf(AbstractLevel.class, manager.getCurrentLevel());
            LevelCreations.install(live, com.openggf.game.modzone.ModZoneCreations.library(data));
            assertArrayEquals(baseline.pixels(), session.render().pixels(), "Private banks must preserve the entire scene");
            var managerObjects = manager.getObjectManager();
            var registry = module.createObjectRegistry();
            var actors = new ArrayList<CreationInstance>();
            int left = GameServices.camera().getX() & 0xffff, top = GameServices.camera().getY() & 0xffff;
            for (var placement : data.objects()) {
                if (!"openggf:creation".equals(placement.objectKey())) continue;
                var actor = assertInstanceOf(CreationInstance.class, registry.create(
                        placement.withPosition(left + placement.x(), top + 80)));
                managerObjects.addDynamicObject(actor);
                actors.add(actor);
            }
            assertEquals(8, actors.size());
            try (var previews = new com.openggf.editor.render.EditorObjectPreviewCache()) {
                var placed = project.level().getObjects().getFirst();
                previews.refresh(project.level(), controller.objectPalette());
                assertNotNull(previews.sprite(placed));
                controller.eyedropSpawnAtCursor();
                controller.moveSelectedSpawn(304, 136);
                assertEquals(1, project.placedCreations("light-0"));
                controller.executeCommand(project.removePlacedCreations("light-0"));
                project.setCreations(library.without("light-0"));
                previews.refresh(project.level(), controller.objectPalette());
                assertNull(previews.sprite(placed));
                assertEquals(0, project.placedCreations("light-0"));
                controller.undo();
                assertEquals(1, project.placedCreations("light-0"));
                assertNotNull(project.creations().find("light-0"));
                controller.redo();
                assertEquals(0, project.placedCreations("light-0"));
                assertNull(project.creations().find("light-0"));
                controller.undo();
                controller.undo(); // undo the earlier move
                project.setCreations(library.with(CreationDefinition.blank("light-7", "Wide", 32, 24, 4, new Hazard())));
                controller.redo();
                var changed = project.level().getObjects().getLast().authoredProperties();
                assertEquals(32, changed.width());
                assertEquals(24, changed.height());
                controller.undo();
                assertEquals(32, project.level().getObjects().getLast().authoredProperties().width());
                store.save(file, project);
                assertEquals(project.level().getObjects(), store.open(file).level().getObjects());
            }
            var player = session.player();
            place(player, actors.get(7), 0);
            actors.get(7).update(0, player);
            assertNotNull(actors.get(7).message());
            for (int frame = 0; frame < 4; frame++) {
                session.step(IDLE);
                session.renderFrame();
            }
            var picture = session.render();
            if (output != null) PngCodec.write(Path.of(output, game.code()+".png"),
                    new PixelImage(picture.width(), picture.height(), picture.pixels()));
            if (game == GameId.S2 && output != null) {
                dialogue(session, output, "ar", "مرحبًا بك في الوادي! اتبع الأضواء عبر التلال حتى تصل إلى الحديقة المخفية خلف الشلال.");
                LevelCreations.install(live, library);
            }
            var preview = EditorProjectRuntimeModule.prepare(module, reopened, 64, 64);
            assertEquals(library, LevelCreations.library(preview.loadLevelOverride(EditorProjectRuntimeModule.LEVEL_INDEX)));
            manager.loadZoneAndAct(zone, 0, LevelLoadMode.PREVIEW_CAPTURE);
            assertEquals(library, LevelCreations.library(manager.getCurrentLevel()));
            assertFalse(manager.getObjectManager().activeObjectsOfType(CreationInstance.class).isEmpty());
            managerObjects = manager.getObjectManager();
            actors.clear();
            actors.addAll(managerObjects.activeObjectsOfType(CreationInstance.class));
            actors.sort(java.util.Comparator.comparingInt(a -> a.getSpawn().x()));
            assertEquals(8, actors.size());
            player = session.player();
            var platform = actors.get(2);
            var before = platform.captureRewindState();
            for (int i=0; i<16; i++) platform.update(i, player);
            assertNotEquals(platform.getSpawn().x(), platform.getX());
            var restored = platform.recreateForRewind(new RewindRecreateContext(platform.getSpawn(), before,
                    managerObjects.getObjectServices()));
            restored.setServices(managerObjects.getObjectServices());
            restored.restoreRewindState(before);
            assertEquals(platform.getSpawn().x(), restored.getX());
            assertTrue(actors.get(0).isHighPriority());
            assertEquals(1, actors.get(0).getPriorityBucket(), "front scenery covers the player");
            assertEquals(4, platform.getPriorityBucket(), "the player draws over platforms");
            for (int i : new int[]{1,2}) {
                var floor = actors.get(i);
                place(player, floor, -26);
                for (int frame=0; frame<4 && !player.isOnObject(); frame++) session.step(IDLE);
                assertTrue(player.isOnObject(), "Landing on " + i);
                managerObjects.clearRidingObject(player);
            }
            place(player, actors.get(6), 0);
            int rings = player.getRingCount();
            session.step(IDLE);
            assertEquals(rings + 7, player.getRingCount());
            place(player, actors.get(5), 0);
            session.step(IDLE);
            assertTrue(player.getYSpeed() < -0x700);
            place(player, actors.get(4), 0);
            player.setRolling(true);
            session.step(IDLE);
            assertTrue(actors.get(4).isDestroyed());
            player.setRolling(false);
            place(player, actors.get(3), 0);
            session.step(IDLE);
            assertTrue(player.isHurt());
            manager.loadZoneAndAct(zone, 1, LevelLoadMode.PREVIEW_CAPTURE);
            assertEquals(alternate, LevelCreations.library(manager.getCurrentLevel()));
            verifyEncounter(session);
        }
    }

    private static CreationLibrary encounter(CreationLibrary library) {
        var next = library;
        for (var s : library.creations()) {
            CreationBehaviour b = switch (s.id()) {
                case "light-0" -> new Scenery(false, Actions.NONE.set(DEVICE,1).set(TRIGGER,1));
                case "light-1" -> new Solid(false, Actions.NONE.set(GATE,1));
                case "light-2" -> new Scenery(false, new Actions(java.util.Map.of(DEVICE,2,SECONDS,1,LIMIT,1),"light-3",""));
                case "light-4" -> new Enemy(Movement.STILL,0,0,false,2,
                        Actions.NONE.set(BOSS,1).set(FASTER,1).set(ATTACK,2).set(SECONDS,1));
                case "light-6" -> new Pickup(Reward.RINGS,7,Actions.NONE.set(KEY,1));
                default -> s.behaviour();
            };
            next = next.with(new CreationDefinition(s.id(),s.name(),16,16,s.palette(),s.frames(),s.animations(),s.hitbox(),b));
        }
        assertEquals(1,next.usersOf("light-3").size());
        var checked = next;
        assertThrows(IllegalArgumentException.class, () -> checked.without("light-3"));
        assertThrows(IllegalArgumentException.class, () -> checked.with(CreationDefinition.blank("light-3","Loop",16,16,0,
                new Scenery(false,new Actions(java.util.Map.of(DEVICE,2),"light-2","")))));
        return next;
    }

    private static void verifyEncounter(GameplayCaptureSession session) {
        var manager = GameServices.level().getObjectManager();
        var actors = new ArrayList<>(manager.activeObjectsOfType(CreationInstance.class));
        actors.sort(java.util.Comparator.comparingInt(a -> a.getSpawn().x()));
        var player = session.player();
        var gate = actors.get(1);
        place(player, actors.getFirst(), 0);
        gate.update(0,player);
        assertFalse(gate.isSolidFor(player));
        var rewind = manager.rewindSnapshottable();
        var beforeSwitch = rewind.capture();
        var before = com.openggf.level.objects.CreationProgress.get(manager);
        actors.getFirst().update(0,player);
        assertNotEquals(before,com.openggf.level.objects.CreationProgress.get(manager));
        place(player,gate,0);
        gate.update(1,player);
        assertFalse(gate.isSolidFor(player));
        place(player,actors.get(4),0);
        gate.update(2,player);
        assertTrue(gate.isSolidFor(player));
        var maker = actors.get(2);
        advance(maker,player,120);
        assertEquals(9,manager.activeObjectsOfType(CreationInstance.class).size());
        var afterMaker = rewind.capture();
        var boss = actors.get(4);
        advance(boss,player,1);
        assertEquals(2,boss.hitsLeft());
        boss.onPlayerAttack(player,null);
        advance(boss,player,48);
        assertEquals(1,boss.hitsLeft());
        assertEquals(10,manager.activeObjectsOfType(CreationInstance.class).size());
        var phaseTwo = rewind.capture();
        session.render();
        boss.onPlayerAttack(player,null);
        advance(boss,player,81);
        assertTrue(boss.isDestroyed());
        assertEquals(1,com.openggf.level.objects.CreationProgress.get(manager).defeated());
        actors.get(6).onTouchResponse(player,null,0);
        assertEquals(1,com.openggf.level.objects.CreationProgress.get(manager).keys());
        rewind.restore(phaseTwo);
        assertEquals(0,com.openggf.level.objects.CreationProgress.get(manager).keys());
        assertEquals(0,com.openggf.level.objects.CreationProgress.get(manager).defeated());
        assertTrue(manager.activeObjectsOfType(CreationInstance.class).stream().anyMatch(a -> a.hitsLeft()==1));
        rewind.restore(afterMaker);
        assertEquals(9,manager.activeObjectsOfType(CreationInstance.class).size());
        rewind.restore(beforeSwitch);
        assertEquals(before,com.openggf.level.objects.CreationProgress.get(manager));
        assertEquals(8,manager.activeObjectsOfType(CreationInstance.class).size());
    }

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void scriptedEncounter(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new AssertionError();
        };
        assumeTrue(rom!=null);
        var host = GameModuleRegistry.createStockModule(game);
        var source = new TestEditorProjects.Fixture(game);
        source.getChunk(1).setSolidTileAltIndex(1);
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00);
        var rules = ModLevelSettings.DEFAULT.withRule(Rule.START_RINGS,20).withRule(Rule.TIME,90)
                .withRule(Rule.FINISH_ENEMIES,1).withRule(Rule.FINISH_RINGS,5)
                .withRule(Rule.WEATHER,game==GameId.S1 ? 1 : game==GameId.S2 ? 2 : 4).withRule(Rule.INTENSITY,1);
        var doc = EditorProjectDocument.blank(TestEditorProjects.metadata(game,source).withStart(40,120)
                .withSettings(rules),source,6,4);
        var library=encounter(library());
        for (var s:library.creations()) {
            CreationBehaviour b=switch (s.id()) {
                case "light-1" -> new Solid(false,Actions.NONE.set(GATE,5));
                case "light-2" -> new Scenery(false,new Actions(java.util.Map.of(DEVICE,2,SECONDS,1,LIMIT,2,AIM,5),"light-7",""));
                case "light-4" -> s.behaviour().withActions(s.behaviour().actions().set(EFFECT,8));
                case "light-6" -> new Pickup(Reward.INVINCIBILITY,1);
                case "light-7" -> new Scenery(true);
                default -> s.behaviour();
            };
            library=library.with(new CreationDefinition(s.id(),s.name(),16,16,4,s.frames(),s.animations(),s.hitbox(),b));
        }
        var floor=CreationDefinition.blank("floor","Floor",128,16,4,new Solid(false));
        byte[] pixels=new byte[128*16];
        for(int i=0;i<pixels.length;i++) pixels[i]=(byte)(i<256 ? 3 : i<512 ? 6 : (i%128+i/128)%16<8 ? 1 : 8);
        library=library.with(new CreationDefinition("floor","Floor",128,16,4,List.of(new CreationDefinition.Frame(pixels)),
                floor.animations(),floor.hitbox(),floor.behaviour()));
        doc.setCreations(library);
        for(int x=64;x<448;x+=128) place(doc,"floor",x,184);
        place(doc,"light-0",68,152);
        place(doc,"light-1",108,152);
        place(doc,"light-2",136,42);
        place(doc,"light-6",150,152);
        place(doc,"light-4",228,152);
        place(doc,"floor",308,152);
        var store=new EditorProjectStore();
        var file=directory.resolve("arena.ogfproject");
        store.save(file,doc);
        assertEquals(rules,store.open(file).metadata().settings());
        var second=directory.resolve("next.ogfproject");
        store.save(second,doc.duplicate(doc.metadata().withSettings(ModLevelSettings.DEFAULT)));
        var jar=directory.resolve("arena.jar");
        new EditorCampaignExportService().export(List.of(file,second),
                new EditorCampaignExportService.Request(jar,"arena-test","Arena","1.0.0","Test","arena"),host);
        String root=System.getProperty("arena.pictures");
        Path out=root==null ? null : Files.createDirectories(Path.of(root,game.code()));
        try (var session=new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            if (out==null) session.enableLiveRewind();
            if (out!=null) { session.enableAudio(); session.silenceMusic(); }
            session.boot(rom.toPath(),game==GameId.S3K ? 2 : 0,0,SETTINGS);
            session.renderFrame();
            var manager=GameServices.level();
            int zone=manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("arena-test","arena")).orElseThrow();
            manager.loadZoneAndAct(zone,0,LevelLoadMode.PREVIEW_CAPTURE);
            // A shared level also names the stage it was made from.
            assertEquals(doc.playSettings(),com.openggf.level.AuthoredRules.settings(manager.getCurrentLevel()));
            rules=doc.playSettings();
            assertEquals(20,session.player().getRingCount());
            assertFalse(com.openggf.level.AuthoredRules.tryGoal(manager.getObjectManager().getObjectServices()));
            assertFalse(manager.getLevelGamestate().isTimerPaused());
            var dark=rules.withRule(Rule.DARKNESS,1);
            var arena=(AbstractLevel)manager.getCurrentLevel();
            var clear=session.render();
            com.openggf.level.AuthoredRules.install(arena,dark);
            var night=session.render();
            assertFalse(java.util.Arrays.equals(clear.pixels(),night.pixels()));
            assertArrayEquals(night.pixels(),session.render().pixels());
            com.openggf.level.AuthoredRules.install(arena,rules);
            var state = manager.getLevelGamestate();
            state.setTimerFrames(90*60);
            assertTrue(state.isTimeOver());
            state.setTimerFrames(0);
            var events = new java.util.HashSet<String>();
            if (out!=null) sampleWeather(manager,rules,game);
            var audio=GameServices.audio();
            int fps=audio.presentationFrameRate();
            try (var capture=out==null ? null : audio.beginLiveCaptureAudio(fps);
                 var pcm=out==null ? java.io.OutputStream.nullOutputStream()
                         : new java.io.BufferedOutputStream(Files.newOutputStream(out.resolve("audio.pcm")))) {
                short[] samples=capture==null ? null : new short[2*capture.maxStereoFramesPerPacket()];
                if(out!=null) Files.writeString(out.resolve("rate"),audio.outputSampleRate()+" "+fps);
                int rewindFrames=0;
                for (int frame=0;frame<480 && manager.getCurrentAct()==0;frame++) {
                    session.holdLiveRewind(rewindFrames>0);
                    int before=manager.getFrameCounter();
                    session.step(new Bk2FrameInput(frame,frame<28 ? 0 : AbstractPlayableSprite.INPUT_RIGHT,0,false,""));
                    if (rewindFrames>0) {
                        assertTrue(manager.getFrameCounter()<before);
                        rewindFrames--;
                    } else if (manager.getCurrentAct()==0) {
                        var objects=manager.getObjectManager();
                        var actors=objects.activeObjectsOfType(CreationInstance.class);
                        var progress=com.openggf.level.objects.CreationProgress.get(objects);
                        if (progress.on(0,objects.getFrameCounter()) && events.add("switch")
                                || actors.stream().anyMatch(a -> a.getSpawn().layoutIndex()<0) && events.add("maker")
                                || actors.stream().anyMatch(a -> a.hitsLeft()==1) && events.add("wound")
                                || events.contains("wound") && actors.stream().noneMatch(a -> a.hitsLeft()>0) && events.add("defeat"))
                            rewindFrames=out==null ? 3 : 0;
                    }
                    if (capture!=null) {
                        session.loop().presentOuterFrame(false,false);
                        int count=2*capture.drainPresentationFrame(samples);
                        for(int i=0;i<count;i++) { pcm.write(samples[i]&255); pcm.write((samples[i]>>>8)&255); }
                        var image=session.render();
                        PngCodec.write(out.resolve(String.format(java.util.Locale.ROOT,"%04d.png",frame)),
                                new PixelImage(image.width(),image.height(),image.pixels()));
                    }

                }
            }
            assertEquals(java.util.Set.of("maker","switch","wound","defeat"),events);
            assertEquals(1,manager.getCurrentAct());
        }
    }

    @ParameterizedTest @EnumSource(value=GameId.class,names={"S1","S2","S3K"})
    void goalsInRomLibraryProject(GameId game) throws Exception {
        var rom=switch(game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new AssertionError();
        };
        assumeTrue(rom!=null);
        var host=GameModuleRegistry.createStockModule(game);
        var rules=ModLevelSettings.DEFAULT.withRule(Rule.START_RINGS,12).withRule(Rule.FINISH_RINGS,50)
                .withRule(Rule.FINISH_ENEMIES,3);
        var jar=directory.resolve("goals.jar");
        try(var session=new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(),0,0,SETTINGS);
            for(int i=0;i<96;i++) session.step(IDLE);
            var manager=GameServices.level();
            var source=com.openggf.level.LevelObjectArt.authoringLibrary(manager.getCurrentLevel(),
                    manager.getGameModule().getObjectArtProvider());
            var doc=EditorProjectDocument.blank(TestEditorProjects.metadata(game,source).withStart(40,120)
                    .withSettings(rules),source,6,4);
            var sprites=encounter(library());
            var boss=sprites.find("light-4");
            doc.setCreations(sprites.with(new CreationDefinition(boss.id(),boss.name(),16,16,4,boss.frames(),
                    boss.animations(),boss.hitbox(),boss.behaviour().withActions(boss.behaviour().actions().set(EFFECT,8)))));
            place(doc,"light-4",152,136);
            var findings=EditorLevelCheck.check(doc,host).findings().stream().map(EditorLevelCheck.Finding::code).toList();
            assertTrue(findings.contains(EditorLevelCheck.Code.RING_SHORTAGE));
            assertTrue(findings.contains(EditorLevelCheck.Code.ENEMY_SHORTAGE));
            assertFalse(findings.contains(EditorLevelCheck.Code.NO_GOAL));
            for(int i=0;i<2;i++) place(doc,"light-4",360+40*i,136);
            for(int i=0;i<6;i++) place(doc,"light-6",340+24*i,100);
            assertTrue(EditorLevelCheck.check(doc,host).findings().stream().noneMatch(f ->
                    f.code()==EditorLevelCheck.Code.RING_SHORTAGE || f.code()==EditorLevelCheck.Code.ENEMY_SHORTAGE));
            checkStockColors(doc,host);
            var file=directory.resolve("goals.ogfproject");
            new EditorProjectStore().save(file,doc);
            new EditorCampaignExportService().export(List.of(file),
                    new EditorCampaignExportService.Request(jar,"goals","Goals","1.0.0","Test","goals"),host);
        }
        for(int width:new int[]{320,400}) {
            var settings=new GameplayCaptureSession.Settings(width,"sonic","none","off",null,null,null);
            try(var session=new GameplayCaptureSession(settings)) {
                session.applyMod(jar);
                session.boot(rom.toPath(),0,0,settings);
                session.renderFrame();
                var manager=GameServices.level();
                int zone=manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("goals","goals")).orElseThrow();
                manager.loadZoneAndAct(zone,0,LevelLoadMode.PREVIEW_CAPTURE);
                for(int n=0;n<10;n++) session.step(IDLE);
                assertEquals(12,session.player().getRingCount());
                var hud=GameServices.graphics().getUiRenderPipeline().getHudRenderManager();
                for(boolean left:new boolean[]{false,true}) {
                    com.openggf.level.objects.HudProfileAccess.setScreenLeftAnchorEnabled(hud,left);
                    if(left) assertFalse(com.openggf.level.AuthoredRules.tryGoal(manager.getObjectManager().getObjectServices()));
                    // S3K shows the label sprites one frame after its digits, so let a new anchor settle.
                    for(int n=0;n<3;n++) session.step(IDLE);
                    var image=session.render();
                    var output=System.getProperty("goals.pictures");
                    if(output!=null) PngCodec.write(Path.of(output,game.code()+"-"+width+(left?"-left":"")+".png"),
                            new PixelImage(image.width(),image.height(),image.pixels()));
                    int origin=left ? 0 : (width-320)/2;
                    int[] pixels=image.pixels();
                    for (int y:new int[]{8,24,40}) {
                        int ink=0;
                        for (int row=y;row<y+12;row++) for(int x=16;x<48;x++)
                            if (pixels[row*width+origin+x]!=pixels[row*width+origin]) ink++;
                        assertTrue(ink>30,game+" native HUD label at "+y);
                    }
                }
                com.openggf.level.objects.HudProfileAccess.setScreenLeftAnchorEnabled(hud,false);
            }
        }
    }

    /** The things of the game itself keep their colours, and the level check names them when the creator changed one. */
    private static void checkStockColors(EditorProjectDocument project, GameModule host) {
        var doc=project.duplicate(project.metadata());
        assertEquals(List.of(),stockColors(doc,host));
        int[] palettes=new int[64];
        for(int i=16;i<64;i++) {
            var color=doc.level().getPalette(i/16).getColor(i%16);
            palettes[i]=color.r;
            color.r=(byte)~color.r;
        }
        assertEquals(List.of(),stockColors(doc,host),"nothing of the game stands in the level yet");
        // Many things are drawn with the player's colours alone. Take the first that is not.
        var palette=new com.openggf.editor.EditorStockObjectPalette(host.createObjectRegistry());
        var sheets=com.openggf.level.LevelObjectArt.sheets(doc.level());
        int[] used=null;
        for(int id=1;id<256 && used==null;id++) {
            var spawn=new ObjectSpawn(300,136,id,0,0,false,136,doc.level().getObjects().size());
            var parts=palette.preview(spawn).parts();
            if(parts.size()!=1 || !sheets.containsKey(parts.getFirst().artKey())) continue;
            int[] colors=com.openggf.level.LevelObjectArt.changedColors(doc.level(),sheets.get(parts.getFirst().artKey()),parts.getFirst().paletteLine());
            assertEquals(0,colors[0]);
            if((colors[1]|colors[2]|colors[3])==0) continue;
            used=colors;
            doc.level().addObjectSpawn(spawn);
        }
        assertNotNull(used);
        var found=stockColors(doc,host);
        assertEquals(1,found.size());
        assertEquals(300,found.getFirst().jumpX());
        // Any other colour is the creator's to change.
        for(int i=16;i<64;i++) if((used[i/16]>>i%16&1)!=0) doc.level().getPalette(i/16).getColor(i%16).r=(byte)palettes[i];
        assertEquals(List.of(),stockColors(doc,host));
    }

    private static List<EditorLevelCheck.Finding> stockColors(EditorProjectDocument doc, GameModule host) {
        return EditorLevelCheck.check(doc,host).findings().stream().filter(f -> f.code()==EditorLevelCheck.Code.STOCK_COLORS_CHANGED).toList();
    }

    private static void sampleWeather(com.openggf.level.LevelManager manager, ModLevelSettings rules, GameId game) {
        var graphics=GameServices.graphics();
        for (int kind=1;kind<=5;kind++) {
            var weather=rules.withRule(Rule.WEATHER,kind).withRule(Rule.INTENSITY,2);
            long[] samples=new long[101];
            for (int i=0;i<samples.length;i++) {
                long start=System.nanoTime();
                com.openggf.game.presentation.LevelWeather.render(manager,graphics,320,weather);
                graphics.flushScreenSpace();
                samples[i]=System.nanoTime()-start;
            }
            java.util.Arrays.sort(samples);
            System.out.println("WEATHER "+game+" kind="+kind+" medianNs="+samples[50]+" p95Ns="+samples[95]);
        }
    }

    private static void place(EditorProjectDocument doc,String id,int x,int y) {
        var s=doc.creations().find(id);
        doc.level().addObjectSpawn(new ObjectSpawn(x,y,0,0,0,false,y,doc.level().getObjects().size(),"openggf","openggf:creation",
                new Creation(s.width(),s.height(),id)));
    }

    private static void dialogue(GameplayCaptureSession session, String output, String tag, String message)
            throws Exception {
        var previous = HostTextContext.current();
        var level = (AbstractLevel) GameServices.level().getCurrentLevel();
        var library = LevelCreations.library(level);
        var s = library.find("light-7");
        try {
            HostTextContext.activate(TextLanguage.of(tag.split("-")[0]));
            LevelCreations.install(level, library.with(new CreationDefinition(s.id(), s.name(), s.width(), s.height(),
                    s.palette(), s.frames(), s.animations(), s.hitbox(), new Talker(message, false))));
            var image = session.render();
            PngCodec.write(Path.of(output, tag + ".png"), new PixelImage(image.width(), image.height(), image.pixels()));
        } finally {
            HostTextContext.activate(previous);
            LevelCreations.install(level, library);
        }
    }

    @org.junit.jupiter.api.Test
    void terrainLaunchesAndRewards() throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(rom != null, "Configured host ROM required");
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "none", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(rom.toPath(), 0, 0, settings);
            for (int i = 0; i < 96; i++) session.step(IDLE);
            var manager = GameServices.level();
            var level = (AbstractLevel) manager.getCurrentLevel();
            LevelCreations.install(level, library());
            var player = session.player();
            int x = GameServices.camera().getX() + 150;
            int y = GameServices.camera().getY() + 72;
            var objects = manager.getObjectManager();
            var output = System.getProperty("creation.pictures");
            if (output != null) {
                var talker = actor("light-7", x, y, 0);
                objects.addDynamicObject(talker);
                place(player, talker, 0);
                talker.update(0, player);
                var hud = GameServices.graphics().getUiRenderPipeline().getHudRenderManager();
                String japanese = "ようこそ！谷に光る小さな明かりをたどってください。丘を越えたら、滝の向こうに秘密の庭があります。";
                session.step(IDLE);
                dialogue(session, output, "ja", japanese);
                com.openggf.level.objects.HudProfileAccess.setScreenLeftAnchorEnabled(hud, true);
                session.step(IDLE);
                dialogue(session, output, "ja-left", japanese);
                com.openggf.level.objects.HudProfileAccess.setScreenLeftAnchorEnabled(hud, false);
                measure(session, x, y);
            }
            var platform = variant(new Platform(0, 0, 64, true, true), x, y, 0);
            objects.addDynamicObject(platform);
            place(player, platform, -26);
            for (int i = 0; i < 32; i++) session.step(IDLE);
            assertTrue(player.isOnObject());
            assertTrue(platform.getY() > y);
            assertEquals(platform.getY() - 27, player.getCentreY(), 2);
            for (int i = 0; i < 100 && platform.getY() != y; i++) session.step(IDLE);
            assertEquals(y, platform.getY());
            assertFalse(player.isOnObject());

            for (var direction : Direction.values()) for (int flags = 0; flags < 4; flags++) {
                var spring = variant(new Spring(direction, 0x900), x, y, flags);
                place(player, spring, 0);
                player.setYSpeed((short) 0);
                player.setMoveLockTimer(0);
                player.setSpringing(0);
                spring.onTouchResponse(player, null, 0);
                int dx = switch (direction) { case LEFT, UP_LEFT -> -1; case RIGHT, UP_RIGHT -> 1; default -> 0; };
                int dy = switch (direction) { case LEFT, RIGHT -> 0; case DOWN -> 1; default -> -1; };
                assertEquals(dx * ((flags & 1) == 0 ? 0x900 : -0x900), player.getXSpeed());
                assertEquals(dy * ((flags & 2) == 0 ? 0x900 : -0x900), player.getYSpeed());
                assertTrue(dy == 0 ? player.getMoveLockTimer() > 0 : player.getSpringing(), direction.name());
            }
            for (boolean powered : new boolean[]{true, false}) {
                player.setSuperSonic(powered);
                for (var reward : Reward.values()) {
                    int rings = player.getRingCount(), lives = GameServices.gameState().getLives();
                    var pickup = variant(new Pickup(reward, 5), x, y, 0);
                    pickup.onTouchResponse(player, null, 0);
                    pickup.onTouchResponse(player, null, 1);
                    assertTrue(pickup.isDestroyed());
                    switch (reward) {
                        case RINGS -> assertEquals(rings + 5, player.getRingCount());
                        case EXTRA_LIFE -> assertEquals(lives + 1, GameServices.gameState().getLives());
                        case SHIELD -> assertEquals(!powered, player.hasShield());
                        case SPEED_SHOES -> {
                            assertTrue(player.hasSpeedShoes());
                            player.deactivateSpeedShoes();
                        }
                        case INVINCIBILITY -> assertEquals(!powered, player.getInvincibleFrames() > 0);
                    }
                }
            }
            var enemy = variant(new Enemy(Movement.STILL, 0, 0, false, 3), x, y, 0);
            for (int hit = 1; hit <= 3; hit++) {
                enemy.onPlayerAttack(player, null);
                assertEquals(hit == 3, enemy.isDestroyed());
                if (hit < 3) {
                    enemy.onPlayerAttack(player, null);
                    assertEquals(0, enemy.getCollisionFlags());
                    advance(enemy, player, 48);
                    assertEquals(1, enemy.getCollisionFlags());
                }
            }
            manager.setLevel(new Course());
            checkMotion(player);
            checkBlocks(player);
        }
    }

    private static CreationInstance actor(String id, int x, int y, int flags) {
        var spawn = new ObjectSpawn(x, y, 0, 0, flags, false, y, -1, "openggf", "openggf:creation",
                new Creation(16, 16, id));
        var actor = new CreationInstance(spawn);
        actor.setServices(GameServices.level().getObjectManager().getObjectServices());
        return actor;
    }

    private static CreationInstance variant(CreationBehaviour behaviour, int x, int y, int flags) {
        var level = (AbstractLevel) GameServices.level().getCurrentLevel();
        LevelCreations.install(level, LevelCreations.library(level).with(
                CreationDefinition.blank("motion", "Motion", 16, 16, 0, behaviour)));
        return actor("motion", x, y, flags);
    }

    private static void advance(CreationInstance actor, AbstractPlayableSprite player, int ticks) {
        for (int i = 0; i < ticks; i++) actor.update(i, player);
    }

    /** Real foreground collision. A 16px hill between two flats, a wall at 224 and an isolated island. */
    static final class Course extends TestEditorProjects.Fixture {
        Course() {
            super(GameId.S2);
            byte[] solid = new byte[16], slope = new byte[16];
            java.util.Arrays.fill(solid, (byte) 16);
            for (int i = 0; i < 16; i++) slope[i] = (byte) (i + 1);
            solidTiles = new SolidTile[]{solidTiles[0], new SolidTile(1, solid, solid, (byte) 0),
                    new SolidTile(2, slope, slope, (byte) 0xe0)};
            solidTileCount = 3;
            chunks = new Chunk[]{chunks[0], chunks[1], new Chunk()};
            chunkCount = 3;
            chunks[1].setSolidTileIndex(1);
            chunks[2].setSolidTileIndex(2);
            blocks[1] = new com.openggf.level.Block(8);
            for (int i = 0; i < 8; i++) blocks[1].setChunkDesc(i, 4, new ChunkDesc(0x3001));
            blocks[1].setChunkDesc(2, 3, new ChunkDesc(0x1002));
            blocks[1].setChunkDesc(3, 3, new ChunkDesc(0x1402));
            blocks[1].setChunkDesc(6, 3, new ChunkDesc(0x3001));
            blocks = new com.openggf.level.Block[]{blocks[0], blocks[1], new com.openggf.level.Block(8)};
            blockCount = 3;
            blocks[2].setChunkDesc(3, 4, new ChunkDesc(0x3001));
            map.setValue(0, 2, 1, (byte) 2);
        }
    }

    private static void checkMotion(AbstractPlayableSprite player) {
        var walker = variant(new Enemy(Movement.WALK, 256, 200, true, 1), 144, 183, 0);
        advance(walker, player, 32);
        assertEquals(176, walker.getX());
        assertEquals(167, walker.getY(), 1);
        advance(walker, player, 24);
        assertEquals(183, walker.getY(), 1);
        advance(walker, player, 32);
        assertTrue(walker.getX() < 215 && walker.getX() > 190, "turned at wall: " + walker.getX());
        advance(walker, player, 80);
        assertTrue(walker.getX() > 136 && walker.getY() == 183, "turned at edge: " + walker.getX());
        var drop = variant(new Enemy(Movement.WALK, 256, 200, false, 1), 144, 183, 1);
        advance(drop, player, 32);
        assertTrue(drop.getX() < 128 && drop.getY() > 183);
        var hop = variant(new Enemy(Movement.HOP, 256, 200, true, 1), 152, 183, 1);
        advance(hop, player, 22);
        assertTrue(hop.getY() < 140 && hop.getX() > 160);
        advance(hop, player, 24);
        assertEquals(183, hop.getY(), 1);
        var island = variant(new Enemy(Movement.HOP, 256, 200, true, 1), 312, 183, 0);
        advance(island, player, 22);
        assertTrue(island.getY() < 140);
        assertEquals(312, island.getX());
        var flyer = variant(new Enemy(Movement.FLY, 256, 16, true, 1), 144, 110, 0);
        for (int i = 0; i < 120; i++) {
            flyer.update(i, player);
            assertTrue(Math.abs(flyer.getX() - 144) <= 16 && Math.abs(flyer.getY() - 110) <= 8);
            if (i == 29) assertEquals(118, flyer.getY());
        }
        var chase = variant(new Enemy(Movement.CHASE, 256, 32, false, 1), 144, 110, 0);
        place(player, chase, 32);
        advance(chase, player, 16);
        assertEquals(126, chase.getY());
        place(player, chase, 33);
        advance(chase, player, 16);
        assertEquals(126, chase.getY());
    }

    /** A 128 pixel floor in the open air with its top at 92, so that a 16 pixel sprite stands on it at 84. */
    private static void checkBlocks(AbstractPlayableSprite player) {
        GameServices.camera().setX((short) 0);
        GameServices.camera().setY((short) 0);
        com.openggf.level.objects.AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        NativePositionOps.writeXPosResetSubpixel(player, 24);
        NativePositionOps.writeYPosResetSubpixel(player, 24);
        var objects = GameServices.level().getObjectManager();
        var floor = block("floor", 128, 16, new Solid(false), 200, 100);

        record Kind(String name, CreationBehaviour behaviour, boolean wall) { }
        for (var kind : List.of(new Kind("solid", new Solid(false), true),
                new Kind("lift", new Platform(0, 0, 64, false, false), true),
                new Kind("crumble", new Platform(0, 0, 64, false, true), true),
                new Kind("button", new Scenery(false, Actions.NONE.set(DEVICE, 1)), true),
                new Kind("shown", new Solid(false, Actions.NONE.set(GATE, 5)), true),
                new Kind("not shown", new Solid(false, Actions.NONE.set(GATE, 1)), false),
                new Kind("only a top", new Solid(true), false))) {
            var crate = block("crate", 16, 16, kind.behaviour(), 240, 84);
            crate.update(0, player);
            var walker = sprite("walker", 16, 16, new Enemy(Movement.WALK, 256, 200, true, 1), 200, 84);
            int least = 999, most = 0;
            for (int i = 0; i < 240; i++) {
                walker.update(i, player);
                assertEquals(84, walker.getY(), kind.name());
                least = Math.min(least, walker.getX());
                most = Math.max(most, walker.getX());
            }
            assertEquals(136, least, "turned at the end of the floor: " + kind.name());
            assertEquals(kind.wall() ? 224 : 264, most, kind.name());
            objects.removeDynamicObject(crate);
        }

        var roof = block("roof", 128, 16, new Solid(false), 200, 40);
        var hopper = sprite("hopper", 16, 16, new Enemy(Movement.HOP, 128, 200, false, 1), 180, 84);
        int highest = 999, landings = 0;
        for (int i = 0, before = 84; i < 90; i++, before = hopper.getY()) {
            hopper.update(i, player);
            highest = Math.min(highest, hopper.getY());
            if (before < 84 && hopper.getY() == 84) landings++;
        }
        assertEquals(56, highest, "bumped its head");
        assertTrue(landings > 1, "and came down on the floor");
        objects.removeDynamicObject(roof);

        var pillar = block("pillar", 16, 64, new Solid(false), 190, 50);
        NativePositionOps.writeXPosResetSubpixel(player, 230);
        NativePositionOps.writeYPosResetSubpixel(player, 50);
        var chaser = sprite("chaser", 16, 16, new Enemy(Movement.CHASE, 256, 200, false, 1), 150, 50);
        advance(chaser, player, 60);
        assertEquals(174, chaser.getX(), "stopped at the pillar");
        objects.removeDynamicObject(pillar);

        var target = block("crate", 16, 16, new Solid(false), 240, 84);
        for (boolean bounces : new boolean[]{false, true}) {
            var shot = thrown(player, bounces);
            int most = 0;
            for (int i = 0; i < 60 && !shot.isDestroyed(); i++) {
                shot.update(i, player);
                most = Math.max(most, shot.getX());
            }
            assertEquals(!bounces, shot.isDestroyed());
            assertTrue(most > 200 && most <= 231, "met the crate: " + most);
            if (bounces) assertTrue(shot.getX() < 200, "came back: " + shot.getX());
        }
        objects.removeDynamicObject(target);
        objects.removeDynamicObject(floor);
        NativePositionOps.writeXPosResetSubpixel(player, 24);
        checkRide(player);
    }

    /** A lift takes the walker on it along, and a rewound level goes on in exactly the same way. */
    private static void checkRide(AbstractPlayableSprite player) {
        var objects = GameServices.level().getObjectManager();
        var lift = block("lift", 64, 16, new Platform(80, -24, 128, false, false), 100, 100);
        block("crate", 16, 16, new Solid(false), 214, 60);
        var walker = sprite("walker", 16, 16, new Enemy(Movement.WALK, 0, 8, true, 1), 100, 84);
        objects.addDynamicObject(walker);
        for (int i = 0; i < 64; i++) {
            lift.update(i, player);
            walker.update(i, player);
            assertEquals(lift.getX(), walker.getX(), 1);
            assertEquals(lift.getY() - 16, walker.getY(), 1);
        }
        assertEquals(180, lift.getX());
        objects.removeDynamicObject(walker);
        walker = sprite("runner", 16, 16, new Enemy(Movement.WALK, 200, 60, true, 1), 184, 60);
        objects.addDynamicObject(walker);
        var rewind = objects.rewindSnapshottable();
        moves(player, 10);
        var before = rewind.capture();
        var first = moves(player, 150);
        rewind.restore(before);
        assertEquals(first, moves(player, 150));
        assertTrue(new java.util.HashSet<>(first).size() > 60, "it did move");
    }

    private static List<String> moves(AbstractPlayableSprite player, int frames) {
        var places = new ArrayList<String>();
        for (int i = 0; i < frames; i++) {
            var actors = GameServices.level().getObjectManager().activeObjectsOfType(CreationInstance.class).stream()
                    .filter(a -> List.of("lift", "crate", "runner").contains(((Creation) a.getSpawn().authoredProperties()).creationId()))
                    .sorted(java.util.Comparator.comparingInt(CreationInstance::getSlotIndex)).toList();
            assertEquals(3, actors.size());
            for (var actor : actors) actor.update(i, player);
            places.add(actors.stream().map(a -> a.getX() + "," + a.getY()).toList().toString());
        }
        return places;
    }

    private static CreationInstance thrown(AbstractPlayableSprite player, boolean bounces) {
        var objects = GameServices.level().getObjectManager();
        var actions = Actions.NONE.set(ATTACK, 1).set(SECONDS, 1).set(BOUNCE, bounces ? 1 : 0);
        var thrower = sprite("thrower", 16, 16, new Enemy(Movement.STILL, 0, 0, false, 1, actions), 150, 84);
        var before = objects.activeObjectsOfType(CreationInstance.class);
        advance(thrower, player, 70);
        return objects.activeObjectsOfType(CreationInstance.class).stream().filter(a -> !before.contains(a)).findFirst().orElseThrow();
    }

    private static CreationInstance block(String id, int width, int height, CreationBehaviour behaviour, int x, int y) {
        var block = sprite(id, width, height, behaviour, x, y);
        GameServices.level().getObjectManager().addDynamicObject(block);
        return block;
    }

    private static CreationInstance sprite(String id, int width, int height, CreationBehaviour behaviour, int x, int y) {
        var level = (AbstractLevel) GameServices.level().getCurrentLevel();
        LevelCreations.install(level, LevelCreations.library(level).with(CreationDefinition.blank(id, id, width, height, 0, behaviour)));
        var sprite = new CreationInstance(new ObjectSpawn(x, y, 0, 0, 0, false, y, -1, "openggf", "openggf:creation", new Creation(width, height, id)));
        sprite.setServices(GameServices.level().getObjectManager().getObjectServices());
        return sprite;
    }

    private static void measure(GameplayCaptureSession session, int x, int y) {
        var actors = new CreationInstance[40];
        for (int i = 0; i < actors.length; i++)
            actors[i] = actor("light-" + (i % 7), x - 100 + i % 10 * 22, y + i / 10 * 22, i % 4);
        var graphics = GameServices.graphics();
        var player = session.player();
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        // Warm a full batch first. Compare fixed batch overhead separately from update and submission.
        for (int count : new int[]{40, 0, 1, 20, 40, 40}) {
            long updates = 0, draws = 0;
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int frame = 0; frame < 600; frame++) {
                graphics.beginPatternBatch();
                long start = threads.getCurrentThreadAllocatedBytes();
                for (int i = 0; i < count; i++) actors[i].update(frame, player);
                long split = threads.getCurrentThreadAllocatedBytes();
                for (int i = 0; i < count; i++) actors[i].appendRenderCommands(List.of());
                updates += split - start;
                draws += threads.getCurrentThreadAllocatedBytes() - split;
                graphics.flushPatternBatch();
                graphics.flush();
            }
            long bytes = threads.getCurrentThreadAllocatedBytes() - before;
            System.out.printf("%d creations, 600 frames: %d bytes/frame (%d update, %d draw, %d batch)%n",
                    count, bytes / 600, updates / 600, draws / 600, (bytes - updates - draws) / 600);
        }
    }

    private static void place(AbstractPlayableSprite player, CreationInstance actor, int offset) {
        NativePositionOps.writeXPosResetSubpixel(player, actor.getX());
        NativePositionOps.writeYPosResetSubpixel(player, actor.getY()+offset);
        player.setAir(true);
        player.setOnObject(false);
        player.setXSpeed((short)0);
        player.setYSpeed((short)0x100);
    }

    private static CreationLibrary library() {
        int[] colors = {0, 0x224, 0xeee, 0x0ce, 0xea0, 0x46e, 0x84e, 0x6e6, 0xee4, 0x88e, 0xe8a, 0, 0, 0, 0, 0};
        var library = new CreationLibrary(List.of(new CreationPalette("Glow", colors)), List.of());
        int i = 0;
        for (var behaviour : List.<CreationBehaviour>of(new Scenery(true), new Solid(false),
                new Platform(12, 0, 64, true, false), new Hazard(), new Enemy(Movement.STILL, 0, 0, false, 1),
                new Spring(Direction.UP, 0x900), new Pickup(Reward.RINGS, 7),
                new Talker("Hello! Follow the glowing lights across the valley to find the hidden garden.", false))) {
            byte[] pixels = new byte[256];
            for (int y=1; y<15; y++) for (int x=1; x<15; x++) {
                int d = Math.abs(2*x-15) + Math.abs(2*y-15);
                if (d > 20) continue;
                pixels[y*16+x] = (byte)(d >= 18 || x==1 || y==1 || x==14 || y==14 ? 1
                        : y<5 && x<8 ? 2 : (x==6 || x==10) && y>=6 && y<=9 ? 1 : 3+i);
            }
            var s = CreationDefinition.blank("light-"+i, "Light "+i, 16, 16, 4, behaviour);
            library = library.with(new CreationDefinition(s.id(), s.name(), 16, 16, 4,
                    List.of(new CreationDefinition.Frame(pixels)), s.animations(), s.hitbox(), behaviour));
            i++;
        }
        return library;
    }
}
