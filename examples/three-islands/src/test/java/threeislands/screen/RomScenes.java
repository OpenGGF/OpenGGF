package threeislands.screen;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.openggf.data.Rom;
import com.openggf.game.GameModule;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.host.SceneRomArtFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Scene art read from the player's ROMs ({@code -Dsonic1.rom.path}, {@code -Dsonic2.rom.path},
 * {@code -Ds3k.rom.path}, absolute paths) the way the host hands it to the mod. S3K is
 * required (tests skip without it); S1 and S2 join when supplied.
 */
final class RomScenes implements AutoCloseable {
    private final List<Rom> open = new ArrayList<>();
    final SceneRomArt s1;
    final SceneRomArt s2;
    final SceneRomArt s3k;

    RomScenes() {
        s3k = load("s3k.rom.path", new Sonic3kGameModule());
        assumeTrue(s3k != null, "needs -Ds3k.rom.path");
        s1 = load("sonic1.rom.path", new Sonic1GameModule());
        s2 = load("sonic2.rom.path", new Sonic2GameModule());
    }

    private SceneRomArt load(String property, GameModule module) {
        String path = System.getProperty(property);
        if (path == null || !Files.isRegularFile(Path.of(path))) return null;
        Rom rom = new Rom();
        if (!rom.open(path)) return null;
        open.add(rom);
        return SceneRomArtFactory.forModule(module, rom);
    }

    /** The mod's view of the installed games: the running game is S3K. */
    SceneArt sceneArt() {
        return new SceneArt() {
            @Override public SceneImage png(byte[] bytes) { throw new UnsupportedOperationException("no PNG art here"); }
            @Override public SceneRomArt rom() { return s3k; }
            @Override public SceneRomArt rom(String game) {
                return switch (game) {
                    case "s1" -> s1;
                    case "s2" -> s2;
                    case "s3k" -> s3k;
                    default -> null;
                };
            }
        };
    }

    @Override
    public void close() {
        for (Rom rom : open) rom.close();
    }
}
