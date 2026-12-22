package com.openggf.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.stageplay.StageplayGround;
import com.openggf.stageplay.StageplayStore;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.stageplay.runtime.StageplayObjectInspection;
import com.openggf.stageplay.runtime.StageplayPreviewAssets;
import com.openggf.stageplay.runtime.StageplayProcessInput;
import com.openggf.stageplay.runtime.StageplayRomTransport;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Compare a packaged Stageplay worker with the matching JVM build using local cartridges and scenes.
 * December 2026 native qualification found that registration alone missed failures on the first
 * checkpoint, backwards seeks, palette restoration and inspection/terrain replies.
 */
public final class NativePreviewProbe {
    private static final ObjectMapper JSON = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        if (args.length < 5) throw new IllegalArgumentException(
                "Expected the OpenGGF executable, S1, S2 and S3K ROMs, then one or more .stageplay files");
        String roms = StageplayRomTransport.supplied(Map.of(
                "s1", Path.of(args[1]), "s2", Path.of(args[2]), "s3k", Path.of(args[3])));
        for (int i = 4; i < args.length; i++) {
            Path scene = Path.of(args[i]).toAbsolutePath();
            System.err.println("Checking Stageplay preview for " + scene);
            var java = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"));
            if (System.getProperty("os.name").startsWith("Mac")) java.command().add("-XstartOnFirstThread");
            var reference = check(java, roms, scene, "com.openggf.tools.StageplayPreviewTool", "--rom-descriptor");
            var image = check(new ProcessBuilder(Path.of(args[0]).toAbsolutePath().toString()), roms, scene,
                    "--stageplay-preview");
            for (int j = 0; j < reference.size(); j++) {
                if (!reference.get(j).equals(image.get(j))) {
                    throw new IOException("JVM and native responses differ for " + scene + " at request " + (j + 1));
                }
            }
            System.out.println("PASS native preview, seek and terrain for " + scene.getFileName());
        }
    }

    private static List<JsonNode> check(ProcessBuilder command, String roms, Path path, String... entry) throws Exception {
        var scene = StageplayStore.readScene(path);
        var document = scene.document();
        String assets = StageplayPreviewAssets.source(path.getParent(), null).encode(scene);
        command.command().add("-Xmx2g");
        if (System.getProperty("os.name").startsWith("Linux")) {
            command.command().add("-Dopenggf.headless.gl=surfaceless-egl");
        }
        command.command().addAll(List.of(entry));
        command.environment().remove("DISPLAY");
        command.environment().remove("WAYLAND_DISPLAY");
        var results = new ArrayList<JsonNode>();
        Process worker = command.redirectError(ProcessBuilder.Redirect.INHERIT).start();
        worker.onExit().orTimeout(2, TimeUnit.MINUTES).exceptionally(timeout -> worker.destroyForcibly());
        try (var out = new StageplayProcessInput(worker.inputReader(UTF_8))) {
            try (var in = new PrintWriter(worker.outputWriter(UTF_8), true)) {
                in.println(roms);
                in.println(Base64.getEncoder().encodeToString(StageplayStore.encode(scene)));
                in.println(assets);
                // Seek back to a nonzero frame so a reset palette clock cannot look correct.
                int count = Math.min(600, document.durationFrames());
                for (int frame : new int[]{0, count - 1, count * 7 / 10, 0}) {
                    in.println(JSON.createObjectNode().put("frame", frame));
                    JsonNode result = response(out);
                    var sample = JSON.treeToValue(result.required("sample"), StageplayTimeline.Frame.class);
                    JSON.treeToValue(result.required("objectInspection"), StageplayObjectInspection[].class);
                    byte[] pixels = result.required("rgba").binaryValue();
                    if (sample.frame() != frame || pixels.length != 4L * document.width() * document.height()) {
                        throw new IOException("Invalid preview frame " + frame + " for " + path);
                    }
                    var summary = JSON.createObjectNode();
                    summary.set("sample", result.get("sample"));
                    summary.set("objectInspection", result.get("objectInspection"));
                    summary.put("rgba", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pixels)));
                    results.add(summary);
                }
                var query = new StageplayGround.Query("floor", 128, 0, 512,
                        new StageplayGround.Player(document.set().gameId(), "sonic", 0));
                var batch = new StageplayGround.Batch(List.of(query), 20000);
                var request = JSON.createObjectNode().put("frame", 0);
                request.set("ground", JSON.readTree(StageplayGround.Json.encode(batch)));
                in.println(request);
                // Compare the answer, excluding wall-clock time spent searching the column.
                var ground = response(out).required("ground");
                StageplayGround.Json.decodeReport(ground.toString()).answer(query.id());
                results.add(ground.required("answers"));
            }
            if (out.readLine(1024) != null || worker.waitFor() != 0) {
                throw new IOException("Unexpected preview worker output or exit for " + path);
            }
        } finally {
            if (worker.isAlive()) worker.destroyForcibly();
        }
        return results;
    }

    private static JsonNode response(StageplayProcessInput out) throws IOException {
        String line = out.readLine(20 * 1024 * 1024);
        if (line == null) throw new IOException("Preview worker ended before replying");
        JsonNode result = JSON.readTree(line);
        if (result.has("error")) throw new IOException(result.get("error").asText());
        return result;
    }
}
