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
 * The reference conversion: hello-scene packages its {@code i18n/} catalog, validation loads it
 * without findings, the Mod Manager name follows the player's language, and the scene draws its
 * translated text after a language change without reopening. No ROM is needed.
 */
class TestHelloSceneLocalisation {
    @TempDir Path work;

    @AfterEach
    void restoreEnglish() {
        UiMessages.selectLanguage("en");
    }

    @Test
    void packagedCatalogTranslatesTheModAndItsSceneLive() throws Exception {
        var compiled = ExampleModHarness.compile(Path.of("examples/hello-scene"), work.resolve("build"));
        try (ModTestKit kit = ModTestKit.openTrusted(compiled.repository(), work.resolve("saves"))) {
            ModDescriptor descriptor = kit.catalog().effective().orderedEnabled().getFirst();
            assertTrue(descriptor.findings().isEmpty(), descriptor.findings()::toString);
            assertTrue(descriptor.messages().present());
            assertEquals(List.of("ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it", "ja", "ko", "pl",
                    "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant"), descriptor.messages().locales());
            assertEquals("Hello Scene", descriptor.displayName());

            var module = kit.launch(new Sonic3kGameModule(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
            kit.openScene(module, 320, 224);
            kit.tick();
            int englishOps = kit.draw().size();
            kit.tick();
            assertEquals(englishOps, kit.draw().size(), "the op count is stable within one language");

            UiMessages.selectLanguage("de");
            assertEquals("Hallo-Szene", descriptor.displayName());
            assertTrue(descriptor.displayDescription().startsWith("Die kleinste"));
            kit.tick();
            int germanOps = kit.draw().size();
            assertNotEquals(englishOps, germanOps, "the open scene redraws its text in the new language");

            UiMessages.selectLanguage("es-419");
            assertEquals("Escena de bienvenida", descriptor.displayName(), "es-419 inherits from es");
            assertTrue(descriptor.displayDescription().contains("recolectando"), "es-419's own delta");
            kit.tick();
            assertFalse(kit.draw().isEmpty());
            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
            assertTrue(kit.disabledOwners().isEmpty());
        }
    }
}
