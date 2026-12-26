package com.openggf.mods.settings;

import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.mods.code.ExampleModHarness;
import com.openggf.mods.scene.host.SceneDrawOp;
import com.openggf.mods.testing.ModTestKit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;

/**
 * End-to-end consumer proof using {@code examples/hello-scene}: declarative settings validate,
 * persist in owner-scoped storage, visibly affect the scene with zero custom menu code, and
 * malformed saved settings recover to defaults without disturbing {@code best.txt}.
 */
class TestHelloSceneSettingsIntegration {
    @TempDir Path work;

    @Test
    void helloSceneConsumesHostSavedSettingsAcrossFreshSessionsAndRecoversFromMalformedFile() throws Exception {
        var compiled = ExampleModHarness.compile(Path.of("examples/hello-scene"), work.resolve("build"));
        Path saves = work.resolve("saves");

        float defaultPeak;
        try (ModTestKit kit = ModTestKit.openTrusted(compiled.repository(), saves)) {
            var mod = kit.catalog().effective().orderedEnabled().getFirst();
            var entry = new ModSettingsCatalog.OwnerEntry(mod.manifest().id(), mod.displayName(),
                    mod.displayDescription(), assertInstanceOf(ModSettingsSchema.class, mod.settings()),
                    mod.messages(), ModSettingsStore.forOwner(saves, mod.manifest().id()));
            assertEquals("hello-scene", entry.summary().ownerId());
            assertEquals(3, entry.summary().optionCount());

            var module = kit.launch(new Sonic3kGameModule(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
            kit.openScene(module, 320, 224);
            kit.tick();
            List<SceneDrawOp> defaultDraw = kit.draw();
            assertTrue(hasSolidFillColor(defaultDraw, 0xFF3C8C24), "default azure ground fill");
            assertEquals(6, intField(kit.scene(), "ringCount"));
            defaultPeak = jumpPeakHeight(kit);

            // Persist edited settings through the host settings draft/store.
            ModSettingsDraft draft = new ModSettingsDraft(entry.schema(), entry.store().load(entry.schema()));
            draft.set("ring-count", 10);
            draft.set("sky-theme", "sunset");
            draft.set("high-jump", true);
            assertTrue(draft.apply(entry.store()).successful());

            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
            assertTrue(kit.disabledOwners().isEmpty());
        }

        // Fresh session picks up saved values without any custom menu in HelloScene.
        try (ModTestKit kit = ModTestKit.openTrusted(compiled.repository(), saves)) {
            var module = kit.launch(new Sonic3kGameModule(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
            kit.openScene(module, 320, 224);
            kit.tick();
            List<SceneDrawOp> sunsetDraw = kit.draw();
            assertTrue(hasSolidFillColor(sunsetDraw, 0xFF7A4420), "sunset ground fill must appear");
            assertEquals(10, intField(kit.scene(), "ringCount"));
            float highJumpPeak = jumpPeakHeight(kit);
            assertTrue(highJumpPeak > defaultPeak + 20f,
                    () -> "high jump peak " + highJumpPeak + " should exceed default " + defaultPeak);
            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
            assertTrue(kit.disabledOwners().isEmpty());
        }

        // Malformed settings.txt falls back cleanly without faulting or touching best.txt.
        Path bestFile = saves.resolve("mods/hello-scene/best.txt");
        Files.writeString(bestFile, "42", StandardCharsets.UTF_8);
        Files.writeString(saves.resolve("mods/hello-scene/settings.txt"),
                "formatVersion=999\nring-count=invalid\n", StandardCharsets.UTF_8);
        try (ModTestKit kit = ModTestKit.openTrusted(compiled.repository(), saves)) {
            var module = kit.launch(new Sonic3kGameModule(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
            kit.openScene(module, 320, 224);
            kit.tick();
            assertTrue(hasSolidFillColor(kit.draw(), 0xFF3C8C24), "malformed settings fall back to azure");
            assertEquals(6, intField(kit.scene(), "ringCount"));
            assertEquals(42, intField(kit.scene(), "best"));
            assertEquals("42", Files.readString(bestFile, StandardCharsets.UTF_8));
            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
            assertTrue(kit.disabledOwners().isEmpty());
        }
    }

    private static boolean hasSolidFillColor(List<SceneDrawOp> ops, int argb) {
        return ops.stream().anyMatch(op -> op.image() == null && op.tint() == argb);
    }

    private static float jumpPeakHeight(ModTestKit kit) throws Exception {
        kit.input().key(GLFW_KEY_SPACE, true);
        kit.tick();
        kit.input().key(GLFW_KEY_SPACE, false);
        float peak = 0f;
        for (int frame = 0; frame < 60; frame++) {
            kit.tick();
            peak = Math.max(peak, floatField(kit.scene(), "height"));
        }
        return peak;
    }

    private static int intField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static float floatField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getFloat(target);
    }
}
