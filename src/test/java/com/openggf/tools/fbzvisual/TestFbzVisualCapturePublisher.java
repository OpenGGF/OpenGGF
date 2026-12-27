package com.openggf.tools.fbzvisual;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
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
