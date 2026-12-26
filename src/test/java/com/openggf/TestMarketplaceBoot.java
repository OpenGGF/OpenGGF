package com.openggf;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.catalogue.SignedFeed;
import com.openggf.mods.marketplace.ModShelf.State;
import com.openggf.mods.marketplace.ModShelf.Transfer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A signed download from the official store through real boots: loading, trust and ID ownership. */
class TestMarketplaceBoot {
    private static final String ID = "sample-game";
    @TempDir Path temp;
    private Path mods;
    private SignedFeed feed;

    @BeforeEach void setUp() throws Exception {
        mods = Files.createDirectories(temp.resolve("mods"));
        feed = new SignedFeed(temp.resolve("feed"));
        Path jar = temp.resolve("sample.jar");
        Files.write(jar, TestBundledModBoot.modJar(ID, "1.0.0"));
        feed.publish(jar);
    }

    @AfterEach void cleanup() { feed.close(); ModSubsystem.clearProcess(); }

    private ModSubsystem boot() {
        return ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(), ModInputLimits.production(),
                (game, id) -> true, new TestBundledModBoot.Boundary(), BundledModSource.Locator.NONE).get();
    }

    private void install() throws Exception {
        try (var first = boot()) {
            var offer = first.shelf().refresh(new Transfer()).entries().getFirst();
            first.shelf().install(offer, new Transfer());
        }
    }

    @Test void aDownloadStartsOffThenLoadsItsCodeWithoutATrustPrompt() throws Exception {
        install();
        try (var second = boot()) {
            assertTrue(second.processCatalog().effective().orderedEnabled().isEmpty());
            var screen = second.createManager(null).screen();
            screen.select(0);
            TestBundledModBoot.press(screen, TestBundledModBoot.Key.ACCEPT);
            assertFalse(screen.trustArmed());
            TestBundledModBoot.apply(screen);
        }
        assertEquals(List.of(new ModState.Entry(ID, true, 0)), new ModStateStore(mods).load().state().entries(),
                "trust comes from the signature at each start and is never saved");

        feed.close(); // Playing needs the keys in the build, not the feed.
        try (var unsigned = boot()) {
            assertNull(unsigned.shelf());
            assertTrue(unsigned.processCatalog().effective().orderedEnabled().isEmpty(), "no key, no code");
        }
        feed = new SignedFeed(temp.resolve("other-feed"));
        try (var stranger = boot()) {
            assertTrue(stranger.processCatalog().effective().orderedEnabled().isEmpty(), "another key's code");
        }
    }

    @Test void theCheckedPackageIsWhatRunsAndATamperedOneDoesNot() throws Exception {
        install();
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
        Path stored;
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertEquals(List.of(ID), runtime.owners());
            assertTrue(runtime.rejectedOwners().isEmpty());
            Class<?> type = runtime.loadOwned(ID, "bundled.Mod");
            assertNotSame(getClass().getClassLoader(), type.getClassLoader());
            stored = ((ModDescriptor) boot.processCatalog().scanned().getFirst()).jarPath();
        }
        byte[] bytes = Files.readAllBytes(stored);
        bytes[bytes.length / 2] ^= 1;
        Files.write(stored, bytes);
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, false, 0))));
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertTrue(boot.processCatalog().scanned().getFirst() instanceof ModDescriptor off && !off.hasErrors(),
                    "a switched-off package is not read at the start");
            assertTrue(runtime.owners().isEmpty());
        }
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertTrue(runtime.owners().isEmpty());
            assertFalse(boot.trustedCodeOwners().contains(ID));
            assertEquals(State.UPDATE_AVAILABLE, boot.shelf().refresh(new Transfer()).entries().getFirst().state());
        }
    }

    @Test void aModThePlayerAddedKeepsItsIdAndItsOwnTrustPrompt() throws Exception {
        install();
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
        Files.write(mods.resolve("mine.jar"), TestBundledModBoot.modJar(ID, "9.0.0"));
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertFalse(boot.trustedCodeOwners().contains(ID), "the player's own copy still asks first");
            assertTrue(runtime.owners().isEmpty());
            assertEquals(State.ID_CONFLICT, boot.shelf().current().entries().getFirst().state());
        }
    }
}
