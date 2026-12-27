package com.openggf.tools.fbzvisual;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestFbzVisualCapturePublisher {
    @TempDir Path root;
    private final FbzVisualCapturePublisher publisher = new FbzVisualCapturePublisher(new ObjectMapper());

    @Test
    void rejectedRetryPreservesTheAcceptedImagesAndReceipt() throws Exception {
        var paths = new FbzVisualCapturePaths(root.resolve("full.png"), root.resolve("crop.png"),
                root.resolve("receipt.json"));
        var receipt = accepted();
        publisher.publishAccepted(paths, new byte[]{1}, new byte[]{2}, receipt);
        byte[] original = Files.readAllBytes(paths.receipt());

        var rejection = receipt.rejectedAfterPublicationFailure("texture already exists");
        assertThrows(FileAlreadyExistsException.class, () -> publisher.publishRejected(paths, rejection));
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(paths.fullPng()));
        assertArrayEquals(new byte[]{2}, Files.readAllBytes(paths.nativeCropPng()));
        assertArrayEquals(original, Files.readAllBytes(paths.receipt()));
    }

    @Test
    void nativeCaptureRefusesAnOccupiedImageEvenWithoutAReceipt() throws Exception {
        Path image = Files.write(root.resolve("native.png"), new byte[]{1});
        var paths = new FbzVisualCapturePaths(image, image, root.resolve("receipt.json"));
        byte[] replacement = {2};
        assertThrows(FileAlreadyExistsException.class,
                () -> publisher.publishAccepted(paths, replacement, replacement, accepted()));
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(image));
        assertFalse(Files.exists(paths.receipt()));
    }

    // Serialization happens after preflight but before the staged files are moved.
    // Claim a later destination here to force a real move failure without racing a thread.
    private record ConcurrentWriter(Path destination) {
        @JsonValue
        public String write() throws IOException {
            Files.writeString(destination, "another capture", StandardOpenOption.CREATE_NEW);
            return "written";
        }
    }

    @Test
    void lateCropCollisionRollsBackOnlyThePublishedFullImage() throws Exception {
        var paths = new FbzVisualCapturePaths(root.resolve("full.png"), root.resolve("crop.png"),
                root.resolve("receipt.json"));
        var receipt = FbzVisualCaptureReceipt.accepted("fbz1-start-outdoor", "native", accepted().provenance(),
                Map.of("writer", new ConcurrentWriter(paths.nativeCropPng())), Map.of(), "full", "crop");
        var conflict = assertThrows(FileAlreadyExistsException.class,
                () -> publisher.publishAccepted(paths, new byte[]{1}, new byte[]{2}, receipt));
        assertEquals(paths.nativeCropPng().toString(), conflict.getFile());
        assertOnlyConcurrentFileRemains(paths.nativeCropPng());
    }

    @Test
    void lateCadenceCollisionPreservesTheOtherWritersReceipt() throws Exception {
        var frames = new ArrayList<FbzVisualCadenceCapture.FramePublication>();
        Path conflict = root.resolve("1.json");
        for (int i = 0; i < 5; i++) {
            frames.add(new FbzVisualCadenceCapture.FramePublication(root.resolve(i + ".png"),
                    root.resolve(i + ".json"), new byte[]{1},
                    i == 0 ? Map.of("writer", new ConcurrentWriter(conflict)) : Map.of()));
        }
        assertThrows(FileAlreadyExistsException.class, () -> publisher.publishCadenceSeries(frames));
        assertOnlyConcurrentFileRemains(conflict);
    }

    private void assertOnlyConcurrentFileRemains(Path expected) throws IOException {
        assertEquals("another capture", Files.readString(expected));
        try (var files = Files.list(root)) {
            assertEquals(List.of(expected), files.toList());
        }
    }

    private static FbzVisualCaptureReceipt accepted() {
        Map<String, Object> provenance = new LinkedHashMap<>();
        for (String key : new String[]{"commit", "dirty_worktree_sha256", "built_artifact_sha256",
                "effective_config_sha256", "rom_sha1", "manifest_sha256", "input_schedule_sha256",
                "input_schedule_source", "savestate_sha256", "savestate_source", "rng_seed", "rng_state"}) {
            provenance.put(key, "test");
        }
        provenance.put("preboot_verified", true);
        return FbzVisualCaptureReceipt.accepted("fbz1-start-outdoor", "native", provenance,
                Map.of(), Map.of(), "full", "crop");
    }
}
