package com.openggf.mods.code;

import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.testing.ModTestKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies Slay the Robotnik packages its full 19-locale {@code i18n/} catalog without findings,
 * translates its Mod Manager description across locales, and switches language live in its open
 * scene without reopening. No ROM is needed.
 */
class TestSlayTheRobotnikLocalisation {
    @TempDir Path work;

    @AfterEach
    void restoreEnglish() {
        UiMessages.selectLanguage("en");
    }

    @Test
    void packagedCatalogTranslatesTheModAndItsSceneLive() throws Exception {
        var compiled = ExampleModHarness.compile(Path.of("examples/slay-the-robotnik"), work.resolve("build"));
        try (ModTestKit kit = ModTestKit.openTrusted(compiled.repository(), work.resolve("saves"))) {
            ModDescriptor descriptor = kit.catalog().effective().orderedEnabled().getFirst();
            assertTrue(descriptor.findings().isEmpty(), descriptor.findings()::toString);
            assertTrue(descriptor.messages().present());
            assertEquals(List.of("ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it", "ja", "ko", "pl",
                    "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant"), descriptor.messages().locales());
            assertEquals("Slay the Robotnik", descriptor.displayName());
            String englishDescription = descriptor.displayDescription();

            var module = kit.launch(new Sonic3kGameModule(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
            kit.openScene(module, 400, 224);
            kit.tick();
            assertFalse(kit.draw().isEmpty());

            for (String tag : List.of("de", "ja", "ar", "th", "es-419")) {
                UiMessages.selectLanguage(tag);
                assertEquals("Slay the Robotnik", descriptor.displayName());
                assertFalse(descriptor.displayDescription().isBlank());
                assertNotEquals(englishDescription, descriptor.displayDescription(),
                        "expected translated description for " + tag);
                kit.tick();
                assertFalse(kit.draw().isEmpty(), "expected draw ops for " + tag);
            }

            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
            assertTrue(kit.disabledOwners().isEmpty());
        }
    }
}
