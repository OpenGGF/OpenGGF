package com.openggf.tools;

import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.objects.art.CdStageVram;
import com.openggf.level.Pattern;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Measures initial CD object-art preparation independently of stage decoding
 * and drawing. Inputs are the US disc path and a positive number of passes.
 * Prints one CD_ART row per stage and pass, including a checksum of the
 * published tile pixels. The checksum runs outside the measurement.
 * Origin: the December 2026 level survey of allocations during restarts.
 */
public final class CdStageArtProbe {
    private CdStageArtProbe() {}

    public static void main(String[] args) throws Exception {
        int passes = args.length == 2 ? Integer.parseInt(args[1]) : 0;
        if (passes < 1) {
            throw new IllegalArgumentException("Usage: CdStageArtProbe <US disc> <passes>");
        }
        if (!(ManagementFactory.getThreadMXBean() instanceof ThreadMXBean threads)
                || !threads.isThreadAllocatedMemorySupported() || !threads.isThreadAllocatedMemoryEnabled()
                || !threads.isCurrentThreadCpuTimeSupported() || !threads.isThreadCpuTimeEnabled()) {
            throw new IllegalStateException("Enable per-thread CPU and allocation measurement on this JVM");
        }
        try (var disc = CdDiscDataSource.open(Path.of(args[0]))) {
            var loader = new CdStageLoader(disc);
            var stages = List.of(CdStagePayload.values());
            System.out.println("CD_ART pass,stage,allocated_bytes,cpu_ns,elapsed_ns,sheets,patterns,pixel_sha256");
            for (int pass = 1; pass <= passes; pass++) {
                for (var payload : pass % 2 == 1 ? stages : stages.reversed()) {
                    var image = loader.readStage(payload);
                    int zone = SonicCdZoneRegistry.zoneIndex(payload);
                    var level = loader.load(payload, image, zone, false);
                    var art = new CdObjectArtProvider(() -> level, () -> image);
                    long bytes = threads.getCurrentThreadAllocatedBytes();
                    long cpu = threads.getCurrentThreadCpuTime();
                    long start = System.nanoTime();
                    art.loadArtForZone(zone);
                    long wall = System.nanoTime() - start;
                    cpu = threads.getCurrentThreadCpuTime() - cpu;
                    bytes = threads.getCurrentThreadAllocatedBytes() - bytes;
                    describe(pass, payload, art, bytes, cpu, wall);
                }
            }
        }
    }

    private static void describe(int pass, CdStagePayload payload, CdObjectArtProvider art,
                                 long bytes, long cpu, long wall) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        var scratch = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        var keys = art.getRendererKeys().stream().sorted().toList();
        int patterns = 0;
        for (String key : keys) {
            var sheet = art.getSheet(key);
            var tiles = sheet.getPatterns();
            digest.update((key + "/" + sheet.getFrameCount() + "/" + tiles.length + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            for (var tile : tiles) {
                add(digest, scratch, tile);
                ++patterns;
            }
        }
        for (var tile : art.vram().window(0, CdStageVram.TILE_COUNT)) {
            add(digest, scratch, tile);
        }
        System.out.printf(Locale.ROOT, "CD_ART %d,%s,%d,%d,%d,%d,%d,%s%n",
                pass, payload.name(), bytes, cpu, wall, keys.size(), patterns,
                HexFormat.of().formatHex(digest.digest()));
    }

    private static void add(MessageDigest digest, byte[] scratch, Pattern tile) {
        if (tile == null) {
            digest.update((byte) 0);
        } else {
            digest.update((byte) 1);
            tile.copyInto(scratch, 0);
            digest.update(scratch);
        }
    }
}
