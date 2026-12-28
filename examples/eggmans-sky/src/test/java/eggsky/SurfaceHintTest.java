package eggsky;

import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.i18n.UiLanguage;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.scene.host.SceneDrawOp;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.mods.testing.ModTestKit;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

/** Where the packaged mod's surface HUD puts the controls hint, in every language the game offers. */
class SurfaceHintTest {
    private static final int HEIGHT = 224;
    /** The fills {@code SurfaceHud} gives the two boxes, which is how they are found in the recorded frame. */
    private static final int OBJECTIVE_PANEL = 0xD0201040;
    private static final int HINT_PANEL = 0xA0081028;
    /** Where the Egg Mobile's feet reach on screen when it rests on the ground. */
    private static final int FEET = 146;

    @TempDir Path work;

    @AfterEach void restoreLanguage() {
        UiMessages.selectLanguage("en");
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 400})
    void controlsHintStaysClearOfTheObjectiveAndTheEggMobile(int width) throws Exception {
        ArtFixture fixture = new ArtFixture();
        Path classes = Path.of(EggmansSkyMod.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Set<String> problems = new LinkedHashSet<>();
        Set<Integer> objectiveHeights = new HashSet<>();
        try (var kit = ModTestKit.packageAndOpen(classes, work.resolve("mods"), work.resolve("saves"))) {
            var module = kit.launch(new Sonic3kGameModule(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
            kit.openScene(module, width, HEIGHT, new SceneServices(null, fixture.rom, work.resolve("saves"), null, null,
                    () -> { }));
            assertTrue(kit.sceneHost().debugJump("new"));
            land(kit);
            // The hint only shows while the first two objectives, ferrite then dihydrogen, are open.
            for (int step = 0; step < 2; step++) {
                if (step == 1) {
                    assertTrue(kit.sceneHost().debugJump("give:ferrite:30"));
                    kit.tick();
                }
                Set<String> hinted = new TreeSet<>();
                Set<String> directed = new TreeSet<>();
                // The hint comes and goes every 720 ticks in stretches of 240, so this meets every stretch.
                for (int sample = 0; sample < 6; sample++) {
                    for (UiLanguage language : UiMessages.languages()) {
                        UiMessages.selectLanguage(language.tag());
                        kit.tick();
                        List<SceneDrawOp> frame = kit.draw();
                        SceneDrawOp hint = box(frame, HINT_PANEL);
                        SceneDrawOp objective = box(frame, OBJECTIVE_PANEL);
                        String where = language.tag() + ", objective " + step + ": ";
                        if (objective != null) {
                            directed.add(language.tag());
                            objectiveHeights.add(Math.round(objective.y1() - objective.y0()));
                        }
                        if (hint != null) {
                            hinted.add(language.tag());
                            if (hint.y0() < FEET || hint.y1() > HEIGHT || hint.x0() < 0 || hint.x1() > width) {
                                problems.add(where + "hint at " + text(hint));
                            }
                            if (objective != null && overlaps(hint, objective)) {
                                problems.add(where + "hint at " + text(hint) + " covers " + text(objective));
                            }
                        }
                    }
                    for (int i = 0; i < 120; i++) {
                        kit.tick();
                    }
                }
                Set<String> all = new TreeSet<>();
                UiMessages.languages().forEach(language -> all.add(language.tag()));
                assertEquals(all, hinted, "languages that show the hint");
                assertEquals(all, directed, "languages that show the objective");
            }
            assertTrue(kit.findings().isEmpty(), kit.findings()::toString);
        }
        assertEquals(Set.of(), problems);
        assertTrue(objectiveHeights.size() > 1, "the languages must give objective boxes of different heights");
    }

    /** Ticks past the crash landing, to the first frame with the hint. */
    private static void land(ModTestKit kit) {
        for (int i = 0; i < 1200; i++) {
            kit.tick();
            if (box(kit.draw(), HINT_PANEL) != null) {
                return;
            }
        }
        fail("the controls hint never showed");
    }

    private static SceneDrawOp box(List<SceneDrawOp> frame, int fill) {
        for (SceneDrawOp op : frame) {
            if (op.image() == null && op.tint() == fill) {
                return op;
            }
        }
        return null;
    }

    private static boolean overlaps(SceneDrawOp a, SceneDrawOp b) {
        return a.x0() < b.x1() && b.x0() < a.x1() && a.y0() < b.y1() && b.y0() < a.y1();
    }

    private static String text(SceneDrawOp op) {
        return Math.round(op.x0()) + "," + Math.round(op.y0()) + " to " + Math.round(op.x1()) + ","
                + Math.round(op.y1());
    }
}
