package com.openggf.desktop.update;

import com.openggf.platform.HexBytes;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.openggf.desktop.update.ReleaseFeed.InvalidPackage;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** A package owns only the files in its inventory, never the directory containing the game. */
final class UpdateFiles {
    static final String INVENTORY = "OpenGGF.files";
    static final int MAX_FILES = 2048;
    private static final int MAX_INDEX = 512 * 1024;
    private static final Set<String> NOTICES = Set.of("LICENSE", "CREDITS.md", "NOTICE.md", "config.yaml.example");
    private static final Pattern PART = Pattern.compile("[a-zA-Z0-9_][-a-zA-Z0-9_.+]{0,149}");
    private static final Pattern DEVICE = Pattern.compile("(?i)(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9])([.].*)?");

    private UpdateFiles() { }

    static void writeSetting(Path path, String value) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), "setting-", ".tmp");
        try {
            Files.writeString(temp, value, NOFOLLOW_LINKS);
            Files.move(temp, path, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String hex(MessageDigest digest) { return HexBytes.format(digest.digest()); }

    static String hash(Path file) throws IOException {
        var digest = sha256();
        try (var input = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            input.transferTo(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
        }
        return hex(digest);
    }

    static void validateName(String name) throws InvalidPackage {
        if (name.length() > 300) throw new InvalidPackage("Long package path");
        for (var part : name.split("/", -1)) {
            if (!PART.matcher(part).matches() || part.endsWith(".") || DEVICE.matcher(part).matches())
                throw new InvalidPackage("Unsafe package path");
        }
    }

    static boolean managed(DesktopPackage kind, String name) {
        if (name.equals(kind.program)) return true;
        if (kind == DesktopPackage.JAR) return false;
        if (NOTICES.contains(name) || name.startsWith("LICENSES/")) return true;
        if (kind == DesktopPackage.MAC) {
            return name.equals("OpenGGF.app/Contents/Info.plist") || name.startsWith("OpenGGF.app/Contents/Resources/")
                    || name.equals("OpenGGF.app/Contents/MacOS/OpenGGF")
                    || name.startsWith("OpenGGF.app/Contents/MacOS/") && (name.endsWith(".dylib")
                    || name.startsWith("OpenGGF.app/Contents/MacOS/bundled/") && name.endsWith(".jar"));
        }
        return name.startsWith("bundled/") && name.endsWith(".jar")
                || !name.contains("/") && name.endsWith(kind == DesktopPackage.WINDOWS ? ".dll" : ".so");
    }

    /** Only walk real directories, including when a player has linked folders inside the installation. */
    static Path resolve(Path root, String name) throws IOException {
        validateName(name);
        Path path = root.resolve(name);
        for (Path parent = path.getParent(); !parent.equals(root); parent = parent.getParent()) {
            if (!Files.notExists(parent, NOFOLLOW_LINKS) && (!Files.isDirectory(parent, NOFOLLOW_LINKS)
                    || !parent.toRealPath().equals(parent))) throw new IOException("Linked package directory");
        }
        if (!Files.notExists(path, NOFOLLOW_LINKS) && !Files.isRegularFile(path, NOFOLLOW_LINKS))
            throw new IOException("Package file isn't a regular file");
        return path;
    }

    static void exactContents(Path root, Map<String, String> files) throws IOException {
        if (!Files.isDirectory(root, NOFOLLOW_LINKS)) throw new IOException("Linked update folder");
        try (var walk = Files.walk(root)) {
            var iterator = walk.iterator();
            while (iterator.hasNext()) {
                var file = iterator.next();
                if (file.equals(root)) continue;
                String name = root.relativize(file).toString().replace(java.io.File.separatorChar, '/');
                if (Files.isDirectory(file, NOFOLLOW_LINKS)) {
                    if (files.keySet().stream().anyMatch(path -> path.startsWith(name + "/"))) continue;
                } else if (files.containsKey(name) && Files.isRegularFile(file, NOFOLLOW_LINKS)) continue;
                throw new IOException("Unrecognised files in update directory");
            }
        } catch (java.io.UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    /** Only called on a private directory created for this particular attempt. Never follow links. */
    static void discard(Path directory) throws IOException {
        try (var tree = Files.walk(directory)) {
            for (Path entry : tree.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(entry);
        } catch (java.io.UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    /** Read and check the installed bytes too. A locally edited library must never be silently replaced. */
    static Map<String, String> verified(Path root, DesktopPackage kind) throws IOException {
        if (kind == DesktopPackage.JAR) return Map.of(kind.program, hash(resolve(root, kind.program)));
        Path file = resolve(root, INVENTORY);
        byte[] data;
        try (var input = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            data = input.readNBytes(MAX_INDEX + 1);
        }
        if (data.length > MAX_INDEX) throw new InvalidPackage("Inventory too large");
        var lines = new String(data, StandardCharsets.UTF_8).lines().toList();
        if (lines.isEmpty() || lines.size() > MAX_FILES || !lines.getFirst().equals("OpenGGF/1 " + kind.asset))
            throw new InvalidPackage("Wrong package inventory");
        var files = new LinkedHashMap<String, String>();
        var unique = new HashSet<String>();
        for (int i = 1; i < lines.size(); i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            String line = lines.get(i);
            if (line.length() <= 66 || !line.startsWith("  ", 64)) throw new InvalidPackage("Bad inventory entry");
            String name = line.substring(66);
            validateName(name);
            if (!managed(kind, name) || !unique.add(name.toLowerCase(Locale.ROOT)))
                throw new InvalidPackage("Unexpected package entry");
            String expected = line.substring(0, 64);
            if (!expected.equals(hash(resolve(root, name)))) throw new InvalidPackage("Package file changed: " + name);
            files.put(name, expected);
        }
        if (!files.containsKey(kind.program) || !files.keySet().containsAll(NOTICES)
                || files.keySet().stream().noneMatch(name -> name.endsWith(".jar"))
                || files.keySet().stream().noneMatch(name -> name.endsWith(switch (kind) {
                    case WINDOWS -> ".dll";
                    case MAC -> ".dylib";
                    default -> ".so";
                })) || kind == DesktopPackage.MAC && (!files.containsKey("OpenGGF.app/Contents/MacOS/OpenGGF")
                || !files.containsKey("OpenGGF.app/Contents/Info.plist")))
            throw new InvalidPackage("Incomplete native release");
        files.put(INVENTORY, HexBytes.format(sha256().digest(data)));
        return Map.copyOf(files);
    }
}
