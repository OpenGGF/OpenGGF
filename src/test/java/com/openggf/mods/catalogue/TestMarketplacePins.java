package com.openggf.mods.catalogue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.StringReader;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The checked-in marketplace settings which desktop and Android builds share. */
class TestMarketplacePins {
    private static final String PREFIX = "openggf.marketplace.";
    @TempDir Path mods;

    @AfterEach void clear() {
        CatalogueClient.marketTest = false;
        for (String name : List.of("url", "directory", "listKeys", "codeKeys", "redirectHosts")) System.clearProperty(PREFIX + name);
    }

    private static Properties load(String file) throws Exception {
        var settings = new Properties();
        try (var stream = CatalogueClient.class.getResourceAsStream("/META-INF/openggf/" + file)) { settings.load(stream); }
        return settings;
    }

    @Test void theMarketplaceIsEitherOffOrPinnedToItsOwnKeysAndASpare() throws Exception {
        var pins = load("marketplace.properties");
        assertEquals(Set.of("url", "listKeys", "codeKeys", "redirectHosts"), pins.stringPropertyNames());
        var client = CatalogueClient.official(mods, Set.of(), true);
        if (pins.values().stream().allMatch(""::equals)) {
            assertNull(client);
            return;
        }
        assertNotNull(client);
        var url = URI.create(pins.getProperty("url"));
        assertEquals("https", url.getScheme());
        assertTrue(url.getPath().endsWith("/"), "a directory");
        var keys = new ArrayList<>(List.of(pins.getProperty("codeKeys").split(",")));
        assertTrue(keys.size() >= 2, "a spare code key must already be in the builds players have");
        var listKeys = List.of(pins.getProperty("listKeys").split(","));
        assertTrue(listKeys.size() >= 2, "and a spare list key");
        keys.addAll(listKeys);
        keys.add(load("webzone-catalogue.properties").getProperty("PUBLIC_MOD_CATALOGUE_KEY"));
        for (String key : keys)
            KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(key)));
        assertEquals(keys.size(), new HashSet<>(keys).size(), "every key has one job");
    }

    private static String key() throws Exception {
        return Base64.getEncoder().encodeToString(
                KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic().getEncoded());
    }

    @Test void aFilledInFileOpensTheMarketplace() throws Exception {
        var pins = new Properties();
        pins.load(new StringReader("url=https://market.example.invalid/mods/\nlistKeys=" + key() + "," + key()
                + "\ncodeKeys=" + key() + "," + key() + "\nredirectHosts=files.example.invalid\n"));
        assertNotNull(CatalogueClient.rehearsal(mods, Set.of(), pins));
        for (String name : List.of("url", "listKeys", "codeKeys")) {
            var half = new Properties();
            half.putAll(pins);
            half.setProperty(name, "");
            assertThrows(IllegalArgumentException.class, () -> CatalogueClient.rehearsal(mods, Set.of(), half), name);
        }
    }

    /** Of two rules, one could leave a build without its mods and without a marketplace to get them from. */
    @Test void theGameTakesTheSameAddressesAsTheBuilds() throws Exception {
        int seen = 0;
        for (String line : Files.readAllLines(Path.of("src/test/resources/mods/market-addresses.txt"))) {
            if (line.startsWith("#")) continue;
            String[] example = line.split(" ", 3);
            String value = example.length == 3 ? example[2] : "";
            var pins = new Properties();
            pins.putAll(Map.of("listKeys", key(), "codeKeys", key(), "url", "https://market.example/"));
            pins.setProperty(example[1].equals("hosts") ? "redirectHosts" : "url", value);
            if (example[0].equals("good")) assertNotNull(CatalogueClient.rehearsal(mods, Set.of(), pins), line);
            else assertThrows(IllegalArgumentException.class, () -> CatalogueClient.rehearsal(mods, Set.of(), pins), line);
            seen++;
        }
        assertTrue(seen > 40);
    }

    @Test void onlyARehearsalBuildTakesAnotherMarketplaceAndItsKeys() throws Exception {
        assertFalse(CatalogueClient.marketTest, "this build is not one");
        boolean open = CatalogueClient.official(mods, Set.of(), true) != null;
        Files.createDirectories(mods.resolve("feed"));
        for (var setting : Map.of("directory", mods.resolve("feed").toString(), "listKeys", key(), "codeKeys", key()).entrySet())
            System.setProperty(PREFIX + setting.getKey(), setting.getValue());
        assertEquals(open, CatalogueClient.official(mods, Set.of(), true) != null, "a released build ignores them");
        CatalogueClient.marketTest = true;
        assertNotNull(CatalogueClient.official(mods, Set.of(), true));
        System.clearProperty(PREFIX + "listKeys");
        assertNull(CatalogueClient.official(mods, Set.of(), true), "a feed without its keys never borrows the built-in ones");
    }

    @Test void anEmptyAddressTurnsTheMarketplaceOffInEveryBuild() {
        for (boolean rehearsal : List.of(false, true)) {
            CatalogueClient.marketTest = rehearsal;
            System.setProperty(PREFIX + "url", "");
            assertNull(CatalogueClient.official(mods, Set.of(), true));
        }
    }
}
