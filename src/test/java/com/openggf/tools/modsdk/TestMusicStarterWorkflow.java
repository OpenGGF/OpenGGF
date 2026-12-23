package com.openggf.tools.modsdk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.StockMusicDomains;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.mods.ModManifestParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestMusicStarterWorkflow {
    private static final String MANIFEST = "META-INF/openggf-mod.yaml";
    @TempDir Path temp;

    @ParameterizedTest
    @CsvSource({
            ", , s2, 129, Emerald Hill Zone",
            "s1, , s1, 129, Green Hill Zone",
            "s2, chemical-plant, s2, 140, Chemical Plant Zone",
            "s3k, , s3k, 1, Angel Island Zone Act 1",
            "s3k, HCZ1, s3k, 3, Hydrocity Zone Act 1",
            "s3k, Hydrocity Zone Act 1, s3k, 3, Hydrocity Zone Act 1",
            "s3k, 3, s3k, 3, Hydrocity Zone Act 1",
            "scd, , scd, 15, SCMD_R1AMUS"
    })
    void createsNamedProjectAndPackagesStrictly(String game, String selection, String expectedGame,
                                                 int expectedId, String title) throws Exception {
        Path project = temp.resolve("song");
        var args = new ArrayList<>(List.of("init", project.toString(), "--id", "song", "--kind", "music"));
        if (game != null) args.addAll(List.of("--game", game));
        if (selection != null) args.addAll(List.of("--track", selection));
        cli(0, args.toArray(String[]::new));
        Path resources = project.resolve("src/main/resources");
        var manifest = new ModManifestParser().parse(Files.readAllBytes(resources.resolve(MANIFEST)));
        assertEquals(expectedGame, manifest.baseGame());
        assertEquals(Map.of(expectedId, "theme"), manifest.audioOverrides());
        String readme = Files.readString(project.resolve("README.md"));
        assertTrue(readme.contains(title));
        assertFalse(readme.contains(temp.toString()), "Don't put a local absolute path in a shared project");
        String lesson = switch (title) {
            case "Emerald Hill Zone" -> "quickstarts/emerald-hill-music.md";
            case "Angel Island Zone Act 1" -> "quickstarts/music-pack.md";
            default -> "music-packs.md";
        };
        assertTrue(readme.contains("`handbook/" + lesson + "`"), lesson);
        assertTrue(readme.contains("ggfmod package --input \"path/to/project/src/main/resources\""
                + " --out song.jar --warnings error"));
        cli(0, "package", "--input", resources.toString(), "--out", temp.resolve("song.jar").toString(),
                "--warnings", "error");
    }

    @Test
    void everyListedKeySelectsTheSameValidatedTrack() {
        for (String game : StockGameCatalog.stockCodes()) {
            var rows = cli(0, "music-tracks", "--game", game).lines().toList();
            assertFalse(rows.isEmpty());
            for (String row : rows) {
                String[] fields = row.split("\t", 3);
                int id = Integer.parseInt(fields[0]);
                assertTrue(StockMusicDomains.containsSupported(game, id), row);
                var track = MusicStarterTarget.resolve(game, fields[1]).track();
                assertEquals(id, track.id(), row);
                assertEquals(fields[2], track.label(), row);
            }
        }
    }

    @Test
    void rejectsInvalidTargetsBeforeCreatingProjectOrParent() {
        Path output = temp.resolve("nested/pack");
        for (String[] flags : List.of(
                new String[]{"--kind", "music", "--game", "any"},
                new String[]{"--kind", "music", "--game", "s3k", "--track", "129"},
                new String[]{"--kind", "music", "--track", "000129"},
                new String[]{"--kind", "music", "--track", " "},
                new String[]{"--kind", "object", "--game", "s3k"},
                new String[]{"--track", "AIZ1"})) {
            var args = new ArrayList<>(List.of("init", output.toString(), "--id", "song"));
            args.addAll(List.of(flags));
            cli(1, args.toArray(String[]::new));
            assertFalse(Files.exists(output.getParent()));
        }
        cli(1, "music-tracks", "--game", "unknown");
    }

    @Test
    void badStockIdAndMissingAssetRecoverInPlace() throws Exception {
        Path project = temp.resolve("song");
        cli(0, "init", project.toString(), "--id", "song", "--kind", "music", "--game", "s3k");
        Path resources = project.resolve("src/main/resources");
        Path manifest = resources.resolve(MANIFEST);
        Path wav = resources.resolve("audio/theme.wav");
        Path jar = temp.resolve("pack.jar");
        String[] pack = {"package", "--input", resources.toString(), "--out", jar.toString(),
                "--format", "json", "--warnings", "error"};
        String source = Files.readString(manifest);
        Files.writeString(manifest, source.replace("{1: theme}", "{129: theme}"));
        var mapper = new ObjectMapper();
        var invalid = mapper.readTree(cli(1, pack)).path("findings");
        assertEquals(1, invalid.size(), invalid::toString);
        assertEquals("AUDIO_OVERRIDE_ID_INVALID", invalid.get(0).path("code").asText());
        assertEquals(MANIFEST, invalid.get(0).path("location").asText());
        assertTrue(invalid.get(0).path("message").asText().contains("music-tracks --game s3k"));
        assertFalse(Files.exists(jar));

        Files.writeString(manifest, source);
        Path saved = Files.move(wav, temp.resolve("theme.wav"));
        var missing = mapper.readTree(cli(1, pack)).path("findings");
        assertEquals(1, missing.size(), missing::toString);
        assertEquals("AUDIO_ASSET_MISSING", missing.get(0).path("code").asText());
        assertEquals("audio/theme.wav", missing.get(0).path("location").asText());
        assertTrue(missing.get(0).path("message").asText().contains("song:theme"));
        assertFalse(Files.exists(jar));
        Files.move(saved, wav);
        cli(0, pack);
        assertTrue(Files.isRegularFile(jar));
    }

    private static String cli(int expected, String... args) {
        var bytes = new ByteArrayOutputStream();
        int exit = GgfModCli.run(args, new PrintStream(bytes, true, StandardCharsets.UTF_8));
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertEquals(expected, exit, output);
        return output;
    }
}
