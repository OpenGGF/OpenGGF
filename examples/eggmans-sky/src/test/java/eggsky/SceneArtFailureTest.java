package eggsky;

import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.mods.testing.ModTestKit;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** Actual packaged scene callbacks against original fixture art; no ROM equivalence claim. */
class SceneArtFailureTest {
    @TempDir Path work;
    private boolean returned;

    private ModTestKit kit() throws Exception {
        Path classes = Path.of(EggmansSkyMod.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return ModTestKit.packageAndOpen(classes, work.resolve("mods"), work.resolve("saves"));
    }

    private void open(ModTestKit kit, ArtFixture fixture) {
        var module = kit.launch(new Sonic3kGameModule(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
        kit.openScene(module, 400, 224, new SceneServices(null, fixture == null ? null : fixture.rom,
                work.resolve("saves"), null, null, () -> returned = true));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void missingOrUnverifiedBaseOffersAnExitInsteadOfAnInvisiblePlayer(boolean present) throws Exception {
        ArtFixture fixture = new ArtFixture();
        fixture.sha1 = "a".repeat(40);
        try (var kit = kit()) {
            open(kit, present ? fixture : null);
            kit.tick();
            assertFalse(kit.draw().isEmpty());
            assertFalse(kit.sceneHost().debugJump("new"));
            assertEquals(0, fixture.paletteLoads);
            assertEquals(0, fixture.spriteLoads);
            kit.input().key(com.openggf.mods.scene.SceneKeys.ENTER, true);
            kit.tick();
            assertTrue(returned);
            assertTrue(kit.findings().isEmpty());
            assertTrue(kit.disabledOwners().isEmpty());
        }
    }

    @Test void transientShipFailureRecoversBeforeAllowingPlay() throws Exception {
        ArtFixture fixture = new ArtFixture();
        fixture.spriteFailure = new IllegalStateException("read failed", new java.io.IOException());
        try (var kit = kit()) {
            open(kit, fixture);
            fixture.spriteFailure = null;
            for (int i = 0; i < 120; i++) kit.tick();
            assertEquals(1, fixture.spriteLoads);
            assertFalse(kit.sceneHost().debugJump("new"));
            kit.tick();
            assertEquals(2, fixture.spriteLoads);
            assertFalse(kit.draw().isEmpty());
            assertTrue(kit.sceneHost().debugJump("new"));
            assertTrue(kit.findings().isEmpty());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("providerFaults")
    void programmingFaultInArtDisablesAndAttributesTheActualSceneOwner(RuntimeException injectedFailure) throws Exception {
        ArtFixture fixture=new ArtFixture();fixture.spriteFailure=injectedFailure;
        try (var kit = kit()) {
            var failure=assertThrows(com.openggf.mods.code.ModFaultBoundary.CallbackAborted.class, () -> open(kit, fixture));
            assertInstanceOf(injectedFailure.getClass(),failure.getCause());
            assertEquals(injectedFailure.getMessage(),failure.getCause().getMessage());
            assertTrue(kit.disabledOwners().contains("eggmans-sky"));
            assertTrue(kit.findings().containsKey("eggmans-sky"),kit.findings()::toString);
            assertTrue(kit.findings().get("eggmans-sky").stream()
                    .anyMatch(finding->finding.code().equals("MOD_CALLBACK_FAILED")));
            kit.sceneHost().close();assertNull(kit.scene());
        }
    }
    private static java.util.stream.Stream<RuntimeException> providerFaults() {
        return java.util.stream.Stream.of(new NullPointerException("fixture decoder programming fault"),
                new IllegalStateException("fixture provider owner is retired"));
    }
}
