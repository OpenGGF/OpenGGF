package com.openggf.game.soniccd.objects;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * What every placed Sonic CD object draws when it first shows, one line per stage, object, subtype and layer.
 * Purpose: the source for the editor's pictures of these objects ({@code CdObjectPreviews}). Inputs: the disc,
 * {@code -Dopenggf.cd.stages=R11.*}, {@code -Dopenggf.cd.pictures=<file>}. Run by name. Origin: creator studio, 2026-12-24.
 */
final class CdObjectPictureSurvey {
    /** @param drawn the parts as {@code key#frame@dx,dy[hv]:palette}, or "-" while nothing shows */
    record Seen(ObjectSpawn spawn, int layer, String name, String type, String drawn) { }

    @Test
    void whatPlacedObjectsDraw() throws Exception {
        String stages = System.getProperty("openggf.cd.stages", "R..A");
        Path output = Path.of(System.getProperty("openggf.cd.pictures", "target/cd-object-pictures.tsv")).toAbsolutePath();
        var lines = new ArrayList<String>();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue()); var boot = new HeadlessGameBoot(320, 224)) {
            for (var payload : CdStagePayload.values()) if (payload.name().matches(stages)) for (var seen : stage(boot, disc, payload))
                lines.add("%s\t%02X\t%s\t%02X\t%d\t%d,%d\t%d\t%s\t%s".formatted(payload, seen.spawn().objectId(), seen.name(), seen.spawn().subtype(),
                        seen.layer(), seen.spawn().x(), seen.spawn().y(), seen.spawn().renderFlags(), seen.type(), seen.drawn()));
        }
        Files.write(output, lines);
    }

    /** Boots {@code payload} and plays beside each distinct object, subtype and layer it places until that object draws. */
    static List<Seen> stage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload) throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var registry = GameServices.module().createObjectRegistry();
        var sonic = GameServices.camera().getFocusedSprite();
        var runner = new HeadlessTestRunner(sonic);
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
        var art = GameServices.module().getGameService(CdObjectArtProvider.class);
        var known = new HashSet<String>();
        var all = new ArrayList<Seen>();
        for (ObjectSpawn spawn : List.copyOf(level.getObjects())) {
            if (!known.add(spawn.objectId() + " " + spawn.subtype() + " " + level.subtype2(spawn))) continue;
            Seen seen = null;
            for (int attempt = 0; attempt < 6 && (seen == null || seen.drawn().equals("-")); attempt++) {
                // A tunnel or a hole that has caught Sonic would be steering someone who is no longer there.
                if (attempt > 0 && sonic.isObjectControlled()) { runner.stepIdleFrames(4); seen = look(spawn, level.subtype2(spawn), registry.getPrimaryName(spawn.objectId()), art); continue; }
                sonic.setObjectControlled(false);
                sonic.setCentreX((short) Math.max(0x40, spawn.x() - 0x60));
                sonic.setCentreY((short) Math.max(0x20, spawn.y() - 0x30));
                sonic.setXSpeed((short) 0); sonic.setYSpeed((short) 0); sonic.setGSpeed((short) 0);
                GameServices.camera().updatePosition(true);
                if (attempt == 0) GameServices.level().getObjectManager().reset(GameServices.camera().getX());
                runner.stepIdleFrames(attempt == 0 ? 2 : 4);
                seen = look(spawn, level.subtype2(spawn), registry.getPrimaryName(spawn.objectId()), art);
            }
            all.add(seen);
        }
        return all;
    }

    private static Seen look(ObjectSpawn spawn, int layer, String name, CdObjectArtProvider art) {
        String type = "";
        for (var object : List.copyOf(GameServices.level().getObjectManager().getActiveObjects())) {
            if (object.isDestroyed() || object.getSpawn() == null || object.getSpawn().layoutIndex() != spawn.layoutIndex()
                    || object.getSpawn().x() != spawn.x() || object.getSpawn().objectId() != spawn.objectId()) continue;
            type = object.getClass().getSimpleName();
            var parts = new ArrayList<String>();
            var captured = SpriteFrameCaptureInternalAccess.capture(() -> object.appendRenderCommands(new ArrayList<>()));
            for (var call : captured.calls()) {
                if (!(call instanceof SpriteFrameCaptureInternalAccess.FrameCall frame)) { parts.add("raw"); continue; }
                String key = art.getRendererKeys().stream().filter(k -> art.getRenderer(k) == frame.renderer()).findFirst().orElse("?");
                parts.add("%s#%d@%d,%d%s%s:%s".formatted(key, frame.frameIndex(), frame.originX() - spawn.x(), frame.originY() - spawn.y(),
                        frame.hFlip() ? "h" : "", frame.vFlip() ? "v" : "",
                        frame.paletteOverride() < 0 || frame.paletteOverride() == frame.sheet().getPaletteIndex() ? "-" : String.valueOf(frame.paletteOverride())));
            }
            if (!parts.isEmpty()) return new Seen(spawn, layer, name, type, String.join(" ", parts));
        }
        return new Seen(spawn, layer, name, type.isEmpty() ? "-" : type, "-");
    }
}
