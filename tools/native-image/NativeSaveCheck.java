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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;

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
