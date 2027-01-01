import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kSuperStateController;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tools.HeadlessGameBoot;
import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;

/**
 * Measure S3K form resource initialisation for the three built-in player classes.
 * Inputs: local locked-on S3K ROM, then optional warm-up rounds per player (default 40).
 * No frames or audio are captured.
 * Origin: December 2026 measurements of artwork prepared during act reloads.
 */
public final class FormLoad {
    private static volatile Sonic3kSuperStateController last;

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException("FormLoad <S3K ROM> [warm-up rounds]");
        }
        int warmup = args.length == 2 ? Integer.parseInt(args[1]) : 40;
        if (warmup < 0) throw new IllegalArgumentException("Warm-up rounds must be non-negative");
        ThreadMXBean meter = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!meter.isThreadCpuTimeEnabled() || !meter.isThreadAllocatedMemoryEnabled()) {
            throw new IllegalStateException("Enable thread CPU time and allocation counters");
        }
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(Path.of(args[0]), 0, 0);
            var rom = RomByteReader.fromRom(GameServices.rom().getRom());
            AbstractPlayableSprite[] characters = {
                    new Sonic("sonic", (short) 0, (short) 0),
                    new Tails("tails", (short) 0, (short) 0),
                    new Knuckles("knuckles", (short) 0, (short) 0)
            };
            System.out.println("trial,character,cpu_ns,bytes");
            for (int iteration = -warmup; iteration < 90; iteration++) {
                for (int index = 0; index < characters.length; index++) {
                    var player = characters[Math.floorMod(iteration + index, characters.length)];
                    var controller = new Sonic3kSuperStateController(player);
                    long allocated = meter.getCurrentThreadAllocatedBytes();
                    long start = meter.getCurrentThreadCpuTime();
                    controller.loadRomData(rom);
                    long cost = meter.getCurrentThreadCpuTime() - start;
                    long bytes = meter.getCurrentThreadAllocatedBytes() - allocated;
                    last = controller;
                    if (iteration >= 0) {
                        System.out.println(iteration + "," + player.getClass().getSimpleName() + "," + cost + "," + bytes);
                    }
                }
            }
        }
    }
}
