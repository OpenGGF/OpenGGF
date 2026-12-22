package com.openggf.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** Prop and hold mistakes in a screenplay name the shot, its local frame and the item. */
class TestStageplayPropDiagnostics {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path EXAMPLE = Path.of("examples/stageplay-demo/props/sitar-walk.screenplay.json");

    @TempDir Path directory;

    private static ObjectNode example() throws IOException { return (ObjectNode) JSON.readTree(Files.readAllBytes(EXAMPLE)); }
    private static ObjectNode shot(ObjectNode script, int index) { return (ObjectNode) script.path("shots").get(index); }

    private static String failure(Consumer<ObjectNode> damage) throws IOException {
        var script = example();
        damage.accept(script);
        var error = assertThrows(IOException.class,
                () -> StageplayScriptCompiler.compileScene(JSON.writeValueAsBytes(script)));
        return error.getMessage();
    }

    private static ObjectNode hold(int frame, String item, String holder) {
        var hold = JSON.createObjectNode().put("frame", frame).put("item", item);
        if (holder != null) hold.put("holder", holder);
        return hold;
    }

    @Test
    void holdMistakesNameTheShotFrameAndItem() throws IOException {
        assertDoesNotThrow(() -> StageplayScriptCompiler.compileScene(JSON.writeValueAsBytes(example())));

        String duplicate = failure(s -> ((ArrayNode) shot(s, 1).withArray("holds"))
                .add(hold(30, "sitar", "sonic")).add(hold(30, "sitar", "sonic")));
        assertTrue(duplicate.contains("Shot loop frame 30") && duplicate.contains("sitar already has a hold"), duplicate);

        String item = failure(s -> shot(s, 1).withArray("holds").add(hold(12, "lute", "sonic")));
        assertTrue(item.contains("Shot loop frame 12") && item.contains("hold item lute"), item);

        String holder = failure(s -> shot(s, 1).withArray("holds").add(hold(12, "sitar", "knuckles")));
        assertTrue(holder.contains("Shot loop frame 12") && holder.contains("holder knuckles"), holder);

        String outside = failure(s -> shot(s, 1).withArray("holds").add(hold(300, "sitar", "")));
        assertTrue(outside.contains("Shot loop frame 300") && outside.contains("after the shot ends"), outside);

        String malformed = failure(s -> shot(s, 1).withArray("holds").add(hold(5, "sitar", "").put("offsetX", 3)));
        assertTrue(malformed.contains("Shot loop holds[0] (frame 5)") && malformed.contains("drop"), malformed);
    }

    @Test
    void aLiveItemAndAMissingFirstKeyAreNamed() throws IOException {
        String live = failure(s -> {
            s.putArray("objectCast").addObject().put("id", "monitor").put("name", "Monitor").put("gameId", "s1")
                    .put("objectId", 0x26);
            shot(s, 1).putObject("objects").putArray("monitor").addObject().put("frame", 0).put("x", 5650).put("y", 670);
            shot(s, 1).withArray("holds").add(hold(40, "monitor", "sonic"));
        });
        assertTrue(live.contains("Shot loop frame 40") && live.contains("monitor is Live when sonic takes it"), live);

        String first = failure(s -> shot(s, 0).remove("props"));
        assertTrue(first.contains("Prop sitar needs a key at frame 0 of the first shot (walk)"), first);

        String undeclared = failure(s -> shot(s, 1).putObject("props").putArray("drum").addObject().put("frame", 0));
        assertTrue(undeclared.contains("Shot loop props: drum is not declared"), undeclared);
    }

    @Test
    void compileAndValidateCheckPicturesBesideTheScene() throws Exception {
        Path script = directory.resolve("film.screenplay.json"), scene = directory.resolve("film.stageplay");
        Files.write(script, JSON.writeValueAsBytes(example()));
        String missing = execute("compile", "--script", script.toString(), "--out", scene.toString());
        assertTrue(missing.contains("Prop sitar: picture sitar.png was not found beside the scene"), missing);

        int[] pixels = new int[48 * 32];
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF000000 | (i % 16) * 0x0F0F0F;
        PngCodec.write(directory.resolve("sitar.png"), new PixelImage(48, 32, pixels));
        String colours = execute("compile", "--script", script.toString(), "--out", scene.toString());
        assertTrue(colours.contains("Prop sitar:") && colours.contains("15 colours"), colours);

        Files.copy(EXAMPLE.resolveSibling("sitar.png"), directory.resolve("sitar.png"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertEquals("", execute("compile", "--script", script.toString(), "--out", scene.toString()));
        assertEquals("", execute("validate", "--scene", scene.toString()));
        Files.delete(directory.resolve("sitar.png"));
        assertTrue(execute("validate", "--scene", scene.toString()).contains("was not found beside the scene"));
    }

    /** Empty on success, otherwise the tool's error text. */
    private static String execute(String... args) throws IOException {
        var bytes = new ByteArrayOutputStream();
        int status;
        try (var output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            status = StageplayTool.execute(args, output);
        }
        var json = JSON.readTree(bytes.toByteArray());
        return status == 0 ? "" : json.path("error").asText();
    }
}
