package com.openggf.tools.fbzvisual;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Publishes a new capture or a receipt-only rejection without replacing earlier evidence. */
public final class FbzVisualCapturePublisher {

    private final ObjectMapper mapper;

    public FbzVisualCapturePublisher(ObjectMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    public void publishAccepted(FbzVisualCapturePaths paths,
                                byte[] fullPng,
                                byte[] nativeCropPng,
                                FbzVisualCaptureReceipt receipt) throws IOException {
        Objects.requireNonNull(paths, "paths");
        Objects.requireNonNull(fullPng, "fullPng");
        Objects.requireNonNull(nativeCropPng, "nativeCropPng");
        Objects.requireNonNull(receipt, "receipt");
        if (!"accepted".equals(receipt.status())) {
            throw new IllegalArgumentException("publishAccepted requires an accepted FBZ receipt");
        }
        if (paths.fullPng().equals(paths.nativeCropPng()) && !Arrays.equals(fullPng, nativeCropPng)) {
            throw new IllegalArgumentException("Native full-frame and crop bytes differ for one output path");
        }

        preparePublication(paths, receipt);
        Set<Path> published = new LinkedHashSet<>();
        Set<Path> temporary = new LinkedHashSet<>();
        try {
            Path fullTemp = writeTemporary(paths.fullPng(), fullPng);
            temporary.add(fullTemp);
            Path cropTemp = fullTemp;
            if (!paths.fullPng().equals(paths.nativeCropPng())) {
                cropTemp = writeTemporary(paths.nativeCropPng(), nativeCropPng);
                temporary.add(cropTemp);
            }
            Path receiptTemp = writeTemporary(paths.receipt(), mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsBytes(receipt));
            temporary.add(receiptTemp);

            Files.move(fullTemp, paths.fullPng());
            published.add(paths.fullPng());
            temporary.remove(fullTemp);
            if (!paths.fullPng().equals(paths.nativeCropPng())) {
                Files.move(cropTemp, paths.nativeCropPng());
                published.add(paths.nativeCropPng());
                temporary.remove(cropTemp);
            }
            Files.move(receiptTemp, paths.receipt());
            temporary.remove(receiptTemp);
        } catch (IOException failure) {
            for (Path path : published) Files.deleteIfExists(path);
            // A late writer owns the conflicting destination, even if it wrote a rejection.
            if (failure instanceof FileAlreadyExistsException) throw failure;
            try {
                publishRejected(paths, receipt.rejectedAfterPublicationFailure(
                        "publication failure: " + failure.getMessage()));
            } catch (IOException receiptFailure) {
                failure.addSuppressed(receiptFailure);
            }
            throw failure;
        } finally {
            for (Path path : temporary) {
                Files.deleteIfExists(path);
            }
        }
    }

    public void publishRejected(FbzVisualCapturePaths paths,
                                FbzVisualCaptureReceipt receipt) throws IOException {
        Objects.requireNonNull(paths, "paths");
        Objects.requireNonNull(receipt, "receipt");
        if (!"rejected".equals(receipt.status())) {
            throw new IllegalArgumentException("publishRejected requires a rejected FBZ receipt");
        }
        preparePublication(paths, receipt);
        writeReceipt(paths.receipt(), receipt);
    }

    /** Publishes a complete cadence set or rolls back every frame and receipt. */
    public void publishCadenceSeries(List<FbzVisualCadenceCapture.FramePublication> frames)
            throws IOException {
        Objects.requireNonNull(frames, "frames");
        if (frames.size() < 5) {
            throw new IllegalArgumentException("FBZ cadence publication requires at least five frames");
        }
        Set<Path> destinations = new LinkedHashSet<>();
        Map<Path, Path> temporaryByDestination = new java.util.LinkedHashMap<>();
        for (FbzVisualCadenceCapture.FramePublication frame : frames) {
            if (!destinations.add(frame.png()) || !destinations.add(frame.receipt())) {
                throw new IllegalArgumentException("Duplicate FBZ cadence publication path");
            }
            requireAbsent(frame.png());
            requireAbsent(frame.receipt());
        }
        Set<Path> published = new LinkedHashSet<>();
        try {
            for (FbzVisualCadenceCapture.FramePublication frame : frames) {
                temporaryByDestination.put(frame.png(), writeTemporary(frame.png(), frame.pngBytes()));
                temporaryByDestination.put(frame.receipt(), writeTemporary(frame.receipt(),
                        mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(frame.provenance())));
            }
            for (Map.Entry<Path, Path> entry : temporaryByDestination.entrySet()) {
                Files.move(entry.getValue(), entry.getKey());
                published.add(entry.getKey());
            }
        } catch (IOException | RuntimeException failure) {
            for (Path destination : published) Files.deleteIfExists(destination);
            throw failure;
        } finally {
            for (Path temporary : temporaryByDestination.values()) Files.deleteIfExists(temporary);
        }
    }

    private void writeReceipt(Path destination, FbzVisualCaptureReceipt receipt) throws IOException {
        Path temporary = writeTemporary(destination,
                mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(receipt));
        try {
            Files.move(temporary, destination);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Path writeTemporary(Path destination, byte[] bytes) throws IOException {
        Path parent = destination.getParent();
        if (parent == null) {
            throw new IOException("FBZ capture path has no parent: " + destination);
        }
        Files.createDirectories(parent);
        Path temporary = parent.resolve(destination.getFileName() + ".tmp-" + UUID.randomUUID());
        Files.write(temporary, bytes);
        return temporary;
    }

    private static void requireAbsent(Path path) throws IOException {
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAlreadyExistsException(path.toString());
        }
    }

    /** Check without moving evidence. Returns true if a matching rejection needs archiving. */
    boolean checkDestinations(FbzVisualCapturePaths paths, String checkpoint, String mode) throws IOException {
        requireAbsent(paths.fullPng());
        requireAbsent(paths.nativeCropPng());
        Path path = paths.receipt();
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return false;
        if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                FbzVisualCaptureReceipt previous = mapper.readerFor(FbzVisualCaptureReceipt.class)
                        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(input);
                if (previous != null && "rejected".equals(previous.status())
                        && checkpoint.equals(previous.checkpoint()) && mode.equals(previous.modeKey())) {
                    return true;
                }
            } catch (IOException invalid) {
                var conflict = new FileAlreadyExistsException(path.toString());
                conflict.initCause(invalid);
                throw conflict;
            }
        }
        throw new FileAlreadyExistsException(path.toString());
    }

    private void preparePublication(FbzVisualCapturePaths paths, FbzVisualCaptureReceipt receipt) throws IOException {
        if (checkDestinations(paths, receipt.checkpoint(), receipt.modeKey())) {
            Path path = paths.receipt();
            Path archive = Files.createDirectories(path.resolveSibling("rejected"));
            Files.move(path, archive.resolve(UUID.randomUUID() + "-" + path.getFileName()));
        }
    }
}
