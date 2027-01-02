package nativecontrol;

import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;

/** Runtime-loaded JDK bootstrap regression control, originating in the
 * 2026-10-09 Linux native gameplay failure. Never include in the image classpath:
 * closed-world reachability would hide missing interpreter bootstrap members.
 */
public final class BootstrapControl implements GgfMod {
    private record Pair(String name, int value) { }
    public interface Value { String value(); }

    @Override
    public void register(ModContext context) {
        checkExternalCalls();
        Pair first = new Pair("control", 7);
        Pair second = new Pair("control", 7);
        if (!first.equals(second) || first.hashCode() != second.hashCode()
                || !first.toString().equals("Pair[name=control, value=7]")) {
            throw new AssertionError("Record bootstrap failed");
        }
        Object value = first;
        int result = switch (value) {
            case Pair pair -> pair.value();
            case String text -> text.length();
            default -> -1;
        };
        if (result != 7) throw new AssertionError("Pattern-switch bootstrap failed");
        Value proxy = (Value) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Value.class}, (instance, method, arguments) -> "proxy control");
        if (!proxy.value().equals("proxy control")) throw new AssertionError("Runtime proxy bootstrap failed");
        String text = "native contr\u00f4le";
        if (!new String(text.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                java.nio.charset.StandardCharsets.UTF_8).equals(text)) {
            throw new AssertionError("Runtime UTF-8 constant/codec failed");
        }
        var writer = new java.io.StringWriter();
        writer.write(text);
        if (!writer.toString().equals(text)) throw new AssertionError("Runtime writer failed");
        try {
            var directory = java.nio.file.Files.createTempDirectory(java.nio.file.Path.of("."), ".native-control-");
            var firstFile = directory.resolve("first");
            var secondFile = directory.resolve("second");
            try {
                java.nio.file.Files.writeString(firstFile, text);
                java.nio.file.Files.copy(firstFile, secondFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                java.nio.file.Files.move(secondFile, firstFile, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                if (!java.nio.file.Files.readString(firstFile).equals(text)) throw new AssertionError("Runtime file copy/move failed");
            } finally {
                java.nio.file.Files.deleteIfExists(firstFile);
                java.nio.file.Files.deleteIfExists(secondFile);
                java.nio.file.Files.delete(directory);
            }
        } catch (java.io.IOException failure) { throw new AssertionError("Runtime file control failed", failure); }
        int[] numbers = {-4, 7, 7, 2};
        if (java.util.Arrays.stream(numbers).min().orElse(0) != -4
                || java.util.Arrays.stream(numbers).max().orElse(0) != 7
                || !java.util.Arrays.equals(java.util.Arrays.stream(numbers).distinct().sorted().toArray(),
                        new int[] {-4, 2, 7})
                || java.util.List.of("a", "bbb", "cc").stream().filter(item -> item.length() > 1)
                        .mapToInt(String::length).sum() != 5) {
            throw new AssertionError("Runtime primitive/reference stream dispatch failed");
        }
        // Erased engine service factories can return implementations absent from
        // creator bytecode. Name the implementation only through reflection, so
        // the policy implementation-root retention must supply its callable body.
        try {
            var boundary = new com.openggf.mods.code.ModFaultBoundary(java.util.Map.of(),
                    new com.openggf.mods.ModRuntimeFindingStore(),
                    owners -> new com.openggf.mods.ModStateSaveResult.Saved(), owners -> { });
            Object prepared = Class.forName("com.openggf.mods.mutators.MutatorCatalog")
                    .getConstructor(java.util.List.class, com.openggf.mods.code.ModFaultBoundary.class)
                    .newInstance(java.util.List.of(), boundary);
            if (((com.openggf.game.mutators.PreparedMutatorConfiguration) prepared).hasDefinitions()) {
                throw new AssertionError("Empty prepared policy reported definitions");
            }
            var module = (com.openggf.game.GameModule) Class.forName("com.openggf.game.sonic3k.Sonic3kGameModule")
                    .getConstructor().newInstance();
            var warning = module.getGameService(com.openggf.game.internal.HudWarningPolicyProvider.class);
            if (warning == null || warning.isTimerWarning(0, 1) || !warning.isTimerWarning(540, 1)
                    || !warning.isFlashFrame(0) || warning.isFlashFrame(8)) {
                throw new AssertionError("Engine-created HUD policy dispatch failed");
            }
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Engine-created policy dispatch failed", failure);
        }
    }

    /**
     * Sitar Hero's Sonic 2 title called Pattern.compile from a separately installed JAR.
     * A missing native body aborts the process, even if reflective lookup succeeds.
     * Keep this code on the mod side of the loader boundary.
     */
    private void checkExternalCalls() {
        var gaps = java.util.regex.Pattern.compile(" {3,}| / ");
        if (!gaps.matcher("A   B / C").replaceAll("-").equals("A-B-C")) {
            throw new AssertionError("Runtime pattern and matcher failed");
        }
        var buffer = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(42).flip();
        if (buffer.get() != 42 || java.nio.file.attribute.FileTime.fromMillis(100).toMillis() != 100) {
            throw new AssertionError("Runtime buffer or file time failed");
        }
        var day = java.time.LocalDate.of(2026, 12, 25);
        if (java.time.temporal.ChronoUnit.DAYS.between(day, day.plusDays(1)) != 1
                || !java.time.format.DateTimeFormatter.ISO_LOCAL_DATE.format(day).equals("2026-12-25")
                || new java.math.BigDecimal("3.5").multiply(java.math.BigDecimal.TEN).intValueExact() != 35) {
            throw new AssertionError("Runtime date or decimal arithmetic failed");
        }
        var owner = new java.lang.ref.WeakReference<>(this);
        var lock = new java.util.concurrent.locks.ReentrantLock();
        lock.lock();
        try {
            if (owner.get() != this) throw new AssertionError("Runtime weak reference failed");
        } finally {
            lock.unlock();
            java.lang.ref.Reference.reachabilityFence(this);
        }
        java.util.random.RandomGenerator random = new java.util.Random(1);
        var data = new java.io.ByteArrayOutputStream();
        int value = random.nextInt(256);
        try {
            try (var gzip = new java.util.zip.GZIPOutputStream(data)) {
                gzip.write(value);
            }
            try (var gzip = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(data.toByteArray()))) {
                if (gzip.read() != value || gzip.read() != -1) throw new AssertionError("Runtime gzip failed");
            }
        } catch (java.io.IOException failure) {
            throw new AssertionError("Runtime gzip failed", failure);
        }
        // Marketplace mods are not scanned when the engine is built, so name the JDK types which only
        // they use: Typing of the Hedgehog normalises text, and Will It Run asks for a system logger.
        if (!java.text.Normalizer.normalize("e\u0301", java.text.Normalizer.Form.NFC).equals("\u00e9")) {
            throw new AssertionError("Runtime text normalisation failed");
        }
        System.getLogger("nativecontrol").log(System.Logger.Level.DEBUG, "Runtime system logger works");
        // Putt-Putt's invitation code uses these two packages, outside the default bundle.
        try {
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(new byte[32], "HmacSHA256"));
            if (mac.doFinal(data.toByteArray()).length != 32) throw new AssertionError("Runtime MAC failed");
        } catch (java.security.GeneralSecurityException failure) {
            throw new AssertionError("Runtime MAC failed", failure);
        }
    }
}
