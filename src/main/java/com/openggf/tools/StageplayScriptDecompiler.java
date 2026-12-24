package com.openggf.tools;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayGestures;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Reconstructs editable, shot-local screenplay from the complete canonical document. */
public final class StageplayScriptDecompiler {
    private static final ObjectMapper JSON = EngineMappers.json();

    private StageplayScriptDecompiler() {}

    /**
     * Emits deterministic screenplay in the current supported format. Identity, list order and supported authored data are
     * preserved; source formatting, comments and the former shot labels are not canonical data.
     */
    public static byte[] decompile(StageplayDocument document) throws IOException {
        return decompile(com.openggf.stageplay.StageplayScene.of(document));
    }

    /** Decompiles a scene with its picture props and holds. */
    public static byte[] decompile(com.openggf.stageplay.StageplayScene scene) throws IOException {
        Objects.requireNonNull(scene, "scene");
        byte[] bytes = encode(build(scene));
        var compiled = StageplayScriptCompiler.compileScene(bytes);
        if (!scene.equals(compiled)) {
            throw new IOException(
                    "Decompiled screenplay did not preserve the complete Stageplay document");
        }
        // Compare the next serialization directly, without recursively invoking decompile.
        // This also detects unstable synthetic shot names or ID/order reconstruction.
        if (!java.util.Arrays.equals(bytes, encode(build(compiled)))) {
            throw new IOException("Decompiled screenplay is not stable across recompilation");
        }
        return bytes;
    }

    private static ObjectNode build(com.openggf.stageplay.StageplayScene scene) {
        StageplayDocument document = scene.document();
        var staging = scene.staging();
        ObjectNode canonical = JSON.valueToTree(document);
        ObjectNode script = JSON.createObjectNode();
        script.put("version", StageplayScriptCompiler.VERSION);
        script.set("name", canonical.get("name"));
        script.set("width", canonical.get("width"));
        script.set("height", canonical.get("height"));
        Map<String, ObjectNode> puppets = new LinkedHashMap<>();
        for (var puppet : canonical.withArray("puppets")) {
            puppets.put(puppet.path("actorId").textValue(), (ObjectNode) puppet);
        }
        Set<Integer> boundaries = new HashSet<>();
        boundaries.add(0);
        for (var change : canonical.withArray("sceneChanges")) boundaries.add(change.path("frame").intValue());
        Map<String, List<ObjectNode>> gestures = new LinkedHashMap<>();
        ArrayNode cast = script.putArray("cast");
        for (var actor : canonical.withArray("actors")) {
            ObjectNode role = actor.deepCopy();
            role.remove("keys");
            ObjectNode puppet = puppets.get(role.path("id").textValue());
            role.put("puppet", puppet != null);
            if (puppet != null) {
                role.set("snapToFloor", puppet.get("snapToFloor"));
                role.set("collisionPath", puppet.get("collisionPath"));
                List<ObjectNode> spans = new ArrayList<>();
                if (!unmark((ObjectNode) actor, puppet, boundaries, document.durationFrames(), spans))
                    role.put("idle", false);
                gestures.put(role.path("id").textValue(), spans);
            }
            cast.add(role);
        }
        ArrayNode objects = script.putArray("objectCast");
        for (var actor : canonical.withArray("objectActors")) {
            ObjectNode role = actor.deepCopy();
            role.remove(java.util.List.of("keys", "commands"));
            objects.add(role);
        }
        script.set("dialogueTypers", canonical.get("dialogueTypers"));
        var skins = canonical.get("dialogueSkins");
        // As in the canonical file, a skin names its font only when it chooses one.
        for (var skin : skins) if (skin.path("font").asText().isEmpty()) ((ObjectNode) skin).remove("font");
        script.set("dialogueSkins", skins);
        script.set("voices", canonical.get("voices"));
        if (!canonical.withArray("inputTracks").isEmpty()) script.set("inputTracks", canonical.get("inputTracks"));
        if (!staging.props().isEmpty()) {
            ArrayNode props = script.putArray("props");
            for (var prop : staging.props()) props.add(com.openggf.stageplay.StageplayStagingJson.propHeader(prop));
        }
        ObjectNode order = script.putObject("order");
        for (String field :
                java.util.List.of("puppets", "captions", "audio", "cameraEffects", "dialogue")) {
            ArrayNode ids = order.putArray(field);
            for (var entry : canonical.withArray(field)) {
                ids.add(entry.path(field.equals("puppets") ? "actorId" : "id").textValue());
            }
        }
        ArrayNode changes = canonical.withArray("sceneChanges");
        ArrayNode shots = script.putArray("shots");
        int first = 0;
        for (int index = 0; index <= changes.size(); index++) {
            int end =
                    index < changes.size()
                            ? changes.get(index).path("frame").intValue()
                            : document.durationFrames();
            ObjectNode shot = shots.addObject();
            shot.put("id", "shot" + index);
            shot.put("durationFrames", end - first);
            if (index == 0) {
                shot.set("set", canonical.get("set"));
            } else {
                JsonNode change = changes.get(index - 1);
                shot.set("set", change.get("set"));
                ObjectNode transition = shot.putObject("transition");
                transition.set("id", change.get("id"));
                transition.set("kind", change.get("transition"));
                transition.set("durationFrames", change.get("durationFrames"));
            }
            shot.set("camera", localize(canonical.withArray("camera"), first, end, "frame"));
            ObjectNode actorTracks = shot.putObject("actors");
            ObjectNode actions = shot.putObject("actions");
            for (var actor : canonical.withArray("actors")) {
                String id = actor.path("id").textValue();
                ArrayNode keys = localize((ArrayNode) actor.get("keys"), first, end, "frame");
                actorTracks.set(id, keys);
                ObjectNode puppet = puppets.get(id);
                if (puppet != null) {
                    // A mode switch is written on the key it applies at.
                    for (JsonNode mode : puppet.withArray("modes")) {
                        int frame = mode.path("frame").intValue() - first;
                        for (JsonNode key : keys)
                            if (key.path("frame").intValue() == frame)
                                ((ObjectNode) key).set("mode", mode.get("mode"));
                    }
                    ArrayNode local = localize((ArrayNode) puppet.get("commands"), first, end, "frame");
                    // GESTURE actions rejoin the shot's actions in frame order (none shares a command's frame).
                    for (ObjectNode gesture : gestures.get(id)) {
                        int frame = gesture.path("frame").intValue();
                        if (frame < first || frame >= end) continue;
                        int at = 0;
                        while (at < local.size() && local.get(at).path("frame").intValue() < frame - first) at++;
                        local.insert(at, gesture.deepCopy().put("frame", frame - first));
                    }
                    actions.set(id, local);
                }
            }
            ObjectNode objectTracks = shot.putObject("objects");
            ObjectNode objectActions = shot.putObject("objectActions");
            for (var actor : canonical.withArray("objectActors")) {
                String id = actor.path("id").textValue();
                objectTracks.set(id, localize((ArrayNode) actor.get("keys"), first, end, "frame"));
                objectActions.set(
                        id, localize((ArrayNode) actor.get("commands"), first, end, "frame"));
            }
            shot.set(
                    "worldCommands",
                    localize(canonical.withArray("worldCommands"), first, end, "frame"));
            shot.set("audio", localize(canonical.withArray("audio"), first, end, "frame"));
            for (String field : java.util.List.of("captions", "cameraEffects", "dialogue")) {
                shot.set(field, localize(canonical.withArray(field), first, end, "startFrame"));
            }
            ObjectNode propTracks = JSON.createObjectNode();
            for (var prop : staging.props()) {
                ArrayNode keys = JSON.createArrayNode();
                for (var key : prop.keys()) if (key.frame() >= first && key.frame() < end)
                    keys.add(com.openggf.stageplay.StageplayStagingJson.key(key, key.frame() - first));
                if (!keys.isEmpty()) propTracks.set(prop.id(), keys);
            }
            if (!propTracks.isEmpty()) shot.set("props", propTracks);
            ArrayNode holds = JSON.createArrayNode();
            for (var hold : staging.holds()) if (hold.frame() >= first && hold.frame() < end)
                holds.add(com.openggf.stageplay.StageplayStagingJson.hold(hold, hold.frame() - first));
            if (!holds.isEmpty()) shot.set("holds", holds);
            first = end;
        }
        return script;
    }

    /**
     * Inverts the screenplay compiler's Live presentation markers on {@code actor}'s canonical keys:
     * gesture runs become GESTURE actions in {@code spans} (absolute frames), the keys the compiler
     * inserted at a gesture's start and end are dropped, and Live keys return to native animation.
     * Returns whether the player idles natively (false when its Live keys hold the idle script).
     */
    private static boolean unmark(
            ObjectNode actor, ObjectNode puppet, Set<Integer> boundaries, int duration, List<ObjectNode> spans) {
        String game = actor.path("gameId").textValue(), character = actor.path("character").textValue();
        ArrayNode keys = (ArrayNode) actor.get("keys");
        Set<Integer> switches = new HashSet<>();
        for (JsonNode change : puppet.withArray("modes")) switches.add(change.path("frame").intValue());
        List<Boolean> live = new ArrayList<>();
        boolean liveNow = true;
        int changeIndex = 0;
        var changes = puppet.withArray("modes");
        for (JsonNode key : keys) {
            int frame = key.path("frame").intValue();
            while (changeIndex < changes.size() && changes.get(changeIndex).path("frame").intValue() <= frame)
                liveNow = changes.get(changeIndex++).path("mode").asText().equals("LIVE");
            live.add(liveNow);
        }
        boolean idleHeld = false;
        List<Integer> synthetic = new ArrayList<>();
        StageplayGestures.Gesture running = null;
        for (int index = 0; index < keys.size(); index++) {
            ObjectNode key = (ObjectNode) keys.get(index);
            int frame = key.path("frame").intValue();
            boolean breaks = boundaries.contains(frame) || switches.contains(frame);
            var gesture = live.get(index)
                    ? StageplayGestures.marked(game, character, key.path("animation").intValue(), key.path("pose").intValue())
                            .orElse(null)
                    : null;
            if (running != null && (breaks || gesture != running)) {
                // The run ends here; this key is synthetic when it only repeats the key before it.
                spans.getLast().put("holdFrames", frame - spans.getLast().path("frame").intValue());
                if (!breaks && same(keys.get(index - 1), key)) synthetic.add(index);
                running = null;
            }
            if (gesture != null && running == null) {
                spans.add(JSON.createObjectNode().put("frame", frame).put("kind", "GESTURE")
                        .put("gesture", gesture.name()).put("holdFrames", duration - frame));
                if (!breaks && index > 0 && same(keys.get(index - 1), key) && !synthetic.contains(index))
                    synthetic.add(index);
                running = gesture;
            }
            if (live.get(index) && gesture == null)
                idleHeld |= StageplayGestures.idleHold(key.path("animation").intValue(), key.path("pose").intValue());
        }
        for (int index = 0; index < keys.size(); index++)
            if (live.get(index)) ((ObjectNode) keys.get(index)).put("animation", 0).put("pose", -1);
        for (int index = synthetic.size() - 1; index >= 0; index--) keys.remove((int) synthetic.get(index));
        return !idleHeld;
    }

    /** Whether two keys differ only in frame and presentation marker. */
    private static boolean same(JsonNode before, JsonNode key) {
        ObjectNode a = before.deepCopy(), b = key.deepCopy();
        for (ObjectNode node : List.of(a, b)) node.remove(List.of("frame", "animation", "pose"));
        return a.equals(b);
    }

    /** A crossing interval remains owned by its start shot; its end is relative to that origin. */
    private static ArrayNode localize(ArrayNode input, int first, int end, String startField) {
        ArrayNode output = JSON.createArrayNode();
        for (JsonNode item : input) {
            int frame = item.path(startField).intValue();
            if (frame < first || frame >= end) continue;
            ObjectNode local = item.deepCopy();
            local.put(startField, frame - first);
            if (startField.equals("startFrame")) {
                local.put("endFrame", item.path("endFrame").intValue() - first);
            }
            output.add(local);
        }
        return output;
    }

    private static byte[] encode(ObjectNode screenplay) throws IOException {
        try {
            return boundedEncode(screenplay, true);
        } catch (IOException tooLargePretty) {
            Throwable cause = tooLargePretty;
            while (cause != null && !(cause instanceof ScreenplaySizeException))
                cause = cause.getCause();
            if (cause == null) throw tooLargePretty;
            // Whitespace can push a valid dense canonical scene over the source cap.
            // Retry compact JSON once, with the same bound and exact authored tree.
            return boundedEncode(screenplay, false);
        }
    }

    private static byte[] boundedEncode(ObjectNode screenplay, boolean pretty) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(8192);
        try (OutputStream bounded =
                new OutputStream() {
                    private int count;

                    @Override
                    public void write(int value) throws IOException {
                        reserve(1);
                        bytes.write(value);
                    }

                    @Override
                    public void write(byte[] source, int offset, int length) throws IOException {
                        reserve(length);
                        bytes.write(source, offset, length);
                    }

                    private void reserve(int length) throws IOException {
                        if (length > StageplayScriptCompiler.MAX_BYTES - count) {
                            throw new ScreenplaySizeException();
                        }
                        count += length;
                    }
                }) {
            var writer = pretty ? JSON.writerWithDefaultPrettyPrinter() : JSON.writer();
            writer.writeValue(bounded, screenplay);
        }
        return bytes.toByteArray();
    }

    private static final class ScreenplaySizeException extends IOException {
        private ScreenplaySizeException() {
            super("Decompiled screenplay exceeds 32 MiB");
        }
    }
}
