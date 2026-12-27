package com.openggf.game.dataselect;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestDataSelectPayloadValidators {
    @Test
    void commonPayload_acceptsInclusiveLimitsAndOptionalDefaults() {
        var payload = payload();
        payload.put("zone", 6);
        payload.put("act", 2);
        payload.put("lives", 0);
        payload.put("chaosEmeralds", List.of(0, 5));
        payload.put("superEmeralds", List.of(5));
        payload.put("progressCode", 14);
        payload.put("clearState", 3);
        assertTrue(valid(payload));
        assertTrue(valid(payload()));
        assertThrows(NullPointerException.class,
                () -> DataSelectPayloadValidators.validateCommonPayload(null, 6, 6));
    }

    @Test
    void commonPayload_rejectsMissingOrWrongRequiredFieldsAndOutOfRangeNumbers() {
        for (String field : List.of("zone", "act", "mainCharacter", "sidekicks")) {
            var missing = payload();
            missing.remove(field);
            assertFalse(valid(missing), field);
        }
        for (var invalid : List.of(
                Map.entry("zone", -1), Map.entry("zone", 7), Map.entry("zone", "0"),
                Map.entry("act", -1), Map.entry("act", 3), Map.entry("act", "0"),
                Map.entry("mainCharacter", List.of("sonic")), Map.entry("sidekicks", "tails"),
                Map.entry("lives", -1), Map.entry("clear", "true"),
                Map.entry("progressCode", -1), Map.entry("progressCode", 15),
                Map.entry("clearState", -1), Map.entry("clearState", 4))) {
            var payload = payload();
            payload.put(invalid.getKey(), invalid.getValue());
            assertFalse(valid(payload), invalid.toString());
        }
    }

    @Test
    void commonPayload_preservesPermissiveOptionalAndNumberHandling() {
        var payload = payload();
        payload.put("zone", 6.9);
        payload.put("act", 2L);
        payload.put("lives", "unknown");
        payload.put("progressCode", "unknown");
        payload.put("clearState", "unknown");
        payload.put("sidekicks", List.of(12));
        assertTrue(valid(payload));
    }

    @Test
    void commonPayload_rejectsDuplicateOutOfRangeOrNonSubsetEmeralds() {
        for (String field : List.of("chaosEmeralds", "superEmeralds")) {
            for (Object invalid : List.of("0", List.of("0"), List.of(-1), List.of(6), List.of(0, 0))) {
                var payload = payload();
                payload.put("chaosEmeralds", List.of(0, 1, 2, 3, 4, 5));
                payload.put(field, invalid);
                assertFalse(valid(payload), field + "=" + invalid);
            }
        }
        var payload = payload();
        payload.put("chaosEmeralds", List.of(0));
        payload.put("superEmeralds", List.of(1));
        assertFalse(valid(payload));
        payload.put("superEmeralds", List.of(0));
        assertTrue(valid(payload));
        payload.put("chaosEmeralds", List.of(6));
        payload.put("superEmeralds", List.of(6));
        assertTrue(DataSelectPayloadValidators.validateCommonPayload(payload, 6, 7));
    }

    @Test
    void fourthAuthoredActSurvivesSlotScanEvenWhenOwnerIsDisabled(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        var saves = new com.openggf.game.save.SaveManager(root);
        for (var profile : List.<DataSelectGameProfile>of(
                new com.openggf.game.sonic2.dataselect.S2DataSelectProfile(),
                new com.openggf.game.sonic3k.dataselect.S3kDataSelectProfile())) {
            var data = payload();
            data.put("act", 3);
            assertFalse(profile.isPayloadValid(data));
            data.remove("zone");
            data.put("savedZone", Map.of("mod", Map.of("owner", "pack", "local", "campaign")));
            saves.writeSlot(profile.gameCode(), 1, data);
            var slot = saves.readSlotSummary(profile.gameCode(), 1, profile);
            assertTrue(slot.isLoadable());
            assertEquals(data, slot.payload());
        }
    }

    private static boolean valid(Map<String, Object> payload) {
        return DataSelectPayloadValidators.validateCommonPayload(payload, 6, 6);
    }

    private static Map<String, Object> payload() {
        return new LinkedHashMap<>(Map.of("zone", 0, "act", 0,
                "mainCharacter", "sonic", "sidekicks", List.of()));
    }
}
