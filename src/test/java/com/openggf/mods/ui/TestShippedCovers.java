package com.openggf.mods.ui;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** The covers in the game are the files our marketplace publishes, for every mod we ship or offer. */
class TestShippedCovers {
    static final Path FOLDER = Path.of("tools/modding/marketplace/covers");

    static PixelImage approved(String id) throws Exception {
        return PngCodec.decode(Files.readAllBytes(FOLDER.resolve(id + ".png")));
    }

    @Test void everyModWeShipOrOfferHasOneCoverInEveryPackage() throws Exception {
        var mods = new TreeSet<String>();
        new ObjectMapper().readTree(Path.of("tools/modding/marketplace/mods.json").toFile()).get("mods").fieldNames()
                .forEachRemaining(mods::add);
        var shipped = Pattern.compile("<openggf.bundled.mods>([^<]+)<").matcher(Files.readString(Path.of("pom.xml")));
        while (shipped.find()) for (String project : shipped.group(1).split(",")) {
            Path manifest = Path.of(project.strip(), "src/main/resources/META-INF/openggf-mod.yaml");
            var id = Pattern.compile("(?m)^id:\\s*\"?([a-z0-9-]+)").matcher(Files.readString(manifest));
            assertTrue(id.find(), manifest.toString());
            mods.add(id.group(1));
        }
        assertTrue(mods.containsAll(List.of("time-attack", "boss-rush", "mica-and-talon", "sitar-hero")), mods.toString());

        var packaged = new ArrayList<Pattern>();
        for (var include : new ObjectMapper().readTree(Path.of(
                "src/main/resources/META-INF/native-image/com.openggf/OpenGGF/resource-config.json").toFile())
                .get("resources").get("includes")) packaged.add(Pattern.compile(include.get("pattern").asText()));
        // The game reads from this which mods it can't offer yet.
        try (var in = ShelfCover.class.getResourceAsStream("/mod-covers/mods.json")) {
            assertArrayEquals(Files.readAllBytes(Path.of("tools/modding/marketplace/mods.json")), in.readAllBytes());
        }
        assertTrue(packaged.stream().anyMatch(pattern -> pattern.matcher("mod-covers/mods.json").matches()));
        for (String mod : mods) {
            String name = "mod-covers/" + mod + ".png";
            byte[] source = Files.readAllBytes(FOLDER.resolve(mod + ".png"));
            try (var in = ShelfCover.class.getResourceAsStream("/" + name)) {
                assertNotNull(in, name);
                assertArrayEquals(source, in.readAllBytes(), name);
            }
            assertTrue(source.length <= ModShelf.MAX_COVER_BYTES, name);
            var info = PngCodec.info(source);
            assertEquals(ModShelf.COVER_WIDTH, info.width(), name);
            assertEquals(ModShelf.COVER_HEIGHT, info.height(), name);
            assertTrue(packaged.stream().anyMatch(pattern -> pattern.matcher(name).matches()), name);
        }
    }
}
