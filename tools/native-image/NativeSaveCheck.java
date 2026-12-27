package com.openggf.tools.nativeimage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.editor.persistence.EditorSaveEnvelope;
import com.openggf.editor.persistence.EditorSaveEnvelopeV3;
import com.openggf.editor.persistence.EditorSavePayload;
import com.openggf.editor.persistence.EditorSavePayloadV1;
import com.openggf.editor.persistence.EditorSavePayloadV3;
import com.openggf.editor.persistence.ObjectSpawnStateV3;
import com.openggf.game.save.SaveManager;
import com.openggf.game.soniccd.backupram.CdBackupRamHost;
import com.openggf.game.soniccd.backupram.CdBackupRamVolume;
import com.openggf.net.protocol.ControlJsonCodec;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.Protocol;
import com.openggf.mods.ModApiVersion;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tools.modsdk.ArtConverter;
import com.openggf.tools.modsdk.JarPackager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.jar.JarFile;

/**
 * Run on the build JVM and again by the packaged --audit, without media or a player profile.
 * The reference bytes come from the same build, never from an earlier release's save format.
 */
final class NativeSaveCheck {
    private NativeSaveCheck() {}

    static ObjectNode exercise() throws Exception {
        var json = new ObjectMapper();
        var samples = json.createObjectNode();
        Path root = Files.createTempDirectory("openggf-save-check-");
        try {
            var data = new LinkedHashMap<String, Object>();
            data.put("zone", 1);
            data.put("mainCharacter", "sonic");
            data.put("sidekicks", List.of("tails"));
            data.put("lives", 4);
            new SaveManager(root).writeSlot("s3k", 1, data);
            var loaded = new SaveManager(root).readSlotSummary("s3k", 1);
            if (!loaded.isLoadable() || !data.equals(loaded.payload())) {
                throw new IOException("Cannot reload the cartridge save");
            }
            samples.put("slot", Files.readString(root.resolve("s3k/slot1.json")));

            byte[] internal = CdBackupRamVolume.formatted(CdBackupRamVolume.INTERNAL_BYTES).image();
            CdBackupRamHost.durable(root).commit(new CdBackupRamHost.Images(internal, null));
            var images = CdBackupRamHost.durable(root).load().orElseThrow();
            if (!Arrays.equals(internal, images.internal()) || images.cartridge() != null) {
                throw new IOException("Cannot reload the internal backup RAM");
            }
            samples.put("backup", Files.readString(root.resolve("soniccd/slot0.json")));
            samples.put("art", importedArt(root));
            samples.put("campaign", packagedMod(root));
        } finally {
            try (var files = Files.walk(root)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }

        var blocks = List.of(new EditorSavePayload.BlockState(0, new int[] {1, 2}));
        var chunks = List.of(new EditorSavePayload.ChunkState(2, new int[] {3, 4}));
        var cells = List.of(new EditorSavePayload.MapCell(0, 1, 2, 3));
        var rings = List.of(new EditorSavePayload.RingState(1, 24, 16, null));
        var legacy = new EditorSavePayloadV1(blocks, chunks, cells);
        var stock = new EditorSavePayload(blocks, chunks, cells,
                List.of(new EditorSavePayload.ObjectState(1, 24, 16, 2, 0, 0, false, 16)), rings);
        var keyed = new EditorSavePayloadV3(blocks, chunks, cells,
                List.of(new ObjectSpawnStateV3(1, 24, 16, null, "test:object", 0, 0, false, 16, null)), rings);
        samples.put("legacy", roundTrip(json, legacy));
        samples.put("stock", roundTrip(json, new EditorSaveEnvelope(2, "s1", 0, 0, "fixed", stock, hash(json, stock))));
        samples.put("keyed", roundTrip(json, new EditorSaveEnvelopeV3(3, "s1", 0, 0, "fixed", keyed, hash(json, keyed))));

        var codec = new ControlJsonCodec();
        var greeting = new ControlMessage.Welcome(Protocol.VERSION, "AQ==", "server");
        if (!greeting.equals(codec.decode(codec.encode(null, greeting)).message())) {
            throw new IOException("Cannot round-trip the control greeting");
        }
        return samples;
    }

    /** The level editor's Import art: a PNG and the YAML sheet that Jackson binds to records. */
    private static String importedArt(Path root) throws IOException {
        var image = PixelImage.blank(8, 8);
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) image.setRGB(x, y, x % 2 == 0 ? 0xff000000 : 0xffffffff);
        PngCodec.write(root.resolve("art.png"), image);
        Files.writeString(root.resolve("sheet.yaml"), """
                formatVersion: 1
                paletteLine: 2
                palette: ["#000000", "#FFFFFF"%s]
                frames:
                  - {delay: 0, pieces: [{sourceX: 0, sourceY: 0, widthPixels: 8, heightPixels: 8, xOffset: 0, yOffset: 0,
                     hFlip: false, vFlip: false, paletteIndex: 2, priority: false}]}
                """.formatted(", \"#000000\"".repeat(14)));
        Path sheet = root.resolve("sheet.ggfs");
        new ArtConverter().convert(root.resolve("art.png"), root.resolve("sheet.yaml"), sheet);
        return HexFormat.of().formatHex(Files.readAllBytes(sheet));
    }

    /** Export playable campaign: package a folder and validate the result. */
    private static String packagedMod(Path root) throws IOException {
        Path mod = root.resolve("mod"), jar = root.resolve("mod.jar");
        Files.createDirectories(mod.resolve("META-INF"));
        Files.writeString(mod.resolve("META-INF/openggf-mod.yaml"), """
                {"formatVersion": 1, "id": "native-check", "name": "Native check", "version": "1.0.0", "authors": ["OpenGGF"],
                 "description": "Packaging check", "engineApiRange": "%s", "type": "patch", "baseGame": "s2",
                 "dependencies": [], "audioOverrides": {}, "artOverrides": {}}
                """.formatted(ModApiVersion.CURRENT));
        JarPackager.packageDirectory(mod, jar);
        try (var packaged = new JarFile(jar.toFile())) {
            return String.join(",", packaged.stream().map(entry -> entry.getName()).toList());
        }
    }

    private static String hash(ObjectMapper mapper, Object payload) throws Exception {
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(mapper.writeValueAsBytes(payload)));
    }

    private static String roundTrip(ObjectMapper mapper, Object record) throws IOException {
        String bytes = mapper.writeValueAsString(record);
        Object restored = mapper.readValue(bytes, record.getClass());
        if (!bytes.equals(mapper.writeValueAsString(restored))) {
            throw new IOException("Editor fields changed on reload: " + record.getClass().getName());
        }
        return bytes;
    }
}
