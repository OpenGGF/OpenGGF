package com.openggf.tools;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayGestures;
import com.openggf.stageplay.StageplayStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compiles shot-local directing recipes into the portable Stageplay contract. No ROM or UI needed.
 */
public final class StageplayScriptCompiler {
    public static final int VERSION = 8;
    /** The 0.7 screenplay format: identical except that actor keys cannot switch a Live player's mode. */
    public static final int PREVIOUS_VERSION = 7;
    /** Shared authoring default for new editor and screenplay dialogue lines. */
    public static final int DEFAULT_DIALOGUE_Y = 12;
    public static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final ObjectMapper JSON =
            EngineMappers.json(
                    JsonFactory.builder()
                            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                            .streamReadConstraints(
                                    StreamReadConstraints.builder()
                                            .maxNestingDepth(16)
                                            .maxStringLength(4096)
                                            .maxNameLength(64)
                                            .maxNumberLength(32)
                                            .maxDocumentLength(MAX_BYTES)
                                            .maxTokenCount(12_000_000)
                                            .build())
                            .build());

    private StageplayScriptCompiler() {}

    public static StageplayDocument compile(byte[] source) throws IOException {
        return StageplayStore.decode(compileBytes(source));
    }

    /** Compiles a screenplay with its picture props and holds. */
    public static com.openggf.stageplay.StageplayScene compileScene(byte[] source) throws IOException {
        return StageplayStore.decodeScene(compileBytes(source));
    }

    private static byte[] compileBytes(byte[] source) throws IOException {
        if (source.length == 0 || source.length > MAX_BYTES)
            throw new IOException("Screenplay must contain 1 byte to 32 MiB");
        try {
            var parser = JSON.createParser(source);
            JsonNode parsed;
            try (parser) {
                parsed = JSON.readTree(parser);
                if (parser.nextToken() != null)
                    throw new IOException("Trailing screenplay content");
            }
            ObjectNode script =
                    object(
                            parsed,
                            "screenplay",
                            "version",
                            "name",
                            "width",
                            "height",
                            "cast",
                            "shots",
                            "dialogueTypers",
                            "dialogueSkins",
                            "voices",
                            "objectCast",
                            "inputTracks",
                            "props",
                            "order");
            int version = integer(script, "version", -1);
            if (version != VERSION && version != PREVIOUS_VERSION)
                throw new IOException("Unsupported screenplay version: " + version);
            boolean modeSwitches = version == VERSION;
            ArrayNode cast = array(script, "cast"), shots = array(script, "shots");
            if (cast.size() > 32 || shots.isEmpty() || shots.size() > 129)
                throw new IOException("Screenplay needs 1..129 shots and at most 32 cast members");
            int totalDuration = 0;
            for (var item : shots) {
                int duration = integer(object(item, "shot"), "durationFrames", -1);
                if (duration < 1
                        || duration > StageplayDocument.MAX_DURATION_FRAMES - totalDuration)
                    throw new IOException("Invalid screenplay shot duration");
                totalDuration += duration;
            }
            ObjectNode document = JSON.createObjectNode();
            document.put("version", StageplayDocument.VERSION);
            document.set("name", required(script, "name"));
            document.put("width", integer(script, "width", 400));
            document.put("height", integer(script, "height", 224));
            ArrayNode actors = document.putArray("actors"),
                    camera = document.putArray("camera"),
                    captions = document.putArray("captions"),
                    audio = document.putArray("audio"),
                    effects = document.putArray("cameraEffects"),
                    changes = document.putArray("sceneChanges"),
                    dialogue = document.putArray("dialogue"),
                    puppets = document.putArray("puppets");
            appendDialogueProfiles(script, document);
            Map<String, ObjectNode> roles = new LinkedHashMap<>();
            Map<String, ObjectNode> lastPoses = new LinkedHashMap<>();
            Map<String, ArrayNode> commands = new LinkedHashMap<>();
            Map<String, PlayerModes> modes = new LinkedHashMap<>();
            Map<String, Presentation> presentations = new LinkedHashMap<>();
            for (JsonNode item : cast) {
                ObjectNode role =
                        object(
                                        item,
                                        "cast member",
                                        new String[] {
                                                    "id",
                                                    "name",
                                                    "gameId",
                                                    "character",
                                                    "puppet",
                                                    "snapToFloor",
                                                    "collisionPath",
                                                    "idle"
                                                })
                                .deepCopy();
                String id = text(role, "id");
                if (roles.put(id, role) != null) throw new IOException("Duplicate cast id: " + id);
                if (bool(role, "puppet", true)) {
                    var track =
                            puppets.addObject()
                                    .put("actorId", id)
                                    .put("snapToFloor", bool(role, "snapToFloor", true))
                                    .put("collisionPath", integer(role, "collisionPath", 0));
                    commands.put(id, track.putArray("commands"));
                    modes.put(id, new PlayerModes(track.putArray("modes"), modeSwitches));
                    presentations.put(id, new Presentation(role, (ArrayNode) track.get("modes"), bool(role, "idle", true)));
                } else if (role.has("snapToFloor") || role.has("collisionPath") || role.has("idle")) {
                    throw new IOException(
                            "Floor snapping, collision paths and idle require a Live cast member (puppet: true): " + id);
                }
                role.remove(java.util.List.of("puppet", "snapToFloor", "collisionPath", "idle"));
                role.putArray("keys");
                actors.add(role);
            }
            Map<String, ObjectNode> objectRoles = new LinkedHashMap<>();
            Map<String, ObjectNode> lastObjectPoses = new LinkedHashMap<>();
            Map<String, ArrayNode> objectCommands = new LinkedHashMap<>();
            ArrayNode worldCommands = JSON.createArrayNode();
            {
                ArrayNode objects = document.putArray("objectActors");
                worldCommands = document.putArray("worldCommands");
                ArrayNode objectCast = optionalArray(script, "objectCast");
                if (objectCast.size() > 1024)
                    throw new IOException("Screenplay has more than 1024 object cast members");
                for (JsonNode item : objectCast) {
                    ObjectNode role =
                            object(
                                            item,
                                            "object cast member",
                                            "id",
                                            "name",
                                            "gameId",
                                            "zone",
                                            "act",
                                            "objectId",
                                            "subtype",
                                            "layoutIndex",
                                            "sourceKind")
                                    .deepCopy();
                    String id = text(role, "id");
                    if (roles.containsKey(id) || objectRoles.put(id, role) != null)
                        throw new IOException("Duplicate cast id: " + id);
                    required(role, "objectId");
                    defaults(role, "zone", 0);
                    defaults(role, "act", 0);
                    defaults(role, "subtype", 0);
                    defaults(role, "layoutIndex", -1);
                    defaults(role, "sourceKind", "LAYOUT_OBJECT");
                    role.putArray("keys");
                    objectCommands.put(id, role.putArray("commands"));
                    objects.add(role);
                }
            }
            // Picture props: declared once, keyed per shot in absolute scene frames.
            Map<String, ObjectNode> props = new LinkedHashMap<>();
            ArrayNode propList = JSON.createArrayNode(), holdList = JSON.createArrayNode();
            for (JsonNode item : optionalArray(script, "props")) {
                if (item.has("keys")) throw new IOException("Prop keys belong in each shot's props, not in the prop declaration");
                var header = com.openggf.stageplay.StageplayStagingJson.propHeader(
                        com.openggf.stageplay.StageplayStagingJson.readProp(item, java.util.List.of(
                                new com.openggf.stageplay.StageplayStaging.PropKey(0, 0, 0,
                                        StageplayDocument.Facing.RIGHT, true, -1, StageplayDocument.Interpolation.LINEAR))));
                String id = header.path("id").textValue();
                if (roles.containsKey(id) || objectRoles.containsKey(id) || props.put(id, header) != null)
                    throw new IOException("Duplicate cast id: " + id);
                header.putArray("keys");
                propList.add(header);
            }
            Set<String> shotIds = new HashSet<>();
            // Scene frame of each shot's first frame, so staging errors name the shot and its frame.
            java.util.TreeMap<Integer, String> shotStarts = new java.util.TreeMap<>();
            Set<String> heldFrames = new HashSet<>();
            int offset = 0;
            for (JsonNode item : shots) {
                ObjectNode shot =
                        object(
                                item,
                                "shot",
                                "id",
                                "durationFrames",
                                "set",
                                "transition",
                                "camera",
                                "actors",
                                "captions",
                                "audio",
                                "cameraEffects",
                                "dialogue",
                                "actions",
                                "objects",
                                "objectActions",
                                "worldCommands",
                                "props",
                                "holds");
                String id = text(shot, "id");
                if (!id.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}") || !shotIds.add(id))
                    throw new IOException("Invalid or duplicate shot id: " + id);
                int duration = integer(shot, "durationFrames", -1);
                if (duration < 1 || duration > StageplayDocument.MAX_DURATION_FRAMES - offset)
                    throw new IOException("Invalid duration for shot " + id);
                shotStarts.put(offset, id);
                ObjectNode set =
                        object(
                                        required(shot, "set"),
                                        "set",
                                        "gameId",
                                        "zone",
                                        "act",
                                        "romSha1",
                                        "levelProject")
                                .deepCopy();
                defaults(set, "romSha1", "");
                defaults(set, "levelProject", "");
                if (offset == 0) {
                    document.set("set", set);
                    if (shot.has("transition"))
                        throw new IOException("The first shot cannot have an incoming transition");
                } else {
                    ObjectNode transition =
                            shot.has("transition")
                                    ? object(
                                            shot.get("transition"),
                                            "transition",
                                            "kind",
                                            "durationFrames",
                                            "id")
                                    : JSON.createObjectNode();
                    var change = changes.addObject();
                    change.put(
                                    "id",
                                    transition.has("id")
                                            ? text(transition, "id")
                                            : id + ".change")
                            .put("frame", offset)
                            .set("set", set);
                    change.put(
                            "transition",
                            transition.has("kind") ? text(transition, "kind") : "CUT");
                    change.put("durationFrames", integer(transition, "durationFrames", 0));
                }
                ArrayNode localCamera = array(shot, "camera");
                if (localCamera.isEmpty()
                        || integer(object(localCamera.get(0), "camera key"), "frame", -1) != 0)
                    throw new IOException(
                            "Every shot needs a camera key at local frame zero: " + id);
                appendKeys(camera, localCamera, offset, duration, false, null);
                ObjectNode tracks =
                        shot.has("actors")
                                ? object(shot.get("actors"), "actor tracks")
                                : JSON.createObjectNode();
                var fields = tracks.fieldNames();
                while (fields.hasNext()) {
                    String role = fields.next();
                    if (!roles.containsKey(role)) throw new IOException("Unknown cast id: " + role);
                }
                for (var entry : roles.entrySet()) {
                    String roleId = entry.getKey();
                    ArrayNode keys = (ArrayNode) entry.getValue().get("keys");
                    if (tracks.has(roleId)) {
                        ArrayNode track = array(tracks, roleId);
                        if (track.isEmpty()
                                || integer(object(track.get(0), "actor key"), "frame", -1) != 0)
                            throw new IOException(
                                    "Actor track must begin at local frame zero: "
                                            + id
                                            + "/"
                                            + roleId);
                        appendKeys(keys, track, offset, duration, true, modes.get(roleId));
                        lastPoses.put(roleId, ((ObjectNode) keys.get(keys.size() - 1)).deepCopy());
                    } else {
                        ObjectNode hidden =
                                lastPoses.containsKey(roleId)
                                        ? lastPoses.get(roleId).deepCopy()
                                        : JSON.createObjectNode();
                        hidden.put("frame", offset).put("visible", false);
                        hidden.remove("mode");
                        actorDefaults(hidden, modes.containsKey(roleId) && modes.get(roleId).live());
                        keys.add(hidden);
                    }
                }
                appendActions(shot, commands, presentations, id, offset, duration);
                {
                    appendObjectTracks(shot, objectRoles, lastObjectPoses, id, offset, duration);
                    appendObjectActions(shot, objectCommands, id, offset, duration);
                    appendWorldCommands(
                            worldCommands,
                            optionalArray(shot, "worldCommands"),
                            id,
                            offset,
                            duration);
                }
                appendProps(shot, props, holdList, id, offset, duration, roles.keySet(), objectRoles.keySet(), heldFrames);
                appendEvents(
                        captions,
                        optionalArray(shot, "captions"),
                        id,
                        "caption",
                        offset,
                        duration,
                        text(set, "gameId"),
                        totalDuration);
                appendEvents(
                        audio,
                        optionalArray(shot, "audio"),
                        id,
                        "audio",
                        offset,
                        duration,
                        text(set, "gameId"),
                        totalDuration);
                appendEvents(
                        effects,
                        optionalArray(shot, "cameraEffects"),
                        id,
                        "effect",
                        offset,
                        duration,
                        text(set, "gameId"),
                        totalDuration);
                appendDialogue(
                        dialogue,
                        optionalArray(shot, "dialogue"),
                        id,
                        offset,
                        duration,
                        document.path("width").intValue(),
                        document.path("height").intValue(),
                        totalDuration);
                offset += duration;
            }
            document.put("durationFrames", offset);
            for (var presentation : presentations.values()) presentation.mark(offset);
            // Frozen physical input tracks use absolute scene frames and pass through unchanged.
            document.set("inputTracks", script.has("inputTracks") ? array(script, "inputTracks").deepCopy()
                    : JSON.createArrayNode());
            if (script.has("order"))
                applyOrder(
                        document,
                        object(
                                script.get("order"),
                                "order",
                                "puppets",
                                "captions",
                                "audio",
                                "cameraEffects",
                                "dialogue"));
            for (var prop : props.values()) {
                var keys = prop.withArray("keys");
                if (keys.isEmpty() || keys.get(0).path("frame").intValue() != 0)
                    throw new IOException("Prop " + prop.path("id").textValue() + " needs a key at frame 0 of the first shot ("
                            + shotStarts.firstEntry().getValue() + "), in that shot's props");
            }
            if (!propList.isEmpty()) document.set("props", propList);
            if (!holdList.isEmpty()) document.set("holds", holdList);
            if (!propList.isEmpty() || !holdList.isEmpty()) {
                // Check holds against the finished document here, where frames can be named by shot.
                var withoutStaging = document.deepCopy();
                var staging = com.openggf.stageplay.StageplayStagingJson.take(withoutStaging);
                var compiled = StageplayStore.decode(JSON.writeValueAsBytes(withoutStaging));
                staging.validate(compiled, frame -> {
                    var shot = shotStarts.floorEntry(frame);
                    return "Shot " + shot.getValue() + " frame " + (frame - shot.getKey());
                });
            }
            return JSON.writeValueAsBytes(document);
        } catch (IllegalArgumentException failure) {
            throw new IOException("Invalid screenplay: " + failure.getMessage(), failure);
        }
    }

    /** Shot-local prop keys and holds, rebased to scene frames; ids of holds default to SHOT.holdN. */
    private static void appendProps(ObjectNode shot, Map<String, ObjectNode> props, ArrayNode holds,
                                    String shotId, int offset, int duration, Set<String> players,
                                    Set<String> objectRoles, Set<String> heldFrames) throws IOException {
        if (shot.has("props")) {
            ObjectNode tracks = object(shot.get("props"), "prop tracks");
            var names = tracks.fieldNames();
            while (names.hasNext()) {
                String id = names.next();
                ObjectNode prop = props.get(id);
                if (prop == null) throw new IOException("Shot " + shotId + " props: " + id
                        + " is not declared in the screenplay's top-level props");
                java.util.List<com.openggf.stageplay.StageplayStaging.PropKey> keys;
                try {
                    keys = com.openggf.stageplay.StageplayStagingJson.readKeys(tracks.get(id), offset);
                } catch (IOException | IllegalArgumentException invalid) {
                    throw new IOException("Shot " + shotId + " props " + id + ": " + invalid.getMessage(), invalid);
                }
                var existing = prop.withArray("keys");
                int previous = existing.isEmpty() ? -1 : existing.get(existing.size() - 1).path("frame").intValue();
                for (var key : keys) {
                    if (key.frame() >= offset + duration)
                        throw new IOException("Shot " + shotId + " frame " + (key.frame() - offset) + ": prop " + id
                                + " key lies after the shot ends (" + duration + " frames)");
                    if (key.frame() <= previous)
                        throw new IOException("Shot " + shotId + " frame " + (key.frame() - offset) + ": prop " + id
                                + " keys must rise strictly by frame");
                    previous = key.frame();
                    existing.add(com.openggf.stageplay.StageplayStagingJson.key(key, key.frame()));
                }
            }
        }
        int index = 0;
        var shotHolds = new java.util.ArrayList<com.openggf.stageplay.StageplayStaging.Hold>();
        for (JsonNode item : optionalArray(shot, "holds")) {
            String entry = "Shot " + shotId + " holds[" + index + "]"
                    + (item.path("frame").isInt() ? " (frame " + item.path("frame").intValue() + ")" : "");
            com.openggf.stageplay.StageplayStaging.Hold hold;
            try {
                hold = com.openggf.stageplay.StageplayStagingJson.readHold(item, offset, shotId + ".hold" + index++);
            } catch (IOException | IllegalArgumentException invalid) {
                throw new IOException(entry + ": " + invalid.getMessage(), invalid);
            }
            String at = "Shot " + shotId + " frame " + (hold.frame() - offset);
            if (hold.frame() >= offset + duration)
                throw new IOException(at + ": hold of " + hold.item() + " lies after the shot ends (" + duration + " frames)");
            if (!props.containsKey(hold.item()) && !objectRoles.contains(hold.item()))
                throw new IOException(at + ": hold item " + hold.item() + " is not a declared prop or object role");
            if (!hold.holder().isEmpty() && !players.contains(hold.holder()) && !objectRoles.contains(hold.holder()))
                throw new IOException(at + ": holder " + hold.holder() + " is not a cast member or object role");
            if (!heldFrames.add(hold.item() + "@" + hold.frame()))
                throw new IOException(at + ": " + hold.item() + " already has a hold on this frame; keep one");
            shotHolds.add(hold);
        }
        // Authors may list a shot's holds in any order; the scene keeps them in frame order.
        shotHolds.sort(java.util.Comparator.comparingInt(com.openggf.stageplay.StageplayStaging.Hold::frame));
        for (var hold : shotHolds) holds.add(com.openggf.stageplay.StageplayStagingJson.hold(hold, hold.frame()));
    }

    private static void appendObjectTracks(
            ObjectNode shot,
            Map<String, ObjectNode> roles,
            Map<String, ObjectNode> lastPoses,
            String shotId,
            int offset,
            int duration)
            throws IOException {
        ObjectNode tracks =
                shot.has("objects")
                        ? object(shot.get("objects"), "object tracks")
                        : JSON.createObjectNode();
        var fields = tracks.fieldNames();
        while (fields.hasNext()) {
            String id = fields.next();
            if (!roles.containsKey(id)) throw new IOException("Unknown object cast id: " + id);
        }
        for (var entry : roles.entrySet()) {
            String id = entry.getKey();
            ArrayNode keys = (ArrayNode) entry.getValue().get("keys");
            if (tracks.has(id)) {
                ArrayNode input = array(tracks, id);
                if (input.isEmpty()
                        || integer(object(input.get(0), "object key"), "frame", -1) != 0)
                    throw new IOException(
                            "Object track must begin at local frame zero: " + shotId + "/" + id);
                int previous = -1;
                for (var item : input) {
                    var key =
                            object(
                                            item,
                                            "object key",
                                            "frame",
                                            "x",
                                            "y",
                                            "animation",
                                            "pose",
                                            "facing",
                                            "visible",
                                            "interpolation",
                                            "mode",
                                            "parts")
                                    .deepCopy();
                    int frame = integer(key, "frame", -1);
                    if (frame <= previous || frame < 0 || frame >= duration)
                        throw new IOException("Object keys must ascend within their shot");
                    previous = frame;
                    objectDefaults(key);
                    key.put("frame", offset + frame);
                    keys.add(key);
                }
                lastPoses.put(id, ((ObjectNode) keys.get(keys.size() - 1)).deepCopy());
            } else {
                ObjectNode hidden =
                        lastPoses.containsKey(id)
                                ? lastPoses.get(id).deepCopy()
                                : JSON.createObjectNode();
                hidden.put("frame", offset).put("visible", false);
                objectDefaults(hidden);
                keys.add(hidden);
            }
        }
    }

    private static void objectDefaults(ObjectNode key) throws IOException {
        defaults(key, "x", 0);
        defaults(key, "y", 0);
        defaults(key, "animation", 0);
        defaults(key, "pose", -1);
        defaults(key, "facing", "RIGHT");
        defaults(key, "visible", true);
        defaults(key, "mode", "FREE");
        defaults(key, "interpolation", text(key, "mode").equals("FREE") ? "HOLD" : "LINEAR");
        defaults(key, "parts", java.util.List.of());
        for (var item : array(key, "parts")) {
            var part = object(item, "object part pose", "partId", "animation", "pose");
            defaults(part, "animation", 0);
            defaults(part, "pose", -1);
        }
    }

    private static void appendObjectActions(
            ObjectNode shot,
            Map<String, ArrayNode> tracks,
            String shotId,
            int offset,
            int duration)
            throws IOException {
        if (!shot.has("objectActions")) return;
        var actions = object(shot.get("objectActions"), "object actions");
        var fields = actions.fieldNames();
        while (fields.hasNext()) {
            String actor = fields.next();
            ArrayNode out = tracks.get(actor);
            if (out == null)
                throw new IOException("Object actions require an object cast member: " + actor);
            int index = 0, previous = -1;
            for (var item : array(actions, actor)) {
                var command =
                        object(item, "object action", "id", "frame", "kind", "x", "y", "speed")
                                .deepCopy();
                int frame = integer(command, "frame", -1);
                if (frame <= previous || frame < 0 || frame >= duration)
                    throw new IOException("Object actions must strictly ascend within their shot");
                previous = frame;
                if (text(command, "kind").equals("MOVE_TO")) {
                    required(command, "x");
                    required(command, "y");
                    defaults(command, "speed", 1);
                } else {
                    defaults(command, "x", 0);
                    defaults(command, "y", 0);
                    defaults(command, "speed", 0);
                }
                command.put(
                        "id",
                        command.has("id")
                                ? text(command, "id")
                                : shotId
                                        + "."
                                        + actor
                                        + "."
                                        + "objectAction" + index);
                index++;
                command.put("frame", offset + frame);
                out.add(command);
            }
        }
    }

    private static void appendWorldCommands(
            ArrayNode out, ArrayNode input, String shotId, int offset, int duration)
            throws IOException {
        int index = 0, previous = -1;
        for (var item : input) {
            var command =
                    object(item, "world command", "id", "frame", "kind", "actorId", "target")
                            .deepCopy();
            int frame = integer(command, "frame", -1);
            if (frame < previous || frame < 0 || frame >= duration)
                throw new IOException("World commands must ascend within their shot");
            previous = frame;
            defaults(command, "actorId", "");
            defaults(command, "target", StageplayDocument.ObjectTarget.none());
            if (command.has("target")) {
                var target =
                        object(
                                command.get("target"),
                                "world command target",
                                "layoutIndex",
                                "objectId",
                                "subtype",
                                "offsetX",
                                "offsetY");
                defaults(target, "offsetX", 0);
                defaults(target, "offsetY", 0);
            }
            command.put(
                    "id",
                    command.has("id")
                            ? text(command, "id")
                            : shotId
                                    + "."
                                    + "worldCommand" + index);
            index++;
            command.put("frame", offset + frame);
            out.add(command);
        }
    }

    private static void appendActions(
            ObjectNode shot,
            Map<String, ArrayNode> tracks,
            Map<String, Presentation> presentations,
            String shotId,
            int offset,
            int duration)
            throws IOException {
        if (!shot.has("actions")) return;
        ObjectNode actions = object(shot.get("actions"), "puppet actions");
        var fields = actions.fieldNames();
        while (fields.hasNext()) {
            String actor = fields.next();
            ArrayNode out = tracks.get(actor);
            if (out == null)
                throw new IOException("Actions require a Live cast member (puppet: true): " + actor);
            int index = 0, previous = -1;
            for (JsonNode item : array(actions, actor)) {
                var command =
                        object(
                                        item,
                                        "puppet action",
                                        "id",
                                        "frame",
                                        "kind",
                                        "x",
                                        "y",
                                        "urgency",
                                        "holdFrames",
                                        "target",
                                        "condition",
                                        "timeoutFrames", "motion", "gesture")
                                .deepCopy();
                int frame = integer(command, "frame", -1);
                if (frame < previous || frame < 0 || frame >= duration)
                    throw new IOException("Live actions must ascend within their shot");
                previous = frame;
                String kind = text(command, "kind");
                if (kind.equals("GESTURE")) {
                    // A gesture is presentation, not a command: it marks the Live keys it covers.
                    var unexpected = command.deepCopy();
                    unexpected.remove(java.util.List.of("frame", "kind", "gesture", "holdFrames"));
                    if (!unexpected.isEmpty())
                        throw new IOException("A GESTURE takes only frame, gesture and holdFrames: " + actor);
                    int hold = integer(command, "holdFrames", -1);
                    if (hold < 1) throw new IOException("A GESTURE needs holdFrames of at least 1: " + actor);
                    if (hold > duration - frame) throw new IOException("Gesture hold crosses a shot boundary");
                    presentations.get(actor).gesture(text(command, "gesture"), offset + frame, offset + frame + hold);
                    continue;
                }
                if (command.has("gesture")) throw new IOException("Only a GESTURE action names a gesture");
                if (kind.equals("MOVE_TO") || kind.equals("FLY_TO") || kind.equals("GLIDE_TO") || kind.equals("SPINDASH")) {
                    required(command, "x");
                    required(command, "y");
                    defaults(command, "urgency", 0.5);
                    defaults(command, "holdFrames", kind.equals("SPINDASH") ? 24 : 0);
                } else {
                    defaults(command, "x", 0);
                    defaults(command, "y", 0);
                    defaults(command, "urgency", 0);
                    defaults(command, "holdFrames", kind.equals("JUMP") ? 12 : 0);
                }
                defaults(command, "target", StageplayDocument.ObjectTarget.none());
                defaults(command, "condition", "NONE");
                defaults(command, "timeoutFrames", 0);
                defaults(command, "motion", StageplayDocument.RouteMotion.NATIVE);
                if (kind.equals("JUMP") && integer(command, "holdFrames", -1) > duration - frame)
                    throw new IOException("Jump hold crosses a shot boundary");
                command.put(
                        "id",
                        command.has("id")
                                ? text(command, "id")
                                : shotId
                                        + "."
                                        + actor
                                        + "."
                                        + "action" + index);
                index++;
                command.put("frame", offset + frame);
                out.add(command);
            }
        }
    }

    private static void appendDialogueProfiles(ObjectNode script, ObjectNode document)
            throws IOException {
        ArrayNode typers = document.putArray("dialogueTypers"),
                skins = document.putArray("dialogueSkins");
        ArrayNode voices = document.putArray("voices");
        for (var item : optionalArray(script, "voices")) {
            var voice = object(item, "speaker voice", "speakerActor", "speakerName", "tone", "rhythm", "pitch",
                    "variation", "lengthFrames", "level").deepCopy();
            defaults(voice, "speakerActor", ""); defaults(voice, "speakerName", "");
            defaults(voice, "tone", "SQUARE"); defaults(voice, "rhythm", "WORD");
            defaults(voice, "pitch", 72); defaults(voice, "variation", 4);
            defaults(voice, "lengthFrames", 6); defaults(voice, "level", 80);
            voices.add(voice);
        }
        for (var item : optionalArray(script, "dialogueTypers")) {
            var typer =
                    object(
                                    item,
                                    "dialogue typer",
                                    "id",
                                    "framesPerGrapheme",
                                    "punctuationPauseFrames",
                                    "spacePauseFrames")
                            .deepCopy();
            defaults(typer, "framesPerGrapheme", 2);
            defaults(typer, "punctuationPauseFrames", 6);
            defaults(typer, "spacePauseFrames", 0);
            typers.add(typer);
        }
        for (var item : optionalArray(script, "dialogueSkins")) {
            var skin =
                    object(
                                    item,
                                    "dialogue skin",
                                    "id",
                                    "textArgb",
                                    "nameArgb",
                                    "panelArgb",
                                    "borderArgb",
                                    "padding",
                                    "decorationAsset",
                                    "decorationBorder",
                                    "pointer",
                                    "font")
                            .deepCopy();
            defaults(skin, "textArgb", 0xFFF6F0DC);
            defaults(skin, "nameArgb", 0xFFFFD45C);
            defaults(skin, "panelArgb", 0xFF101827);
            defaults(skin, "borderArgb", 0xFF8895A7);
            defaults(skin, "padding", 6);
            defaults(skin, "decorationAsset", "");
            defaults(skin, "decorationBorder", 0);
            defaults(skin, "pointer", true);
            skins.add(skin);
        }
    }

    private static void appendDialogue(
            ArrayNode out,
            ArrayNode input,
            String shot,
            int offset,
            int duration,
            int width,
            int height,
            int totalDuration)
            throws IOException {
        int index = 0;
        for (var item : input) {
            var cue =
                    object(
                                    item,
                                    "dialogue",
                                    "id",
                                    "startFrame",
                                    "endFrame",
                                    "speakerActor",
                                    "speakerName",
                                    "text",
                                    "skinId",
                                    "typerId",
                                    "x",
                                    "y",
                                    "width",
                                    "height",
                                    "portraitAsset",
                                    "revealFrames")
                            .deepCopy();
            int start = integer(cue, "startFrame", -1), end = integer(cue, "endFrame", -1);
            if (start < 0
                    || start >= duration
                    || end <= start
                    || end > (totalDuration - offset))
                throw new IOException("Dialogue lies outside its shot start or scene end");
            cue.put(
                    "id",
                    cue.has("id")
                            ? text(cue, "id")
                            : shot
                                    + "."
                                    + "dialogue" + index++);
            cue.put("startFrame", offset + start).put("endFrame", offset + end);
            defaults(cue, "speakerActor", "");
            defaults(cue, "speakerName", "");
            defaults(cue, "skinId", "");
            defaults(cue, "typerId", "");
            defaults(cue, "x", 12);
            defaults(cue, "y", DEFAULT_DIALOGUE_Y);
            defaults(cue, "width", width - 24);
            defaults(cue, "height", Math.min(70, height - 24));
            defaults(cue, "portraitAsset", "");
            defaults(cue, "revealFrames", java.util.List.of());
            out.add(cue);
        }
    }

    /**
     * A Live player's mode as the shots are read in order. A key's optional {@code mode} (LIVE or
     * POSED) switches it at that key; omitted, the key keeps the mode in force.
     */
    /**
     * A Live player's presentation markers: cast {@code idle: false} and GESTURE actions become the
     * {@code animation}/{@code pose} pair of the Live keys they cover ({@link StageplayGestures}),
     * with keys inserted at a gesture's start and end that repeat the key in force.
     */
    private static final class Presentation {
        private record Span(StageplayGestures.Gesture gesture, int start, int end) { }

        private final ObjectNode role;
        private final ArrayNode switches;
        private final boolean idle;
        private final List<Span> gestures = new ArrayList<>();

        Presentation(ObjectNode role, ArrayNode switches, boolean idle) {
            this.role = role;
            this.switches = switches;
            this.idle = idle;
        }

        void gesture(String name, int start, int end) throws IOException {
            String game = text(role, "gameId"), character = text(role, "character");
            var gesture = StageplayGestures.find(game, character, name)
                    .orElseThrow(() -> new IOException("Unknown gesture for " + game + " "
                            + character + ": " + name + " (see catalog --character)"));
            if (!gestures.isEmpty()) {
                Span last = gestures.getLast();
                if (start < last.end()) throw new IOException("Gestures cannot overlap: " + text(role, "id"));
                if (start == last.end() && last.gesture().equals(gesture))
                    throw new IOException("Repeat a gesture after a gap, or lengthen its hold: " + text(role, "id"));
            }
            gestures.add(new Span(gesture, start, end));
        }

        private boolean live(int frame) {
            boolean live = true;
            for (JsonNode change : switches)
                if (change.path("frame").intValue() <= frame) live = change.path("mode").asText().equals("LIVE");
            return live;
        }

        void mark(int durationFrames) throws IOException {
            if (idle && gestures.isEmpty()) return;
            ArrayNode keys = (ArrayNode) role.get("keys");
            for (Span span : gestures) {
                for (JsonNode change : switches) {
                    int frame = change.path("frame").intValue();
                    if (frame > span.start() && frame < span.end())
                        throw new IOException("A gesture cannot continue into a Posed interval: " + text(role, "id"));
                }
                if (!live(span.start())) throw new IOException("A gesture needs a Live interval: " + text(role, "id"));
                ensureKey(keys, span.start());
                if (span.end() < durationFrames) ensureKey(keys, span.end());
            }
            for (JsonNode item : keys) {
                ObjectNode key = (ObjectNode) item;
                int frame = key.path("frame").intValue();
                if (!live(frame)) continue;
                if (key.path("animation").intValue() != 0 || key.path("pose").intValue() != -1)
                    throw new IOException("Live keys use idle and GESTURE, not animation or pose: " + text(role, "id"));
                int animation = idle ? 0 : StageplayGestures.IDLE_HOLD_ANIMATION;
                int pose = idle ? -1 : StageplayGestures.IDLE_HOLD_POSE;
                for (Span span : gestures)
                    if (frame >= span.start() && frame < span.end()) {
                        animation = span.gesture().animation();
                        pose = span.gesture().first();
                    }
                key.put("animation", animation).put("pose", pose);
            }
        }

        private static void ensureKey(ArrayNode keys, int frame) {
            int index = 0;
            while (index < keys.size() && keys.get(index).path("frame").intValue() < frame) index++;
            if (index < keys.size() && keys.get(index).path("frame").intValue() == frame) return;
            ObjectNode copy = ((ObjectNode) keys.get(index - 1)).deepCopy();
            copy.put("frame", frame);
            keys.insert(index, copy);
        }
    }

    private static final class PlayerModes {
        private final ArrayNode switches;
        private final boolean allowed;
        private boolean live = true;

        PlayerModes(ArrayNode switches, boolean allowed) {
            this.switches = switches;
            this.allowed = allowed;
        }

        boolean live() {
            return live;
        }

        void key(ObjectNode key, int frame) throws IOException {
            if (!key.has("mode")) return;
            if (!allowed) throw new IOException("Actor key mode requires screenplay version " + VERSION);
            String mode = text(key, "mode");
            key.remove("mode");
            if (!mode.equals("LIVE") && !mode.equals("POSED"))
                throw new IOException("Actor key mode must be LIVE or POSED");
            if (mode.equals("LIVE") == live) return;
            live = mode.equals("LIVE");
            switches.addObject().put("frame", frame).put("mode", mode);
        }
    }

    private static void appendKeys(
            ArrayNode out, ArrayNode input, int offset, int duration, boolean actor, PlayerModes modes)
            throws IOException {
        int previous = -1;
        for (JsonNode item : input) {
            ObjectNode key =
                    object(
                                    item,
                                    actor ? "actor key" : "camera key",
                                    actor
                                            ? new String[] {
                                                "frame",
                                                "x",
                                                "y",
                                                "animation",
                                                "pose",
                                                "facing",
                                                "visible",
                                                "scale",
                                                "interpolation",
                                                "mode"
                                            }
                                            : new String[] {
                                                "frame", "x", "y", "zoom", "interpolation", "follow"
                                            })
                            .deepCopy();
            int frame = integer(key, "frame", -1);
            if (frame <= previous || frame >= duration)
                throw new IOException("Keys must ascend within the shot");
            previous = frame;
            key.put("frame", offset + frame);
            if (actor && key.has("mode") && modes == null)
                throw new IOException("Only a Live cast member (puppet: true) can switch mode at a key");
            if (modes != null) modes.key(key, offset + frame);
            if (actor) actorDefaults(key, modes != null && modes.live());
            else {
                defaults(key, "zoom", 1);
                defaults(key, "follow", StageplayDocument.CameraFollow.none());
                defaults(key, "interpolation", "LINEAR");
            }
            out.add(key);
        }
    }

    private static void actorDefaults(ObjectNode key, boolean live) {
        defaults(key, "x", 0);
        defaults(key, "y", 0);
        defaults(key, "animation", 0);
        defaults(key, "pose", -1);
        defaults(key, "facing", "RIGHT");
        defaults(key, "visible", true);
        defaults(key, "scale", 1);
        defaults(key, "interpolation", live ? "HOLD" : "LINEAR");
    }

    private static void appendEvents(
            ArrayNode out,
            ArrayNode input,
            String shot,
            String kind,
            int offset,
            int duration,
            String gameId,
            int totalDuration)
            throws IOException {
        int index = 0;
        for (JsonNode item : input) {
            ObjectNode event =
                    object(
                                    item,
                                    kind,
                                    switch (kind) {
                                        case "caption" ->
                                                new String[] {
                                                    "id",
                                                    "startFrame",
                                                    "endFrame",
                                                    "text",
                                                    "x",
                                                    "y",
                                                    "argb"
                                                };
                                        case "audio" ->
                                                new String[] {
                                                    "id", "frame", "kind", "gameId", "soundId", "music",
                                                    "asset", "gain"
                                                };
                                        default ->
                                                new String[] {
                                                    "id",
                                                    "startFrame",
                                                    "endFrame",
                                                    "amplitudeX",
                                                    "amplitudeY",
                                                    "frequency",
                                                    "seed"
                                                };
                                    })
                            .deepCopy();
            event.put(
                    "id",
                    event.has("id")
                            ? text(event, "id")
                            : shot + "." + kind + index++);
            if (kind.equals("audio")) {
                int frame = integer(event, "frame", -1);
                if (frame < 0 || frame >= duration)
                    throw new IOException("Audio cue lies outside its shot");
                event.put("frame", offset + frame);
                defaults(event, "gameId", gameId);
                if (event.has("music")) {
                    if (!text(event,"kind").equals("ROM_MUSIC"))
                        throw new IOException("music is available only for ROM_MUSIC cues");
                    if (event.has("soundId")) throw new IOException("Choose either music or soundId");
                    try {
                        event.put("soundId",com.openggf.game.audio.RomSoundCatalog.music(
                                text(event,"gameId"),text(event,"music")).soundId());
                    } catch (IllegalArgumentException failure) { throw new IOException(failure.getMessage(),failure); }
                    event.remove("music");
                }
                defaults(event, "soundId", 0);
                defaults(event, "asset", "");
                defaults(event, "gain", 1);
            } else {
                int start = integer(event, "startFrame", -1), end = integer(event, "endFrame", -1);
                if (start < 0
                        || start >= duration
                        || end <= start
                        || end > (totalDuration - offset))
                    throw new IOException(kind + " lies outside its shot start or scene end");
                event.put("startFrame", offset + start).put("endFrame", offset + end);
                if (kind.equals("caption")) {
                    defaults(event, "x", 12);
                    defaults(event, "y", 12);
                    defaults(event, "argb", -1);
                } else defaults(event, "seed", 0);
            }
            out.add(event);
        }
    }

    /** Restore list order independently of chronological shot ownership. */
    private static void applyOrder(ObjectNode document, ObjectNode order) throws IOException {
        var fields = order.fieldNames();
        while (fields.hasNext()) {
            String field = fields.next();
            ArrayNode requested = array(order, field), existing = array(document, field);
            if (requested.size() != existing.size())
                throw new IOException("Order must name every " + field + " identity exactly once");
            Map<String, JsonNode> byId = new LinkedHashMap<>();
            String identity = field.equals("puppets") ? "actorId" : "id";
            for (var entry : existing) {
                String id = text(object(entry, field + " entry"), identity);
                if (byId.put(id, entry) != null)
                    throw new IOException("Duplicate " + field + " identity: " + id);
            }
            ArrayNode sorted = JSON.createArrayNode();
            for (var item : requested) {
                if (!item.isTextual()) throw new IOException("Order identities must be strings");
                JsonNode entry = byId.remove(item.textValue());
                if (entry == null)
                    throw new IOException(
                            "Unknown or duplicate "
                                    + field
                                    + " order identity: "
                                    + item.textValue());
                sorted.add(entry);
            }
            document.set(field, sorted);
        }
    }

    private static JsonNode required(ObjectNode node, String name) throws IOException {
        JsonNode value = node.get(name);
        if (value == null || value.isNull()) throw new IOException("Missing " + name);
        return value;
    }

    private static ObjectNode object(JsonNode value, String label, String... allowed)
            throws IOException {
        if (!(value instanceof ObjectNode node))
            throw new IOException(label + " must be an object");
        if ((label.equals("actor key") || label.equals("object key")) && node.has("flipX"))
            throw new IOException("Raw flipX is not facing; use facing: LEFT or RIGHT for " + label);
        if (allowed.length != 0) {
            Set<String> names = Set.of(allowed);
            var fields = node.fieldNames();
            while (fields.hasNext()) {
                String name = fields.next();
                if (!names.contains(name))
                    throw new IOException("Unknown " + label + " field: " + name);
            }
        }
        return node;
    }

    private static ArrayNode array(ObjectNode node, String field) throws IOException {
        if (!(required(node, field) instanceof ArrayNode array))
            throw new IOException(field + " must be an array");
        return array;
    }

    private static ArrayNode optionalArray(ObjectNode node, String field) throws IOException {
        return node.has(field) ? array(node, field) : JSON.createArrayNode();
    }

    private static String text(ObjectNode node, String field) throws IOException {
        JsonNode value = required(node, field);
        if (!value.isTextual()) throw new IOException(field + " must be a string");
        return value.textValue();
    }

    private static boolean bool(ObjectNode node, String field, boolean fallback)
            throws IOException {
        if (!node.has(field)) return fallback;
        JsonNode value = node.get(field);
        if (!value.isBoolean()) throw new IOException(field + " must be a boolean");
        return value.booleanValue();
    }

    private static int integer(ObjectNode node, String field, int fallback) throws IOException {
        if (!node.has(field)) return fallback;
        JsonNode value = node.get(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt())
            throw new IOException(field + " must be an integer");
        return value.intValue();
    }

    private static void defaults(ObjectNode node, String name, Object value) {
        if (!node.has(name)) node.set(name, JSON.valueToTree(value));
    }
}
