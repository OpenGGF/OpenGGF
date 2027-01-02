package com.openggf.desktop.update;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.Manifest;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipFile;

import static com.openggf.desktop.update.ReleaseFeed.InvalidPackage;
import static java.nio.file.StandardOpenOption.CREATE_NEW;

/** Read only the two archive layouts emitted by release.yml into a new private staging directory. */
final class PackageArchive {
    private static final long MAX_BYTES = 1536L << 20;
    private final DesktopPackage kind;
    private final Path output;
    private final Set<String> files = new HashSet<>();
    private final Set<String> names = new HashSet<>();
    private final byte[] buffer = new byte[65536];
    private long remaining = MAX_BYTES;

    private PackageArchive(DesktopPackage kind, Path output) {
        this.kind = kind;
        this.output = output;
    }

    static Map<String, String> stageJar(Path source, Path output, ReleaseVersion target) throws IOException {
        try (var jar = new ZipFile(source.toFile())) {
            var manifest = new Manifest(entry(jar, "META-INF/MANIFEST.MF", 65536));
            var identity = com.openggf.version.AppVersion.packagedIdentity(entry(jar, "version.properties", 4096));
            if (!"com.openggf.JarLauncher".equals(manifest.getMainAttributes().getValue("Main-Class"))
                    || jar.getEntry("com/openggf/JarLauncher.class") == null
                    || jar.getEntry("com/openggf/desktop/update/UpdateInstaller.class") == null
                    || !target.equals(ReleaseVersion.installed(identity)))
                throw new InvalidPackage("Not the requested universal JAR");
        }
        Files.createDirectory(output);
        Files.move(source, output.resolve(DesktopPackage.JAR.program));
        return UpdateFiles.verified(output, DesktopPackage.JAR);
    }

    private static InputStream entry(ZipFile jar, String name, int limit) throws IOException {
        var entry = jar.getEntry(name);
        if (entry == null || entry.getSize() <= 0 || entry.getSize() > limit)
            throw new InvalidPackage("Missing or invalid " + name);
        try (var input = jar.getInputStream(entry)) {
            byte[] data = input.readNBytes(limit + 1);
            if (data.length != entry.getSize()) throw new InvalidPackage("Incorrect length for " + name);
            return new ByteArrayInputStream(data);
        }
    }

    static Map<String, String> unpack(DesktopPackage kind, Path source, Path output) throws IOException {
        Files.createDirectory(output);
        var reader = new PackageArchive(kind, output);
        if (kind == DesktopPackage.LINUX) reader.tar(source);
        else reader.zip(source);
        var expected = UpdateFiles.verified(output, kind);
        if (!expected.keySet().equals(reader.files)) throw new InvalidPackage("Unexpected files in archive");
        return expected;
    }

    private void zip(Path source) throws IOException {
        try (var zip = new ZipFile(source.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                try (var stream = zip.getInputStream(entry)) {
                    copy(entry.getName(), entry.getSize(), entry.isDirectory(), stream);
                    if (stream.read() != -1) throw new InvalidPackage("Unexpected ZIP entry length");
                }
            }
        }
    }

    /** The Linux x64 job uses ustar. Refuse extensions, links and special entries instead of interpreting them. */
    private void tar(Path source) throws IOException {
        try (var stream = new BufferedInputStream(new GZIPInputStream(Files.newInputStream(source), buffer.length))) {
            byte[] block = new byte[512];
            byte[] zero = new byte[512];
            while (stream.readNBytes(block, 0, 512) == 512) {
                if (Arrays.equals(block, zero)) {
                    if (stream.readNBytes(block, 0, 512) != 512 || !Arrays.equals(block, zero))
                        throw new InvalidPackage("Missing tar end marker");
                    // Consume the record padding and verify gzip's trailer before accepting the archive.
                    for (int i = 0; stream.readNBytes(block, 0, 512) != 0; i++) {
                        if (i >= 20 || !Arrays.equals(block, zero)) throw new InvalidPackage("Unexpected tar data");
                    }
                    return;
                }
                int sum = 0;
                for (int i = 0; i < 512; i++) sum += i >= 148 && i < 156 ? 32 : Byte.toUnsignedInt(block[i]);
                byte type = block[156];
                if (!field(block, 257, 6).equals("ustar") || octal(block, 148, 8) != sum
                        || type != '0' && type != '5') throw new InvalidPackage("Unsupported tar entry");
                String prefix = field(block, 345, 155);
                String name = (prefix.isEmpty() ? "" : prefix + "/") + field(block, 0, 100);
                long length = octal(block, 124, 12);
                copy(name, length, type == '5', stream);
                stream.skipNBytes((512 - length % 512) % 512);
            }
            throw new InvalidPackage("Truncated tar archive");
        }
    }

    private static String field(byte[] header, int offset, int limit) {
        int size = 0;
        while (size < limit && header[offset + size] != 0) size++;
        return new String(header, offset, size, StandardCharsets.US_ASCII);
    }

    private static long octal(byte[] block, int offset, int length) throws IOException {
        try {
            return Long.parseLong(field(block, offset, length).trim(), 8);
        } catch (NumberFormatException malformed) {
            throw new InvalidPackage("Invalid tar header");
        }
    }

    private void copy(String path, long length, boolean directory, InputStream source) throws IOException {
        if (names.size() >= UpdateFiles.MAX_FILES || !names.add(path.toLowerCase(Locale.ROOT)))
            throw new InvalidPackage("Large or duplicate archive listing");
        if (directory && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        UpdateFiles.validateName(path);
        if (directory && length == 0) return;
        if (directory || length < 0 || length > remaining) throw new InvalidPackage("Invalid archive entry size");
        remaining -= length;
        if (kind != DesktopPackage.MAC) {
            if (!path.startsWith("OpenGGF/")) throw new InvalidPackage("Unexpected package root");
            path = path.substring("OpenGGF/".length());
        }
        if (!path.equals(UpdateFiles.INVENTORY) && !UpdateFiles.managed(kind, path))
            throw new InvalidPackage("Unexpected file in release");
        Path file = UpdateFiles.resolve(output, path);
        Files.createDirectories(file.getParent());
        try (var sink = Files.newOutputStream(file, CREATE_NEW)) {
            while (length > 0) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                int n = source.read(buffer, 0, (int) Math.min(buffer.length, length));
                if (n < 0) throw new InvalidPackage("Truncated package file");
                sink.write(buffer, 0, n);
                length -= n;
            }
        }
        if (kind != DesktopPackage.WINDOWS && (path.equals(kind.program)
                || path.equals("OpenGGF.app/Contents/MacOS/OpenGGF")) && !file.toFile().setExecutable(true, true))
            throw new IOException("Cannot make the staged game executable");
        files.add(path);
    }
}
