package com.openggf.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.StageplayStore;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.stageplay.runtime.StageplayLiveWorld;
import com.openggf.stageplay.runtime.StageplayRomTransport;
import com.openggf.stageplay.runtime.StageplayPreviewAssets;
import com.openggf.stageplay.runtime.StageplayResources;
import com.openggf.stageplay.runtime.StageplayProcessInput;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

/** Isolated, no-device live preview worker. One document then frame requests on stdin; JSONL on stdout. */
public final class StageplayPreviewTool {
    private StageplayPreviewTool() { }
    public static void main(String[] args) throws Exception {
        var output = System.out; System.setOut(System.err);
        var json = new ObjectMapper();
        var paths = new LinkedHashMap<String, Path>();
        boolean descriptor = Arrays.equals(args, new String[]{"--rom-descriptor"});
        for (int i=0;!descriptor && i<args.length;i+=2) {
            if (i+1==args.length || !StockGameCatalog.isStockCode(args[i])) throw new IllegalArgumentException("Expected stock game and media path pairs");
            paths.put(args[i],Path.of(args[i+1]));
        }
        try (var input = new StageplayProcessInput(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            var sourceDescriptor = descriptor ? input.readLine(StageplayRomTransport.MAX_DESCRIPTOR_CHARS) : null;
            String encoded = input.readLine(StageplayStore.MAX_BYTES * 2);
            if (encoded == null || encoded.length() > StageplayStore.MAX_BYTES * 2) throw new IllegalArgumentException("Missing/big preview document");
            var scene = StageplayStore.decodeScene(Base64.getDecoder().decode(encoded));
            var document = scene.document();
            var assets = descriptor ? StageplayPreviewAssets.decode(input.readLine(StageplayPreviewAssets.MAX_DESCRIPTOR_CHARS),scene)
                    : StageplayPreviewAssets.source(null,null);
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
            // Films record at full level whatever volumes the player saved.
            config.setSessionOverride(SonicConfiguration.AUDIO_MUSIC_VOLUME, 100);
            config.setSessionOverride(SonicConfiguration.AUDIO_SFX_VOLUME, 100);
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            try (var library = descriptor ? StageplayRomTransport.openLibrary(sourceDescriptor,document.set().gameId()) : SceneRomLibrary.open(paths);
                 var boot = new HeadlessGameBoot(document.width(),document.height(),document.width(),document.height(),320,224)) {
                boot.setBootToTitle(true);
                var source = library.source(document.set().gameId());
                if (source.rom().isPresent())
                    boot.boot(com.openggf.data.RomByteReader.fromRom(source.rom().orElseThrow()),
                            "Stageplay StageplayPreviewTool " + document.set().gameId(), document.set().zone(), document.set().act());
                else boot.boot(source, library.module(document.set().gameId()), document.set().zone(), document.set().act());
                try (var resources = new StageplayResources(library,false);
                     var pixels = new GlReadPixelsGrabber(document.width(), document.height())) {
                    assets.apply(resources);
                    var world = StageplayLiveWorld.adoptOffline(library,com.openggf.game.session.SessionManager.getCurrentGameplayMode());
                    resources.setLiveWorld(world);
                    var audio=GameServices.audio();
                    int audioFrame=-1, rate=audio.outputSampleRate();
                    byte[] packet=new byte[0];
                    short[] pcm=new short[(rate/60+2)*2];
                    var audioWorld=com.openggf.game.session.SessionManager.getCurrentGameplayMode();
                    String line;
                    try {
                    while ((line=input.readLine(com.openggf.stageplay.StageplayGround.MAX_BATCH_CHARS + 1024))!=null) {
                        try {
                            if (line.length()>com.openggf.stageplay.StageplayGround.MAX_BATCH_CHARS + 1024) throw new IllegalArgumentException("Invalid preview request");
                            var request=json.readTree(line);
                            int frame=request.path("frame").intValue();
                            if (!request.path("frame").isInt()) throw new IllegalArgumentException("Preview frame must be an integer");
                            if (frame<0 || frame>=document.durationFrames()) throw new IllegalArgumentException("Frame outside scene");
                            if (request.has("ground")) {
                                var batch = com.openggf.stageplay.StageplayGround.Json.decodeBatch(request.get("ground").toString(),document);
                                var report = resources.ground(document,frame,batch,() -> Thread.currentThread().isInterrupted());
                                output.println(json.writeValueAsString(Map.of("ground",json.readTree(com.openggf.stageplay.StageplayGround.Json.encode(report)))));
                                output.flush(); continue;
                            }
                            var authored=StageplayTimeline.sample(document,frame);
                            var sample=resources.resolveFrame(scene,authored);
                            var current=com.openggf.game.session.SessionManager.getCurrentGameplayMode();
                            if (current!=audioWorld) {
                                audio.endCaptureMode(); audio.beginCaptureMode(rate,60); audioWorld=current; audioFrame=-1;
                            }
                            if (audioFrame!=frame) {
                                // Authored music/voices stay with the editor; transport only native SFX from this no-device host.
                                audio.stopMusic(); HeadlessGameBoot.presentHeadlessOuterAudioFrame();
                                int count=audio.drainCaptureFrame(pcm)*2;
                                var bytes=java.nio.ByteBuffer.allocate(count*2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                                bytes.asShortBuffer().put(pcm,0,count); packet=bytes.array(); audioFrame=frame;
                            }
                            var view = sample.camera();
                            var base = sample.baseCamera();
                            if (request.has("camera")) {
                                var requested=json.treeToValue(request.get("camera"),StageplayTimeline.CameraPose.class);
                                // Recover the draft's unshaken framing before clipping either layer.
                                // Use authored shake: the native sample may already have clipped it at an edge.
                                double shakeX=authored.camera().x()-authored.baseCamera().x(),
                                        shakeY=authored.camera().y()-authored.baseCamera().y();
                                base=world.boundedCamera(new StageplayTimeline.CameraPose(
                                        requested.x()-shakeX,requested.y()-shakeY,requested.zoom()));
                                view=world.presentedCamera(new StageplayTimeline.CameraPose(
                                        base.x()+shakeX,base.y()+shakeY,base.zoom()));
                            }
                            resources.drawLiveWorld(sample,view);
                            if (!view.equals(sample.camera()) || !base.equals(sample.baseCamera())) {
                                sample=new StageplayTimeline.Frame(sample.frame(),sample.actors(),view,sample.captions(),sample.set(),sample.transition(),
                                        base,sample.dialogue(),sample.puppets(),sample.world());
                            }
                            output.println(json.writeValueAsString(Map.of("sample",sample,"rgba",Base64.getEncoder().encodeToString(pixels.grab()),"pcm",packet,"sampleRate",rate,
                                    "objectInspection",world.objectInspection())));
                            output.flush();
                        } catch (IOException | IllegalArgumentException failure) {
                            output.println(json.writeValueAsString(Map.of("error",Objects.toString(failure.getMessage(),failure.getClass().getName())))); output.flush();
                        }
                    }
                    } finally { audio.endCaptureMode(); }
                }
            }
        }
    }
}
