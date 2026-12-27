package com.openggf.level.objects.creation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.level.Palette;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestCreationLibraryJson {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static List<CreationBehaviour> behaviours() {
        return List.of(new CreationBehaviour.Scenery(true), new CreationBehaviour.Solid(true),
                new CreationBehaviour.Platform(-64, 32, 180, true, false), new CreationBehaviour.Hazard(),
                new CreationBehaviour.Enemy(CreationBehaviour.Movement.HOP, 0x100, 96, true, 3),
                new CreationBehaviour.Spring(CreationBehaviour.Direction.UP_LEFT, 0x1000),
                new CreationBehaviour.Pickup(CreationBehaviour.Reward.SHIELD, 1),
                new CreationBehaviour.Talker("Hello\nこんにちは", true));
    }

    @Test
    void everyBehaviourAndPixelSurvivesTheRoundTrip() throws IOException {
        int[] colors = new int[16];
        for (int i = 1; i < 16; i++) colors[i] = (i % 8) << 1 | (i % 5) << 5 | (i % 3) << 9;
        var creations = new ArrayList<CreationDefinition>();
        for (CreationBehaviour behaviour : behaviours()) {
            byte[] pixels = new byte[24 * 16];
            for (int i = 0; i < pixels.length; i++) pixels[i] = (byte) ((i * 7 + creations.size()) % 16);
            creations.add(new CreationDefinition("thing-" + creations.size(), "Thing " + creations.size(), 24, 16,
                    CreationDefinition.CUSTOM_PALETTE,
                    List.of(new CreationDefinition.Frame(pixels), new CreationDefinition.Frame(new byte[24 * 16])),
                    List.of(new CreationDefinition.Animation(CreationDefinition.Role.IDLE, CreationDefinition.Loop.PING_PONG,
                            List.of(new CreationDefinition.Step(0, 8), new CreationDefinition.Step(1, 12)))),
                    new CreationDefinition.Hitbox(2, 1, 20, 15), behaviour));
        }
        var library = new CreationLibrary(List.of(new CreationPalette("Sunset", colors)), creations);
        assertEquals(library, CreationLibraryJson.parse(JSON.readTree(JSON.writeValueAsBytes(CreationLibraryJson.toJson(library)))));
    }

    @Test
    void unknownOrDamagedFieldsAreRefused() {
        var library = CreationLibrary.EMPTY.with(CreationDefinition.blank("dot", "Dot", 8, 8, 0, new CreationBehaviour.Hazard()));
        ObjectNode extra = CreationLibraryJson.toJson(library);
        ((ObjectNode) extra.get("creations").get(0)).put("script", "x");
        assertThrows(IOException.class, () -> CreationLibraryJson.parse(extra));
        ObjectNode truncated = CreationLibraryJson.toJson(library);
        ((com.fasterxml.jackson.databind.node.ArrayNode) truncated.get("creations").get(0).get("frames")).set(0, "AAAA");
        assertThrows(IOException.class, () -> CreationLibraryJson.parse(truncated));
    }

    @Test
    void previewColoursMatchTheLevelPaletteRamp() {
        for (int word = 0; word <= CreationPalette.COLOR_MASK; word += 2) {
            if ((word & ~CreationPalette.COLOR_MASK) != 0) continue;
            var color = new Palette.Color();
            color.fromSegaFormat(word);
            assertEquals((color.r & 255) << 16 | (color.g & 255) << 8 | color.b & 255, CreationPalette.rgb(word));
            assertEquals(word, CreationPalette.nearest(CreationPalette.rgb(word)));
        }
    }
}
