package com.openggf.mods.catalogue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The checked-in store settings which desktop and Android builds share. */
class TestMarketplacePins {
    private static final String PREFIX = "openggf.marketplace.";
    @TempDir Path mods;

    @AfterEach void clear() {
        for (String name : List.of("url", "directory", "listKey", "codeKeys", "redirectHosts")) System.clearProperty(PREFIX + name);
    }

    private static Properties load(String file) throws Exception {
        var settings = new Properties();
        try (var stream = CatalogueClient.class.getResourceAsStream("/META-INF/openggf/" + file)) { settings.load(stream); }
        return settings;
    }

    @Test void theStoreIsEitherOffOrPinnedToItsOwnKeysAndASpare() throws Exception {
        var pins = load("marketplace.properties");
        assertEquals(Set.of("url", "listKey", "codeKeys", "redirectHosts"), pins.stringPropertyNames());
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
        keys.add(pins.getProperty("listKey"));
        keys.add(load("webzone-catalogue.properties").getProperty("PUBLIC_MOD_CATALOGUE_KEY"));
        for (String key : keys)
            KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(key)));
        assertEquals(keys.size(), new HashSet<>(keys).size(), "every key has one job");
    }

    @Test void anyPropertyReplacesEveryBuiltInSetting() throws Exception {
        System.setProperty(PREFIX + "url", "");
        assertNull(CatalogueClient.official(mods, Set.of(), true), "how a player turns the store off");
        System.setProperty(PREFIX + "directory", mods.toString());
        assertNull(CatalogueClient.official(mods, Set.of(), true), "a feed without its keys never borrows the built-in ones");
    }
}
