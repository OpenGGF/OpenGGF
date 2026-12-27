package com.openggf;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameId;
import org.junit.jupiter.api.Test;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestReportScene {
    @Test void pathsAndPersonalNamesAreNotReportFields() {
        var config = mock(SonicConfigurationService.class);
        when(config.getString(any())).thenReturn("/storage/Alice/Documents/Private.gen");
        when(config.getString(MAIN_CHARACTER_CODE)).thenReturn("Sonic");
        when(config.getString(SIDEKICK_CHARACTER_CODE)).thenReturn("Tails,ALICE");
        String result = ReportScene.describe(GameId.S2, "Alice", 0, 0, 320, 224, 1142, 800, config,
                "time-attack 1.2.3, Alice 2, /storage/Alice/file.zip 1.0");
        assertTrue(result.contains("Sonic + Tails + other"));
        assertTrue(result.contains("Time Attack, other mods: 2"));
        assertFalse(result.contains("/"));
        assertFalse(result.toLowerCase(java.util.Locale.ROOT).contains("alice"));
        assertFalse(result.contains("Private.gen"));
    }
}
