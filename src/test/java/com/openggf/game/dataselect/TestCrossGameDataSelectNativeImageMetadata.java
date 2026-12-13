package com.openggf.game.dataselect;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class TestCrossGameDataSelectNativeImageMetadata {

    @Test
    void retainsEveryDataSelectDonorBootstrapForReflectiveLoading() throws Exception {
        var loader = getClass().getClassLoader();
        var retained = new HashSet<String>();
        try (var input = loader.getResourceAsStream("META-INF/native-image/com.openggf/OpenGGF/reflect-config.json")) {
            assertNotNull(input);
            for (var entry : new ObjectMapper().readTree(input)) {
                if (!entry.has("condition")) retained.add(entry.path("name").asText());
            }
        }
        var donors = CrossGameDataSelectPresentations.DONOR_BOOTSTRAP_CLASSES;
        assertFalse(donors.isEmpty());
        for (var names : donors.values()) {
            for (String name : names) {
                Class.forName(name, false, loader);
                assertTrue(retained.contains(name), () -> "Missing data-select bootstrap in reflect-config.json: " + name);
            }
        }
    }
}
