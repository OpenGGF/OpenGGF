package com.openggf.tools.modsdk;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModAudioAssetValidation;
import com.openggf.mods.ModAudioManifest;
import com.openggf.mods.ModAudioManifestParser;
import com.openggf.mods.ModAudioSfx;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.PcmData;
import com.openggf.mods.PcmDecoder;
import com.openggf.platform.HexBytes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/** Validates WAV/OGG sources and publishes canonical audio resources without transcoding. */
public final class AudioConverter {
    private final ModInputLimits limits;
    public AudioConverter(){this(ModInputLimits.production());}
    AudioConverter(ModInputLimits limits){this.limits=Objects.requireNonNull(limits);}

    public Result convert(String ownerId, Path manifestPath, Path sourceRoot, Path outputRoot)
            throws IOException {
        ParsedManifest parsedManifest = parseManifest(ownerId, manifestPath, sourceRoot);
        Path root = parsedManifest.sourceRoot();
        ModAudioManifest parsed = parsedManifest.manifest();
        LinkedHashMap<Path,byte[]> assets = new LinkedHashMap<>();
        for (ModAudioTrack track : parsed.tracks()) {
            DecodedTrack decoded = decodeTrack(root, track);
            assets.put(decoded.sourceFile(), decoded.encodedBytes());
        }
        for (ModAudioSfx sfx : parsed.sfx()) {
            DecodedSfx decoded = decodeSfx(root, sfx);
            assets.put(decoded.sourceFile(), decoded.encodedBytes());
        }

        Path target = Objects.requireNonNull(outputRoot, "outputRoot").toAbsolutePath().normalize();
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Audio output already exists: " + target);
        Path parent = Objects.requireNonNull(target.getParent(), "audio output parent");
        Files.createDirectories(parent);
        Path staging = Files.createTempDirectory(parent, target.getFileName() + ".tmp-");
        List<Path> copies = new ArrayList<>(assets.keySet());
        copies.sort(Comparator.comparing(path -> root.relativize(path).toString().replace('\\','/')));
        try {
            for (Path source : copies) {
                Path destination = staging.resolve(root.relativize(source)).normalize();
                if (!destination.startsWith(staging)) throw new IOException("Audio output path escapes staging");
                Files.createDirectories(destination.getParent()); Files.write(destination,assets.get(source));
            }
            Path canonical=staging.resolve("audio/audio-manifest.yaml");Files.createDirectories(canonical.getParent());
            Files.write(canonical, parsedManifest.canonicalManifest());
            Files.move(staging, target);
            return new Result(target, parsed.tracks().size(), parsed.sfx().size());
        } catch (IOException | RuntimeException failure) {
            deleteTree(staging, failure); throw failure;
        }
    }

    ParsedManifest parseManifest(String ownerId, Path manifestPath, Path sourceRoot) throws IOException {
        Path root = requireDirectory(sourceRoot);
        Path requestedManifest = Objects.requireNonNull(manifestPath, "manifestPath");
        Path manifest = requireContainedFile(root, requestedManifest.isAbsolute()
                ? requestedManifest : root.resolve(requestedManifest));
        byte[] manifestBytes = readBounded(manifest, limits.maxMetadataBytes());
        ModAudioManifestParser parser = new ModAudioManifestParser(ownerId, limits);
        ModAudioManifest parsed;
        try {
            parsed = parser.parse(manifestBytes);
        } catch (ModManifestException error) {
            throw new IOException("Invalid audio manifest: " + error.getMessage(), error);
        }
        return new ParsedManifest(root, manifest, parsed, parser.writeCanonical(parsed));
    }

    DecodedTrack decodeTrack(Path resolvedRoot, ModAudioTrack track) throws IOException {
        Objects.requireNonNull(resolvedRoot, "resolvedRoot");
        Objects.requireNonNull(track, "track");
        if (track.isSmpsPackage()) {
            throw new IOException("SMPS packages are copied into the mod staging tree by the authoring tool");
        }
        Path asset = requireContainedFile(resolvedRoot, resolvedRoot.resolve(track.assetPath()));
        byte[] encoded = readBounded(asset, limits.maxAssetBytes());
        PcmData pcm = new PcmDecoder().decode(track.assetPath(), encoded, limits);
        ModAudioAssetValidation.validateLoop(track, pcm.sampleCount() / pcm.channels());
        return new DecodedTrack(track, asset, encoded, sha256(encoded), pcm);
    }

    DecodedSfx decodeSfx(Path resolvedRoot, ModAudioSfx sfx) throws IOException {
        Objects.requireNonNull(resolvedRoot, "resolvedRoot");
        Objects.requireNonNull(sfx, "sfx");
        Path asset = requireContainedFile(resolvedRoot, resolvedRoot.resolve(sfx.assetPath()));
        byte[] encoded = readBounded(asset, limits.maxAssetBytes());
        PcmData pcm = new PcmDecoder().decodeSfx(sfx.assetPath(), encoded, limits);
        return new DecodedSfx(sfx, asset, encoded, sha256(encoded), pcm);
    }

    static Path requireDirectory(Path value) {
        Path path=Objects.requireNonNull(value,"sourceRoot").toAbsolutePath().normalize();
        if(!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(path))
            throw new IllegalArgumentException("Audio source root must be a non-symlink directory");
        try{return path.toRealPath();}catch(IOException error){throw new IllegalArgumentException("Audio source root is unreadable",error);}
    }
    /** A save may be pending. Validate the same path boundary before watching or opening it. */
    static Path containedSourcePath(Path root, Path value) throws IOException {
        Path path = Objects.requireNonNull(value, "asset").toAbsolutePath().normalize();
        if (!path.startsWith(root)) throw new IOException("Missing or escaping audio source: " + path);
        Path current = root;
        for (Path segment : root.relativize(path)) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) throw new IOException("Symlinked audio source is not allowed: " + path);
        }
        return path;
    }
    static Path requireContainedFile(Path root,Path value)throws IOException{
        Path path = containedSourcePath(root, value);
        Path real=path.toRealPath();
        if(!real.startsWith(root)||!Files.isRegularFile(real,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing or escaping audio source: "+path);
        return real;
    }
    static byte[] readBounded(Path path,long cap)throws IOException{
        try(var input=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)){
            byte[] bytes=input.readNBytes(Math.toIntExact(Math.min(Integer.MAX_VALUE,cap+1)));
            if(bytes.length>cap)throw new IOException("Audio source exceeds byte limit: "+path);return bytes;}
    }
    static String sha256(byte[] bytes) {
        try {
            return HexBytes.format(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
    private static void deleteTree(Path root,Throwable failure){
        if(!Files.exists(root))return;try(var paths=Files.walk(root)){for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}
        catch(IOException cleanup){failure.addSuppressed(cleanup);}
    }

    record ParsedManifest(Path sourceRoot, Path manifestPath, ModAudioManifest manifest, byte[] canonicalManifest) {}
    record DecodedTrack(ModAudioTrack track, Path sourceFile, byte[] encodedBytes, String sourceSha256, PcmData pcm) {}
    record DecodedSfx(ModAudioSfx sfx, Path sourceFile, byte[] encodedBytes, String sourceSha256, PcmData pcm) {}

    public record Result(Path output,int trackCount,int sfxCount){
        public Result(Path output, int trackCount) {
            this(output, trackCount, 0);
        }
    }
}
