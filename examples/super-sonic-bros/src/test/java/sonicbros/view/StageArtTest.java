package sonicbros.view;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.openggf.data.Rom;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.mods.scene.host.SceneRomArtFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Runs {@link StageArtChecks} and {@link FacingChecks} against the player's Sonic 3 &amp; Knuckles
 * ROM ({@code -Ds3k.rom.path=<absolute path>}); skipped without it. These checks were run by the
 * engine's {@code TestSuperSonicBrosScene} until the 2026-10 test-suite cut removed it.
 */
class StageArtTest {
    private static Rom rom() {
        String path = System.getProperty("s3k.rom.path");
        assumeTrue(path != null && Files.isRegularFile(Path.of(path)), "needs -Ds3k.rom.path");
        Rom rom = new Rom();
        assumeTrue(rom.open(path), "the S3K ROM opens");
        return rom;
    }

    @Test
    void islandCarvingAndPortraits() throws Exception {
        try (Rom rom = rom()) {
            StageArtChecks.check(SceneRomArtFactory.forModule(new Sonic3kGameModule(), rom));
        }
    }

    @Test
    void poseFacingAndMultipartOrigins() throws Exception {
        try (Rom rom = rom()) {
            FacingChecks.check(SceneRomArtFactory.forModule(new Sonic3kGameModule(), rom));
        }
    }
}
