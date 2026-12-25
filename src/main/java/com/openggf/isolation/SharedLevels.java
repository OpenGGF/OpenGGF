package com.openggf.isolation;

import com.openggf.ContentImportService.ImportException;
import com.openggf.ContentImportService.SharedInstallStatus;
import com.openggf.audio.AudioManager;
import com.openggf.data.RomManager;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.platform.PlatformHost;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Levels from other people in the player's own build. This process never opens such a file: a
 * disposable worker says what is in it, and another one plays it.
 */
public final class SharedLevels {
    /** An offer to play. An empty card is a mod of another kind. */
    public record Found(SharedLevelCard card, SharedInstallStatus status) { }

    /** Neither shared levels nor mods can be played on this system. */
    public static final class Unavailable extends IOException {
        Unavailable(IOException cause) { super(cause); }
    }

    private final PlayerPlatform player;
    private final RomManager roms;

    SharedLevels(PlayerPlatform player, RomManager roms) {
        this.player = player;
        this.roms = roms;
    }

    /** Null in the author's build and in builds that take no files from outside. */
    public static SharedLevels forPlayer(PlatformHost host, RomManager roms) {
        return host instanceof PlayerPlatform player && player.modRole() == com.openggf.mods.code.ModExecutionHost.Role.PLAYER
                && player.acceptsExternalPackages() && player.capabilities().externalProcesses()
                ? new SharedLevels(player, roms) : null;
    }

    /** Names the missing ROM and the folder that is searched for it. */
    public static String needsRom(com.openggf.game.GameId game) {
        return UiMessages.text("share.import.needs_rom", java.util.Map.of(
                "game", com.openggf.editor.share.LevelShareCheck.localizedGameName(game),
                "folder", com.openggf.data.RomImageCatalogue.scannedDirectory(
                        com.openggf.game.GameServices.configuration()).toString()));
    }

    /** Whether this build can play levels from others at all. An attempt can still find that the system refuses. */
    public boolean available() { return player.sessionLauncher() != null; }

    public Found inspect(Path file) throws IOException {
        if (Files.isRegularFile(file) && Files.size(file) > ModInputLimits.production().maxJarBytes())
            throw new ImportException(ImportException.Kind.TOO_BIG, "Mod exceeds the packed-file limit");
        var pin = SessionPlan.Artifact.local(file);
        try (var library = new SessionLibrary(player, roms)) {
            var listing = library.list();
            try { library.checkRevocations(List.of(pin)); }
            catch (IOException withdrawn) { throw new ShareUserMessages.UserFacingIOException(SessionText.REJECTED.text(), withdrawn); }
            var card = ask(pin);
            return card == null ? new Found(null, SharedInstallStatus.NEW) : new Found(card, SessionLibrary.status(listing, card));
        }
    }

    private SharedLevelCard ask(SessionPlan.Artifact pin) throws IOException {
        try {
            return DataPackCheck.ask(player.sessionLauncher(), (in, out) -> {
                out.writeByte(SessionWire.READ_LEVEL);
                pin.send(out);
                out.flush();
                return switch (SessionWire.LevelAnswer.read(in)) {
                    case LEVEL -> SharedLevelCard.read(in, pin.sha256());
                    case OTHER_PACKAGE -> null;
                    case TOO_BIG -> throw new ImportException(ImportException.Kind.TOO_BIG, "The worker refused the size");
                    case INVALID -> throw new ImportException(ImportException.Kind.INVALID_MANIFEST, "The worker refused the package");
                    case DAMAGED -> throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE, "The worker could not open the package");
                };
            });
        } catch (DataPackCheck.NoWorker missing) {
            throw new Unavailable(missing);
        } catch (IOException failure) {
            if (failure.getCause() != null && failure.getCause().getCause() instanceof ImportException refused) throw refused;
            throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE, "The worker gave no answer", failure);
        }
    }

    /** Keeps the level in the library that the Mods screen lists. */
    public Path add(Path file, SharedLevelCard card) throws IOException {
        try (var library = new SessionLibrary(player, roms)) {
            return library.add(file, card).path();
        }
    }

    /** Plays the level in {@code file}. The screen asks to be closed when the player leaves or finishes it. */
    public SessionScreen play(PixelFont font, AudioManager audio, Path file, SharedLevelCard card) {
        return new SessionScreen(font, audio, player, new SessionLibrary(player, roms), file, card);
    }
}
