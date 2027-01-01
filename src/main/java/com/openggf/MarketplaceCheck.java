package com.openggf;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.CatalogueShelf;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.marketplace.ModShelf.State;
import com.openggf.mods.marketplace.ModShelf.Transfer;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

/**
 * Release check of a packaged game against the marketplace: gets the smallest mod with code, starts again, runs its
 * code and removes it. The native program calls it with {@code --check-marketplace [--site ADDRESS] [mod-id]}, and
 * Java with {@code java -cp OpenGGF-universal.jar com.openggf.MarketplaceCheck}. It needs no ROM and no window.
 *
 * <p>Everything happens in its own temporary folder, never in the player's mods or saves. The boots, the loader and
 * every signature check are the game's own. Another address changes only where the files come from: the keys are
 * always this build's.
 */
public final class MarketplaceCheck {
    /** Keeps a silent site from holding up a release. */
    private static final Duration LIMIT = Duration.ofSeconds(50);

    private MarketplaceCheck() { }

    public static void main(String[] args) throws Exception {
        String site = null, mod = null;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--site") && site == null && i + 1 < args.length) site = args[++i];
            else if (mod == null && !args[i].startsWith("-")) mod = args[i];
            else {
                System.err.println("Expected: [--site https://ADDRESS/] [mod-id]");
                System.exit(2);
            }
        }
        // Android compiles the whole engine and has no Thread.ofPlatform().
        var watchdog = new Thread(() -> {
            LockSupport.parkNanos(LIMIT.toNanos());
            System.err.println("Marketplace check failed: not done after " + LIMIT.toSeconds() + " seconds");
            Runtime.getRuntime().halt(1);
        }, "marketplace-check-limit");
        watchdog.setDaemon(true);
        watchdog.start();
        run(site, mod, System.out); // A failure ends the program with code 1 and its reason.
        System.exit(0);
    }

    /**
     * @param site an HTTPS address to use instead of the built-in one, or null
     * @param mod  the ID of the mod to get, or null for the smallest with code
     */
    static void run(String site, String mod, PrintStream log) throws Exception {
        Path temp = Files.createTempDirectory("openggf-marketplace-check-").toRealPath();
        try {
            Path mods = Files.createDirectory(temp.resolve("mods"));
            var client = CatalogueClient.officialAt(mods, site);
            require(client != null, "this build has no marketplace");
            var shelf = new CatalogueShelf(client, null, mods, game -> true);
            var list = shelf.refresh(new Transfer());
            require(!list.offline(), "no answer with a list which this build trusts");
            require(!list.expired(), "the list has expired");
            log.println("List: " + list.entries().size() + " mods");
            var offers = list.entries().stream().filter(entry -> entry.state() == State.AVAILABLE)
                    .filter(entry -> mod == null || entry.id().equals(mod))
                    .sorted(Comparator.comparingLong(entry -> entry.offered().bytes())).toList();
            String got = null;
            for (var offer : offers) {
                shelf.install(offer, new Transfer());
                if (client.scanInstalled().getFirst() instanceof ModDescriptor item && item.containsCode()) {
                    got = offer.id();
                    log.println("Got: " + got + " " + offer.offered().number() + ", " + offer.offered().bytes() + " bytes");
                    break;
                }
                shelf.remove(entry(shelf, offer.id()));
            }
            require(got != null, mod == null ? "no mod with code can be had here" : mod + " can't be had here, or has no code");

            require(new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(got, true, 0))))
                    instanceof ModStateSaveResult.Saved, "could not switch " + got + " on");
            try (var game = start(mods); var runtime = game.createRuntime()) {
                runtime.installStorageRoot(temp.resolve("saves"));
                // As the game does. Startup scenes, such as Hello Scene's, are refused without it.
                runtime.installFaultBoundary(game.createFaultBoundary(runtime));
                require(runtime.owners().contains(got) && runtime.rejectedOwners().isEmpty(),
                        got + " did not load: " + runtime.rejectedOwners());
                runtime.newRegistrationPlan();
                require(runtime.registrationFailures().isEmpty() && runtime.registrationPlans().containsKey(got),
                        got + " did not run: " + runtime.registrationFailures());
            }
            log.println("Started again: the code of " + got + " ran");

            shelf.remove(entry(shelf, got));
            try (var game = start(mods)) {
                require(game.processCatalog().scanned().isEmpty(), got + " is still there");
            }
            log.println("Removed: " + got);
            log.println("PASS marketplace");
        } finally {
            try (var files = Files.walk(temp)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    /** The game's own start, which reads everything from disk and trusts only what this build's keys signed. */
    private static ModSubsystem start(Path mods) {
        return ModSubsystem.normalBootLoader(() -> mods, ModInputLimits.production(), (game, song) -> true,
                new ModSubsystem.SessionAudioBoundary() {
                    @Override public void install(com.openggf.audio.StreamedMusicPort port) { }
                    @Override public void clear() { }
                }, BundledModSource.Locator.NONE).get();
    }

    private static ModShelf.Entry entry(ModShelf shelf, String id) throws IOException {
        return shelf.current().entries().stream().filter(entry -> entry.id().equals(id)).findFirst()
                .orElseThrow(() -> new IOException("Not on the shelf: " + id));
    }

    private static void require(boolean condition, String problem) throws IOException {
        if (!condition) throw new IOException(problem);
    }
}
